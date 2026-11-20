# Архитектура Cipher Talk

## 1. Общая картина

```
┌─────────────────────────── клиенты ───────────────────────────┐
│                                                               │
│  Android (Kotlin/Compose)        Desktop (Tauri 2)            │
│  ├─ UI: Compose/M3                ├─ UI: Svelte 5 (WebView)    │
│  ├─ domain: MVVM+Clean            ├─ Rust: tauri commands      │
│  ├─ data: Room, DataStore         ├─ data: SQLite (sqlx)       │
│  ├─ transport: OkHttp + ktor WS   ├─ transport: tokio + tungstenite │
│  └─ crypto: cipher-core (UniFFI)  └─ crypto: cipher-core (rlib)│
│                    │                          │               │
└────────────────────┼──────────────────────────┼───────────────┘
                     │ HTTPS /v1 + WSS /v1/ws   │
                     ▼                          ▼
        ┌──────────────────────────────────────────────┐
        │            nginx (TLS, HTTP/2, limits)        │
        └───────────────────────┬──────────────────────┘
                                ▼
        ┌──────────────────────────────────────────────┐
        │  cipher-server (axum) — stateless, N реплик   │
        │  ├─ api/       REST-роуты /v1/*               │
        │  ├─ ws/        WebSocket-хаб, presence        │
        │  ├─ domain/    чаты, сообщения, права         │
        │  ├─ store/     sqlx-репозитории               │
        │  ├─ services/  auth, delivery, uploads, calls │
        │  └─ storage/   StorageBackend (fs сейчас, S3+)│
        └───────┬───────────────────────┬──────────────┘
                │                       │
        ┌───────▼────────┐      ┌───────▼────────┐      ┌────────────┐
        │  PostgreSQL 17 │      │  Redis 7       │      │  coturn    │
        │  источник истины│      │ presence, pubsub│     │  TURN/STUN │
        └────────────────┘      └────────────────┘      └────────────┘
```

Ключевой принцип: **сервер без состояния** (кроме БД/Redis/диска). Любая реплика
может принять любой запрос и любое WS-соединение. Кросс-репличный fan-out — через
Redis Pub/Sub; состояние соединений — `presence:{user}:{device}` с TTL.

## 2. Границы доверия

| Зона | Что доверяем | Что не доверяем |
|---|---|---|
| Устройство пользователя | приватные ключи, расшифрованный контент | — |
| Транспорт (TLS) | защита от пассивного прослушивания | активный MITM (закрывается E2E) |
| Сервер | маршрутизация, порядок, метаданные | **не** содержимое: шифротекст непрозрачен |
| БД и бэкапы | целостность и доступность | конфиденциальность содержимого (только шифротекст) |
| TURN | пересылка медиапотока | расшифровка: DTLS-SRTP end-to-end |

Сервер никогда не получает: приватные ключи, prekey-приватники, пароль в открытом
виде (только Argon2id-хэш), ключ файла, имя файла, mime, реакции, текст правки.

## 3. Потоки

### 3.1 Отправка сообщения (E2E)

```
UI ──encrypt(DR/sender key)──▶ outbox (SQLite/Room) ──▶ POST /v1/chats/{id}/messages
                                                          │ client_nonce (идемпотентность)
                                                          ▼
                                              INSERT message (ciphertext, seq = next_seq)
                                                          │
                              ┌───────────────────────────┴──────────────────┐
                              ▼                                              ▼
                   WS fan-out получателям (Redis pub/sub)        offline: pending_devices
                              │                                              │
                              ▼                                              ▼
                         message.new                             при подключении: replay по seq
```

1. Клиент шифрует на каждого устройства-получателя (direct) или sender-key'ом (group).
2. Кладёт в локальный outbox — сообщение видно сразу, статус «часики».
3. Отправляет `POST /v1/chats/{chat_id}/messages` с `client_nonce`.
4. Сервер в одной транзакции: проверка членства/прав → `UPDATE chats SET next_seq = next_seq + 1
   RETURNING` → `INSERT` → `INSERT` в `message_state` для каждого устройства получателей.
5. Возвращает `{id, seq, created_at}`; клиент заменяет оптимистичное сообщение.
6. Fan-out: если устройство онлайн (есть WS на этой реплике или в любой другой через
   Redis pub/sub) — `message.new`; иначе устройство остаётся в `message_state` с
   `delivered_at IS NULL` — его догонит replay.

### 3.2 Доставка при повторном подключении

Клиент в `hello` присылает `cursors: {chat_id: last_seq}`. Сервер выдаёт
`SELECT ... WHERE chat_id = $1 AND seq > $2 ORDER BY seq` порциями по 200,
затем подписывает на realtime. Это делает Redis-очередь необязательной для
корректности — она нужна только для push-уведомлений и быстрого fan-out.

### 3.3 Загрузка файла

```
клиент: encrypt(file) → chunks 4 МиБ → POST /v1/uploads (init) → PUT /v1/uploads/{id}/chunks/{n}
       → POST /v1/uploads/{id}/complete → attachments row (storage_key, sha256 шифротекста)
       → отправляет сообщение с {file_key, nonce, size, name, mime} ВНУТРИ шифротекста
```

Сервер видит только: размер шифротекста (с паддингом до 4 КиБ), `sha256`
шифротекста, время. `StorageBackend` — трейт с реализациями `FsBackend` и
`S3Backend` (роадмап).

