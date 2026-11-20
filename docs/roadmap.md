# Roadmap: deferred from v1

Everything here is intentionally out of scope for v1. Nothing in this list is
silently dropped; each item names the reason and the architectural hook that
keeps it possible.

## Security and protocol

- **PQXDH / ML-KEM-768.** Post-quantum hybrid handshake. Deferred because
  cross-platform ML-KEM libraries and test vectors are not mature enough for a
  byte-for-byte guarantee. Hook: versioned envelope and reserved session fields.
- **MLS for large groups.** v1 uses sender keys. Deferred because MLS adds a
  group state machine and a new delivery model. Hook: group membership events
  and sender-key rotation are already modelled.
- **Key transparency / auditable directory.** Deferred; v1 ships Safety Numbers
  and QR verification.

## Product

- **2 GB attachments.** Free plan caps a file at 50 MB and total storage at
  1 GB. v1 ships a chunked, resumable pipeline so the cap can be raised on a
  paid plan without a redesign.
- **Video and group calls.** v1 is 1:1 audio only. Hook: `call_sessions` has a
  media type and participant model that can be extended.
- **iOS client.** Deferred. Hook: shared Rust core and platform-neutral sync
  model.
- **Web messenger.** The site is a static marketing page. A web client needs a
  separate threat model because XSS and E2E key storage are hard to combine.
- **Disappearing messages.** Deferred; retention policy is per-account in v1.
- **Federation.** Deferred; Supabase is a single backend per deployment.

## Operations

- **Paid Supabase or self-hosted deployment.** Required for production beyond
  the Free limits and the seven-day pause. The schema, RLS and Edge Functions
  are portable.
- **Automated backups.** Free has none; v1 documents manual export. Pro or
  self-hosted adds automated backups.
- **Multi-region.** Deferred; single region in v1.
