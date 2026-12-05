# Cipher Talk

Cross-platform private messenger for Android and Windows. The current MVP
stores message text in PostgreSQL protected by Row Level Security;
end-to-end encryption (X3DH + Double Ratchet) is the next stage and is not
enabled in the clients yet.

- **Backend** — Supabase: Auth, Postgres + RLS, Realtime, Storage, Edge
  Functions. No self-hosted application server.
- **Android** — Kotlin, Jetpack Compose, Material 3, Hilt, Room, supabase-kt.
- **Desktop** — Rust + Tauri 2, Svelte 5 + TypeScript.
- **Crypto** — `cipher-core` (Rust): X3DH + Double Ratchet, sender keys, file
  encryption. Android uses UniFFI bindings to the same crate.
- **Site** — Astro static export on Vercel:
  <https://cipher-talk-site.vercel.app>.

## Status

| Stage | Content | Status |
|---|---|---|
| — | Spec, architecture, data model, API, E2E protocol, threat model | ✅ |
| 0 | Supabase skeleton, RLS foundation, CI, docs | ✅ |
| 1 | Auth: email/password in the MVP; guest, verification, reset | ✅ MVP / ⏳ rest |
| 2 | Direct chats, messages, RLS, Realtime, history; offline retry | ✅ MVP / ⏳ rest |
| 3 | `cipher-core`: X3DH + Double Ratchet, test vectors | ⏳ not wired into clients |
| 4 | Files: client-side encryption, chunks, resume | ⏳ |
| 5 | Groups, roles, sender keys | ⏳ |
| 6 | Typing, read receipts, local search; profile status is live | ⏳ |
| 7 | 1:1 audio calls | ⏳ |
| 8 | Android client | ✅ debug MVP APK |
| 9 | Desktop client (Tauri 2) | ✅ debug EXE |
| 10 | Site on Vercel | ✅ live at cipher-talk-site.vercel.app |
| 11 | Hardening and release | ⏳ |

Service announcements and the admin panel (web `/admin` + desktop screen)
are implemented on top of `public.announcements` and the staff hierarchy in
`profiles.role` (`ga`, `zga`, `senior_admin`, `admin`, `moderator`, `user`).

The earlier self-hosted Rust server is preserved on branch `legacy/rust-server`
and tag `legacy-stage1`. It is not part of the product.

## Repository layout

```
apps/
  android/            Kotlin + Compose client
  desktop/            Tauri 2 + Svelte client
  site/               Astro marketing site
crates/
  cipher-core/        crypto library (X3DH, Double Ratchet, sender keys)
  cipher-proto/       shared wire types
supabase/
  config.toml         CLI configuration
  migrations/         schema, RLS, triggers
  functions/          Edge Functions (guest-session, later: fetch-bundle, push)
  tests/              pgTAP RLS tests + local PostgreSQL mirror
docs/                 architecture, data model, API, protocol, ADRs
tools/                CI and config validators
```

## Quick start (hosted development project)

```powershell
cp .env.example .env                      # fill in project URL and keys
npm i -g supabase
supabase login
supabase link --project-ref <dev-ref>
supabase db push
supabase functions deploy guest-session --no-verify-jwt
```

Local stack instead (requires Docker Desktop):

```powershell
supabase start
supabase db reset
supabase functions serve
```

## Checks

```powershell
cargo fmt --all -- --check
cargo clippy --workspace --all-targets --all-features -- -D warnings
cargo test --workspace --all-features
.\tools\test-rls.ps1          # RLS on a local PostgreSQL, no Docker
.\tools\ci.ps1                # everything, including config validation
```

With the Supabase CLI and Docker: `supabase db reset`, `supabase test db`,
`supabase db lint --level warning`.

## Documentation

| Document | Content |
|---|---|
| [docs/00-spec.md](docs/00-spec.md) | Product specification (English) |
| [docs/01-architecture.md](docs/01-architecture.md) | Components, trust boundaries, delivery, migration path |
| [docs/02-data-model.md](docs/02-data-model.md) | Tables, RLS rules, invariants |
| [docs/03-api.md](docs/03-api.md) | Auth, PostgREST, Realtime, Edge Functions |
| [docs/04-e2e-protocol.md](docs/04-e2e-protocol.md) | X3DH, Double Ratchet, sender keys, files (Russian) |
| [docs/05-plan.md](docs/05-plan.md) | Stages and acceptance criteria |
| [docs/06-runbook.md](docs/06-runbook.md) | Setup, migrations, troubleshooting, backup |
| [docs/infra-limits.md](docs/infra-limits.md) | Free-tier limits, thresholds, escalation |
| [docs/threat-model.md](docs/threat-model.md) | Threat model and what the server sees (Russian) |
| [docs/roadmap.md](docs/roadmap.md) | Deferred features and their architectural hooks |
| [docs/adr/README.md](docs/adr/README.md) | Architecture decision records |
| [docs/09-supabase-transition-plan.md](docs/09-supabase-transition-plan.md) | Why and how the repository moved to Supabase |

## Security notes

- The service role key never ships to a client; only Edge Functions use it.
- Every `public` table has RLS; the Stage 0 suite covers negative cases.
- The MVP does **not** encrypt message text end-to-end. Messages are stored in
  PostgreSQL and access is restricted by RLS. X3DH + Double Ratchet is the next
  stage and is not enabled in the clients yet.
- There is no guest mode in the MVP; accounts use email and password.
- Free-plan limits are real (50 MB per file, 1 GB total storage), but file
  transfer is not part of the MVP yet.

## License

Proprietary, prototype stage. A license text will be added before public
release.
