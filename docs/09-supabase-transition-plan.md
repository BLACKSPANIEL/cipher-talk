# Cipher Talk — Transition to the Supabase Architecture

Status: approved and implemented in Stage 0. Date: 2026-11-21.
Supersedes the backend parts of the archived `01-architecture.md`,
`02-data-model.md`, `03-api.md`, `05-plan.md`, `06-runbook.md`,
`07-auth-design.md`, `08-messaging-design.md`, and ADR-0001.

## 1. Why this document exists

The repository was built against an earlier version of the specification:
a self-hosted Rust (axum) server with PostgreSQL, Redis, docker-compose, nginx
and a Prometheus/Grafana stack. The current specification requires the
opposite:

- the whole backend is Supabase (Auth, Postgres, Realtime, Storage, Edge
  Functions);
- no own server, no docker-compose, no self-hosted PostgreSQL/Redis;
- Rust remains only as the shared crypto library (`cipher-core`) and the
  desktop client core;
- hosting must fit the Supabase Free plan.

A full audit found **zero** Supabase usage in the repository. The useful
assets that survive the transition are the E2E protocol design, the threat
model, several ADRs, the UX requirements, and the monorepo/CI discipline.

## 2. Target architecture

```
┌──────────────── clients ────────────────┐
│ Android (Kotlin/Compose)   Desktop (Tauri 2) │
│  ├─ UI / domain / Room      ├─ UI: Svelte 5 + TS │
│  ├─ supabase-kt             ├─ Rust: cipher-core + sync │
│  └─ cipher-core (UniFFI)    └─ SQLite (encrypted) │
└───────────────┬─────────────────────────┘
                │ HTTPS + WSS (Supabase endpoints)
                ▼
┌──────────────────── Supabase ────────────────────┐
│ Auth        │ email/password, JWT, devices       │
│ Postgres    │ domain model, ciphertext, RLS       │
│ Realtime    │ postgres_changes, broadcast, presence │
│ Storage     │ encrypted attachments              │
│ Edge Funcs  │ email, FCM push, guest tokens,     │
│             │ cleanup, anti-spam, webhooks       │
└──────────────────────────────────────────────────┘
```

Trust boundary stays as designed: Supabase sees routing metadata, ciphertext,
sizes and timestamps, never plaintext, private keys or file keys.

### 2.1 Guest identity without Supabase Auth

The specification forbids using Supabase Auth for guests, but PostgREST still
needs a verifiable JWT so that RLS can resolve `auth.uid()`.

Proposed design:

1. Client generates its identity and device keys locally (no network needed).
2. `POST /functions/v1/guest-session` receives the public identity bundle and
   creates a `guest_sessions` row plus a `devices` row.
3. The Edge Function mints a short-lived JWT signed with the project signing
   key: `sub = guest UUID`, `role = authenticated`, `is_guest = true`,
   `device_id = ...`, TTL 1 hour.
4. The client refreshes it through the same function before expiry.
5. A scheduled cleanup job deletes guests whose `cleanup_after` has passed
   (30 days), together with their chats, messages and attachments.

This keeps Supabase Auth out of the guest flow while preserving RLS as the
single authorization mechanism. It must be documented as a security-sensitive
component with its own threat-model entry and rate limits.

## 3. Target repository layout

```
apps/
  android/            Kotlin + Compose (Hilt, Room, supabase-kt)
  desktop/            Tauri 2 + Svelte 5 + Rust core
crates/
  cipher-core/        X3DH, Double Ratchet, sender keys, file crypto
  cipher-core-uniffi/ UniFFI bindings for Kotlin
  cipher-proto/       shared wire types and error codes
supabase/
  config.toml
  migrations/         schema, RLS, triggers, functions
  functions/          Deno Edge Functions
  tests/              pgTAP RLS and domain tests
  seed.sql
docs/
  infra-limits.md
  ...
.github/workflows/
justfile
README.md
```

