-- Cipher Talk — Stage 0 foundation.
--
-- Scope: accounts, profiles, devices, public device keys, one-time prekeys,
-- guest sessions, RLS, guest provisioning and cleanup helpers.
--
-- Design notes:
--   * `public.accounts` unifies registered users and guests. For registered
--     users `accounts.id = auth.uid()`; for guests it is the `sub` of a custom
--     JWT minted by the `guest-session` Edge Function.
--   * Private device metadata (push token, last seen) is separated from public
--     crypto material (`device_keys`), so "any authenticated user can read a
--     bundle" does not leak push tokens.
--   * One-time prekeys are readable only by their owner; the `fetch-bundle`
--     Edge Function consumes them atomically with the service role.
--   * Every table exposed through PostgREST has RLS enabled.

create extension if not exists pgcrypto with schema extensions;
create extension if not exists citext with schema extensions;

create schema if not exists private;
revoke all on schema private from public;

-- ---------------------------------------------------------------------------
-- Accounts
-- ---------------------------------------------------------------------------

create table public.accounts (
    id         uuid primary key,
    kind       text not null check (kind in ('user', 'guest')),
    created_at timestamptz not null default now()
);

comment on table public.accounts is
    'Identity root for registered users and guests. id = auth.uid() for users.';

create table public.profiles (
    id           uuid primary key references public.accounts (id) on delete cascade,
    display_name text not null check (char_length(btrim(display_name)) between 1 and 64),
    username     extensions.citext check (username ~ '^[a-z0-9_]{3,32}$'),
    avatar_path  text,
    locale       text not null default 'ru' check (locale in ('ru', 'en')),
    theme        text not null default 'system' check (theme in ('system', 'light', 'dark')),
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);

create unique index profiles_username_key
    on public.profiles (username) where username is not null;

create table public.devices (
    id           uuid primary key default gen_random_uuid(),
    user_id      uuid not null references public.accounts (id) on delete cascade,
    name         text not null check (char_length(btrim(name)) between 1 and 64),
    platform     text not null
                 check (platform in ('android', 'ios', 'windows', 'macos', 'linux', 'web')),
    push_token   text,
    push_enabled boolean not null default true,
    last_seen_at timestamptz,
    created_at   timestamptz not null default now(),
    revoked_at   timestamptz
);

create index devices_user_idx
    on public.devices (user_id) where revoked_at is null;

create table public.device_keys (
    device_id                uuid primary key references public.devices (id) on delete cascade,
    user_id                  uuid not null references public.accounts (id) on delete cascade,
    identity_key_public      bytea not null check (octet_length(identity_key_public) = 32),
    signing_key_public       bytea not null check (octet_length(signing_key_public) = 32),
    signed_prekey_id         integer not null,
    signed_prekey_public     bytea not null check (octet_length(signed_prekey_public) = 32),
    signed_prekey_signature  bytea not null check (octet_length(signed_prekey_signature) = 64),
    signed_prekey_created_at timestamptz not null default now(),
    updated_at               timestamptz not null default now()
);

create index device_keys_user_idx on public.device_keys (user_id);

comment on table public.device_keys is
    'Public crypto material. Readable by any authenticated user, writable only by the owner.';

create table public.one_time_prekeys (
    device_id  uuid not null references public.devices (id) on delete cascade,
    key_id     integer not null check (key_id > 0),
    public_key bytea not null check (octet_length(public_key) = 32),
    created_at timestamptz not null default now(),
    used_at    timestamptz,
    primary key (device_id, key_id)
);

create index one_time_prekeys_available_idx
    on public.one_time_prekeys (device_id) where used_at is null;

create table public.guest_sessions (
    id            uuid primary key references public.accounts (id) on delete cascade,
    device_id     uuid not null references public.devices (id) on delete cascade,
    cleanup_after timestamptz not null default now() + interval '30 days',
    last_seen_at  timestamptz not null default now(),
    created_at    timestamptz not null default now()
);

create index guest_sessions_cleanup_idx on public.guest_sessions (cleanup_after);

-- ---------------------------------------------------------------------------
-- Helper functions
-- ---------------------------------------------------------------------------

create or replace function private.set_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    new.updated_at := now();
    return new;
end;
$$;

create or replace function private.owns_device(p_device_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.devices d
        where d.id = p_device_id
          and d.user_id = auth.uid()
          and d.revoked_at is null
    );
$$;

create or replace function private.is_guest()
returns boolean
language sql
stable
set search_path = ''
as $$
    select coalesce((auth.jwt() ->> 'is_guest')::boolean, false);
$$;

comment on function private.is_guest() is
    'True when the current JWT was minted by the guest-session Edge Function.';

