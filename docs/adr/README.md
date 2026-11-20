# Записи об архитектурных решениях (ADR)

Формат: контекст → решение → последствия. ADR не переписываются: новое решение
заменяет старое новым ADR со ссылкой «заменяет ADR-XXXX».

| ADR | Тема | Статус |
|---|---|---|
| [0001-backend-stack.md](0001-backend-stack.md) | Бэкенд: Rust, axum, sqlx, PostgreSQL, Redis | принято |
| [0002-e2e-suite.md](0002-e2e-suite.md) | Крипто: X3DH + Double Ratchet, XChaCha20, две пары ключей | принято |
| [0003-groups-sender-keys.md](0003-groups-sender-keys.md) | Группы: sender keys в v1, MLS в v2 | принято |
| [0004-kotlin-crypto-uniffi.md](0004-kotlin-crypto-uniffi.md) | Крипто на Android: UniFFI вместо порта на Kotlin | принято |
| [0005-desktop-ui-svelte.md](0005-desktop-ui-svelte.md) | UI десктопа: Svelte 5 + TypeScript | принято |
| [0006-desktop-calls-webrtc-rs.md](0006-desktop-calls-webrtc-rs.md) | Звонки на десктопе: webrtc-rs, не WebView | принято |
| [0007-site-astro.md](0007-site-astro.md) | Сайт-витрина: Astro, статический вывод | принято |
| [0008-guest-and-local-keys.md](0008-guest-and-local-keys.md) | Гостевой режим и локальные ключи | принято |

## Как добавить ADR

1. Следующий номер: `0009-<тема>.md`.
2. Разделы: контекст, решение (с сравнением альтернатив), последствия (+ и −).
3. Добавить строку в таблицу выше — CI проверяет, что все файлы в каталоге
   перечислены.
