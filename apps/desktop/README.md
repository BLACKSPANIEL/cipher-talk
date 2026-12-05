# Cipher Talk — desktop

Десктопный клиент на **Rust + Tauri 2 + Svelte 4**.
Работает с тем же проектом Supabase, что и Android-приложение.

## Что внутри

```
src-tauri/
  src/
    main.rs              точка входа
    lib.rs               сборка Tauri, состояние приложения
    error.rs             единый тип ошибки
    commands/
      auth.rs            вход, регистрация, выход
      chat.rs            список чатов, история, отправка, подписка
      profile.rs         профиль и поиск по username
      admin.rs           объявления, метрики, роли (только для админов)
    database/
      supabase.rs        HTTP-клиент Auth + PostgREST, сессия, refresh token
      realtime.rs        WebSocket-подписка на INSERT в messages
      models.rs          модели, совпадающие с колонками БД
src/
  App.svelte             экран входа и каркас приложения
  components/
    ChatList.svelte      список чатов + создание чата
    ChatWindow.svelte    переписка и отправка
    Message.svelte       пузырь сообщения
    AnnouncementBanner.svelte  верхний баннер сервисных объявлений
    UpdatesModal.svelte  экран «Обновления»
    AdminPanel.svelte    панель администрирования
  stores/
    auth.js              сессия, профиль, конфигурация
    announcements.js     загрузка и скрытие объявлений
  lib/format.js          форматирование дат
```

Токены хранятся только в Rust-процессе и в файле
`%APPDATA%\CipherTalk\session.json`; фронтенд получает лишь id и email.
Access token обновляется автоматически по refresh token.

## Требования

- Rust 1.77+ (`rustup`, toolchain MSVC или GNU);
- Node.js 20+ и npm;
- WebView2 Runtime (в Windows 10/11 уже установлен);
- для MSVC-сборки — Visual Studio Build Tools с «Desktop development with C++»;
- для GNU-сборки — MinGW-w64 (`gcc`, `ld`) в `PATH`.

## Настройка

1. Примените миграции из `supabase/migrations/` к проекту Supabase
   (Dashboard → SQL Editor или `supabase db push`).
2. Включите Realtime для таблицы `messages`
   (Database → Replication → `supabase_realtime`).
3. Создайте `.env` рядом с `package.json`:

```powershell
Copy-Item .env.example .env
```

```dotenv
SUPABASE_URL=https://xaxqaubpqotzijdmfeol.supabase.co
SUPABASE_ANON_KEY=eyJhbGciOi...
```

`SUPABASE_ANON_KEY` — публичный клиентский ключ (`anon` или новый `sb_publishable_...`), не `service_role`/`sb_secret_...`.
`.env` добавлен в `.gitignore` и в репозиторий не попадает.

Приложение ищет `.env` в таком порядке: рядом с исполняемым файлом,
в `%APPDATA%\CipherTalk\.env`, в текущем каталоге и в `apps/desktop/.env`.

## Запуск в dev-режиме

```powershell
npm install
npm run tauri dev
```

Vite поднимает фронтенд на `http://localhost:5173`, Tauri открывает окно.
Если бинарник собран без встроенных ключей и `.env` не найден, приложение
покажет экран настройки, а не упадёт.

## Сборка

`build.rs` читает `apps/desktop/.env` и встраивает `SUPABASE_URL` и
`SUPABASE_ANON_KEY` в бинарник: скопированный EXE работает без файла
настроек. Переменные окружения процесса сборки имеют приоритет над `.env`.

```powershell
npm run tauri build -- --no-bundle
```

Публичный ключ безопасно встраивать: доступ к данным ограничен RLS.
Service role и `sb_secret_...` в клиент не попадают. Если на конкретной
машине нужны другие значения, положите `.env` рядом с EXE или в
`%APPDATA%\CipherTalk\.env` — он важнее встроенных.

Для сборки под Windows-GNU нужен `windres` из MinGW в `PATH`
(например, `E:\toolchains\mingw64\bin`).

```powershell
npm install
npm run tauri build
```

Результат:

- `src-tauri/target/release/cipher-talk-desktop.exe` — сам бинарник;
- установщики в `src-tauri/target/release/bundle/`
  (NSIS `.exe` и MSI, если установлен WiX).

Только exe, без установщика:

```powershell
npm run tauri build -- --no-bundle
```

## Как устроена синхронизация

1. `list_conversations` — PostgREST-запрос с `!inner` по участникам;
   последние сообщения подтягиваются одним запросом и группируются на клиенте.
2. `subscribe_messages` открывает одно WebSocket-соединение Supabase Realtime
   на все чаты пользователя (`conversationId: "*"`).
3. Новые строки приходят событием Tauri `message:new`; окно чата фильтрует
   их по `conversation_id`.
4. При выходе из аккаунта подписка останавливается, при повторном входе
   создаётся заново.

## Объявления и администрирование

Сервисные объявления читаются из `public.announcements` при старте и после
входа. Активные записи показываются баннером сверху; кнопка «Обновления» в
настройках открывает полный список. Скрытые объявления запоминаются локально.

Пользователи с ролью в `profiles.role` (кроме `user`) видят в настройках пункт
«Администрирование»: создание и редактирование объявлений, смена тарифа и
роли, сводные метрики. Иерархия: `ГА → ЗГА → старший админ → админ →
модератор`. Модератор работает только для чтения; остальные роли могут
писать объявления, а управлять пользователями — только роли выше цели.
Права проверяет PostgreSQL через RLS. Миграции —
`supabase/migrations/20261204000000_admin_panel.sql` и
`supabase/migrations/20261204010000_admin_roles.sql`.

## Ограничения MVP

- сообщения хранятся в открытом виде (`messages.content`);
- вложения, групповые чаты и push-уведомления не реализованы;
- при подтверждении email аккаунт активируется после перехода по ссылке.

E2E-шифрование (X3DH + Double Ratchet, AES-256-GCM) описано в
`docs/04-e2e-protocol.md` и будет включено отдельным этапом.
