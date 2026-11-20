# API Cipher Talk v1

Базовый префикс: `/v1`. Транспорт: HTTPS (TLS 1.2+), `Content-Type: application/json`
кроме upload-чанков. Время — RFC 3339 UTC (`2026-11-21T09:15:00Z`), идентификаторы — UUID.

Заголовки:

| Заголовок | Назначение |
|---|---|
| `Authorization: Bearer <access>` | JWT access-токен (15 мин) |
| `X-Device-Id` | UUID устройства; обязателен для всех аутентифицированных запросов |
| `X-Request-Id` | опционально, эхо в ответе и в логах |
| `Idempotency-Key` | не используется: идемпотентность через `client_nonce` в теле |

## 1. Формат ошибок

```json
{
  "error": {
    "code": "invalid_credentials",
    "message": "Неверный email или пароль",
    "details": { "field": "password" },
    "request_id": "0f1c..."
  }
}
```

| HTTP | `code` | Когда |
|---|---|---|
| 400 | `validation_failed` | неверные поля, превышены размеры |
| 401 | `unauthenticated` | нет/просрочен access-токен |
| 401 | `invalid_credentials` | неверный email/пароль/код |
| 403 | `forbidden` | нет прав (не участник, не админ) |
| 404 | `not_found` | объект отсутствует **или** нет доступа (не различаем) |
| 409 | `conflict` | дубликат (email занят, direct-чат существует) |
| 409 | `in_flight` | тот же `client_nonce` ещё обрабатывается |
| 410 | `guest_expired` | данные гостя удалены |
| 413 | `payload_too_large` | файл/тело сверх лимита |
| 422 | `unsupported_media` | mime вне белого списка |
| 429 | `rate_limited` | лимит; заголовок `Retry-After` |
| 501 | `not_implemented` | групповая звонковая сессия и т.п. |
| 503 | `unavailable` | БД/Redis недоступны |

Ответы об ошибках не различают «не существует» и «нет доступа» — защита от
enumerate.

## 2. Аутентификация

### Гость

| Метод | Путь | Описание |
|---|---|---|
| `POST` | `/auth/guest` | Создать гостевую учётную запись. Тело: `{device:{name, platform, identity_key_public, signing_key_public, registration_id, signed_prekey:{id, public_key, signature}}}`. Ответ: `{user_id, device_id, access_token, refresh_token, expires_in, guest_expires_at}` |
| `POST` | `/auth/upgrade` | Гость → аккаунт. Тело: `{email, password, display_name}`. `user_id` и ключи не меняются |

### Аккаунт

| Метод | Путь | Описание |
|---|---|---|
| `POST` | `/auth/register` | `{email, password, display_name}` → 202 (письмо) |
| `POST` | `/auth/verify-email` | `{email, code}` или `{token}` → 200 + токены |
| `POST` | `/auth/login` | `{email, password, device:{...}}` → 200 + токены |
| `POST` | `/auth/refresh` | `{refresh_token}` → ротация пары; повтор с использованным токеном отзывает `family_id` (детект кражи) |
| `POST` | `/auth/logout` | отзыв текущей сессии |
| `POST` | `/auth/password/forgot` | всегда 202 |
| `POST` | `/auth/password/reset` | `{token, new_password}` → 200, все сессии кроме текущей отозваны |
| `POST` | `/auth/password/change` | `{current_password, new_password}` — пароль меняет только локальную обёртку ключей БД на устройстве, сервер ключей не хранит (см. `04-e2e-protocol.md §9`) |

Правила: ответ на `register`/`forgot`/`login` для несуществующего email
неотличим по коду и времени (Argon2 выполняется «вхолостую» с фиктивной солью).

## 3. Пользователи и устройства

| Метод | Путь | Описание |
|---|---|---|
| `GET` | `/me` | `{id, kind, email, display_name, username, avatar_url, devices:[...], limits, settings}` |
| `PATCH` | `/me` | `display_name`, `username`, `avatar_upload_id` |
| `DELETE` | `/me` | удаление аккаунта (30 дней карантина, затем purge) |
| `GET` | `/users/{id}` | публичный профиль: `display_name`, `username`, `avatar_url`, `last_seen_visibility` |
| `GET` | `/users/search?q=` | поиск по `username`/`display_name` (мин. 3 символа, лимит 20) |
| `GET` | `/devices` | список устройств |
| `POST` | `/devices` | добавить устройство (требует подтверждения с существующего? только пароль) |
| `DELETE` | `/devices/{id}` | отзыв; каскадно удаляются prekeys и сессии |
| `POST` | `/devices/{id}/prekeys` | выгрузить пачку one-time prekeys `[{key_id, public_key}]` (макс. 100) |
| `POST` | `/devices/{id}/signed-prekey` | ротация signed prekey `{id, public_key, signature}` |
| `GET` | `/keys/{user_id}` | **prekey bundle** пользователя: для каждого устройства `{registration_id, identity_key, signing_key, signed_prekey, signature, one_time_prekey?}`. Выданные one-time prekeys помечаются использованными |

