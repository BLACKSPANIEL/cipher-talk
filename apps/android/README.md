# Android client

The real client — Kotlin + Jetpack Compose (Material 3), Hilt, Room,
supabase-kt and UniFFI — is implemented in **Stage 8** (`docs/05-plan.md`).

## UI preview APK

`preview/` is a dependency-free, static UI shell that can be installed on a
device now. It has no network, database or cryptography; it exists to check the
look and feel on real hardware before Stage 8.

Build (uses only the Android SDK build-tools and the JDK, no Gradle, no network):

```powershell
pwsh apps/android/preview/build.ps1
# or, with a device connected:
pwsh apps/android/preview/build.ps1 -Install
```

The signed debug APK is written to `dist/cipher-talk-preview.apk`
(`talk.cipher.preview`, minSdk 26, targetSdk 35, signed with a local debug key).

What the preview shows:

- dark Material-style chat list with a preview notice;
- a sample conversation with incoming/outgoing bubbles and an encrypted file;
- settings with the v1 limits (AES-256-GCM, 50 MB files, 1 GB storage);
- RU and EN resources.

It is **not** the messenger: sending is disabled and nothing leaves the device.

## Planned structure (Stage 8)

```
apps/android/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/libs.versions.toml        # version catalog
├── app/
│   └── src/main/
│       ├── kotlin/talk/cipher/
│       │   ├── CipherApp.kt
│       │   ├── di/                  # Hilt modules
│       │   ├── data/                # Room, DataStore, PostgREST, Realtime
│       │   ├── domain/              # use cases, models
│       │   ├── crypto/              # UniFFI wrapper around cipher-core
│       │   └── ui/                  # Compose screens, theme, navigation
│       └── res/
│           ├── values/strings.xml   # English (default)
│           └── values-ru/strings.xml
└── crypto/                          # cross-platform test-vector tests
```

Requirements: `docs/00-spec.md §7`, Stage 8 in `docs/05-plan.md`.
Crypto: `docs/04-e2e-protocol.md §11`, ADR-0012.
