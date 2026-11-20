# Architecture

Status: Stage 0. Supersedes the archived Rust-server architecture.

## 1. Components

```
┌──────────────────────── clients ────────────────────────┐
│ Android: Kotlin + Compose + Hilt + Room + supabase-kt    │
│ Desktop: Tauri 2 + Svelte 5 + Rust core + SQLite         │
│ Crypto:  cipher-core (Rust), UniFFI bindings for Kotlin  │
└──────────────────────────┬───────────────────────────────┘
                           │ HTTPS + WSS
                           ▼
┌──────────────────────── Supabase ────────────────────────┐
│ Auth        email/password, JWT, refresh rotation        │
│ Postgres    domain model, ciphertext, RLS                │
│ Realtime    postgres_changes, broadcast, presence        │
│ Storage     encrypted attachments                        │
│ Edge Funcs  guest JWT, bundle fetch, FCM push, cleanup   │
└──────────────────────────────────────────────────────────┘
                           │
              ┌────────────┴────────────┐
              ▼                         ▼
        FCM (Android push)        TURN (audio relay)
```

There is no self-hosted application server, no Redis, and no docker-compose in
the product runtime.

## 2. Trust boundaries

| Zone | Trusted for | Not trusted for |
|---|---|---|
| User device | private keys, plaintext, local search index | — |
| TLS transport | passive protection | active MITM (closed by E2E) |
| Supabase | routing, ordering, metadata, RLS enforcement | message or file content |
| Storage | availability, integrity of ciphertext | confidentiality of content |
| TURN | relaying DTLS-SRTP media | decrypting media |
| FCM | delivering a wake-up notification | message content (hidden by default) |

Supabase never receives private keys, plaintext, file keys or file names. It
sees account IDs, device IDs, chat membership, timestamps, ciphertext sizes and
attachment sizes.

## 3. Identity model

`public.accounts` is the identity root:

- registered user: `accounts.id = auth.uid()`, created by the
  `on_auth_user_created` trigger on `auth.users`;
- guest: `accounts.id` is a UUID minted by the `guest-session` Edge Function and
  placed in a custom JWT (`sub`, `is_guest = true`).

Both kinds resolve to `auth.uid()` in RLS. Guest upgrade keeps the same
`accounts.id`, so chats and devices survive.

## 4. Crypto boundary

`cipher-core` is a pure Rust library with no network, database or clock inside.
It exposes X3DH, Double Ratchet, sender keys, file encryption and verification.
The same crate is used by the desktop client directly and by Android through
UniFFI. Test vectors are generated from the Rust implementation and checked
byte-for-byte by both platforms.

The server stores only public bundles (`device_keys`, one-time prekeys) and
ciphertext. One-time prekeys are consumed atomically by the `fetch-bundle`
Edge Function with the service role; clients cannot drain another device's
pool directly.

## 5. Message delivery

1. Client encrypts per recipient device (direct) or with a sender key (group).
2. Client inserts a row into `messages` with a unique `client_nonce`.
3. A per-chat sequence number is allocated atomically by a trigger.
4. Supabase Realtime emits `postgres_changes` to subscribers whose RLS allows
   the row.
5. Offline devices catch up by querying `messages` with `seq > cursor`.
6. Delivery and read receipts are written to `message_state` per device.

No custom queue service is required. Idempotency is enforced by
`unique(chat_id, client_nonce)`.

## 6. Realtime channels

- `user:{account_id}` — private channel for message notifications, call
  signalling and cross-device sync.
- `chat:{chat_id}` — private channel for typing and presence, joined only while
  the chat is open.
- Presence state is ephemeral; no presence history is stored.

Channel authorization uses Supabase Realtime private channels with RLS-backed
policies. Broadcast payloads never contain plaintext.

## 7. Storage abstraction

Attachments are encrypted on the client before upload. The storage key is a
random UUID; the file name and MIME type live inside the encrypted message.
`attachments` stores only `storage_key`, ciphertext size, SHA-256 of the
ciphertext and encryption metadata.

The client talks to a small `StorageBackend` interface (upload chunk, complete,
download range, delete). The Supabase implementation uses Storage; a future
S3-compatible implementation changes only that adapter.

## 8. Migration path off Supabase

- Schema and RLS are plain PostgreSQL and portable to self-hosted Supabase.
- Edge Functions are standard Deno HTTP handlers; they can move to any Deno
  host.
- Clients use PostgREST/Realtime contracts and a thin adapter, so a different
  backend only requires a new adapter.
- Storage is behind `StorageBackend`.

`docs/infra-limits.md` defines the thresholds and the escalation procedure.

## 9. Non-goals for v1

- iOS client (architecture is ready: shared crypto crate and platform-neutral
  sync model).
- Video calls and group calls.
- Web messenger (the site is a static marketing page only).
- Federation and disappearing messages.
