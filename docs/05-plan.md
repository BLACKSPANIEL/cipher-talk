# Development Plan

Principle: every stage ends with a working, verifiable increment. After each
stage: report, stop, wait for approval.

Estimates are in engineer-days for one person and are for prioritisation only.

| Stage | Content | Estimate | Status |
|---|---|---|---|
| 0 | Supabase skeleton, RLS foundation, CI, docs | 3 | implemented, awaiting acceptance |
| 1 | Auth: guest JWT, email/password, verification, reset | 5 | next |
| 2 | Chats, messages, RLS, Realtime, statuses, offline retry | 8 | |
| 3 | `cipher-core`: X3DH + Double Ratchet, test vectors | 10 | |
| 4 | Files: client-side encryption, chunks, resume, preview | 6 | |
| 5 | Groups, roles, sender keys | 6 | |
| 6 | Presence, typing, read receipts, local search | 5 | |
| 7 | 1:1 audio calls (WebRTC + free TURN) | 6 | |
| 8 | Android client | 15 | |
| 9 | Desktop client (Tauri 2) | 12 | |
| 10 | Site on Vercel, privacy policy, downloads | 5 | |
| 11 | Hardening: RLS review, limits, a11y, RU/EN, release | 8 | |

## Stage 0. Skeleton

Delivered:

- legacy Rust server archived on branch `legacy/rust-server`, tag
  `legacy-stage1`;
- repository restructured to `apps/`, `crates/`, `supabase/`, `docs/`;
- `supabase/config.toml`, migration with accounts/profiles/devices/device_keys/
  one-time prekeys/guest sessions, RLS on every table;
- pgTAP suite and a local PostgreSQL mirror (`tools/test-rls.ps1`);
- `guest-session` Edge Function with rate limiting and 30-day cleanup;
- CI: Rust, `supabase db reset`, `supabase test db`, `supabase db lint`,
  config validation;
- `docs/infra-limits.md`, architecture, data model, API, runbook, ADRs.

Acceptance:

1. `supabase db reset` applies all migrations on a clean database and is
   idempotent.
2. `supabase test db` is green; every table has RLS and a negative test.
3. `cargo fmt --check`, `cargo clippy -D warnings`, `cargo test` are green.
4. CI is green on a pull request.
5. `docs/infra-limits.md` contains verified numbers and an escalation path.
6. No secrets in the repository; `.env.example` lists every variable.
7. README describes setup in five commands.

## Stage 1. Authentication

- Supabase Auth: email + password, confirmation, recovery, password change.
- Guest token refresh and upgrade to a registered account without losing
  `accounts.id`, chats or devices.
- Device registration, list, revoke; prekey upload and rotation.
- `fetch-bundle` Edge Function: atomically consume one OPK, never return the
  same key twice.
- Rate limits on guest and auth endpoints.

Acceptance:

1. Register → confirm → login → refresh rotation works.
2. Reusing an old refresh token revokes the family.
3. Guest upgrade keeps `accounts.id`, chats and devices.
4. `fetch-bundle` never returns the same OPK twice under concurrency.
5. Logs contain no password, token or raw email.

## Stage 2. Chats and messages (null cipher)

- `chats`, `chat_members`, `messages`, `message_state` with RLS.
- Atomic per-chat `seq`; idempotency via `(chat_id, client_nonce)`.
- Realtime `message.new`; catch-up by `seq` after reconnect.
- Delivery/read receipts; edit/delete/reactions/replies.
- Direct chat uniqueness; group roles and 1000-member limit.
- Dev-only `null-cipher` mode for integration tests.

Acceptance:

1. Two clients exchange messages with p95 < 300 ms locally.
2. A repeated `client_nonce` returns the same message and `seq`.
3. A client offline for 100 messages receives all of them in order.
4. Negative tests prove a member cannot delete another member's message.
5. `seq` has no gaps with 50 concurrent senders.

## Stage 3. `cipher-core`

- X3DH, Double Ratchet with AES-256-GCM, HKDF-SHA256, X25519.
- Sender keys for groups; file encryption (STREAM); verification helpers.
- Deterministic test-vector generator; vectors committed to git.
- UniFFI bindings for Kotlin; cross-platform vector test.
- Property tests: nonce never repeats, `decrypt(encrypt(x)) == x`.

