# Data Model

Status: Stage 0 tables are implemented in
`supabase/migrations/20261121000000_init.sql`. Later tables are specified here
and added by the stage that needs them.

## 1. Implemented now

### accounts

Identity root for registered users and guests.

| Column | Type | Notes |
|---|---|---|
| id | uuid PK | `auth.uid()` for users; guest UUID for guests |
| kind | text | `user` or `guest` |
| created_at | timestamptz | |

RLS: a client sees only its own row. Inserts happen through the auth trigger or
the service role.

### profiles

| Column | Type | Notes |
|---|---|---|
| id | uuid PK → accounts | |
| display_name | text | 1..64 characters |
| username | citext unique | optional, `^[a-z0-9_]{3,32}$` |
| avatar_path | text | Storage object path |
| locale | text | `ru` or `en` |
| theme | text | `system`, `light`, `dark` |
| created_at / updated_at | timestamptz | |

RLS: read and update own row. Stage 2 adds a policy for shared-chat peers and a
directory view for lookup by username.

### devices

Private device metadata: name, platform, push token, push flag, last seen,
revocation.

RLS: full CRUD only for the owner (`user_id = auth.uid()`).

### device_keys

Public crypto material per device: identity key, signing key, signed prekey and
signature. Separated from `devices` so bundle reads do not expose push tokens.

RLS:

- `select` — any authenticated user (needed to start a session);
- `insert/update/delete` — only the owner of a non-revoked device, enforced by
  `private.owns_device(device_id)`.

### one_time_prekeys

Pool of one-time prekeys per device.

RLS: `select/insert/delete` only for the device owner. Clients never mark keys
as used; the `fetch-bundle` Edge Function consumes one atomically with the
service role.

### guest_sessions

| Column | Type | Notes |
|---|---|---|
| id | uuid PK → accounts | equals the guest JWT `sub` |
| device_id | uuid → devices | single device by design |
| cleanup_after | timestamptz | `now() + 30 days` |
| last_seen_at | timestamptz | |
| created_at | timestamptz | |

RLS: a guest sees only its own row. Inserts and deletes are service-role only.
`private.cleanup_expired_guests()` deletes expired accounts and cascades.

## 2. Planned tables

### chats (Stage 2)

`id`, `type` (`direct` | `group`), `title`, `avatar_path`, `creator_id`,
`next_seq`, `created_at`, `deleted_at`.

For direct chats, a unique `direct_key = least(a,b) || ':' || greatest(a,b)`
prevents duplicate conversations.

### chat_members (Stage 2)

`chat_id`, `user_id`, `role` (`owner` | `admin` | `member`), `joined_at`,
`muted_until`, `left_at`.

Limit: 1000 members for groups. The last owner cannot leave without a
successor.

### messages (Stage 2)

| Column | Notes |
|---|---|
| id | uuid |
| chat_id | FK |
| sender_id | FK accounts |
| sender_device_id | FK devices |
| seq | bigint, unique per chat |
| ciphertext | bytea, opaque to the server |
| msg_type | text |
| reply_to | uuid nullable |
| client_nonce | text, unique per chat (idempotency) |
| created_at / edited_at / deleted_at | timestamptz |

RLS: `select` and `insert` only for chat members; `update` only for the author
(edit window) or an admin (delete for everyone).

### message_state (Stage 2)

`message_id`, `device_id`, `delivered_at`, `read_at`. Primary key
`(message_id, device_id)`.

RLS: a device sees and updates only its own rows; the sender can read aggregate
receipts through a view.

### attachments (Stage 4)

`id`, `owner_id`, `storage_key`, `ciphertext_size`, `sha256`, `enc_key_meta`,
`width`, `height`, `duration_ms`, `created_at`.

No file name, MIME type or plaintext size is stored. Those live inside the
encrypted message.

RLS: the owner can insert; chat participants can read metadata through the
message that references the attachment.

### call_sessions (Stage 7)

`id`, `chat_id`, `caller_id`, `callee_id`, `state`, `started_at`, `ended_at`,
`end_reason`. Signalling payloads (SDP/ICE) are relayed through Realtime and
never stored.

## 3. RLS rules

Every table in `public` has RLS enabled. The Stage 0 suite
(`supabase/tests/0001_rls.test.sql` and the local mirror) covers:

- a user sees only their own profile, devices, account and guest session;
- public device bundles are readable by authenticated users;
- one-time prekeys are private to their device;
- writes for another user's rows are rejected or affect zero rows;
- `anon` has no table privileges;
- `service_role` can read everything for maintenance.

Stage 2 adds a negative test for every new table and every policy branch.

## 4. Invariants

1. `messages.seq` has no gaps per chat; allocation is atomic.
2. `(chat_id, client_nonce)` is unique; retries return the same message.
3. A direct chat has exactly two active members.
4. A group has at most 1000 active members and at least one owner.
5. Ciphertext columns are never decrypted by the server.
6. No plaintext key material is stored in `public`.
7. Guest data is deleted 30 days after creation unless upgraded.

## 5. Indexes

Stage 0:

- `profiles_username_key` — unique, partial;
- `devices_user_idx` — active devices per user;
- `device_keys_user_idx` — bundles per user;
- `one_time_prekeys_available_idx` — available prekeys per device;
- `guest_sessions_cleanup_idx` — cleanup job.

Stage 2 adds `messages(chat_id, seq)`, `messages(chat_id, created_at)` and
`message_state(device_id, delivered_at)`.