-- Creates an account, profile, device, device keys, prekeys and a guest
-- session atomically. Executed only by the service role from the
-- `guest-session` Edge Function.
create or replace function public.create_guest_session(
    p_display_name           text,
    p_device_name            text,
    p_platform               text,
    p_identity_key_public    bytea,
    p_signing_key_public     bytea,
    p_signed_prekey_id       integer,
    p_signed_prekey_public   bytea,
    p_signed_prekey_signature bytea,
    p_one_time_prekeys       jsonb
)
returns table (guest_id uuid, device_id uuid, cleanup_after timestamptz)
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_guest_id  uuid := gen_random_uuid();
    v_device_id uuid := gen_random_uuid();
    v_cleanup   timestamptz := now() + interval '30 days';
begin
    if p_display_name is null
       or char_length(btrim(p_display_name)) not between 1 and 64 then
        raise exception 'invalid display_name' using errcode = '22023';
    end if;
    if p_device_name is null
       or char_length(btrim(p_device_name)) not between 1 and 64 then
        raise exception 'invalid device_name' using errcode = '22023';
    end if;
    if p_platform not in ('android', 'ios', 'windows', 'macos', 'linux', 'web') then
        raise exception 'invalid platform' using errcode = '22023';
    end if;
    if octet_length(p_identity_key_public) <> 32
       or octet_length(p_signing_key_public) <> 32
       or octet_length(p_signed_prekey_public) <> 32
       or octet_length(p_signed_prekey_signature) <> 64 then
        raise exception 'invalid key length' using errcode = '22023';
    end if;
    if p_one_time_prekeys is null
       or jsonb_typeof(p_one_time_prekeys) <> 'array' then
        raise exception 'one_time_prekeys must be an array' using errcode = '22023';
    end if;
    if jsonb_array_length(p_one_time_prekeys) not between 1 and 100 then
        raise exception 'one_time_prekeys must contain 1..100 keys' using errcode = '22023';
    end if;
    if exists (
        select 1
        from jsonb_array_elements(p_one_time_prekeys) e
        where (e ->> 'key_id') is null
           or (e ->> 'key_id') !~ '^[1-9][0-9]{0,8}$'
           or (e ->> 'public_key') is null
           or left(e ->> 'public_key', 2) <> '\x'
           or length(e ->> 'public_key') <> 66
    ) then
        raise exception 'invalid one_time_prekeys' using errcode = '22023';
    end if;

    insert into public.accounts (id, kind) values (v_guest_id, 'guest');
    insert into public.profiles (id, display_name)
        values (v_guest_id, btrim(p_display_name));
    insert into public.devices (id, user_id, name, platform)
        values (v_device_id, v_guest_id, btrim(p_device_name), p_platform);
    insert into public.device_keys (
        device_id, user_id, identity_key_public, signing_key_public,
        signed_prekey_id, signed_prekey_public, signed_prekey_signature
    ) values (
        v_device_id, v_guest_id, p_identity_key_public, p_signing_key_public,
        p_signed_prekey_id, p_signed_prekey_public, p_signed_prekey_signature
    );
    insert into public.one_time_prekeys (device_id, key_id, public_key)
        select v_device_id,
               (e ->> 'key_id')::integer,
               decode(substr(e ->> 'public_key', 3), 'hex')
        from jsonb_array_elements(p_one_time_prekeys) e;
    insert into public.guest_sessions (id, device_id, cleanup_after)
        values (v_guest_id, v_device_id, v_cleanup);

    return query select v_guest_id, v_device_id, v_cleanup;
end;
$$;

-- Simple fixed-window limiter for the public guest endpoint.
create table private.guest_rate_limits (
    ip           inet not null,
    window_start timestamptz not null,
    requests     integer not null default 0,
    primary key (ip, window_start)
);

