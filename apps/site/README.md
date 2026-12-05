# Cipher Talk — сайт

Многостраничный статический сайт на Astro 5 + Tailwind CSS. Две локали:
`/` (RU) и `/en/` (EN). Сайт описывает текущий MVP и содержит полный
правовой блок: условия, конфиденциальность, EULA, согласие на обработку
данных, cookies, DPA, допустимое использование, безопасность, хранение,
авторские права, претензии, модерацию и реестр версий документов.

Рабочий адрес: <https://cipher-talk-site.vercel.app>. Каждый пуш в `main`
репозитория сайта запускает production-сборку; canonical, OG-ссылки и
sitemap берут адрес из `PUBLIC_SITE_URL`, заданного в Vercel.

## Требования

- Node.js 20+ (проверено на 26)
- npm 10+

## Разработка

```powershell
cd apps/site
npm install
npm run dev        # http://localhost:4321
```

## Сборка

```powershell
npm run build      # результат в dist/
npm run preview    # локальная проверка dist/
npm run check      # проверка типов Astro/TypeScript
```

`dist/` — обычная статика, её можно выложить на Vercel, Netlify, Cloudflare
Pages или любой nginx. Для Vercel достаточно framework preset **Astro**.

При сборке `@astrojs/sitemap` создаёт `sitemap-index.xml` и `sitemap-0.xml`
(редиректы и 404 исключены), а `public/robots.txt` ссылается на карту сайта.

## Деплой

Сайт статический: серверные функции не нужны. Есть два пути.

### 1. Vercel через Git (основной)

Проект `cipher-talk-site` уже создан и подключён к репозиторию
<https://github.com/BLACKSPANIEL/cipher-talk-site>. В нём лежит содержимое
`apps/site` в корне, поэтому Root Directory менять не нужно. Production-ветка —
`main`, Framework Preset — **Astro**.

Переменные окружения проекта: `PUBLIC_SITE_URL`
(`https://cipher-talk-site.vercel.app`), при необходимости
`PUBLIC_SUPABASE_URL` и `PUBLIC_SUPABASE_ANON_KEY` (у обоих есть публичный
fallback в `src/lib`).

Если импортируется основной репозиторий, укажите **Root Directory** —
`apps/site` и те же команды. Проект `cipher-talk` в Vercel уже настроен так
и собирает копию сайта из `master`.

`service_role` key в переменные сайта не добавляйте: он обходит RLS.

### 2. Без Git

- **Vercel CLI:** `npx vercel login`, затем в `apps/site`
  `npx vercel --prod` (CLI сам соберёт проект) или
  `npm run build; npx vercel deploy --prebuilt --prod`.
- **Cloudflare Pages:** `npx wrangler pages deploy dist --project-name cipher-talk`
  (нужен аккаунт Cloudflare, Git не требуется).
- **Netlify Drop:** откройте <https://app.netlify.com/drop> и перетащите
  папку `dist`. Самый быстрый способ показать сайт без репозитория.
- **Любой nginx/хостинг:** загрузите содержимое `dist/` по FTP/SFTP.

После смены домена задайте `PUBLIC_SITE_URL` в настройках хостинга (или
поправьте `site.url` в `src/lib/site.ts` и `site` в `astro.config.mjs`),
чтобы sitemap и canonical ссылались на новый адрес.

## Панель администрирования

`/admin` — статическая страница, которая работает с Supabase из браузера.
Доступ проверяет PostgreSQL через RLS по иерархии `profiles.role`:
`ГА → ЗГА → старший админ → админ → модератор → пользователь`.
Панель умеет создавать объявления (тех.работы, обновления, инциденты),
менять тариф и роль пользователей и показывать сводные метрики.
Модератор видит панель только для чтения; писать объявления могут роли
от администратора и выше.

Первого главного администратора назначают в SQL Editor после применения
миграций `20261204000000_admin_panel.sql` и `20261204010000_admin_roles.sql`:

```sql
update public.profiles
set role = 'ga'
where username = 'black_spaniel';
```

Клиенты Android и Windows показывают активные объявления баннером сверху и
экраном «Обновления». Полная панель администрирования есть на сайте и в
Windows-клиенте; в Android её нет.

## Маршруты

