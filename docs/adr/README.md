# Architecture Decision Records

Format: context → decision → consequences. ADRs are not rewritten; a new ADR
supersedes an old one and says so explicitly.

| ADR | Topic | Status |
|---|---|---|
| [0001](../archive/adr-0001-backend-stack.md) | Backend: Rust, axum, sqlx, PostgreSQL, Redis | archived, superseded by ADR-0009 |
| [0002-e2e-suite.md](0002-e2e-suite.md) | Crypto suite: X3DH + Double Ratchet | accepted; AEAD part superseded by ADR-0010 |
| [0003-groups-sender-keys.md](0003-groups-sender-keys.md) | Groups: sender keys in v1, MLS later | accepted |
| [0004-kotlin-crypto-uniffi.md](0004-kotlin-crypto-uniffi.md) | Android crypto via UniFFI | accepted; reaffirmed by ADR-0012 |
| [0005-desktop-ui-svelte.md](0005-desktop-ui-svelte.md) | Desktop UI: Svelte 5 + TypeScript | accepted |
| [0006-desktop-calls-webrtc-rs.md](0006-desktop-calls-webrtc-rs.md) | Desktop calls: webrtc-rs, not WebView | accepted |
| [0007-site-astro.md](0007-site-astro.md) | Marketing site: Astro static output | accepted |
| [0008-guest-and-local-keys.md](0008-guest-and-local-keys.md) | Guest mode and local keys | accepted; server side extended by ADR-0013 |
| [0009-supabase-backend.md](0009-supabase-backend.md) | Supabase as the backend and migration path | accepted |
| [0010-aes-256-gcm.md](0010-aes-256-gcm.md) | AES-256-GCM for message encryption | accepted |
| [0011-x3dh-pqxdh.md](0011-x3dh-pqxdh.md) | X3DH in v1, PQXDH on the roadmap | accepted |
| [0012-android-uniffi.md](0012-android-uniffi.md) | Android crypto through UniFFI | accepted |
| [0013-guest-jwt.md](0013-guest-jwt.md) | Guest access through a custom JWT | accepted |
| [0014-desktop-supabase-client.md](0014-desktop-supabase-client.md) | Desktop Supabase client | accepted |

## How to add an ADR

1. Next number: `00NN-<topic>.md`.
2. Sections: context, decision (with alternatives), consequences (+ and −).
3. Add a row to the table above. `tools/validate-configs.py` checks that every
   ADR file is listed.
