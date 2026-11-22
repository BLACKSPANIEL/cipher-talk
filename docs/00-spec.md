# Product Specification — Cipher Talk v1

Status: approved scope, Supabase edition. Date: 2026-11-21.

This document supersedes the archived Rust-server specification
(`archive/00-spec-rust-server-ru.md`). Where this document and an ADR disagree,
the ADR wins. Limits are verified in [`infra-limits.md`](infra-limits.md).

## 1. Vision

Cipher Talk is a cross-platform messenger where the service never holds the
plaintext of a conversation. Priorities, in order:

1. **Privacy.** End-to-end encryption by default, minimal metadata, an honest
   threat model, no ads and no tracking.
2. **Speed.** A message reaches the other device before the user lifts a finger;
   the UI never waits for the network.
3. **Reliability.** A message accepted by the service is not lost: offline
   outbox, idempotent retry, delivery after restart.
4. **Minimalism.** One screen, one purpose. No banners, stories or feeds.

Marketing tagline: *«Разговор, который слышите только вы»*.

## 2. Scope of v1

### Included

| # | Feature | v1 constraint |
|---|---|---|
| F-1 | Guest mode without registration | one device, no cross-device sync, server data expires in 30 days |
| F-2 | Email + password registration, confirmation, recovery, password change | one account per email |
| F-3 | 1:1 direct chats | — |
| F-4 | Group chats, roles, invitations | up to 1000 members |
| F-5 | Text messages, ✓/✓✓/read statuses | up to 16 KiB of plaintext |
| F-6 | Files: photos, video, documents, voice notes | up to 50 MB per file, resumable upload |
| F-7 | Presence, typing, read receipts | presence accurate within ±60 s |
| F-8 | E2E: X3DH + Double Ratchet, sender keys for groups | see `04-e2e-protocol.md` |
| F-9 | 1:1 audio calls (WebRTC) | audio only, P2P with STUN/TURN |
| F-10 | Push: FCM (Android), system notifications (desktop) | hidden preview by default |
| F-11 | Search over chats and messages | local, over decrypted data only |
| F-12 | Reply, edit, delete (for me/everyone), reactions | 15-minute edit window |
| F-13 | Multi-device | up to 5 active devices per account |

### Excluded from v1

- **iOS** — deferred. The crypto core is a separate crate with FFI bindings, so
  the protocol is platform-independent when iOS starts.
- **Video and group calls** — media types and call state are reserved, UI is not
  implemented.
- **MLS groups** — v1 uses sender keys; see the roadmap and ADR-0003.
- **Server federation, anonymous accounts without an identifier, timed
  disappearing messages** — after v1.
- **Web messenger** — the site is marketing only; a browser client needs a
  separate threat model (XSS plus E2E requires key isolation).
- **2 GB files and 20 GB attachment quotas** — impossible on the Free plan; see
  `roadmap.md`.

## 3. Platforms and stack

| Platform | Stack | Minimum requirements |
|---|---|---|
| Android | Kotlin 2.x, Compose, Material 3, Hilt, Room, supabase-kt, UniFFI | SDK 26 (Android 8.0), current stable target SDK |
| Desktop | Rust + Tauri 2, Svelte 5 + TypeScript, SQLite | Windows 10 1809+, macOS 12+, Ubuntu 22.04+ (WebKitGTK 2.40+) |
| Site | Astro, Tailwind, static output, no runtime JS framework | evergreen browsers, WCAG 2.1 AA |
| Backend | Supabase: Auth, Postgres + RLS, Realtime, Storage, Edge Functions | Free plan in v1; paid plan only as a documented escalation |

There is no self-hosted application server, no Redis and no docker-compose in
the product runtime. Docker is optional for local Supabase development only.

## 4. Roles

| Role | Rights |
|---|---|
| Guest | everything except a second device, history export and email change; data lives 30 days |
| User | full access to own chats, up to 5 devices |
| Group owner | everything an admin can do, plus deleting the group and transferring ownership |
| Group admin | add/remove members, change name and avatar, delete any message in the group |
| Member | read, send, leave, delete own messages |

