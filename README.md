# Cipher Talk

Кроссплатформенный мессенджер со сквозным шифрованием (Signal-протокол).

- **Сервер** — Rust, axum, PostgreSQL, Redis.
- **Android** — Kotlin, Jetpack Compose, Material 3.
- **Десктоп** — Rust + Tauri 2, UI на Svelte 5 + TypeScript.
- **Сайт-витрина** — Astro (статический вывод).
- **Криптоядро** — `cipher-core` (Rust): X3DH + Double Ratchet, одно для сервера-клиента, десктопа и Android (UniFFI).

## Статус

| Этап | Содержание | Статус |
|---|---|---|
| — | ТЗ, архитектура, план | ✅ готово, ждёт вашего утверждения |
| 0 | Каркас monorepo, CI, docker-compose, миграции, healthcheck | ✅ собрано и проверено, ждёт приёмки |
| 1 | Auth: гость + email/пароль, JWT, подтверждение email | ⏳ |
| 2 | Чаты, сообщения, WebSocket, статусы, офлайн-очередь | ⏳ |
| 3 | `cipher-core`: X3DH + Double Ratchet, тест-векторы | ⏳ |
| 4 | Файлы и медиа (chunked upload, E2E) | ⏳ |
| 5 | Голосовые звонки (WebRTC, STUN/TURN) | ⏳ |
| 6 | Android-клиент | ⏳ |
| 7 | Десктоп-клиент | ⏳ |
| 8 | Сайт-витрина, релизная сборка | ⏳ |

## Документация

| Документ | Что внутри |
|---|---|
| [docs/00-spec.md](docs/00-spec.md) | Техническое задание: видение, объём v1, функциональные и нефункциональные требования |
| [docs/01-architecture.md](docs/01-architecture.md) | Компоненты, потоки данных, границы доверия, деплой |
| [docs/02-data-model.md](docs/02-data-model.md) | Полная схема PostgreSQL, индексы, партиционирование |
| [docs/03-api.md](docs/03-api.md) | REST `/v1`, WebSocket-события, коды ошибок, лимиты |
| [docs/04-e2e-protocol.md](docs/04-e2e-protocol.md) | X3DH, Double Ratchet, sender keys, файлы, верификация, смена пароля |
| [docs/threat-model.md](docs/threat-model.md) | Модель угроз и что сервер видит, а что нет |
| [docs/05-plan.md](docs/05-plan.md) | План этапов с критериями приёмки |
| [docs/06-runbook.md](docs/06-runbook.md) | Как запустить, проверить и что делать при сбоях |
| [docs/07-auth-design.md](docs/07-auth-design.md) | Дизайн этапа 1: состояния токенов, ротация refresh, равенство таймингов, тест-матрица |
| [docs/08-messaging-design.md](docs/08-messaging-design.md) | Дизайн этапа 2: семантика доставки, выдача `seq`, WS-хаб, статусы, тесты |
| [docs/adr/README.md](docs/adr/README.md) | Записи об архитектурных решениях (8 ADR) |

## Быстрый старт (dev)

```powershell
Set-ExecutionPolicy -Scope Process Bypass -Force
. E:\toolchains\env.ps1          # rust, mingw, postgres в PATH, DATABASE_URL
cargo run -p cipher-server       # http://127.0.0.1:8080/health
```

Подробно (включая проверку миграций и типичные ошибки) — [docs/06-runbook.md](docs/06-runbook.md).
Полный запуск с БД и Redis — [deploy/docker-compose.yml](deploy/docker-compose.yml) (требует Docker).

## Лицензия

Проприетарный код, стадия прототипа. Текст лицензии будет добавлен до публичного релиза.
