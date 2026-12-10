-- Cipher Talk 1.0.3 — приватность, автоудаление, сессии и аватары.
--
-- Что добавляет миграция:
--   1. Настройки приватности профиля (кто видит «в сети», последний визит,
--      кто может писать первым) и автоудаление сообщений.
--   2. `messages.expires_at` + триггер, который проставляет срок жизни
--      сообщения по настройке отправителя, и RLS-фильтр для истёкших строк.
--   3. `public.user_sessions` — список устройств с IP и временем входа.
--   4. Публичный bucket `avatars` для загрузки аватарок.
--
-- Все функции, меняющие чужие данные, остаются security definer и проверяют
-- auth.uid() внутри PostgreSQL. RLS — единственная граница доверия.

-- ---------------------------------------------------------------------------
-- 1. Приватность профиля
-- ---------------------------------------------------------------------------

alter table public.profiles
    add column if not exists online_visibility text not null default 'all',
    add column if not exists show_last_seen boolean not null default true,
    add column if not exists dm_policy text not null default 'all',
    add column if not exists auto_delete_hours integer not null default 0;

alter table public.profiles drop constraint if exists profiles_online_visibility_check;
alter table public.profiles add constraint profiles_online_visibility_check
    check (online_visibility in ('all', 'contacts', 'nobody'));

alter table public.profiles drop constraint if exists profiles_dm_policy_check;
alter table public.profiles add constraint profiles_dm_policy_check
    check (dm_policy in ('all', 'username'));

alter table public.profiles drop constraint if exists profiles_auto_delete_check;
alter table public.profiles add constraint profiles_auto_delete_check
    check (auto_delete_hours between 0 and 720);

comment on column public.profiles.online_visibility is
    'Кто видит статус «в сети»: all / contacts / nobody.';
comment on column public.profiles.show_last_seen is
    'Показывать ли собеседникам время последнего визита.';
comment on column public.profiles.dm_policy is
    'Кто может начать переписку: all / username.';
comment on column public.profiles.auto_delete_hours is
    'Автоудаление исходящих сообщений: 0 — выключено, иначе часы (до 720).';

-- ---------------------------------------------------------------------------
-- 2. Исчезающие сообщения
-- ---------------------------------------------------------------------------

alter table public.messages
    add column if not exists expires_at timestamptz;

create index if not exists messages_expires_idx
    on public.messages (expires_at) where expires_at is not null;

create or replace function private.messages_set_expiry()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    hours integer;
begin
    if new.expires_at is not null then
        return new;
    end if;

    select auto_delete_hours into hours
    from public.profiles
    where id = new.sender_id;

    if coalesce(hours, 0) > 0 then
        new.expires_at := now() + make_interval(hours => hours);
    end if;

    return new;
end;
$$;

drop trigger if exists messages_set_expiry on public.messages;
create trigger messages_set_expiry
    before insert on public.messages
    for each row execute function private.messages_set_expiry();

-- Истёкшие сообщения исчезают из выборок сразу, даже если физическая
-- очистка ещё не отработала. Это главная гарантия для клиентов.
drop policy if exists messages_select_member on public.messages;
create policy messages_select_member on public.messages
    for select to authenticated
    using (
        private.is_conversation_member(conversation_id)
        and (messages.expires_at is null or messages.expires_at > now())
        and exists (
            select 1
            from public.conversation_participants p
            where p.conversation_id = messages.conversation_id
              and p.user_id = (select auth.uid())
              and (p.cleared_at is null or messages.created_at > p.cleared_at)
        )
    );

-- Физическая очистка. Вызывается вручную или по расписанию pg_cron:
--   select cron.schedule('purge-messages', '0 * * * *',
--                        $$select public.purge_expired_messages()$$);
create or replace function public.purge_expired_messages()
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
    removed integer;
begin
    delete from public.messages
    where expires_at is not null and expires_at <= now();

    get diagnostics removed = row_count;
    return removed;
end;
$$;

comment on function public.purge_expired_messages() is
    'Удаляет просроченные исчезающие сообщения. Можно вызывать из pg_cron.';

revoke all on function public.purge_expired_messages() from public;
grant execute on function public.purge_expired_messages() to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 3. Активные сессии
-- ---------------------------------------------------------------------------

create table if not exists public.user_sessions (
    id           uuid primary key,
    user_id      uuid not null references public.profiles (id) on delete cascade,
    device_name  text not null default 'Устройство',
    platform     text not null default 'android',
    os_version   text,
    ip           text,
    created_at   timestamptz not null default now(),
    last_seen_at timestamptz not null default now(),
    revoked_at   timestamptz
);

create index if not exists user_sessions_user_idx
    on public.user_sessions (user_id, last_seen_at desc) where revoked_at is null;

alter table public.user_sessions enable row level security;

drop policy if exists user_sessions_select_own on public.user_sessions;
create policy user_sessions_select_own on public.user_sessions
    for select to authenticated
    using (user_id = (select auth.uid()));

-- Запись идёт только через RPC: так сервер сам подставляет IP и не даёт
-- подменить чужую сессию.
grant select on public.user_sessions to authenticated;
grant all on public.user_sessions to service_role;

