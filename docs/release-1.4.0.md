# Cipher Talk 1.4.0 Beta — релиз и итоги

Дата: 12 декабря 2026 г.
Ветка: `master`. Тег: `v1.4.0` (после коммита релиза).
Платформы: Android (APK, debug-подпись), Windows (Tauri, NSIS + portable), Admin Desktop (Tauri, NSIS), Admin Mobile (APK, debug-подпись), сайт (Astro, статическая сборка).

## 1. Что вошло в релиз

### 1.1. UGC-стикеры и панель эмодзи/GIF

- Добавлены таблицы `sticker_packs` и `stickers` (`pack_id`, `image_url`, `status`, `review_note`), подписки, уведомления и представления `sticker_pack_feed` / `sticker_moderation_feed`.
- Официальный пак: `00000000-0000-4000-8000-000000000001`.
- Прямая запись в `sticker_packs` / `stickers` отозвана. Все изменения идут через `security definer` RPC с лимитами: до 5 активных паков, до 20 стикеров в паке, до 5 стикеров в сутки. Каждое действие пишется в аудит.
- Хранилище: бакет `stickers` — публичное чтение, запись только в `user_{uid}/...` (staff — `official/...`), лимит 512 КБ, `image/webp`. Бакет `avatars` — 1 МБ, `image/webp`. Бакет `voice` — 5 МБ.
- Desktop: панель эмодзи/стикеров/GIF, управление своими паками, модерация в админке, шаринг пака маркером `cipher://sticker-pack/<uuid>`.
- Android: три вкладки пикера (эмодзи, стикеры, GIF), экран `StickerManagerActivity`, загрузка WebP с клиентским сжатием до 512 px / 512 КБ, подписки и уведомления о модерации.

### 1.2. Ответы, голосовые сообщения, удаление

- `messages.reply_to` — ответ на сообщение с цитатой в Desktop и Android.
- Голосовые: `audio_url`, `audio_duration_ms`, `waveform`. Android пишет через `MediaRecorder` (AAC/M4A), загружает в Storage с явным `audio/mp4`, рисует волну и проигрывает запись. Desktop отображает и проигрывает голосовые.
- Удаление своих сообщений — только автор, через RPC `delete_message(uuid)`.

### 1.3. Аватары и профиль

- Загрузка аватаров в бакет `avatars` (WebP, до 1 МБ).
- Desktop: реальные аватары в списке чатов и шапке, модальное окно профиля.
- Android: Coil-аватары в списке чатов и шапке, переход в профиль собеседника из чата, редактирование своего профиля.

### 1.4. Desktop

- Glassmorphism-редизайн в палитре `#0a0a0a` / `#22c55e` / `#ef4444`.
- Шесть вкладок настроек, тосты и подтверждения (`Toasts.svelte`, `ConfirmDialog.svelte`).
- Истечение сессии: ошибка `AppError::NoSession` → событие `cipher:session-expired` → выход и тост «Сессия истекла».
- В админ-панели появились модерация стикеров и kill switch.
- Секреты Supabase в интерфейс не выводятся, используются только publishable-ключи.

### 1.5. Android

- PIN-код: экран блокировки на старте (`ChatListActivity`) и при возврате в открытый чат (`ChatActivity`), помимо профиля, настроек, стикеров и админки.
- Язык интерфейса: `system | ru | en` через `AppLanguage` / `LocalizedActivity`. Переключатель и переводы оболочки/настроек в `values`, `values-ru`, `values-en`. Легаси-экраны чата пока содержат русские строки — это ограничение Beta, см. раздел 5.
- Исправлен разбор JSON в мобильной админке: одиночный объект теперь читается через `decodeSingle`.
- Домен обновлён на `https://cipher-talk-sigma.vercel.app/`.

### 1.6. Безопасность и RBAC

- RLS блокирует INSERT сообщений, если отправитель или получатель забанен.
- Бан/разбан — только через `admin_set_ban` с проверкой веса и записью в аудит. Прямой `UPDATE profiles` заблокирован.
- Канонический RBAC v1.0.3.1 без изменений: `owner=100`, `super_admin=80`, `admin=60`, `moderator=40`, `helper=20`, `user=0`. Действия только при `weight(actor) > weight(target)`.

### 1.7. Admin Apps

- **Admin Desktop** (`apps/admin-desktop`, Tauri + Svelte): только staff-роли, вкладки «Обзор», «Пользователи», «Жалобы», «Стикеры», «Настройки», «Kill Switch», «Аудит». Есть проверка `is_staff`, `can_kill_switch`, `can_settings`.
- **Admin Mobile** (`apps/admin-android`, Kotlin/Compose): только staff-роли, вкладки «Жалобы», «Пользователи», «Аудит», баны/муты/предупреждения и журнал действий.

### 1.8. Kill switch

- В `system_settings.updates` выставлено `min_version = 1.4.0` и `download_url = https://cipher-talk-sigma.vercel.app/download/`.
- Старые critical-объявления 1.0.2 деактивированы, ссылки объявлений переведены на новый домен.
- Проверка `check_version`: для `1.0.3` → `critical`, для `1.4.0` → `ok`.
- Desktop и Android показывают неотключаемый экран обновления с единственной кнопкой «Обновить сейчас».
- Maintenance выключен (`enabled = false`).

### 1.9. Сайт