The existing `clients/` and `crates/` moved under `apps/` where appropriate;
`server/` and `deploy/` were removed from the default branch. The marketing
site is now a separate repository, `cipher-talk-site`, deployed to Vercel.

## 4. Free-plan constraints (verified 2026-11-21)

Source: Supabase pricing and docs. Re-verify before release.

| Resource | Free plan | Consequence for v1 |
|---|---|---|
| Active projects | 2 | one dev, one production |
| Database | 500 MB | ciphertext only; 30-day guest cleanup; message retention policy |
| File storage | 1 GB total | hard quota, usage indicator in UI |
| Max file size | 50 MB | **the 2 GB requirement is impossible on Free** |
| Egress | 5 GB/month | attachments and media dominate; no autoplay of large files |
| MAU | 50,000 | fine for v1 |
| Realtime connections | 200 peak | one channel per user, not per chat |
| Realtime messages | 2M/month | typing/presence throttling required |
| Edge Function invocations | 500,000/month | no per-message function calls |
| Edge Function CPU / wall clock | 2 s / 150 s | push batches, not per-recipient calls |
| Backups | none | export procedure documented |
| Inactivity | project pauses after 7 days | production risk; see escalation below |

### 4.1 Conflict: 2 GB attachments

The specification asks for a 2 GB per-file limit, but the Free plan caps a
single object at 50 MB and total storage at 1 GB. Proposed resolution:

- v1 effective limit: **50 MB per file**, 1 GB total per project.
- Upload pipeline is chunked and resumable from day one (for example 6 MB
  chunks as separate Storage objects) so that raising the cap on a paid plan
  is a configuration change, not a redesign.
- 2 GB remains a roadmap item tied to a paid/self-hosted deployment.
- The UI must show the real limit and quota, not a promise the backend cannot
  keep.

### 4.2 Escalation path

`docs/infra-limits.md` will define thresholds (for example 70% of database,
storage, egress or Realtime messages) and three options: upgrade to Pro,
self-host Supabase, or move the storage layer to another provider behind the
existing `StorageBackend` abstraction. RLS and the API layer stay unchanged
in all three cases.

## 5. Stage 0 scope (this iteration)

### 5.1 Legacy freeze

1. Commit the uncommitted Stage 1 auth work on a branch
   `legacy/rust-server` and tag it `legacy-stage1`.
2. Remove `server/`, `deploy/` and the server-specific CI jobs from the
   default branch.
3. Keep the Rust workspace with `cipher-core` and `cipher-proto` stubs.
4. Rewrite `README.md` for the Supabase stack.

### 5.2 Supabase skeleton

1. `supabase init` and `config.toml`.
2. `supabase/migrations/0001_init.sql`: extensions, `profiles`, `devices`,
   `guest_sessions`, helper functions, `updated_at` triggers, RLS enabled on
   every table.
3. `supabase/tests/`: pgTAP tests proving that a user cannot read another
   user's profile, devices, or guest session, and that crypto bundles are
   readable by authenticated users but writable only by their owner.
4. `supabase/functions/guest-session/` skeleton with JWT minting, input
   validation, and rate-limit notes.
5. `supabase/seed.sql` for local development.

### 5.3 Documentation

1. `docs/infra-limits.md` with the table above, thresholds and escalation.
2. Rewrite `01-architecture.md`, `02-data-model.md`, `03-api.md`,
   `05-plan.md`, `06-runbook.md` for Supabase.
3. New ADRs:
   - ADR-0009: Supabase as the backend, migration path to self-hosted.
   - ADR-0010: AEAD choice (AES-256-GCM vs XChaCha20-Poly1305).
   - ADR-0011: X3DH in v1, PQXDH roadmap.
   - ADR-0012: Android crypto via UniFFI vs native Kotlin.
   - ADR-0013: guest JWT minting via Edge Function.
   - ADR-0014: desktop Supabase client (own thin client vs supabase-rs).
