# ADR-0012: Android crypto through UniFFI

Status: accepted. Date: 2026-11-21.

## Context

`cipher-core` is a Rust crate used by the desktop client. Android needs the
same protocol. Two options: bind the Rust crate with UniFFI, or implement the
protocol natively in Kotlin against shared test vectors.

## Decision

Use UniFFI bindings to the Rust crate. Kotlin gets a generated interface and a
thin wrapper; no cryptographic logic is reimplemented in Kotlin.

## Rationale

- One implementation means byte-for-byte compatibility by construction.
- One set of test vectors and one audit surface.
- Protocol fixes ship to both platforms from one commit.
- UniFFI overhead is negligible compared to network and UI work.

## Consequences

- Positive: no drift between platforms; easier security review.
- Negative: the Android build must produce four ABIs (arm64-v8a, armeabi-v7a,
  x86_64, x86) and the NDK toolchain must be pinned.
- Negative: debugging crosses the FFI boundary; keep the Rust API small and
  well-documented.
- Negative: a Kotlin-only fallback is not available if the Rust build breaks;
  CI must build all ABIs on every change.

## Alternatives

- Native Kotlin: rejected because two independent crypto implementations are a
  long-term correctness and audit risk.
- JNI without UniFFI: rejected, more boilerplate and easier to get ownership
  wrong.
