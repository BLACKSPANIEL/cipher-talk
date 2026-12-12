# Cipher Admin (Android)

Отдельное Android-приложение для команды Cipher Talk: мобильная панель
модерации версии 1.4.0.

- `applicationId`: `com.ciphertalk.admin`
- `minSdk` 26, `targetSdk`/`compileSdk` 35
- Kotlin + Jetpack Compose (Material 3), supabase-kt 3.1.4
- Вкладки: **Жалобы**, **Пользователи**, **Аудит**

## Доступ

После входа приложение вызывает RPC `admin_capabilities`. Это **один
jsonb-объект** (декодируется через `decodeSingle`). Если `is_staff` равно
`false`, UI блокируется, а сессия завершается. Роль из таблицы `profiles`
для доступа не используется: права задаёт только сервер.

В приложении намеренно нет системных настроек и kill switch — они
остаются в десктопной панели.

## Настройка

1. Скопируйте `local.properties.example` в `local.properties`.
2. Укажите путь к SDK и ключи Supabase:

```properties
sdk.dir=E\:\\toolchains\\android-sdk
SUPABASE_URL=https://<project>.supabase.co
SUPABASE_ANON_KEY=<publishable-or-anon-key>
```

`local.properties` не коммитится: Gradle подставляет значения в
`BuildConfig.SUPABASE_URL` и `BuildConfig.SUPABASE_ANON_KEY`.

## Сборка

```powershell
$env:JAVA_HOME = 'E:\toolchains\jdk21'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:ANDROID_HOME = 'E:\toolchains\android-sdk'
.\gradlew.bat :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Структура

```
app/src/main/java/com/ciphertalk/admin/
  AdminApp.kt                     — Supabase-клиент и репозитории
  MainActivity.kt                 — проверка сессии и прав
  data/remote/
    AdminRepository.kt            — жалобы, пользователи, аудит, RPC
    AuthRepository.kt             — вход/выход/профиль
    EncryptedSessionManager.kt    — сессия в EncryptedSharedPreferences
    SupabaseClient.kt             — единственная точка создания клиента
  domain/models/
    Admin.kt                      — AdminCapabilities, AdminReport, AdminAuditEntry
    User.kt                       — профиль
  ui/
    LoginScreen.kt
    DashboardScreen.kt            — три вкладки и диалоги действий
    common/                       — ошибки, форматирование, snackbar
    theme/Theme.kt                — тёмная палитра (#0a0a0a / #22c55e / #ef4444)
```

## Действия

- **Жалобы**: «В работу», «Решить», «Отклонить» (диалог с комментарием).
- **Пользователи**: поиск, бан/разбан с подтверждением, мут на 1 час /
  24 часа / 7 дней / навсегда / снять, предупреждение.
- **Аудит**: последние 200 записей через `admin_audit_feed`.

Все изменения идут через серверные RPC и RLS; клиентские проверки лишь
скрывают заведомо недоступные кнопки.