4. Translate surviving docs to English as required by the specification.
5. Move obsolete docs to `docs/archive/` instead of deleting them.

### 5.4 CI

1. Rust: `fmt`, `clippy -D warnings`, `test`.
2. Supabase: start the local stack in CI, `db reset`, `db lint`,
   `test db` (pgTAP).
3. Site: checked in its own repository, `cipher-talk-site`.
4. Android: Gradle checks once the project exists.
5. Secret scanning and `cargo deny` stay in place.

### 5.5 Acceptance criteria

1. `supabase db reset` applies all migrations on a clean database and is
   idempotent on a second run.
2. `supabase test db` is green; every table has RLS enabled and at least one
   negative test.
3. `cargo fmt --check`, `cargo clippy -D warnings`, `cargo test` are green.
4. CI is green on a pull request.
5. `docs/infra-limits.md` contains verified numbers and an escalation
   procedure.
6. No secret is committed; `.env.example` lists every required variable.
7. `README.md` describes the new stack and the local setup in five commands.

## 6. Revised stage plan

| Stage | Content | Key acceptance criterion |
|---|---|---|
| 0 | Supabase skeleton, RLS foundation, docs, CI | `db reset` + pgTAP green |
| 1 | Auth: guest JWT, email/password, verification, reset | integration tests green |
| 2 | Chats, messages, RLS, Realtime, statuses, offline retry | p95 < 300 ms with two clients |
| 3 | `cipher-core`: X3DH + Double Ratchet, vectors | Rust and Kotlin vectors match byte-for-byte |
| 4 | Files: client-side encryption, chunks, resume, preview | 50 MB round-trip, resume after interruption |
| 5 | Groups, roles, sender keys | 1000-member group limits enforced |
| 6 | Presence, typing, read receipts, local search | throttling within Realtime limits |
| 7 | 1:1 audio calls | call through TURN, DTLS fingerprint verified |
| 8 | Android client | offline-first, FCM push, RU/EN |
| 9 | Desktop client (Tauri 2) | same features, tray, notifications |
| 10 | Site on Vercel | privacy policy matches threat model |
| 11 | Hardening | RLS review, load within Free limits, release checklist |

## 7. Decisions (approved 2026-11-21)

| Topic | Decision |
|---|---|
| Legacy code | committed on `legacy/rust-server`, tag `legacy-stage1`; removed from `master` |
| Local Supabase | hosted Free development project; Docker is optional for the full stack |
| AEAD | AES-256-GCM (ADR-0010) |
| Android crypto | UniFFI bindings to the Rust core (ADR-0012) |
| File limit | 50 MB per file / 1 GB total in v1; 2 GB on the paid roadmap |
| Guest tokens | custom JWT minted by the `guest-session` Edge Function (ADR-0013) |

## 8. Prerequisites on the development machine

- Node.js 22 LTS and npm (missing).
- Supabase CLI (missing; installable via npm or Scoop).
- Hosted Free project for development; Docker Desktop only if the full local
  stack is needed.
- Existing: Rust toolchain, JDK 21, portable PostgreSQL, Git.

## 9. Stage 0 result

- Legacy server archived; repository restructured.
- `supabase/config.toml`, initial migration, RLS on all tables, pgTAP suite and
  a local PostgreSQL mirror (`tools/test-rls.ps1`).
- `guest-session` Edge Function with rate limiting and 30-day cleanup.
- CI for Rust, Supabase, configs; site and Android jobs activate when those
  projects exist.
- Docs: architecture, data model, API, plan, runbook, infra limits, roadmap,
  ADRs 0009–0014.

Not yet verified on this machine: `supabase start`/`supabase test db` (no
Docker/CLI) and the Edge Function runtime (no Deno). The SQL and RLS suite are
verified against PostgreSQL 17 locally; CI covers the Supabase path.