create or replace function public.register_session(
    p_id uuid,
    p_device_name text default 'Устройство',
    p_platform text default 'android',
    p_os text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    v_name text;
    v_platform text;
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;
    if p_id is null then
        raise exception 'session id required' using errcode = '22023';
    end if;

    v_name := left(coalesce(nullif(btrim(p_device_name), ''), 'Устройство'), 80);
    v_platform := left(coalesce(nullif(btrim(p_platform), ''), 'android'), 24);

    insert into public.user_sessions (
        id, user_id, device_name, platform, os_version, ip, created_at, last_seen_at
    )
    values (
        p_id, actor, v_name, v_platform, nullif(btrim(p_os), ''),
        private.client_ip(), now(), now()
    )
    on conflict (id) do update
    set device_name = excluded.device_name,
        platform = excluded.platform,
        os_version = excluded.os_version,
        ip = coalesce(excluded.ip, public.user_sessions.ip),
        last_seen_at = now(),
        revoked_at = null
    where public.user_sessions.user_id = actor;

    return jsonb_build_object(
        'id', p_id,
        'device_name', v_name,
        'platform', v_platform,
        'os_version', nullif(btrim(p_os), ''),
        'ip', private.client_ip(),
        'last_seen_at', now()
    );
end;
$$;

revoke all on function public.register_session(uuid, text, text, text) from public;
grant execute on function public.register_session(uuid, text, text, text)
    to authenticated, service_role;

create or replace function public.touch_session(p_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    update public.user_sessions
    set last_seen_at = now(),
        ip = coalesce(private.client_ip(), ip)
    where id = p_id and user_id = actor and revoked_at is null;
end;
$$;

revoke all on function public.touch_session(uuid) from public;
grant execute on function public.touch_session(uuid) to authenticated, service_role;

create or replace function public.revoke_session(p_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    update public.user_sessions
    set revoked_at = now()
    where id = p_id and user_id = actor and revoked_at is null;

    insert into public.audit_logs (admin_id, action_type, metadata)
    values (actor, 'session_revoked', jsonb_build_object('session', p_id));
end;
$$;

revoke all on function public.revoke_session(uuid) from public;
grant execute on function public.revoke_session(uuid) to authenticated, service_role;

create or replace function public.revoke_other_sessions(p_keep uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    update public.user_sessions
    set revoked_at = now()
    where user_id = actor
      and revoked_at is null
      and (p_keep is null or id <> p_keep);

    insert into public.audit_logs (admin_id, action_type, metadata)
    values (actor, 'sessions_revoked_all', '{}'::jsonb);
end;
$$;

revoke all on function public.revoke_other_sessions(uuid) from public;
grant execute on function public.revoke_other_sessions(uuid) to authenticated, service_role;

create or replace function public.list_sessions()
returns table (
    id uuid,
    device_name text,
    platform text,
    os_version text,
    ip text,
    created_at timestamptz,
    last_seen_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
    select s.id, s.device_name, s.platform, s.os_version, s.ip,
           s.created_at, s.last_seen_at
    from public.user_sessions s
    where s.user_id = auth.uid()
      and s.revoked_at is null
      and s.last_seen_at > now() - interval '30 days'
    order by s.last_seen_at desc;
$$;

revoke all on function public.list_sessions() from public;
grant execute on function public.list_sessions() to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 4. Аватарки в Storage
-- ---------------------------------------------------------------------------

do $$
begin
    if to_regclass('storage.buckets') is null then
        return;
    end if;

    insert into storage.buckets (id, name, public)
    values ('avatars', 'avatars', true)
    on conflict (id) do update set public = true;

    execute 'drop policy if exists avatars_public_read on storage.objects';
    execute $sql$
        create policy avatars_public_read on storage.objects
        for select using (bucket_id = 'avatars')
    $sql$;

    execute 'drop policy if exists avatars_owner_insert on storage.objects';
    execute $sql$
        create policy avatars_owner_insert on storage.objects
        for insert to authenticated
        with check (
            bucket_id = 'avatars'
            and (storage.foldername(name))[1] = (select auth.uid())::text
        )
    $sql$;

    execute 'drop policy if exists avatars_owner_update on storage.objects';
    execute $sql$
        create policy avatars_owner_update on storage.objects
        for update to authenticated
        using (
            bucket_id = 'avatars'
            and (storage.foldername(name))[1] = (select auth.uid())::text
        )
        with check (
            bucket_id = 'avatars'
            and (storage.foldername(name))[1] = (select auth.uid())::text
        )
    $sql$;

    execute 'drop policy if exists avatars_owner_delete on storage.objects';
    execute $sql$
        create policy avatars_owner_delete on storage.objects
        for delete to authenticated
        using (
            bucket_id = 'avatars'
            and (storage.foldername(name))[1] = (select auth.uid())::text
        )
    $sql$;
end;
$$;

-- ---------------------------------------------------------------------------
-- 5. Проверки
-- ---------------------------------------------------------------------------

do $$
begin
    if to_regclass('public.user_sessions') is null then
        raise exception 'user_sessions was not created';
    end if;
    if not exists (
        select 1 from information_schema.columns
        where table_schema = 'public' and table_name = 'messages'
          and column_name = 'expires_at'
    ) then
        raise exception 'messages.expires_at was not created';
    end if;
end;
$$;
