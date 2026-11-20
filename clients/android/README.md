# Android-клиент Cipher Talk

Клиент на Kotlin + Jetpack Compose (Material 3). Реализуется на **этапе 6**
(`docs/05-plan.md`), здесь пока только каркас каталога.

Планируемая структура:

```
clients/android/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/libs.versions.toml        # version catalog
├── app/
│   └── src/main/
│       ├── kotlin/talk/cipher/
│       │   ├── CipherApp.kt
│       │   ├── di/                  # Hilt-модули
│       │   ├── data/                # Room, DataStore, REST, WS
│       │   ├── domain/              # use cases, модели
│       │   ├── crypto/              # обёртка над UniFFI (cipher-core)
│       │   └── ui/                  # Compose-экраны, темы, навигация
│       └── res/
│           ├── values/strings.xml   # английский (default)
│           └── values-ru/strings.xml
└── crypto/                          # тесты совместимости с тест-векторами
```

Требования к этапу — в `docs/00-spec.md §7` и `docs/05-plan.md` (этап 6),
крипто-часть — `docs/04-e2e-protocol.md §11` (UniFFI, ADR-0004).
