# ADR-0014: Desktop Supabase client

Status: accepted. Date: 2026-11-21.

## Context

The Tauri desktop client needs Auth, PostgREST, Realtime and Storage. Options:
the `supabase-rs` crate, direct PostgREST/Realtime calls over HTTP/WebSocket, or
embedding a JavaScript Supabase client in the WebView.

## Decision

Use a thin Rust client built on `reqwest` and `tokio-tungstenite`, behind the
same adapter interface the Android client uses. Do not embed the JS SDK in the
WebView and do not depend on `supabase-rs` for core flows.

## Rationale

- The Rust core already owns the session, crypto and local database; keeping
  network calls there avoids duplicating state in the WebView.
- PostgREST and Realtime are documented HTTP/WS contracts; a small client is
  easier to audit than a third-party SDK with its own release cadence.
- The adapter isolates vendor specifics, which keeps the self-hosted migration
  path open.
- The JS SDK in a WebView would expose tokens to the page context and complicate
  the E2E key boundary.

## Consequences

- Positive: one language for the desktop core, explicit retries and backoff.
- Positive: no dependency on `supabase-rs` maturity.
- Negative: we implement token refresh, reconnect and channel subscription
  logic ourselves; covered by integration tests.
- Negative: protocol changes require maintenance; pinned to the documented
  PostgREST/Realtime versions.

## Alternatives

- `supabase-rs`: immature for Realtime and Storage; revisit if it stabilises.
- JS SDK in the WebView: rejected for token exposure and state duplication.
