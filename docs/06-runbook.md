# Runbook

## 1. Prerequisites

| Tool | Version | Notes |
|---|---|---|
| Rust | 1.85+ | `rust-toolchain.toml` pins the channel |
| Node.js | 22 LTS | Supabase CLI, site, desktop UI |
| Supabase CLI | latest | `npm i -g supabase` or Scoop |
| Docker Desktop | recent | only for the full local stack |
| JDK | 21 | Android builds |
| psql | 17 | local RLS runner |

A hosted Free project is an accepted alternative to Docker for development.
Create two projects: `cipher-talk-dev` and `cipher-talk-prod` (Free allows two
active projects).

## 2. First start

```powershell
git clone <repo>
cd Cipher
cp .env.example .env          # fill in project keys
npm i -g supabase
supabase login
supabase link --project-ref <dev-ref>
supabase db push              # apply migrations to the hosted dev project
supabase functions deploy guest-session --no-verify-jwt
supabase secrets set SUPABASE_JWT_SECRET=<project-jwt-secret>
```

Local stack instead of hosted:

```powershell
supabase start
supabase db reset             # migrations + seed
supabase functions serve
```

## 3. Daily commands

```powershell
just fmt-check                # cargo fmt --check
just lint                     # clippy -D warnings
just test                     # cargo test
just db-reset                 # supabase db reset
just db-test                  # pgTAP
just db-lint                  # SQL lint
just functions-serve          # Edge Functions locally
.\tools\test-rls.ps1          # RLS without Docker (portable PostgreSQL)
.\tools\ci.ps1                # everything above
```

## 4. Migrations

- Files live in `supabase/migrations/` and are append-only.
- Never edit an applied migration; add a new one.
- Name: `YYYYMMDDHHMMSS_short_description.sql`.
- Every new `public` table must enable RLS in the same migration and add a
  negative pgTAP test.
- Apply locally with `supabase db reset`; to a linked project with
  `supabase db push`.

### Repairing a legacy hosted schema

Two bootstrap migrations make the project self-healing when the hosted
database predates migration tracking:

- `20261120000000_legacy_public_reset.sql` — triggers only if
  `public.profiles` exists without `display_name` and `public.accounts` is
  missing. It saves the old profile rows to `private.legacy_profiles`, drops
  the legacy `public` schema and recreates it empty.
- `20261205000000_legacy_profiles_backfill.sql` — restores usernames, tiers
  and `is_admin`, creates profiles for existing `auth.users`, promotes
  `black_spaniel` to `ga` and removes the backup table.

On a clean or already migrated database both are no-ops. The hosted project
`xaxqaubpqotzijdmfeol` was repaired by them through the Supabase GitHub
integration; a manual reset via SQL Editor is no longer needed.

### Applying a migration to hosted

The direct database host is IPv6-only, so use the Supavisor pooler or the
Management API. A ready-to-paste bundle lives in
`supabase/apply/2026-12-06_hosted.sql`; it is idempotent.

```powershell
# Pooler (IPv4), needs the database password from Project Settings → Database
$env:SUPABASE_DB_PASSWORD = '<database password>'
pwsh tools/apply-hosted.ps1
```

The script applies the bundle and verifies that `user_reports`,
`newsletter_subscribers`, `profiles.last_seen_at`, `username_available()` and
`touch_presence()` exist.

For a one-off statement, the Management API works too:

```powershell
Invoke-RestMethod -Method Post `
  -Uri 'https://api.supabase.com/v1/projects/xaxqaubpqotzijdmfeol/database/query' `
  -Headers @{ Authorization = 'Bearer <personal access token>' } `
  -ContentType 'application/json' `
  -Body (@{ query = 'select 1' } | ConvertTo-Json -Compress)
```

### Admin panel and announcements

Two migrations implement the panel:

- `20261204000000_admin_panel.sql` — `public.announcements`, the `elite` tier,
  RLS policies and `public.admin_metrics()`;