Acceptance:

1. `cargo test -p cipher-core` green, key modules ≥ 85% coverage.
2. Vectors are stable byte-for-byte on another machine.
3. Kotlin reads the same vectors through UniFFI and passes.
4. Negative vectors return the exact expected errors.
5. Secrets zeroize on drop.

## Stage 4. Files

- Client-side encryption before upload; key inside the encrypted message.
- Chunked, resumable upload (6 MB chunks), progress, preview.
- Hard cap 50 MB per file, 1 GB total; quota shown in UI.
- SHA-256 verification; Range downloads; delete on message deletion.

Acceptance:

1. 50 MB file round-trip, decrypted SHA-256 matches.
2. Interruption at 60% resumes only missing chunks.
3. A user cannot read another user's attachment metadata.
4. The database stores no file name or MIME type.

## Stage 5. Groups

- Create/leave, roles, invitations, 1000-member limit.
- Sender-key distribution and rotation on membership change.
- Admin moderation: remove member, delete message for everyone.

Acceptance:

1. Role matrix covered by negative tests.
2. Membership change rotates the sender key.
3. A 1000-member group stays within Realtime limits.

## Stage 6. Presence and search

- Presence, typing, read receipts with throttling.
- Local search over decrypted messages (Room FTS / SQLite FTS5).
- No server-side plaintext index.

Acceptance:

1. Typing is throttled to 1 event per 3 s.
2. Presence disappears within 60 s after disconnect.
3. Search works offline and never sends a query to the server.

## Stage 7. Audio calls

- Realtime signalling: invite/accept/reject/end, SDP/ICE relay.
- WebRTC peer-to-peer, free STUN + TURN.
- DTLS-SRTP fingerprint verification in the UI.

Acceptance:

1. 1:1 call works directly and through TURN.
2. Reject and 30 s timeout produce the correct call state.
3. A changed DTLS fingerprint triggers a warning.

## Stage 8. Android

- Kotlin 2.x, Compose, Material 3, Hilt, MVVM + Clean, Room, DataStore.
- supabase-kt Auth/Realtime/Storage; UniFFI crypto.
- Offline-first outbox; FCM data-only push with hidden preview by default.
- RU/EN resources, no hardcoded strings; min SDK 26.

Acceptance:

1. `assembleRelease` and `lint` pass; APK ≤ 25 MB.
2. Guest scenario: create chat, invite, text, photo, call.
3. Restart preserves history and unread state.
4. RU/EN switch without restart.
5. Crypto interop test passes on emulator and device.

## Stage 9. Desktop

- Tauri 2, Svelte 5 + TypeScript, Tailwind.
- Rust core: `cipher-core`, sync, SQLite with encryption at rest.
- Tray, hotkeys, system notifications, autostart option.
- Windows/macOS/Linux builds.

Acceptance:

1. `cargo tauri build` passes on Windows and Linux.
2. Android ↔ desktop message exchange decrypts correctly.
3. Tray, hotkeys and autostart work.
4. `strings` on the local database finds no message text.

## Stage 10. Site

- Static export to Vercel (dependency-free HTML/CSS/JS; Astro per ADR-0007
  deferred). Source lives in the separate `cipher-talk-site` repository.
- Hero, features, encryption explainer, downloads, privacy, FAQ, changelog.
- Honest threat model: what Supabase sees.
- SEO, OG images, sitemap, robots, favicon, RU/EN.

Acceptance:

1. Lighthouse Performance/SEO/Accessibility ≥ 95.
2. Download buttons point to current artifacts with version and checksum.
3. Privacy page matches `docs/threat-model.md`.
4. Works at 320–2560 px, usable without JS.

## Stage 11. Hardening

- RLS review with negative tests for every table and policy branch.
- Load test within Free limits; documented throttling.
- Security checklist: token storage, XSS/CSRF on the site, key export only on
  explicit action, rate limits.
- Accessibility pass, RU/EN completeness, release checklist.
- Migration guide from Free to Pro/self-hosted.

Acceptance:

1. 100% of tables have RLS and tests.
2. Load test stays within the limits in `docs/infra-limits.md`.
3. Release checklist signed off; backup/export tested.
4. `docs/roadmap.md` lists everything deferred from v1.
