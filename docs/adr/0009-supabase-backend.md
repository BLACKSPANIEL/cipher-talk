# ADR-0009: Supabase as the backend

Status: accepted. Date: 2026-11-21.

## Context

The product must ship on free infrastructure: Auth, database, realtime, file
storage and server-side functions. The earlier design used a self-hosted Rust
server with PostgreSQL, Redis, docker-compose and nginx. That contradicts the
current requirements and creates operational work the team does not need.

## Decision

Use Supabase for the whole backend:

- Auth for email/password, JWT and refresh rotation;
- Postgres with RLS as the only authorization layer;
- Realtime for message wake-ups, typing and presence;
- Storage for encrypted attachments;
- Edge Functions for guest provisioning, bundle fetch, push and cleanup.

There is no application server in the product runtime. Rust remains only in
`cipher-core` (shared crypto) and the desktop client.

## Consequences

- Positive: no servers to patch; RLS is testable; free tier covers v1.
- Positive: a clear migration path to self-hosted Supabase because the schema
  and policies are plain PostgreSQL.
- Negative: hard free-tier limits (500 MB DB, 1 GB storage, 50 MB per file,
  200 Realtime connections). Documented in `docs/infra-limits.md`.
- Negative: Free projects pause after seven days of inactivity; production
  requires Pro or self-hosting.
- Negative: vendor-specific Realtime and Edge Function APIs are isolated behind
  a thin client adapter.

## Alternatives

- Keep the Rust server: rejected, explicitly out of scope.
- Firebase: rejected, weaker SQL/RLS story and worse E2E metadata control.
- Self-hosted Supabase from day one: rejected, operational cost too high for
  v1; the migration path stays open.