### 3.4 Звонок

```
A: call.invite (WS) ─▶ B: call.ring ─▶ B: call.accept ─▶ SDP/ICE через WS
медиа: A ⟷ B напрямую (DTLS-SRTP); TURN — если NAT не пробивается
конец: call.end → сообщение call_log с длительностью (в шифротексте)
```

Сервер пересылает сигналинг как непрозрачные JSON-блоки и хранит только
метаданные `call_sessions` (участники, начало, конец, статус).

## 4. Модули сервера

| Модуль | Ответственность | Зависимости |
|---|---|---|
| `api::auth` | регистрация, логин, refresh, подтверждение email, сброс | `services::token`, `store::users` |
| `api::users` | профиль, аватары, devices, prekeys | `store::devices` |
| `api::chats` | CRUD чатов, участники, роли, инвайты | `store::chats` |
| `api::messages` | отправка/список/правка/удаление/реакции | `store::messages`, `services::delivery` |
| `api::uploads` | init/chunk/complete, квоты | `storage::StorageBackend` |
| `api::calls` | call_sessions, сигналинг через WS | `ws::hub` |
| `ws::hub` | соединения, подписки, presence, typing | Redis pub/sub |
| `services::delivery` | seq, fan-out, offline-учёт | PostgreSQL, Redis |
| `services::push` | FCM (Android), APNs (нет в v1) | Firebase HTTP v1 |
| `storage` | файловое хранилище | диск / S3 |
| `observability` | tracing, metrics, health | prometheus-client |

Правило зависимостей: `api → services → store/storage`, `ws → services`.
`cipher-core` и `cipher-proto` — листовые крейты без зависимостей на сервер.

## 5. Крейты и их границы

| Крейт | Содержит | Не содержит |
|---|---|---|
| `cipher-proto` | DTO API (serde), типы WS-событий, коды ошибок, версия протокола | бизнес-логику, БД |
| `cipher-core` | X3DH, Double Ratchet, sender keys, KDF, AEAD, формат конверта, тест-векторы | сеть, БД, UI, время (инъекция `Clock`/`Rng`) |
| `cipher-rtc` (этап 5) | WebRTC-обвязка для десктопа (webrtc-rs), аудио I/O | UI |

`cipher-core` детерминирован: RNG и часы передаются извне, чтобы тест-векторы
воспроизводились байт-в-байт на Rust и Kotlin.

## 6. Деплой

```yaml
# deploy/docker-compose.yml (упрощённо)
services:
  postgres:  # 17, healthcheck pg_isready, volume
  redis:     # 7-alpine, appendonly yes
  coturn:    # host network для UDP-диапазона
  server:    # depends_on healthy, миграции при старте, /health
  nginx:     # TLS, gzip, proxy WS upgrade
```

- Миграции: `sqlx migrate run` при старте контейнера (идемпотентно, advisory lock).
- Секреты: `.env` не в git; `JWT_SIGNING_KEY`, `DATABASE_URL`, `REDIS_URL`,
  `TURN_SECRET` — из окружения.
- Горизонтальное масштабирование: `server` без состояния, `docker compose up
  --scale server=3` за nginx (healthcheck-балансировка), WS — sticky не нужен,
  т.к. состояние в Redis.
- Бэкапы: `pg_dump` ежедневно + WAL-архивация; хранилище вложений — rsync/S3.
- Метрики: `/metrics` на отдельном порту 9090 (Prometheus text exposition,
  счётчик и гистограмма запросов по шаблону маршрута, gauge «в полёте»).
  Стек Prometheus + Grafana — заготовка в `deploy/monitoring/`, поднимается
  профилем `--profile monitoring`; там же 5 алертов и дашборд на 4 панели.

## 7. Наблюдаемость

- `tracing` с JSON-форматом, `trace_id` в каждом запросе, `user_id`/`device_id` —
  только в полях лога, никогда в URL.
- Никаких тел сообщений в логах: логируется только `chat_id`/`message_id`/размер.
- Метрики: `ws_connections_active`, `messages_ingested_total`, `delivery_latency_seconds`,
  `upload_bytes_total`, `http_requests_total{route,status}`, `db_pool_in_use`.
- Healthcheck: `GET /health` (liveness, без зависимостей) и `GET /health/ready`
  (БД + Redis, 503 при недоступности).

## 8. Отказоустойчивость

| Отказ | Поведение |
|---|---|
| Redis недоступен | presence деградирует, fan-out идёт через поллинг/replay при переподключении; отправка сообщений работает |
| PostgreSQL недоступен | 503 на write-роутах, чтение из кэша невозможно — честная ошибка, outbox клиента повторяет |
| Реплика сервера упала | клиент переподключается к другой реплике (nginx), replay по seq |
| Диск хранилища заполнен | 507 на upload, метрика и алерт |
| Устройство офлайн 30 дней | сообщения ждут; после `delivered_at` не чистятся, историю держит клиент |

## 9. Конфигурация

Все параметры — env с префиксом `CIPHER__`, вложенность через `__`
(`CIPHER__SERVER__PORT`, `CIPHER__LIMITS__MAX_GROUP_MEMBERS`). Значения по
умолчанию повторяют `00-spec.md §7`. Конфиг валидируется при старте, при ошибке
процесс падает с понятным сообщением (fail-fast).