| RU | EN | Содержимое |
|---|---|---|
| `/` | `/en/` | Главная |
| `/features` | `/en/features` | Возможности |
| `/security` | `/en/security` | Безопасность |
| `/download` | `/en/download` | Загрузка APK и EXE |
| `/faq` | `/en/faq` | Вопросы и ответы |
| `/changelog` | `/en/changelog` | Что нового |
| `/roadmap` | `/en/roadmap` | Планы |
| `/about` | `/en/about` | О проекте |
| `/contacts` | `/en/contacts` | Контакты |
| `/threat-model` | `/en/threat-model` | Модель угроз |
| `/legal/` | `/en/legal/` | Индекс правовых документов |
| `/legal/<slug>` | `/en/legal/<slug>` | Конкретный документ |
| `/legal/versions` | `/en/legal/versions` | Версии и архив документов |
| `/admin` | — | Панель администрирования (noindex) |

Старые адреса `/privacy`, `/terms`, `/en/privacy`, `/en/terms` — статические
редиректы на `/legal/*`.

## Правовые документы

Тексты — данные, а не разметка. Типы описаны в
`src/lib/legal/types.ts`, рендер — в `src/components/pages/LegalDocPage.astro`
и `src/components/legal/Block.astro`.

```
src/lib/legal/
├── index.ts          # реестр RU/EN документов
├── types.ts          # LegalDoc, LegalSection, LegalBlock
├── ru.ts             # 9 базовых документов на русском
├── ru/               # eula, consent, disputes, moderation
├── en/               # те же документы на английском
└── versions.ts       # история версий и даты
```

Чтобы добавить документ:

1. Создайте объект `LegalDoc` в `ru/<slug>.ts` и `en/<slug>.ts`.
2. Импортируйте его в `ruLegalDocs` / `enLegalDocs` в `index.ts`.
3. Добавьте запись в `versions.ts`, если меняется действующая версия.
4. Проверьте `npm run build` — страницы создаются из реестра автоматически.

Каждый документ имеет `version` и `updated`. Общая дата сайта —
`site.legalUpdated` / `site.legalVersion` в `src/lib/site.ts`.

## Скачиваемые сборки

Файлы клиентов лежат в `public/downloads/`:

```
public/downloads/cipher-talk-1.0.0-debug.apk
public/downloads/CipherTalk-Desktop.exe
```

Метаданные (версия, размер, SHA-256) — в `src/lib/releases.ts`. После
пересборки клиентов скопируйте артефакты и обновите этот файл:

```powershell
Copy-Item ..\android\app\build\outputs\apk\debug\app-debug.apk `
  public\downloads\cipher-talk-1.0.0-debug.apk -Force

Copy-Item ..\desktop\src-tauri\target\release\cipher-talk-desktop.exe `
  public\downloads\CipherTalk-Desktop.exe -Force

(Get-FileHash public\downloads\cipher-talk-1.0.0-debug.apk -Algorithm SHA256).Hash
(Get-FileHash public\downloads\CipherTalk-Desktop.exe -Algorithm SHA256).Hash
```

Затем обновите `version`, размеры и `sha256` в `src/lib/releases.ts` и
пересоберите сайт.

## Структура

```
apps/site/
├── public/
│   ├── favicon.svg
│   ├── og.svg
│   ├── robots.txt              # ссылка на sitemap
│   └── downloads/              # APK и EXE
├── src/
│   ├── components/
│   │   ├── Header.astro
│   │   ├── legal/Block.astro   # рендер блоков документа
│   │   ├── pages/              # страницы разделов и LegalDocPage
│   │   ├── sections/           # секции главной, CTA и Footer
│   │   └── ui/                 # Icon, иконки, кнопки
│   ├── layouts/Layout.astro
│   ├── lib/
│   │   ├── legal/              # тексты и реестр документов
│   │   ├── nav.ts              # меню и ссылки футера
│   │   ├── releases.ts         # версии и ссылки на сборки
│   │   └── site.ts             # контакты, даты, localePath
│   ├── pages/                  # RU-маршруты
│   │   └── en/                 # EN-маршруты
│   └── styles/global.css
├── astro.config.mjs
└── tailwind.config.js
```

## Честность контента

Сайт описывает **текущий MVP**: авторизация по email, личные чаты,
Realtime, история сообщений и профиль. Сквозное шифрование ещё не включено
в клиентах — текст сообщений хранится в Postgres и защищён RLS.

Не добавляйте на сайт обещания E2E, гостевого режима, звонков, файлов,
групп или мультиустройства, пока они не реализованы. Это уже приводило к
расхождению сайта и приложения. Правовые документы обязаны так же прямо
описывать ограничения MVP.

Публичные почтовые адреса не публикуются, пока ящики не заведены:
страница `/contacts` показывает статус каналов связи, а документы
указывают, что запросы принимаются после их открытия.

Старый статический сайт `E:\KOD\Android\cipher-talk-site` оставлен как
архив; актуальная версия — этот Astro-проект.