create or replace function public.consume_guest_rate_limit(
    p_ip    inet,
    p_limit integer default 10
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_window timestamptz := date_trunc('hour', now());
    v_count  integer;
begin
    if p_ip is null then
        return true;
    end if;
    insert into private.guest_rate_limits (ip, window_start, requests)
    values (p_ip, v_window, 1)
    on conflict (ip, window_start) do update
        set requests = private.guest_rate_limits.requests + 1
    returning requests into v_count;
    return v_count <= greatest(p_limit, 1);
end;
$$;

create or replace function private.cleanup_expired_guests()
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_count integer;
begin
    with expired as (
        delete from public.accounts a
        using public.guest_sessions g
        where a.id = g.id
          and a.kind = 'guest'
          and g.cleanup_after < now()
        returning a.id
    )
    select count(*) into v_count from expired;
    return v_count;
end;
$$;

-- ---------------------------------------------------------------------------
-- Registered-user provisioning
-- ---------------------------------------------------------------------------

create or replace function private.handle_new_auth_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_display_name text;
begin
    v_display_name := coalesce(
        nullif(new.raw_user_meta_data ->> 'display_name', ''),
        nullif(split_part(coalesce(new.email, ''), '@', 1), ''),
        'User'
    );

    insert into public.accounts (id, kind) values (new.id, 'user')
    on conflict (id) do nothing;
    insert into public.profiles (id, display_name)
    values (new.id, left(v_display_name, 64))
    on conflict (id) do nothing;
    return new;
end;
$$;

create or replace trigger on_auth_user_created
    after insert on auth.users
    for each row execute function private.handle_new_auth_user();

-- ---------------------------------------------------------------------------
-- Triggers
-- ---------------------------------------------------------------------------

create or replace trigger profiles_set_updated_at
    before update on public.profiles
    for each row execute function private.set_updated_at();

create or replace trigger device_keys_set_updated_at
    before update on public.device_keys
    for each row execute function private.set_updated_at();

-- ---------------------------------------------------------------------------
-- RLS
-- ---------------------------------------------------------------------------

alter table public.accounts enable row level security;
alter table public.profiles enable row level security;
alter table public.devices enable row level security;
alter table public.device_keys enable row level security;
alter table public.one_time_prekeys enable row level security;
alter table public.guest_sessions enable row level security;

create policy accounts_select_own on public.accounts
    for select to authenticated
    using (id = (select auth.uid()));

create policy profiles_select_own on public.profiles
    for select to authenticated
    using (id = (select auth.uid()));

create policy profiles_update_own on public.profiles
    for update to authenticated
    using (id = (select auth.uid()))
    with check (id = (select auth.uid()));

create policy devices_select_own on public.devices
    for select to authenticated
    using (user_id = (select auth.uid()));

create policy devices_insert_own on public.devices
    for insert to authenticated
    with check (user_id = (select auth.uid()));

create policy devices_update_own on public.devices
    for update to authenticated
    using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));

create policy devices_delete_own on public.devices
    for delete to authenticated
    using (user_id = (select auth.uid()));

-- Public crypto material: any authenticated user may read a bundle.
create policy device_keys_select_authenticated on public.device_keys
    for select to authenticated
    using (true);

create policy device_keys_insert_own on public.device_keys
    for insert to authenticated
    with check (user_id = (select auth.uid()) and private.owns_device(device_id));

create policy device_keys_update_own on public.device_keys
    for update to authenticated
    using (user_id = (select auth.uid()) and private.owns_device(device_id))
    with check (user_id = (select auth.uid()) and private.owns_device(device_id));

create policy device_keys_delete_own on public.device_keys
    for delete to authenticated
    using (user_id = (select auth.uid()) and private.owns_device(device_id));

-- One-time prekeys are private; the service role consumes them for a bundle.
create policy one_time_prekeys_select_own on public.one_time_prekeys
    for select to authenticated
    using (private.owns_device(device_id));

create policy one_time_prekeys_insert_own on public.one_time_prekeys
    for insert to authenticated
    with check (private.owns_device(device_id));

create policy one_time_prekeys_delete_own on public.one_time_prekeys
    for delete to authenticated
    using (private.owns_device(device_id));

create policy guest_sessions_select_own on public.guest_sessions
    for select to authenticated
    using (id = (select auth.uid()));

-- ---------------------------------------------------------------------------
-- Privileges
-- ---------------------------------------------------------------------------

grant usage on schema public to anon, authenticated, service_role;
grant usage on schema private to authenticated, service_role;
grant usage on schema extensions to anon, authenticated, service_role;

revoke all on public.accounts, public.profiles, public.devices,
    public.device_keys, public.one_time_prekeys, public.guest_sessions
    from anon;

grant select on public.accounts to authenticated;
grant select, update on public.profiles to authenticated;
grant select, insert, update, delete on public.devices to authenticated;
grant select, insert, update, delete on public.device_keys to authenticated;
grant select, insert, delete on public.one_time_prekeys to authenticated;
grant select on public.guest_sessions to authenticated;

grant all on public.accounts, public.profiles, public.devices,
    public.device_keys, public.one_time_prekeys, public.guest_sessions
    to service_role;

grant execute on function private.set_updated_at() to authenticated, service_role;
grant execute on function private.owns_device(uuid) to authenticated, service_role;
grant execute on function private.is_guest() to authenticated, service_role;

revoke all on function public.create_guest_session(
    text, text, text, bytea, bytea, integer, bytea, bytea, jsonb
) from public;
grant execute on function public.create_guest_session(
    text, text, text, bytea, bytea, integer, bytea, bytea, jsonb
) to service_role;

revoke all on function public.consume_guest_rate_limit(inet, integer) from public;
grant execute on function public.consume_guest_rate_limit(inet, integer) to service_role;

revoke all on function private.cleanup_expired_guests() from public;
grant execute on function private.cleanup_expired_guests() to service_role;

-- ---------------------------------------------------------------------------
-- Scheduled cleanup (Supabase provides pg_cron; local PostgreSQL may not).
-- ---------------------------------------------------------------------------

do $$
begin
    if exists (select 1 from pg_extension where extname = 'pg_cron') then
        execute $cron$
            select cron.schedule(
                'cleanup-expired-guests',
                '15 3 * * *',
                'select private.cleanup_expired_guests()'
            )
        $cron$;
    end if;
end;
$$;