`GET /keys/{user_id}` — единственное место, где сервер отдаёт чужие публичные
ключи. Клиент обязан проверить подпись signed prekey и запомнить identity key (TOFU).

## 4. Чаты

| Метод | Путь | Описание |
|---|---|---|
| `GET` | `/chats` | список с `last_message_preview` (шифротекст последнего, unpadded), `unread_count`, `seq` |
| `POST` | `/chats/direct` | `{peer_user_id}` или `{invite_code}` → чат (идемпотентно) |
| `POST` | `/chats/group` | `{title, avatar_upload_id?, member_ids:[...]}` |
| `GET` | `/chats/{id}` | метаданные + участники + моя роль |
| `PATCH` | `/chats/{id}` | `title`, `avatar_upload_id` (admin/owner) |
| `DELETE` | `/chats/{id}` | owner: удалить группу; direct: удалить у себя |
| `GET` | `/chats/{id}/members` | участники, роли, presence-агрегат |
| `POST` | `/chats/{id}/members` | `{user_ids:[...]}` (admin) — каскад: рассылка sender key |
| `DELETE` | `/chats/{id}/members/{user_id}` | удалить (admin) или выйти (сам) |
| `PATCH` | `/chats/{id}/members/{user_id}` | `{role}` (owner) |
| `POST` | `/chats/{id}/invites` | `{role, expires_in, max_uses}` → `{code, url, expires_at}` |
| `GET` | `/chats/{id}/invites` | список активных |
| `DELETE` | `/chats/{id}/invites/{invite_id}` | отозвать |
| `POST` | `/invites/{code}` | принять приглашение → чат |

## 5. Сообщения

| Метод | Путь | Описание |
|---|---|---|
| `GET` | `/chats/{id}/messages?before_seq=&limit=` | страница истории, `limit` ≤ 100, по убыванию `seq` |
| `POST` | `/chats/{id}/messages` | отправка; тело ниже |
| `PATCH` | `/messages/{id}` | правка (автор, ≤ 15 мин): `{ciphertext | envelopes}` |
| `DELETE` | `/messages/{id}?scope=me\|all` | «для себя» — только локально, `all` — серверное |
| `PUT` | `/messages/{id}/reactions/{emoji}` | поставить реакцию |
| `DELETE` | `/messages/{id}/reactions/{emoji}` | снять |
| `POST` | `/chats/{id}/read` | `{up_to_seq}` → отметка прочтения |

Тело отправки (direct — конверты по устройствам, group — общий шифротекст):

```json
{
  "client_nonce": "9f1c0e6a-...",
  "msg_type": "text",
  "cipher_type": 1,
  "reply_to_id": null,
  "attachment_id": null,
  "envelopes": [
    { "recipient_device_id": "...", "ciphertext": "base64", "header": "base64" }
  ]
}
```

```json
{
  "client_nonce": "9f1c0e6a-...",
  "msg_type": "file",
  "cipher_type": 2,
  "ciphertext": "base64",
  "attachment_id": "b3c2...",
  "reply_to_id": "0a1b..."
}
```

Ответ `201`:

```json
{ "id": "…", "chat_id": "…", "seq": 1042, "created_at": "…", "client_nonce": "…" }
```

Ограничения: `ciphertext` ≤ 64 КиБ, `envelopes` ≤ 5 × 64 КиБ, `attachment_id`
обязателен для `msg_type ∈ {file, voice}`, `msg_type=system` создаёт только сервер.

## 6. Вложения

| Метод | Путь | Описание |
|---|---|---|
| `POST` | `/uploads` | `{total_size, chunk_size, chat_id?, sha256_encrypted}` → `{upload_id, chunk_count, chunk_size, received:[]}` |
| `GET` | `/uploads/{id}` | состояние: принятые чанки (для докачки) |
| `PUT` | `/uploads/{id}/chunks/{n}` | тело — сырые байты шифротекста; `Content-Type: application/octet-stream`. Ответ: `{received_count, chunk_count}` |
| `POST` | `/uploads/{id}/complete` | проверка размера и sha256 → `{attachment_id}` |
| `DELETE` | `/uploads/{id}` | отмена |
| `GET` | `/attachments/{id}` | `{download_url, size_encrypted, sha256_encrypted, expires_at}` |
| `GET` | `/attachments/{id}/content` | поток байт (Range-запросы поддерживаются) |

Чанки идемпотентны: повторный `PUT` того же номера перезаписывает и не ломает
битовую карту. `download_url` — подписанный URL с TTL 15 мин (в v1 — путь с
одноразовым токеном в query).

## 7. Звонки

| Метод | Путь | Описание |
|---|---|---|
| `POST` | `/calls` | `{chat_id, media:"audio"}` → `{call_id, ice_servers}`; сигналинг далее по WS |
| `GET` | `/calls/{id}` | состояние |
| `POST` | `/calls/{id}/end` | завершение (идемпотентно) |