Escalation rules: the owner cannot be removed by another admin; the last admin
cannot leave without appointing a successor.

## 5. Functional requirements

### F-1. Guest mode

- First launch requires neither network nor account: the client generates a
  `device_id` (UUIDv7) and identity keys locally and shows the chat list.
- Chat creation uses an invite link `ciphtalk://join/<invite_token>` or an
  8-character code (Base32, no look-alike `0/O/1/I`).
- The `guest-session` Edge Function registers a guest as
  `accounts.kind = 'guest'` with a server-issued `accounts.id` and a custom JWT.
  No `auth.users` row and no anonymous sign-in are used (ADR-0013).
- Constraints: one device, `guest_expires_at = created_at + 30 days`. A cleanup
  job deletes expired guest rows and attachments.
- **Guest upgrade** to an account keeps the same `accounts.id`: chats, devices
  and history survive, device keys do not change.
- The client warns 7 days and 1 day before expiry.

### F-2. Registration and sign-in

- Email + password, at least 12 characters. Breach-list checks are post-v1.
- Email confirmation: 6-digit code (15-minute TTL, 5 attempts) plus a link.
  Before confirmation only `GET /me` is allowed.
- Passwords are handled by Supabase Auth (bcrypt); the client never stores the
  password. Local key wrapping uses Argon2id (see F-13 and
  `04-e2e-protocol.md §9`).
- Recovery: single-use email token, 30-minute TTL. Recovery restores account
  access, **not** old local history: local keys are wrapped with a
  password-derived key. This is stated in the UI and on the site.
- Identical responses (200 + "email sent") for `login`/`register`/`forgot`
  whether or not the email exists — no account enumeration.

### F-3. Direct chats

- Create by `user_id`, `@username` or invite.
- Exactly two members, `chats.type = 'direct'`; the pair is unique through
  `direct_key = least(a,b) || ':' || greatest(a,b)`.
- A second chat with the same peer is not created.

### F-4. Groups

- Create: name 1..64 characters, optional avatar; creator becomes owner.
- Invite: link/code with TTL and usage limit (default 7 days, unlimited uses);
  direct invites by `@username`.
- Roles: `owner`, `admin`, `member`. Only the owner changes roles.
- Removing a member posts a `system` message and rotates sender keys.
- Limit: 1000 members; above that the API returns `409 group_full`.
- Leaving removes `chat_members`, rotates the sender key and emits an event to
  the remaining members.

### F-5. Messages

- Types: `text`, `file`, `voice`, `system`, `call_log`.
- Statuses: `sent` (accepted, `seq` assigned), `delivered` (recipient device
  acknowledged), `read` (chat opened).
- Ordering: monotonic `seq` within a chat, allocated atomically by the database.
- Optimistic UI: the message is shown immediately with `client_nonce`; on `ack`
  it is replaced with the server `id`/`seq`. Retries with the same nonce are
  idempotent.
- Edit: 15 minutes, author only, no edit history; `edited_at`.
- Delete: "for me" is a local flag; "for everyone" is allowed for the author or
  a group admin, sets `deleted_at`, clients erase the content and the server
  clears `ciphertext`.
- Reactions: emoji from an allow-list (about 40 plus recent), one reaction per
  user per message.
- Replies: `reply_to` points to a message in the same chat; the quote preview is
  built on the client, the server stores no preview.

### F-6. Files

- Limits: 50 MB per file, 1 GB total project storage on Free. The UI shows real
  usage and the effective limit; the 2 GB requirement is on the roadmap.
- Encrypt on the client before upload: AES-256-GCM with a per-chunk key derived
  from a random 32-byte file key. The file key, name, MIME type and plaintext
  hash travel only inside the encrypted message.
- Upload in 6 MB chunks with resume by `upload_id` and a bitmap of accepted
  chunks; deduplicate by ciphertext SHA-256 within the owner.
- Progress, pause/resume, recovery after network loss and restart.
- Image previews: the client generates and encrypts a thumbnail with a separate
  key and uploads it first so the chat opens instantly.
