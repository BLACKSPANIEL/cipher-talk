# API and Realtime Contracts

Status: Stage 0. The client speaks three protocols: Supabase Auth, PostgREST
over the `public` schema, and Realtime. Edge Functions cover operations that
must not be trusted to a client.

## 1. Auth

Supabase Auth, email + password:

| Operation | Endpoint |
|---|---|
| sign up | `POST /auth/v1/signup` |
| verify email | `POST /auth/v1/verify` |
| sign in | `POST /auth/v1/token?grant_type=password` |
| refresh | `POST /auth/v1/token?grant_type=refresh_token` |
| sign out | `POST /auth/v1/logout` |
| recover | `POST /auth/v1/recover` |
| update password | `PUT /auth/v1/user` |

Access token TTL: 1 hour. Refresh tokens rotate; reuse of an old refresh token
revokes the family (Supabase Auth setting).

Email confirmation and password reset emails are sent by Supabase Auth. A
custom SMTP provider is required for production volume; the free built-in SMTP
is rate-limited and must not be used for launch.

## 2. Guest session

`POST /functions/v1/guest-session` (no JWT required).

Request and response are documented in
`supabase/functions/guest-session/README.md`. The response contains a 1-hour
JWT with `is_guest = true`. The client refreshes it through the same endpoint
before expiry.

Rate limit: 10 sessions per IP per hour.

## 3. PostgREST tables

Clients use the standard PostgREST query syntax. RLS is the only authorization
layer; the client never receives the service role key.

| Table | Allowed operations |
|---|---|
| `profiles` | select own, update own |
| `devices` | select/insert/update/delete own |
| `device_keys` | select any authenticated, write own |
| `one_time_prekeys` | select/insert/delete own |
| `guest_sessions` | select own |

Stage 2 adds `chats`, `chat_members`, `messages`, `message_state`.

### Error shape

PostgREST errors keep the standard shape:

```json
{ "code": "42501", "message": "new row violates row-level security policy", "details": null, "hint": null }
```

Client mapping:

| SQLSTATE / code | UI meaning |
|---|---|
| `42501` | not allowed (show a generic permission error) |
| `23505` | duplicate (for `client_nonce`, treat as success and re-read) |
| `PGRST116` | row not found |
| `PGRST301` | JWT expired, refresh and retry once |

## 4. Edge Functions

| Function | Auth | Purpose |
|---|---|---|
| `guest-session` | none, rate-limited | create guest identity and JWT |
| `fetch-bundle` | user/guest JWT | return a device bundle and consume one OPK atomically |
| `push` | service-to-service | send FCM notifications in batches |
| `cleanup` | cron | delete expired guests and orphaned attachments |

`fetch-bundle` and `push` are specified in the stage that implements them.
Every function validates input, limits body size and logs without secrets.

## 5. Realtime

### Channels

- `user:{account_id}` — private; message notifications, call signalling,
  cross-device sync.
- `chat:{chat_id}` — private; typing and presence while the chat is open.

### Events

| Event | Payload |
|---|---|
| `message.new` | `{ message_id, chat_id, seq, sender_id, created_at }` |
| `message.edited` | `{ message_id, chat_id, edited_at }` |
| `message.deleted` | `{ message_id, chat_id, deleted_at, for_everyone }` |
| `receipt.delivered` | `{ message_id, device_id, delivered_at }` |
| `receipt.read` | `{ message_id, device_id, read_at }` |
| `typing.start` / `typing.stop` | `{ chat_id, account_id }` |
| `call.invite` / `accept` / `reject` / `end` | `{ call_id, from, to, sdp?, ice? }` |

Payloads never contain plaintext. `message.new` is only a wake-up hint; the
client fetches the ciphertext from `messages` with RLS.

### Ordering and catch-up

- Per-chat `seq` is the only ordering guarantee.
- On reconnect the client sends its last `seq` per chat and queries
  `messages?chat_id=eq.<id>&seq=gt.<cursor>&order=seq.asc`.
- Realtime is best-effort; PostgREST catch-up is authoritative.

## 6. Rate limits

| Surface | Limit |
|---|---|
| `guest-session` | 10 per IP per hour |
| Auth | Supabase Auth defaults + project-level limits |
| PostgREST | per-role statement timeout and row limit |
| Realtime | typing 1 per 3 s, presence heartbeat 1 per 30 s |
| Edge Functions | body 64 KiB for guest-session; batch push up to 100 tokens |

## 7. Versioning

The wire protocol version lives in `cipher_proto::PROTOCOL_VERSION` and in the
encrypted envelope version. A breaking change requires a new envelope version
and a migration note in `docs/04-e2e-protocol.md`.
