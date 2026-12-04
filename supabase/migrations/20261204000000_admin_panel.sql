-- Cipher Talk — панель администрирования и сервисные объявления.
--
-- Что добавляет миграция:
--   1. Тариф `elite` и защиту полей tier/is_admin от правки обычными пользователями.
--   2. Хелпер private.is_admin() для RLS-политик.
--   3. Таблицу public.announcements (тех.работы, обновления, инциденты).
--   4. Функцию public.admin_metrics() со сводкой для панели.
--
-- Все write-операции доступны только администраторам (profiles.is_admin).
-- Чтение активных объявлений открыто anon и authenticated, чтобы баннер мог
-- показываться и на сайте, и в клиентах.

-- ---------------------------------------------------------------------------
-- 1. Профили: тариф elite и защита привилегированных полей
-- ---------------------------------------------------------------------------

alter table public.profiles
    drop constraint if exists profiles_tier_check,
    add constraint profiles_tier_check
        check (tier in ('free', 'plus', 'elite'));

-- ---------------------------------------------------------------------------
-- 2. Хелпер: является ли текущий пользователь администратором
-- ---------------------------------------------------------------------------

create schema if not exists private;

create or replace function private.is_admin()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(
        (select p.is_admin from public.profiles p where p.id = auth.uid()),
        false
    );
$$;

comment on function private.is_admin() is
    'True, если текущий auth.uid() помечен администратором в profiles.';

revoke all on function private.is_admin() from public, anon;
grant execute on function private.is_admin() to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 3. Защита tier/is_admin от изменения обычными пользователями
-- ---------------------------------------------------------------------------
-- Серверные операции (SQL Editor / service_role без auth.uid) не ограничиваем:
-- так происходит первичная выдача прав администратора.

create or replace function private.guard_profile_privileges()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    if auth.uid() is null then
        return new;
    end if;

    if private.is_admin() then
        return new;
    end if;

    if tg_op = 'INSERT' then
        new.tier := 'free';
        new.is_admin := false;
    else
        new.tier := old.tier;
        new.is_admin := old.is_admin;
    end if;

    return new;
end;
$$;

drop trigger if exists profiles_guard_privileges on public.profiles;

create trigger profiles_guard_privileges
    before insert or update on public.profiles
    for each row execute function private.guard_profile_privileges();

-- Администратор видит и редактирует любой профиль (роли, тариф).
drop policy if exists profiles_admin_select on public.profiles;

create policy profiles_admin_select on public.profiles
    for select to authenticated
    using (private.is_admin());

drop policy if exists profiles_admin_update on public.profiles;

create policy profiles_admin_update on public.profiles
    for update to authenticated
    using (private.is_admin())
    with check (private.is_admin());

-- ---------------------------------------------------------------------------
-- 4. Объявления
-- ---------------------------------------------------------------------------

create table if not exists public.announcements (
    id         uuid primary key default gen_random_uuid(),
    title      text not null check (char_length(btrim(title)) between 1 and 160),
    body       text not null check (char_length(btrim(body)) between 1 and 8000),
    kind       text not null default 'info'
        check (kind in ('info', 'maintenance', 'update', 'incident')),
    is_active  boolean not null default true,
    starts_at  timestamptz not null default now(),
    ends_at    timestamptz,
    created_by uuid references public.profiles (id) on delete set null
        default auth.uid(),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint announcements_window_check
        check (ends_at is null or ends_at > starts_at)
);

create index if not exists announcements_active_idx
    on public.announcements (is_active, starts_at desc, ends_at);

drop trigger if exists announcements_set_updated_at on public.announcements;

create trigger announcements_set_updated_at
    before update on public.announcements
    for each row execute function private.set_updated_at();

alter table public.announcements enable row level security;

drop policy if exists announcements_select_public on public.announcements;
create policy announcements_select_public on public.announcements
    for select to anon, authenticated
    using (
        is_active
        and now() >= starts_at
        and (ends_at is null or now() < ends_at)
    );

-- Администратор видит черновики и истёкшие записи.
drop policy if exists announcements_select_admin on public.announcements;
create policy announcements_select_admin on public.announcements
    for select to authenticated
    using (private.is_admin());

drop policy if exists announcements_insert_admin on public.announcements;
create policy announcements_insert_admin on public.announcements
    for insert to authenticated
    with check (private.is_admin());

drop policy if exists announcements_update_admin on public.announcements;
create policy announcements_update_admin on public.announcements
    for update to authenticated
    using (private.is_admin())
    with check (private.is_admin());

drop policy if exists announcements_delete_admin on public.announcements;
create policy announcements_delete_admin on public.announcements
    for delete to authenticated
    using (private.is_admin());

grant select on public.announcements to anon, authenticated;
grant insert, update, delete on public.announcements to authenticated;
grant all on public.announcements to service_role;

-- ---------------------------------------------------------------------------
-- 5. Метрики для панели
-- ---------------------------------------------------------------------------

create or replace function public.admin_metrics()
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    result jsonb;
begin
    if not private.is_admin() then
        raise exception 'admin only' using errcode = '42501';
    end if;

    select jsonb_build_object(
        'users', (select count(*) from public.profiles),
        'conversations', (select count(*) from public.conversations),
        'messages', (select count(*) from public.messages),
        'announcements', (select count(*) from public.announcements),
        'active_announcements', (
            select count(*)
            from public.announcements a
            where a.is_active
              and now() >= a.starts_at
              and (a.ends_at is null or now() < a.ends_at)
        )
    ) into result;

    return result;
end;
$$;

comment on function public.admin_metrics() is
    'Сводка для панели администрирования. Доступна только администраторам.';

revoke all on function public.admin_metrics() from public, anon;
grant execute on function public.admin_metrics() to authenticated, service_role;