- Voice notes: Opus 32 kbit/s mono; the waveform lives inside the encrypted
  message metadata, never in plaintext on the server.

### F-7. Presence and indicators

- Presence: `online`, `away` (no activity for 5 minutes), `offline` with
  `last_seen` (minute precision; non-contacts see "recently" without a time).
- Typing: 5-second TTL, refreshed at most every 3 seconds, at most one event per
  second per chat.
- Read receipts: only when the chat is open and the app is in the foreground;
  can be disabled (incoming receipts are then hidden too — reciprocity).
- In groups, presence and typing are visible to all members; the "read by" list
  shows the first 50 and then "and N more".

### F-8. End-to-end encryption

Details in `04-e2e-protocol.md`. Top-level requirements:

- The service holds no private key and cannot decrypt a message, a file or
  attachment metadata (name, MIME type, plaintext size never leave the device).
- Every device is a separate encryption participant; a new device receives
  history only from the moment it was added (no gap-filling backfill in v1).
- Verification: compare a 60-digit fingerprint or scan a QR code; warn on an
  identity-key change (TOFU plus an explicit mark).
- Downgrade is impossible: the client refuses to send if the peer device has no
  prekey bundle.
- AEAD is AES-256-GCM (ADR-0010); one message key per message, unique nonce.

### F-9. Calls

- 1:1 audio only. Signalling goes over Supabase Realtime (`call.*`).
- Media is WebRTC P2P with DTLS-SRTP; public STUN plus a free TURN service.
- Verification: the DTLS certificate fingerprint is compared with the peer's
  identity key in the SDP exchange; a mismatch requires explicit confirmation.
- Call history is a `call_log` message (duration inside the ciphertext).
- Group calls: the schema allows `scope = 'group'`; v1 returns `501`.

### F-10. Notifications

- Android: FCM data-only push; text is restored locally after decryption; the
  default notification shows no content ("New message").
- Desktop: system notifications through the Tauri notification plugin, hidden by
  default.
- Settings: on/off, show text (default off), sound, scheduled do-not-disturb.

### F-11. Search

- Fully local (Room FTS4 / SQLite FTS5) over decrypted messages.
- Search chat names, members and messages; filter by file type and date.
- No server-side search in v1 — it would break E2E.

### F-12. Reply, edit, delete, reactions — see F-5.

### F-13. Multi-device (accounts only)

- Up to 5 devices; the settings screen lists devices and allows revocation.
- Revocation deletes prekeys and the device row; other participants receive
  `device.removed` and stop encrypting to that device.
- History sync between devices is **not** in v1 (it needs a separate key-transfer
  protocol; see the roadmap).

## 6. Non-functional requirements

### Performance

| Metric | v1 target |
|---|---|
| Message latency p50 / p95 (both online, same region) | ≤ 150 ms / ≤ 300 ms |
| Time to interactive first screen (Android, cold start) | ≤ 1.2 s |
| APK size (arm64, R8, without call resources) | ≤ 25 MB |
| Search over 100,000 local messages | ≤ 150 ms |
| Realtime connections | within the Free plan limit (200) |

### Reliability

- Delivery: a message accepted by the service (`201` + `seq`) is never dropped —
  it lives in Postgres and is replayed by `seq` cursor on reconnect.
- The client is the source of truth for history; Postgres stores ciphertext for
  relay and catch-up.
- Free plan has **no backups** and pauses a project after 7 days of inactivity.
  The runbook describes export and recovery; daily backups and a 99.5% SLO are
  paid-plan targets, not v1 promises.
- RPO/RTO on Free: manual export, best effort. This is published honestly.

### Security

- TLS 1.2+ only, HSTS on the site, HTTP/2.
- Supabase Auth JWT: short-lived access token, rotating refresh token, family
  revocation on reuse; guest tokens are HS256 custom JWTs minted by an Edge
  Function.
- Row Level Security on every table, deny by default; `service_role` is never
  shipped to clients.
- Rate limits: 5 sign-ins/minute per IP+email, 20 registrations/hour per IP,
  100 messages/minute per device, 1000 REST requests/minute per user.
