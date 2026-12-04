# Android client

The working Cipher Talk client for Android: Kotlin + Jetpack Compose
(Material 3), Coroutines, kotlinx.serialization and the supabase-kt SDK
(Auth, PostgREST, Realtime).

Current scope is the MVP described in `docs/05-plan.md`: email/password
authentication, a chat list, direct conversations by username, message
history and live updates through Supabase Realtime. End-to-end encryption,
files, groups and push notifications are later stages — message text is
stored by the backend as plaintext for now.

## Requirements

| Tool | Version |
| --- | --- |
| JDK | 17 or newer (tested with 21) |
| Android SDK | Platform 35, Build-Tools 35.0.0 |
| Gradle | 8.11.1 (wrapper included) |
| AGP / Kotlin | 8.7.3 / 2.1.0 |
| minSdk / targetSdk | 26 / 35 |

The build also needs network access the first time to download Gradle and
the Maven dependencies.

## Configuration

Keys are never committed. Copy the template and fill in your Supabase
project values:

```powershell
cd apps/android
Copy-Item local.properties.example local.properties
```

```properties
sdk.dir=C\:\\Android\\Sdk
SUPABASE_URL=https://YOUR-PROJECT.supabase.co
SUPABASE_ANON_KEY=your-anon-key
```

`build.gradle.kts` reads `SUPABASE_URL` and `SUPABASE_ANON_KEY` from
`local.properties` or the process environment and exposes them through
`BuildConfig`. The anon key is a public client key by design; the service
role key must never be placed in the app.

If either value is empty the app still starts but shows a setup screen
instead of the login form.

### Backend

Apply the migrations in `supabase/migrations/` to your project before
running the client. The MVP chat schema (profiles, conversations,
participants, messages, RLS and the Realtime publication) lives in
`supabase/migrations/20261126000000_mvp_chat.sql`.

## Build

```powershell
cd apps/android

# Debug APK
.\gradlew.bat assembleDebug

# Install on a connected device or emulator
.\gradlew.bat installDebug

# Release build (needs a signing config you provide)
.\gradlew.bat assembleRelease
```

The debug APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

On a fresh machine set `JAVA_HOME` and `ANDROID_HOME` (or `sdk.dir` in
`local.properties`) first.

## What works

- Registration and login with email + password (Supabase Auth).
- Registration collects display name and username, checks username uniqueness
  and can resend the confirmation email.
- Encrypted session storage in `EncryptedSharedPreferences`; the access
  token is refreshed automatically.
- Chat list with the last message and the peer's username; compact mode and
  hidden previews are local settings.
- Starting a direct conversation by username; an existing chat is reused.
- Message history (latest 500 messages) and sending text.
- Supabase Realtime subscription: new messages appear without reloading.
- Profile screen: display name, username, status, appearance settings,
  service links and sign-out.
- Service announcements: top banner and the «Обновления» screen for
  maintenance and update notices.

Not implemented yet: E2E encryption, attachments, group chats, read
receipts, push notifications, offline cache, avatars.

## Project layout

```
apps/android/
├── app/src/main/java/com/ciphertalk/app/
│   ├── CipherTalkApp.kt              # Application, Supabase bootstrap
│   ├── data/remote/
│   │   ├── SupabaseClient.kt         # SupabaseProvider (Auth, PostgREST, Realtime)
│   │   ├── EncryptedSessionManager.kt# EncryptedSharedPreferences session store
│   │   ├── AuthRepository.kt         # sign up / in / out, current user
│   │   ├── ChatRepository.kt         # conversations, messages, Realtime
│   │   └── ProfileRepository.kt      # profiles, username lookup
│   ├── domain/models/                # User, Conversation, Message
│   └── ui/
│       ├── auth/                     # LoginActivity, RegisterActivity
│       ├── chat/                     # ChatListActivity, ChatActivity, ChatAdapter
│       ├── common/ConfigScreen.kt    # shown when keys are missing
│       ├── profile/ProfileActivity.kt
│       └── theme/Theme.kt
├── app/src/main/res/                 # strings, colors, launcher icon
└── local.properties.example
```

## Troubleshooting

**The app opens a "Настройте Supabase" screen.** `SUPABASE_URL` or
`SUPABASE_ANON_KEY` is empty. Fill in `local.properties` and rebuild —
`BuildConfig` values are baked in at compile time.

**`SDK location not found`.** Set `sdk.dir` in `local.properties` or the
`ANDROID_HOME` environment variable.

**`Unresolved reference: PostgresAction`.** In supabase-kt 3.x the type
lives in `io.github.jan.supabase.realtime`, not in `postgrest`.

**Realtime connects but no events arrive.** Check that the migration ran
and that `messages`, `conversations` and `conversation_participants` are
in the `supabase_realtime` publication. RLS still applies to Realtime.

**Login succeeds but the chat list is empty.** The `profiles` row is
created by a trigger on `auth.users`; verify the trigger exists and that
the user confirmed their email if confirmation is enabled in Supabase.

## Legacy preview

`preview/` contains the old dependency-free UI mock used before the real
client existed. It is not built by Gradle and is kept only for reference.