`ice_servers` — STUN + временные TURN-креденшелы (HMAC от `TURN_SECRET`, TTL 1 ч),
клиент не хранит статический пароль TURN.

## 8. WebSocket

`GET /v1/ws?access_token=<jwt>&device_id=<uuid>` — `101 Switching Protocols`.
Альтернатива для сетей без WS: `GET /v1/sse` (тот же поток событий, только сервер→клиент;
отправка — обычным REST). SSE включается флагом `CIPHER__FEATURES__SSE=true`.

### Кадры

```json
{ "type": "message.new", "id": "evt-uuid", "ts": "2026-11-21T09:15:00Z", "data": { } }
```

Клиент → сервер:

| `type` | `data` | Смысл |
|---|---|---|
| `hello` | `{cursors:[{chat_id,last_seq}], app_version}` | подключение; сервер отвечает `ready` и догоняет историю |
| `ping` | `{}` | keepalive каждые 25 с; сервер отвечает `pong` |
| `message.ack` | `{message_id, device_id?}` | «доставлено» |
| `message.read` | `{chat_id, up_to_seq}` | «прочитано» |
| `typing.start` / `typing.stop` | `{chat_id}` | троттлинг 1/с |
| `presence.set` | `{state: "online"\|"away"}` | ручной статус |
| `call.invite` / `call.accept` / `call.reject` / `call.end` | `{call_id, sdp?, ice?}` | сигналинг |
| `call.ice` | `{call_id, candidate}` | ICE-кандидат |
| `subscribe` / `unsubscribe` | `{chat_ids:[...]}` | оптимизация: не слать события неактивных чатов |

Сервер → клиент:

| `type` | `data` | Когда |
|---|---|---|
| `ready` | `{server_time, protocol_version, session_id}` | после `hello` |
| `message.new` | полное сообщение (конверт для **этого** устройства) | новое/догнанное |
| `message.updated` | `{id, seq, edited_at, ciphertext?}` | правка |
| `message.deleted` | `{id, chat_id, seq, scope:"all"}` | удаление |
| `message.reaction` | `{message_id, user_id, emoji, action:"add"\|"remove"}` | реакция |
| `message.ack` | `{message_id, device_id, delivered_at}` | доставлено устройству |
| `message.read` | `{chat_id, user_id, up_to_seq}` | прочитано |
| `typing` | `{chat_id, user_id, state}` | печатает |
| `presence.update` | `{user_id, state, last_seen?}` | presence |
| `chat.updated` | `{chat_id, title?, avatar_url?, members_version}` | изменение чата |
| `chat.member_added` / `chat.member_removed` | `{chat_id, user_id, role?}` | участники |
| `device.added` / `device.removed` | `{user_id, device_id}` | ключи устройства |
| `call.ring` / `call.answered` / `call.ended` | `{call_id, ...}` | звонок |
| `error` | `{code, message, ref?}` | ошибка кадра |

### Гарантии

- Порядок в чате — по `seq`; клиент игнорирует `seq`, который уже есть, и
  запрашивает пропуск, если `seq > last+1`.
- `message.ack`/`message.read` не гарантируют порядок — только факт.
- Соединение: heartbeat 25 с, разрыв при отсутствии `pong` 60 с; клиент
  переподключается с экспоненциальной задержкой (1 → 30 с, jitter).
- Backpressure: сервер буферизует до 256 кадров/соединение, при переполнении
  закрывает соединение (`4290 slow_consumer`) и клиент догоняет по REST.

## 9. Лимиты и валидация

| Что | Значение |
|---|---|
| Тело REST (кроме чанков) | 1 МиБ |
| Чанк | 4 МиБ (проверяется `Content-Length` и фактический размер) |
| Сообщений в минуту с устройства | 100 |
| REST-запросов в минуту | 1000 |
| Попыток логина | 5/мин на IP+email |
| Регистраций | 20/час на IP |
| Загрузок одновременно | 3 на устройство |
| `limit` пагинации | ≤ 100 |

## 10. Идемпотентность и повторы

- `client_nonce` (UUIDv4) генерируется клиентом один раз на сообщение и не
  меняется при ретраях; сервер возвращает `201` с тем же `{id, seq}` либо
  `409 in_flight`.
- `PUT /uploads/{id}/chunks/{n}` идемпотентен по номеру.
- `POST /calls/{id}/end`, `DELETE`-ручки — идемпотентны.
- Клиент ретраит только `5xx`, `408`, `429` и сетевые ошибки; `4xx` не ретраится.

## 11. OpenAPI и контракты

- `cipher-proto` генерирует `docs/openapi.json` (тест в CI: схема собирается без
  ошибок, все роуты описаны).
- WS-события описаны таблицами выше и типом `WsEvent` в `cipher-proto`;
  изменение типа без версии протокола запрещено — CI сравнивает с базой.
- Версия протокола: `1`, передаётся в `ready`. Несовместимое изменение — `/v2`.