- `20261204010000_admin_roles.sql` — the staff hierarchy
  `ga → zga → senior_admin → admin → moderator → user`, role guards and
  staff-only RLS.

Apply both before using the web `/admin` page or the desktop admin screen:

```powershell
supabase db push
```

The first chief administrator (`ga`) must be promoted by the schema owner
(SQL Editor). Replace the username if needed:

```sql
update public.profiles
set role = 'ga'
where username = 'black_spaniel';
```

After that, the chief administrator can assign every other role from the admin
panel. `profiles.is_admin` is kept in sync (`role <> 'user'`) for older clients,
but `profiles.role` is the source of truth. The client apps never send the
service role key; all writes are checked by RLS through `private.admin_rank()`.

Role rules:

| Role | Read panel | Write notices | Manage users |
|---|---|---|---|
| `ga` | yes | yes | everyone; own role is fixed, own tier is editable |
| `zga` | yes | yes | lower ranks only |
| `senior_admin` | yes | yes | lower ranks only |
| `admin` | yes | yes | lower ranks only |
| `moderator` | yes | no | no |
| `user` | no | no | no |

The interface shows the levels as `Базовый / Расширенный / Полный`; the database
values stay `free / plus / elite`. A chief administrator can change their own
level from the panel, but nobody can change their own role.

### Updates, forced upgrades and audit

Migration `20261207000000_updates_admin_security.sql` adds:

- announcement severity `news / soft / critical`, `target_version`,
  `min_version`, `download_url` and `platform`;
- `public.system_settings`, `public.audit_logs` and `public.blocked_users`;
- profile moderation fields (`is_banned`, `ban_reason`, `muted_until`,
  `last_client_version`, `last_ip`) and the `messages.cleared_at` visibility rule;
- `check_version()`, `admin_kill_switch()`, ban/mute/settings/audit RPCs and a
  message guard that rejects banned or muted senders, stop words, anti-spam
  bursts and clients below `min_version`.

`20261208000000_fix_critical_version_gate.sql` fixes the version gate so an
active critical announcement blocks only clients below `target_version`.
Clients already on the required version get `ok` instead of a permanent
overlay.

Apply both before shipping clients that call these functions:

```powershell
supabase db push
# or, without the CLI:
$env:SUPABASE_DB_PASSWORD = '<database password>'
$env:SUPABASE_MIGRATION_FILE = 'supabase/migrations/20261207000000_updates_admin_security.sql'
pwsh tools/apply-hosted.ps1
$env:SUPABASE_MIGRATION_FILE = 'supabase/migrations/20261208000000_fix_critical_version_gate.sql'
pwsh tools/apply-hosted.ps1
```

Release announcements for 1.0.2 are seeded with
`supabase/apply/2026-12-08_release_1_0_2.sql`: two critical rows with
`min_version = 1.0.2`, one per platform. Running it again only refreshes the
same rows.

Every client sends `x-client-version` and `x-client-platform`. The server also
stores the version on `profiles.last_client_version`. A client below the active
release's `min_version` gets `PT426` (HTTP 426) from the message insert guard;
clients must treat it as a forced update.

Release checklist:

1. Bump `versionCode`/`versionName` in `apps/android/app/build.gradle.kts` and
   the version in `apps/desktop/package.json`,
   `apps/desktop/src-tauri/tauri.conf.json`, `apps/desktop/src-tauri/Cargo.toml`.
2. Build `gradlew :app:assembleDebug` and `npm run tauri build` (NSIS + portable
   EXE).
3. Copy artifacts to `apps/site/public/downloads/`, update version, size and
   SHA-256 in `apps/site/src/lib/releases.ts`, then run `npm run build` and
   `npx vercel --prod` in `apps/site`.
4. In the admin panel create an **Обновление (Soft)** or
   **Обновление (Critical)** announcement with the target version, minimum
   version and the download URL from the site. Critical announcements cannot be
   dismissed; soft ones can be hidden for 24 hours.
5. `Kill Switch` in the admin panel disables registration and new messages for
   every non-staff account immediately while the announcement stays visible.