- Домен `ciphertalk.app` заменён на `https://cipher-talk-sigma.vercel.app/` во всех клиентах и на сайте.
- Changelog 1.4.0 Beta, раздел Admin Apps, обновлённые страницы загрузки и футер.
- Опубликованы сборки 1.4.0: APK, Windows Setup, portable EXE. Контрольные суммы указаны на странице загрузки.

## 2. Supabase (hosted)

Применено по одному statement через `tools/apply_sql.py` (pooler рвёт соединение после DDL event triggers):

| Миграция | Назначение | Итог |
| --- | --- | --- |
| `20261212000000_sticker_ugc.sql` | UGC-паки, стикеры, подписки, уведомления, RPC, RLS, storage | 117/117 OK |
| `20261213000000_v140_ban_fixes.sql` | RLS-блокировка INSERT при бане, безопасные баны | 15/15 OK |
| `20261214000000_v140_reply_voice.sql` | `reply_to`, `audio_url`, `audio_duration_ms`, `waveform` | 11/11 OK |
| `20261215000000_delete_message.sql` | RPC `delete_message(uuid)` | 5/5 OK |
| `20261216000000_avatars.sql` | бакет `avatars` и политики | 2/2 OK |

Дополнительно применены `tools/seed-v140-settings.sql` (kill switch, maintenance off) и `tools/seed-v140-announcements.sql` (деактивация старых critical, новый домен).

## 3. Сборки и контрольные суммы

Файлы лежат в `apps/site/public/downloads/` и указаны в `apps/site/src/lib/releases.ts`.

| Файл | Размер | SHA-256 |
| --- | --- | --- |
| `cipher-talk-1.4.0.apk` | 23 755 386 Б (22,7 МБ) | `476C140F01A9FC65A781B1997F34026F6784581DB8CB811BE0C0F9767FFFEABC` |
| `CipherTalk-Setup-1.4.0.exe` | 2 231 763 Б (2,1 МБ) | `1DB1D0BFA8467B8F2467731AB362943CFFA8FB08230CE278A85CCDB17193AB38` |
| `CipherTalk-Desktop.exe` (portable) | 5 659 648 Б (5,4 МБ) | `BF9819EC6008EB64DACDC9C2EA2C900BDB9C0F39AF57CD90FAF04213A292B3EB` |
| `Cipher Talk Admin_1.4.0_x64-setup.exe` | 1 350 149 Б (1,3 МБ) | `0D8D2E5F38F25CB90C304D304F998F8379622617413110A3D5EFFADFF1F2C758` |
| `app-debug.apk` (Admin Mobile) | 20 964 462 Б (20,0 МБ) | `C33745B75DB8813EBC21F87B1031B91EB94A51412318DEFCAD1A4E138AAF5262` |

Версии: Android `versionCode=5`, `versionName=1.4.0`; Desktop `1.4.0`; Admin Desktop `1.4.0`; Admin Mobile `versionCode=1`, `versionName=1.4.0`.

## 4. Проверки

- Android: `gradlew.bat :app:assembleDebug` — BUILD SUCCESSFUL. Исправлены `ContentType("image","webp")`, отсутствующий `stopRecording`, `EXTRA_USER_ID`, `@OptIn(ExperimentalFoundationApi)`, сигнатура `uploadAvatar`.
- Admin Mobile: `gradlew.bat :app:assembleDebug` — BUILD SUCCESSFUL.
- Desktop: `npm run build` (70 модулей) и `npm run tauri build` — успешно, NSIS 1.4.0.
- Admin Desktop: `npm run build` (60 модулей), `cargo check` и `npm run tauri build` — успешно, NSIS 1.4.0. `apps/admin-desktop/src-tauri` добавлен в `workspace.exclude`.
- Сайт: `npm run build` — 54 страницы, без ошибок.
- `check_version`: `1.0.3` → `critical`, `1.4.0` → `ok`, `download_url` указывает на новый домен.

## 5. Ограничения и честные оговорки

- **E2E-шифрования нет.** Сообщения хранятся на сервере, трафик защищён TLS при передаче. В интерфейсе и на сайте нет заявлений о сквозном шифровании.
- Android-локализация Beta неполная: переключатель RU/EN/System и переводы оболочки/настроек работают, но легаси-экраны чата, профиля и стикеров содержат русские строки. Полный перевод запланирован на следующий выпуск.
- Нет физического Android-устройства: APK собран, но установка и визуальная проверка на устройстве не выполнялись.
- Локальный PostgreSQL `127.0.0.1:55432` не запущен; проверки шли на hosted Supabase.
- SMTP не настроен, подтверждение email отключено.
- Прямое обновление `system_settings` для kill switch выполнено SQL-скриптом, а не через UI, поэтому запись аудита для этого конкретного изменения отсутствует.

## 6. Деплой сайта

- Коммит сайта: `d6452e7` (`feat(site): publish 1.4.0 Beta builds and kill switch notes`), запушен в `cipher-talk-site` → `main`.
- Vercel собрал оба проекта (`cipher-talk-site`, `cipher-talk-site-he41`) — статусы GitHub `success`.
- Алиас `cipher-talk-sigma.vercel.app` принадлежал старому проекту `cipher-talk` и до релиза отдавал сборку от 10 декабря. Алиас переназначен на актуальную production-сборку `cipher-talk-site` и закреплён за проектом `cipher-talk-site`.
- Проверено: `https://cipher-talk-sigma.vercel.app/download/` показывает версию 1.4.0, старый домен исчез; APK, Setup и portable EXE отдаются с кодом 200 и правильными размерами.
