# ADR-0013: Guest access through a custom JWT

Status: accepted. Date: 2026-11-21.

## Context

Guest mode must work without registration and without Supabase Auth. PostgREST
still needs a verifiable JWT so RLS can resolve `auth.uid()`. Giving guests the
`anon` key alone provides no identity and therefore no row ownership.

## Decision

A dedicated Edge Function, `guest-session`, creates the guest account and mints
a short-lived HS256 JWT:

```json
{
  "sub": "<guest account id>",
  "role": "authenticated",
  "aud": "authenticated",
  "iss": "supabase",
  "is_guest": true,
  "device_id": "<device id>",
  "exp": 1790003600
}
```

The JWT is signed with the project JWT secret and verified by PostgREST exactly
like a normal Supabase token. TTL is one hour; the client refreshes through the
same function.

Provisioning is a single `security definer` SQL function executable only by
`service_role`. It writes the account, profile, device, keys and guest session
atomically. The endpoint is public, rate-limited to 10 sessions per IP per hour,
and limited to 64 KiB and 100 prekeys per request.

## Security notes

- The JWT secret is never exposed to clients; only the signed token is returned.
- Guest tokens carry `is_guest = true`; policies can restrict guest capabilities.
- Cleanup deletes the account and cascades to profile, devices, keys and session
  after 30 days.
- A guest cannot upgrade by editing the JWT; upgrade goes through Supabase Auth
  and keeps the same `accounts.id`.
- The endpoint must not be callable with a valid registered session to create
  hidden second identities; the client enforces this, and abuse is limited by
  rate limiting.

## Alternatives

- Supabase anonymous sign-in: simpler, but the specification explicitly forbids
  using Supabase Auth for guests, and it would create auth users that count
  toward MAU.
- No identity for guests: rejected, RLS cannot authorize rows.
- Shared guest account: rejected, no isolation between guests.