- Validate all input sizes; request body limit 1 MiB (except upload chunks).
- CORS: marketing site origin only; `*` is not allowed for the API.
- Headers: CSP for the site, `X-Content-Type-Options`, `Referrer-Policy`.
- Dependencies: `cargo deny` in CI (licenses, advisories).

### Privacy and metadata

The service knows: who, to whom, when, size and type (file/text), connection
IPs, the device list. The service does **not** know: content, file names, MIME
types, plaintext sizes, reactions, edit content, call media. The full list is in
`threat-model.md`; a human-readable version is published on the site.

### Localization

- Default language Russian, second English. All strings live in resources
  (`strings.xml` / Tauri i18n dictionaries); hardcoded UI text is forbidden and
  checked in CI (grep for Cyrillic outside resources).
- Dates, times and numbers via ICU/intl, formatted for the device locale.
- RTL is not required in v1 but must not break the layout.

### Accessibility

- All interactive elements ≥ 48×48 dp; icons and avatars have
  `contentDescription`.
- TalkBack/VoiceOver support: focus order, announcements for new messages.
- Contrast ≥ 4.5:1 in both themes; font scaling up to 200% without clipping.

## 7. Limits and defaults (single source: config)

| Parameter | Value |
|---|---|
| Group member limit | 1000 |
| File size limit | 50 MB |
| Total attachment storage (Free project) | 1 GB |
| Upload chunk | 6 MB |
| Message text limit (plaintext) | 16 KiB |
| Guest lifetime | 30 days |
| Devices per account | 5 |
| Edit window | 15 minutes |
| Access / refresh token | 1 hour / rotating refresh token |
| Attachment quota (account / guest) | derived from the 1 GB project quota, shown in UI |
| Typing TTL | 5 s |
| "Recently" threshold | 7 days |

Values are configurable through environment variables, but the defaults are
exactly these; the UI shows them on the "Limits" screen.

## 8. Definition of done for v1

1. End-to-end scenario: guest A creates a chat → invites guest B by link →
   exchanges text and a 50 MB file with resume → statuses arrive → 2-minute call.
2. Register a new account, confirm email, sign in from a second device, revoke a
   device, change the password.
3. A 1000-member group: send a message, add/remove a member, rotate sender keys,
   leave.
4. `cargo test -p cipher-core` is green on the shared test vectors; the same
   vectors pass byte-for-byte through the Kotlin UniFFI bindings.
5. Threat model reviewed and signed off; the site publishes the honest version.
6. CI is green: `cargo fmt --check`, `clippy -D warnings`, tests, `cargo deny`,
   Gradle `lint` + unit tests, site build.
7. Supabase migrations apply to a clean database; RLS and Edge Function tests are
   green; the app works on the Free plan within the documented limits.

## 9. Risks

| Risk | Impact | Mitigation |
|---|---|---|
| Rust/Kotlin crypto divergence | messages cannot be decrypted | one implementation (UniFFI) plus shared test vectors in CI, ADR-0004 |
| Bug in the Double Ratchet implementation | E2E compromise | minimal code, invariant tests, test vectors, external audit before release |
| Desktop WebRTC instability | calls do not work | separate `cipher-rtc` crate, fallback to WebView WebRTC, ADR-0006 |
| Free-plan limits (storage, egress, Realtime) | feature cut or outage | hard quotas in UI, `infra-limits.md`, documented migration path |
| Scope does not fit the schedule | slip | staged acceptance; every stage ships a working increment |
| Metadata leaks through push or file sizes | de-anonymisation | padding to 4 KiB for text, data-only push, threat model |

## 10. Glossary

- **X3DH** — Extended Triple Diffie-Hellman; establishes a shared secret from
  prekeys.
- **Double Ratchet** — per-message key rotation with forward secrecy.
- **Sender key** — group key distributed separately to each participant.
- **Prekey bundle** — public key set of a device used to establish a session.
- **TOFU** — trust on first use: trust the key at first contact.
- **Presence** — information about whether a user is online.
- **RLS** — Row Level Security in PostgreSQL; every query is filtered by policy.
- **Edge Function** — a Deno function hosted by Supabase.
