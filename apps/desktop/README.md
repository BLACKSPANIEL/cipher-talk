# Desktop client

Rust + Tauri 2, UI in Svelte 5 + TypeScript. Implemented in **Stage 9**
(`docs/05-plan.md`); this directory is a placeholder until then.

Planned structure:

```
apps/desktop/
├── src-tauri/
│   ├── Cargo.toml
│   ├── tauri.conf.json
│   ├── capabilities/            # Tauri 2 permissions
│   └── src/
│       ├── main.rs
│       ├── commands/            # typed Tauri commands (tauri-specta)
│       ├── store/               # SQLite (sqlx), encrypted at rest
│       ├── net/                 # PostgREST + Realtime client
│       ├── crypto/              # cipher-core
│       └── rtc/                 # cipher-rtc (webrtc-rs, cpal) — Stage 7
├── src/                         # Svelte 5
│   ├── lib/ipc.ts               # generated command types
│   ├── lib/stores/
│   └── routes/
└── locales/{ru,en}.json
```

UI choice: ADR-0005. Calls: ADR-0006. Supabase client: ADR-0014.
