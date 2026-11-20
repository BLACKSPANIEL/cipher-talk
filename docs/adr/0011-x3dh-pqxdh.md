# ADR-0011: X3DH in v1, PQXDH on the roadmap

Status: accepted. Date: 2026-11-21.

## Context

The initial key agreement must resist passive and active attackers and work on
Android and desktop with a shared, auditable implementation. Post-quantum
protection is desirable but adds key sizes and library maturity risk.

## Decision

v1 uses X3DH:

- X25519 identity and signed prekeys, Ed25519 signatures;
- HKDF-SHA256 for the shared secret;
- one-time prekeys consumed atomically by the server;
- an envelope version byte so the protocol can evolve.

PQXDH (X25519 + ML-KEM-768) is a roadmap item, not v1. The envelope and session
state include a version field and reserved fields so a hybrid handshake can be
added without breaking existing sessions.

## Why not PQXDH now

- ML-KEM implementations on Kotlin/Android are still maturing; a byte-for-byte
  cross-platform test suite would be harder to guarantee.
- Key sizes grow substantially, which matters for prekey storage on the Free
  plan.
- X3DH is well understood, has stable test vectors and is easier to audit in the
  first release.

## Consequences

- Positive: smaller bundles, mature libraries, faster delivery of v1.
- Negative: no post-quantum protection in v1. Documented in the threat model
  and on the site.
- Mitigation: versioned envelope, reserved fields, and an ADR update when
  PQXDH is implemented.

## Trigger for revisiting

Revisit when a maintained Rust and Kotlin ML-KEM implementation with stable
vectors is available, or when the threat model requires harvest-now-decrypt-later
protection for the target audience.
