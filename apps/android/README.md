# Android client

Kotlin + Jetpack Compose (Material 3). Implemented in **Stage 8**
(`docs/05-plan.md`); this directory is a placeholder until then.

Planned structure:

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