Audit entries are written by security-definer triggers only. Staff can read
them in the **Аудит** tab; nobody can update or delete them through the API.

### Auth URLs and SMTP

In the hosted dashboard open **Authentication → URL Configuration**:

- **Site URL** — `https://cipher-talk-site.vercel.app`;
- **Redirect URLs** — `https://cipher-talk-site.vercel.app/**` (and the custom
  domain later, e.g. `https://ciphertalk.app/**`).

Without this, confirmation and password-reset links point at
`http://localhost:3000`.

**Current MVP state: email confirmation is off.** The built-in Supabase mailer
allows only a few messages per hour, so with confirmation enabled registration
fails with `email rate limit exceeded` — and no SMTP provider is configured yet.
Until SMTP is ready, keep **Confirm email** off so `signUp` returns a session
immediately. The newsletter consent still comes from the signup metadata and is
written by `private.handle_new_auth_user()`.

Do not enable confirmation on the built-in mailer. First configure a
transactional provider under **Authentication → SMTP Settings**, verify the
sender domain (SPF/DKIM), and only then turn **Confirm email** back on.

Resend example:

| Field | Value |
|---|---|
| Host | `smtp.resend.com` |
| Port | `465` (SSL) or `587` (STARTTLS) |
| Username | `resend` |
| Password | Resend API key |
| Sender email | verified domain address, e.g. `no-reply@ciphertalk.app` |
| Sender name | `Cipher Talk` |

Brevo example: `smtp-relay.brevo.com`, port `587`, SMTP login and SMTP key
from the Brevo panel. The sender domain must be verified with the provider
(SPF/DKIM), otherwise messages land in spam.

The built-in Supabase mailer is rate-limited (a few messages per hour) and is
only suitable for smoke tests. Check the limit under **Authentication → Rate
Limits** before opening registration.

## 5. Edge Functions

```powershell
supabase functions serve guest-session --no-verify-jwt
supabase functions deploy guest-session --no-verify-jwt
supabase secrets set SUPABASE_JWT_SECRET=<secret>
supabase secrets list
```

`SUPABASE_URL`, `SUPABASE_ANON_KEY` and `SUPABASE_SERVICE_ROLE_KEY` are injected
by the platform. Never put the service role key in a client app or in the
repository.

## 6. Database checks

```sql
-- tables without RLS (must be empty)
select c.relname
from pg_class c
join pg_namespace n on n.oid = c.relnamespace
where n.nspname = 'public' and c.relkind = 'r' and not c.relrowsecurity;

-- policies per table
select tablename, policyname, cmd, roles
from pg_policies where schemaname = 'public'
order by tablename, policyname;

-- guest cleanup backlog
select count(*) from public.guest_sessions where cleanup_after < now();

-- database size
select pg_size_pretty(pg_database_size(current_database()));
```

## 7. Backup and export

Free plan has no automated backups. Before a risky migration:

```powershell
supabase db dump --data-only -f backup-data.sql
supabase db dump --schema public -f backup-schema.sql
```

Store dumps outside the repository. Test restore on a scratch project at least
once per release.

## 8. Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `supabase start` fails | Docker is not running | start Docker Desktop |
| `db push` says migration exists | applied migration edited | restore the file, add a new migration |
| `42501` on a normal query | RLS policy or grant missing | check `pg_policies` and table grants |
| guest gets 401 after an hour | JWT expired | call `guest-session` refresh flow |
| Realtime events missing | table not in the publication | `alter publication supabase_realtime add table ...` |
| Edge Function 500 | missing secret | `supabase secrets list`, re-set |
| project paused | 7 days without activity | restore in the dashboard; use Pro for production |

## 9. Security checks before release

1. No `service_role` key in client code, site bundle or git history.
2. Every table has RLS and at least one negative test.
3. Guest tokens expire and cannot be refreshed after cleanup.
4. Attachment bucket is private; signed URLs are short-lived.
5. Push payloads contain no plaintext by default.
6. Site has CSP, no inline secrets, no third-party trackers.
