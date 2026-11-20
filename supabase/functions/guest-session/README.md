# guest-session Edge Function

Creates a guest identity without Supabase Auth and returns a short-lived JWT
that PostgREST accepts.

## Why

The specification requires guest mode to work without registration. PostgREST
still needs a verifiable JWT so that RLS can resolve `auth.uid()`. This
function is the only component allowed to mint guest tokens.

## Request

```http
POST /functions/v1/guest-session
Content-Type: application/json

{
  "display_name": "Guest",
  "device": {
    "name": "Pixel 8",
    "platform": "android",
    "identity_key_public": "<base64, 32 bytes>",
    "signing_key_public": "<base64, 32 bytes>",
    "signed_prekey": {
      "id": 1,
      "public_key": "<base64, 32 bytes>",
      "signature": "<base64, 64 bytes>"
    }
  },
  "one_time_prekeys": [
    { "key_id": 1, "public_key": "<base64, 32 bytes>" }
  ]
}
```

Response `201`:

```json
{
  "guest_id": "uuid",
  "device_id": "uuid",
  "access_token": "jwt",
  "token_type": "bearer",
  "expires_in": 3600,
  "cleanup_after": "2026-12-21T00:00:00Z"
}
```

## Security notes

- `verify_jwt = false`: the caller has no Supabase session yet.
- The function validates key lengths and limits the body to 64 KiB and
  prekeys to 100.
- Rate limit: 10 sessions per IP per hour via
  `public.consume_guest_rate_limit`; the table lives in the `private` schema.
- The JWT is HS256-signed with the project JWT secret, `aud = authenticated`,
  `iss = supabase`, `is_guest = true`, TTL 1 hour.
- `create_guest_session` is `security definer`, executable only by
  `service_role`; it writes the account, profile, device, keys and session in
  one transaction.
- Cleanup after 30 days is performed by `private.cleanup_expired_guests()` on
  a `pg_cron` schedule when available.
- Guest tokens must never be issued to a client that already has a registered
  session; the client controls this, and the server treats them as separate
  accounts.

## Deploy

```bash
supabase functions deploy guest-session --no-verify-jwt
supabase secrets set SUPABASE_JWT_SECRET=<project JWT secret>
```
