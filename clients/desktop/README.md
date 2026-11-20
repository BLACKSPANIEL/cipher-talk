# Десктоп-клиент Cipher Talk

Rust + Tauri 2, UI на Svelte 5 + TypeScript. Реализуется на **этапе 7**
(`docs/05-plan.md`), здесь пока только каркас каталога.

Планируемая структура:

```
clients/desktop/
├── src-tauri/
│   ├── Cargo.toml
│   ├── tauri.conf.json
│   ├── capabilities/            # разрешения Tauri 2
│   └── src/
│       ├── main.rs
│       ├── commands/            # tauri-команды (типизированы через tauri-specta)
│       ├── store/               # SQLite (sqlx), зашифрованная БД
│       ├── net/                 # REST + WebSocket клиент
│       ├── crypto/              # cipher-core
│       └── rtc/                 # cipher-rtc (webrtc-rs, cpal) — этап 5
├── src/                         # Svelte 5
│   ├── lib/ipc.ts               # сгенерированные типы команд
│   ├── lib/stores/
│   └── routes/
└── locales/{ru,en}.json
```

Обоснование выбора UI-фреймворка — ADR-0005, звонки — ADR-0006.
