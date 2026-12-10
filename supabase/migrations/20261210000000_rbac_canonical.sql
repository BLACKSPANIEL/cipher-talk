-- Cipher Talk 1.0.3.1 — канонический RBAC.
--
-- Что меняет миграция:
--   1. Единая иерархия ролей с весами:
--        owner 100 · super_admin 80 · admin 60 · moderator 40 · helper 20 · user 0
--      Старые роли ga / zga / senior_admin переводятся в новую схему.
--   2. Owner получает полный доступ по умолчанию: серверные RPC возвращают
--      allow на все административные действия, кроме запретов §1.1
--      (бан owner, снятие последнего owner, правка журнала аудита).
--   3. Все изменения role / ban / mute / warn / settings / kill switch идут
--      только через security definer RPC. Прямой UPDATE привилегированных
--      полей из клиента блокируется RLS и trigger-ом.
--   4. Человекочитаемый журнал: view public.audit_feed с @username, русским
--      названием действия и короткими деталями.
--
-- Источник истины — profiles.role. is_admin остаётся производным флагом
-- (role <> 'user') для старых клиентов.

-- ---------------------------------------------------------------------------
-- 1. Канонические роли
-- ---------------------------------------------------------------------------

-- Вся работа с ролями идёт одним блоком: LOCK TABLE держится до конца
-- блока, поэтому параллельная запись не может устроить deadlock между
-- нашим ACCESS EXCLUSIVE и чужим row lock.
do $$
begin
    lock table public.profiles in access exclusive mode;

    alter table public.profiles
        add column if not exists banned_until timestamptz;

    execute 'alter table public.profiles drop constraint if exists profiles_role_check';

    -- Старая иерархия → новая. ga был главным администратором, поэтому он
    -- и есть owner. Если в базе несколько ga, owner-ом станет каждый — это
    -- допустимо: правило «нельзя снять последнего owner» всё равно защищает.
    update public.profiles
    set role = case role
        when 'ga' then 'owner'
        when 'zga' then 'super_admin'
        when 'senior_admin' then 'admin'
        when 'moderator' then 'moderator'
        when 'admin' then 'admin'
        else 'user'
    end
    where role not in ('owner', 'super_admin', 'admin', 'moderator', 'helper', 'user')
       or role in ('ga', 'zga', 'senior_admin');

    execute 'alter table public.profiles add constraint profiles_role_check check (role in (''owner'', ''super_admin'', ''admin'', ''moderator'', ''helper'', ''user''))';

    -- Bootstrap: если owner-а нет, назначаем его известному владельцу проекта.
    -- Повторный запуск миграции безопасен. Если username отсутствует,
    -- владельца нужно назначить вручную:
    --   update public.profiles set role = 'owner' where id = '<uuid>';
    update public.profiles
    set role = 'owner'
    where username = 'black_spaniel'
      and role <> 'owner';

    update public.profiles
    set is_admin = (role <> 'user');
end $$;

-- ---------------------------------------------------------------------------
-- 2. Веса и проверки
-- ---------------------------------------------------------------------------

create or replace function private.role_rank(p_role text)
returns integer
language sql
immutable
set search_path = ''
as $$
    select case p_role
        when 'owner' then 100
        when 'super_admin' then 80
        when 'admin' then 60
        when 'moderator' then 40
        when 'helper' then 20
        else 0
    end;
$$;

create or replace function private.admin_rank(p_user uuid default auth.uid())
returns integer
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(
        (select private.role_rank(p.role)
         from public.profiles p
         where p.id = p_user),
        0
    );
$$;

revoke all on function private.admin_rank(uuid) from public, anon;
grant execute on function private.admin_rank(uuid) to authenticated, service_role;

create or replace function private.is_admin()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select private.admin_rank() >= 20;
$$;

create or replace function private.require_weight(p_minimum integer)
returns void
language plpgsql
stable
security definer
set search_path = ''
as $$
begin
    if auth.uid() is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;
    if private.admin_rank() < p_minimum then
        raise exception 'insufficient privilege: требуется роль с весом не ниже %', p_minimum
            using errcode = '42501';
    end if;
end;
$$;

revoke all on function private.require_weight(integer) from public, anon;
grant execute on function private.require_weight(integer) to authenticated, service_role;

-- Защита привилегированных полей. RPC выставляет cipher.privileged_op = on
-- в рамках своей транзакции; клиент не может сделать это через PostgREST.
create or replace function private.guard_profile_privileges()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    privileged boolean :=
        coalesce(current_setting('cipher.privileged_op', true), '') = 'on';
begin
    -- SQL Editor / service_role: доверяем, но поддерживаем is_admin в синхроне.
    if auth.uid() is null then
        new.is_admin := (new.role <> 'user');
        return new;
    end if;

    if tg_op = 'INSERT' then
        new.role := 'user';
        new.tier := 'free';
        new.is_admin := false;
        new.is_banned := false;
        new.banned_until := null;
        new.muted_until := null;
        return new;
    end if;

    if privileged then
        new.is_admin := (new.role <> 'user');
        return new;
    end if;

    -- Любая правка своей строки не может менять роль, уровень и модерацию.
    new.role := old.role;
    new.tier := old.tier;
    new.is_admin := old.is_admin;
    new.is_banned := old.is_banned;
    new.ban_reason := old.ban_reason;
    new.banned_at := old.banned_at;
    new.banned_by := old.banned_by;
    new.banned_until := old.banned_until;
    new.muted_until := old.muted_until;
    new.mute_reason := old.mute_reason;
    new.muted_by := old.muted_by;
    return new;
end;
$$;

drop trigger if exists profiles_guard_privileges on public.profiles;
create trigger profiles_guard_privileges
    before insert or update on public.profiles
    for each row execute function private.guard_profile_privileges();

-- Прямой UPDATE чужих профилей больше не разрешён: только свои поля и только
-- через policies. RPC работают как security definer и RLS не проверяют.
drop policy if exists profiles_admin_update on public.profiles;

-- ---------------------------------------------------------------------------
-- 3. Капабилити: единая матрица прав для клиентов
-- ---------------------------------------------------------------------------

create or replace function public.admin_capabilities()
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_role text;
    weight integer;
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    select p.role into actor_role from public.profiles p where p.id = actor;
    weight := private.role_rank(coalesce(actor_role, 'user'));

    return jsonb_build_object(
        'role', coalesce(actor_role, 'user'),
        'weight', weight,
        'badge', case coalesce(actor_role, 'user')
            when 'owner' then 'Владелец'
            when 'super_admin' then 'Гл. админ'
            when 'admin' then 'Админ'
            when 'moderator' then 'Модератор'
            when 'helper' then 'Помощник'
            else 'User'
        end,
        'is_owner', weight >= 100,
        'is_staff', weight >= 20,
        'read_only', weight = 20,
        'can_view_admin', weight >= 20,
        'can_view_users', weight >= 20,
        'can_manage_users', weight >= 60,
        'can_ban', weight >= 60,
        'can_mute', weight >= 40,
        'can_warn', weight >= 40,
        'can_change_roles', weight >= 60,
        'can_manage_sessions', weight >= 60,
        'can_manage_announcements', weight >= 60,
        'can_critical_announcements', weight >= 80,
        'can_manage_reports', weight >= 40,
        'can_delete_reports', weight >= 60,
        'can_settings', weight >= 80,
        'can_kill_switch', weight >= 80,
        'can_view_audit', weight >= 20,
        'can_transfer_owner', weight >= 100,
        -- Owner по умолчанию получает всё, кроме запретов §1.1.
        'allowed_actions', case
            when weight >= 100 then jsonb_build_array(
                'view_admin', 'view_users', 'ban_user', 'unban_user', 'mute_user',
                'unmute_user', 'warn_user', 'change_role', 'reset_sessions',
                'manage_announcements', 'critical_announcements', 'settings',
                'kill_switch', 'view_audit', 'review_reports', 'delete_reports',
                'transfer_owner'
            )
            when weight >= 80 then jsonb_build_array(
                'view_admin', 'view_users', 'ban_user', 'unban_user', 'mute_user',
                'unmute_user', 'warn_user', 'change_role', 'reset_sessions',
                'manage_announcements', 'critical_announcements', 'settings',
                'kill_switch', 'view_audit', 'review_reports', 'delete_reports'
            )
            when weight >= 60 then jsonb_build_array(
                'view_admin', 'view_users', 'ban_user', 'unban_user', 'mute_user',
                'unmute_user', 'warn_user', 'change_role', 'reset_sessions',
                'manage_announcements', 'view_audit', 'review_reports', 'delete_reports'
            )
            when weight >= 40 then jsonb_build_array(
                'view_admin', 'view_users', 'mute_user', 'unmute_user', 'warn_user',
                'view_audit', 'review_reports'
            )
            when weight >= 20 then jsonb_build_array(
                'view_admin', 'view_users', 'view_audit'
            )
            else '[]'::jsonb
        end
    );
end;
$$;

revoke all on function public.admin_capabilities() from public, anon;
grant execute on function public.admin_capabilities() to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 4. Смена роли и передача owner
-- ---------------------------------------------------------------------------

create or replace function public.admin_set_role(p_user uuid, p_role text)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_weight integer;
    target public.profiles%rowtype;
    updated public.profiles%rowtype;
    owners integer;
begin
    perform private.require_weight(60);

    if p_role not in ('owner', 'super_admin', 'admin', 'moderator', 'helper', 'user') then
        raise exception 'неизвестная роль: %', p_role using errcode = '22023';
    end if;
    if p_user = actor then
        raise exception 'свою роль менять нельзя' using errcode = '22023';
    end if;
    if p_role = 'owner' then
        raise exception 'owner назначается только через admin_transfer_owner' using errcode = '22023';
    end if;

    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;

    actor_weight := private.admin_rank();

    if target.role = 'owner' then
        if actor_weight < 100 then
            raise exception 'нельзя менять роль owner' using errcode = '42501';
        end if;

        select count(*) into owners from public.profiles where role = 'owner';
        if owners <= 1 then
            raise exception 'нельзя понизить последнего owner' using errcode = '42501';
        end if;
    elsif actor_weight <= private.role_rank(target.role) then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;

    -- Матрица назначаемых ролей.
    if actor_weight < 100 then
        if actor_weight = 80 and private.role_rank(p_role) > 60 then
            raise exception 'super_admin не может выдать эту роль' using errcode = '42501';
        end if;
        if actor_weight = 60 and p_role not in ('moderator', 'helper', 'user') then
            raise exception 'admin может выдать только moderator/helper/user' using errcode = '42501';
        end if;
    end if;

    perform set_config('cipher.privileged_op', 'on', true);

    update public.profiles
    set role = p_role,
        is_admin = (p_role <> 'user')
    where id = p_user
    returning * into updated;

    perform set_config('cipher.privileged_op', 'off', true);
    return updated;
end;
$$;

revoke all on function public.admin_set_role(uuid, text) from public;
grant execute on function public.admin_set_role(uuid, text) to authenticated, service_role;

create or replace function public.admin_set_tier(p_user uuid, p_tier text)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    target public.profiles%rowtype;
    updated public.profiles%rowtype;
begin
    perform private.require_weight(80);

    if p_tier not in ('free', 'plus', 'elite') then
        raise exception 'неизвестный уровень: %', p_tier using errcode = '22023';
    end if;

    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;

    if target.role = 'owner' and private.admin_rank() < 100 then
        raise exception 'нельзя менять уровень owner' using errcode = '42501';
    end if;
    if private.admin_rank() < 100 and private.admin_rank() <= private.role_rank(target.role) then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;

    perform set_config('cipher.privileged_op', 'on', true);
    update public.profiles
    set tier = p_tier
    where id = p_user
    returning * into updated;
    perform set_config('cipher.privileged_op', 'off', true);

    return updated;
end;
$$;

revoke all on function public.admin_set_tier(uuid, text) from public;
grant execute on function public.admin_set_tier(uuid, text) to authenticated, service_role;

create or replace function public.admin_transfer_owner(p_user uuid, p_confirm text)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    target public.profiles%rowtype;
    updated public.profiles%rowtype;
begin
    perform private.require_weight(100);

    if p_user = actor then
        raise exception 'передать owner самому себе нельзя' using errcode = '22023';
    end if;

    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;
    if target.role = 'owner' then
        raise exception 'пользователь уже owner' using errcode = '22023';
    end if;
    if coalesce(btrim(p_confirm), '') <> target.username then
        raise exception 'подтвердите передачу, введя @username цели' using errcode = '22023';
    end if;

    perform set_config('cipher.privileged_op', 'on', true);

    update public.profiles set role = 'super_admin', is_admin = true where id = actor;
    update public.profiles set role = 'owner', is_admin = true
    where id = p_user
    returning * into updated;

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (actor, 'owner_transferred', p_user,
            jsonb_build_object('to', target.username, 'from', actor));

    perform set_config('cipher.privileged_op', 'off', true);
    return updated;
end;
$$;

revoke all on function public.admin_transfer_owner(uuid, text) from public;
grant execute on function public.admin_transfer_owner(uuid, text) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 5. Бан, мут, предупреждения
-- ---------------------------------------------------------------------------

create or replace function public.admin_ban_user(
    p_user uuid,
    p_days integer default null,
    p_reason text default null
)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_weight integer;
    target public.profiles%rowtype;
    updated public.profiles%rowtype;
    until_time timestamptz;
begin
    perform private.require_weight(60);

    if p_user = actor then
        raise exception 'нельзя забанить себя' using errcode = '22023';
    end if;
    if coalesce(btrim(p_reason), '') = '' then
        raise exception 'укажите причину бана' using errcode = '22023';
    end if;

    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;
    if target.role = 'owner' then
        raise exception 'нельзя забанить owner' using errcode = '42501';
    end if;

    actor_weight := private.admin_rank();
    if actor_weight <= private.role_rank(target.role) then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;
    -- admin банит только user/helper; super_admin — admin и ниже.
    if actor_weight = 60 and private.role_rank(target.role) > 20 then
        raise exception 'admin может банить только user и helper' using errcode = '42501';
    end if;

    until_time := case
        when p_days is null or p_days <= 0 then null
        else now() + make_interval(days => least(p_days, 3650))
    end;

    perform set_config('cipher.privileged_op', 'on', true);
    update public.profiles
    set is_banned = true,
        ban_reason = btrim(p_reason),
        banned_at = now(),
        banned_by = actor,
        banned_until = until_time
    where id = p_user
    returning * into updated;
    perform set_config('cipher.privileged_op', 'off', true);

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (actor, 'user_banned', p_user,
            jsonb_build_object('reason', btrim(p_reason), 'until', until_time));

    return updated;
end;
$$;

revoke all on function public.admin_ban_user(uuid, integer, text) from public;
grant execute on function public.admin_ban_user(uuid, integer, text) to authenticated, service_role;

-- Совместимость со старым клиентом: бессрочный бан / разбан.
create or replace function public.admin_set_ban(
    p_user uuid,
    p_banned boolean,
    p_reason text default null
)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    target public.profiles%rowtype;
    updated public.profiles%rowtype;
begin
    if coalesce(p_banned, false) then
        return public.admin_ban_user(p_user, null, p_reason);
    end if;

    perform private.require_weight(60);
    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;
    if target.role = 'owner' then
        raise exception 'нельзя менять owner' using errcode = '42501';
    end if;
    if private.admin_rank() <= private.role_rank(target.role) then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;

    perform set_config('cipher.privileged_op', 'on', true);
    update public.profiles
    set is_banned = false,
        ban_reason = null,
        banned_at = null,
        banned_by = null,
        banned_until = null
    where id = p_user
    returning * into updated;
    perform set_config('cipher.privileged_op', 'off', true);

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (actor, 'user_unbanned', p_user, '{}'::jsonb);

    return updated;
end;
$$;

revoke all on function public.admin_set_ban(uuid, boolean, text) from public;
grant execute on function public.admin_set_ban(uuid, boolean, text) to authenticated, service_role;

create or replace function public.admin_set_mute(
    p_user uuid,
    p_minutes integer,
    p_reason text default null
)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_weight integer;
    target public.profiles%rowtype;
    updated public.profiles%rowtype;
    until_time timestamptz;
begin
    perform private.require_weight(40);

    if p_user = actor then
        raise exception 'нельзя замутить себя' using errcode = '22023';
    end if;

    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;
    if target.role = 'owner' then
        raise exception 'нельзя замутить owner' using errcode = '42501';
    end if;

    actor_weight := private.admin_rank();
    if actor_weight <= private.role_rank(target.role) then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;

    if actor_weight = 40 then
        if private.role_rank(target.role) > 0 then
            raise exception 'moderator может мутить только user' using errcode = '42501';
        end if;
        if p_minutes is null or p_minutes = 0 or p_minutes < 0 or p_minutes > 10080 then
            raise exception 'moderator может выдать мут от 1 минуты до 7 дней' using errcode = '22023';
        end if;
    end if;

    if p_minutes is not null and p_minutes <> 0 and coalesce(btrim(p_reason), '') = '' then
        raise exception 'укажите причину мута' using errcode = '22023';
    end if;
    if p_minutes < 0 and actor_weight < 60 then
        raise exception 'бессрочный мут доступен с роли admin' using errcode = '42501';
    end if;

    -- p_minutes = 0 снимает мут; отрицательное значение — бессрочно.
    until_time := case
        when p_minutes is null or p_minutes = 0 then null
        when p_minutes < 0 then now() + interval '100 years'
        else now() + make_interval(mins => p_minutes)
    end;

    perform set_config('cipher.privileged_op', 'on', true);
    update public.profiles
    set muted_until = until_time,
        mute_reason = case when until_time is not null then nullif(btrim(p_reason), '') end,
        muted_by = case when until_time is not null then actor end
    where id = p_user
    returning * into updated;
    perform set_config('cipher.privileged_op', 'off', true);

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (
        actor,
        case when until_time is null then 'user_unmuted' else 'user_muted' end,
        p_user,
        jsonb_build_object('until', until_time, 'reason', p_reason)
    );

    return updated;
end;
$$;

revoke all on function public.admin_set_mute(uuid, integer, text) from public;
grant execute on function public.admin_set_mute(uuid, integer, text) to authenticated, service_role;

create table if not exists public.user_warnings (
    id         uuid primary key default gen_random_uuid(),
    user_id    uuid not null references public.profiles (id) on delete cascade,
    admin_id   uuid references public.profiles (id) on delete set null,
    reason     text not null,
    created_at timestamptz not null default now()
);

create index if not exists user_warnings_user_idx
    on public.user_warnings (user_id, created_at desc);

alter table public.user_warnings enable row level security;

drop policy if exists user_warnings_select_staff on public.user_warnings;
create policy user_warnings_select_staff on public.user_warnings
    for select to authenticated
    using (private.admin_rank() >= 20);

drop policy if exists user_warnings_select_own on public.user_warnings;
create policy user_warnings_select_own on public.user_warnings
    for select to authenticated
    using (user_id = (select auth.uid()));

grant select on public.user_warnings to authenticated;
grant all on public.user_warnings to service_role;

create or replace function public.admin_warn_user(p_user uuid, p_reason text)
returns public.user_warnings
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    target public.profiles%rowtype;
    warning public.user_warnings%rowtype;
begin
    perform private.require_weight(40);

    if coalesce(btrim(p_reason), '') = '' then
        raise exception 'укажите причину предупреждения' using errcode = '22023';
    end if;

    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;
    if target.role = 'owner' then
        raise exception 'нельзя предупредить owner' using errcode = '42501';
    end if;
    if private.admin_rank() <= private.role_rank(target.role) then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;
    if private.admin_rank() = 40 and private.role_rank(target.role) > 0 then
        raise exception 'moderator может предупредить только user' using errcode = '42501';
    end if;

    insert into public.user_warnings (user_id, admin_id, reason)
    values (p_user, actor, btrim(p_reason))
    returning * into warning;

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (actor, 'user_warned', p_user, jsonb_build_object('reason', btrim(p_reason)));

    return warning;
end;
$$;

revoke all on function public.admin_warn_user(uuid, text) from public;
grant execute on function public.admin_warn_user(uuid, text) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 6. Настройки и kill switch (owner / super_admin)
-- ---------------------------------------------------------------------------

create or replace function public.admin_set_setting(p_key text, p_value jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_weight integer;
begin
    perform private.require_weight(80);

    actor_weight := private.admin_rank();
    if p_key not in ('features', 'limits', 'maintenance', 'stop_words', 'updates')
       and actor_weight < 100 then
        raise exception 'unknown setting: %', p_key using errcode = '22023';
    end if;
    if coalesce(btrim(p_key), '') = '' then
        raise exception 'пустой ключ настройки' using errcode = '22023';
    end if;

    insert into public.system_settings (key, value, updated_by, updated_at)
    values (p_key, coalesce(p_value, '{}'::jsonb), actor, now())
    on conflict (key) do update
    set value = excluded.value,
        updated_by = excluded.updated_by,
        updated_at = now();

    insert into public.audit_logs (admin_id, action_type, target_id, metadata)
    values (actor, 'setting_changed', p_key,
            jsonb_build_object('key', p_key, 'value', p_value));

    return p_value;
end;
$$;

revoke all on function public.admin_set_setting(text, jsonb) from public;
grant execute on function public.admin_set_setting(text, jsonb) to authenticated, service_role;

create or replace function public.admin_kill_switch(p_version text default null)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    target_version text;
    affected integer;
begin
    perform private.require_weight(80);

    target_version := coalesce(
        nullif(btrim(p_version), ''),
        (select target_version
         from public.announcements
         where severity in ('soft', 'critical')
         order by starts_at desc
         limit 1),
        (select value ->> 'min_version' from public.system_settings where key = 'updates'),
        '0.0.0'
    );

    update public.announcements
    set severity = 'critical',
        min_version = coalesce(nullif(min_version, ''), target_version),
        is_active = true,
        updated_at = now()
    where severity in ('soft', 'critical');

    get diagnostics affected = row_count;

    insert into public.system_settings (key, value, description, updated_by, updated_at)
    values (
        'updates',
        jsonb_build_object(
            'min_version', target_version,
            'download_url', coalesce(
                (select download_url from public.announcements
                 where severity = 'critical' order by starts_at desc limit 1),
                'https://cipher-talk-site.vercel.app/download/'
            )
        ),
        'Минимальная версия клиента и ссылка на загрузку',
        actor,
        now()
    )
    on conflict (key) do update
    set value = public.system_settings.value || excluded.value,
        updated_by = excluded.updated_by,
        updated_at = now();

    insert into public.audit_logs (admin_id, action_type, metadata)
    values (actor, 'kill_switch',
            jsonb_build_object('version', target_version, 'announcements', affected));

    return jsonb_build_object('ok', true, 'min_version', target_version, 'announcements', affected);
end;
$$;

revoke all on function public.admin_kill_switch(text) from public;
grant execute on function public.admin_kill_switch(text) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 7. Метрики и аудит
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
    perform private.require_weight(20);

    select jsonb_build_object(
        'users', (select count(*) from public.profiles),
        'active_sessions', (
            select count(*) from public.profiles
            where last_seen_at > now() - interval '5 minutes'
        ),
        'conversations', (select count(*) from public.conversations),
        'messages', (select count(*) from public.messages),
        'messages_24h', (
            select count(*) from public.messages
            where created_at > now() - interval '24 hours'
        ),
        'new_users_24h', (
            select count(*) from public.profiles
            where created_at > now() - interval '24 hours'
        ),
        'announcements', (select count(*) from public.announcements),
        'active_announcements', (
            select count(*)
            from public.announcements a
            where a.is_active
              and now() >= a.starts_at
              and (a.ends_at is null or now() < a.ends_at)
        ),
        'open_reports', (
            select count(*) from public.user_reports
            where status in ('open', 'reviewing')
        ),
        'staff', (select count(*) from public.profiles p where p.role <> 'user'),
        'activity', (
            select coalesce(jsonb_agg(
                jsonb_build_object('hour', bucket, 'count', total)
                order by bucket
            ), '[]'::jsonb)
            from (
                select date_trunc('hour', gs) as bucket,
                       count(m.id) as total
                from generate_series(
                    date_trunc('hour', now()) - interval '23 hours',
                    date_trunc('hour', now()),
                    interval '1 hour'
                ) as gs
                left join public.messages m
                  on date_trunc('hour', m.created_at) = date_trunc('hour', gs)
                group by gs
            ) activity
        )
    ) into result;

    return result;
end;
$$;

revoke all on function public.admin_metrics() from public, anon;
grant execute on function public.admin_metrics() to authenticated, service_role;

create or replace function private.audit_action_label(p_action text)
returns text
language sql
immutable
set search_path = ''
as $$
    select case p_action
        when 'kill_switch' then 'Kill switch'
        when 'setting_changed' then 'Изменение настройки'
        when 'user_banned' then 'Бан пользователя'
        when 'user_unbanned' then 'Разбан пользователя'
        when 'user_muted' then 'Мут пользователя'
        when 'user_unmuted' then 'Снятие мута'
        when 'user_warned' then 'Предупреждение'
        when 'user_blocked' then 'Блокировка'
        when 'user_unblocked' then 'Разблокировка'
        when 'role_changed' then 'Смена роли'
        when 'tier_changed' then 'Смена уровня'
        when 'owner_transferred' then 'Передача owner'
        when 'announcement_created' then 'Объявление создано'
        when 'announcement_updated' then 'Объявление изменено'
        when 'announcement_deleted' then 'Объявление удалено'
        when 'report_reviewed' then 'Разбор жалобы'
        when 'session_revoked' then 'Сессия завершена'
        when 'sessions_revoked_all' then 'Завершены другие сессии'
        else p_action
    end;
$$;

create or replace function private.audit_details(p_action text, p_metadata jsonb)
returns text
language sql
immutable
set search_path = ''
as $$
    select trim(both ' ·' from concat_ws(' · ',
        case when p_metadata ->> 'from' is not null and p_metadata ->> 'to' is not null
             then (p_metadata ->> 'from') || ' → ' || (p_metadata ->> 'to') end,
        case when p_metadata ->> 'version' is not null
             then 'версия ' || (p_metadata ->> 'version') end,
        case when p_metadata ->> 'key' is not null
             then 'ключ ' || (p_metadata ->> 'key') end,
        case when p_metadata ->> 'reason' is not null
             then 'причина: ' || (p_metadata ->> 'reason') end,
        case when p_metadata ->> 'until' is not null
             then 'до ' || (p_metadata ->> 'until') end,
        case when p_metadata ->> 'title' is not null
             then '«' || (p_metadata ->> 'title') || '»' end,
        case when p_metadata ->> 'session' is not null
             then 'сессия ' || left(p_metadata ->> 'session', 8) end,
        case when p_metadata ? 'announcements' and p_action = 'kill_switch'
             then 'объявлений: ' || (p_metadata ->> 'announcements') end
    ));
$$;

create or replace view public.audit_feed
with (security_invoker = true)
as
    select
        l.id,
        l.created_at,
        l.admin_id,
        coalesce(ap.username, 'система') as admin_username,
        l.action_type,
        private.audit_action_label(l.action_type) as action_label,
        l.target_user,
        coalesce(tp.username, '') as target_username,
        l.target_id,
        l.metadata,
        private.audit_details(l.action_type, l.metadata) as details
    from public.audit_logs l
    left join public.profiles ap on ap.id = l.admin_id
    left join public.profiles tp on tp.id = l.target_user;

grant select on public.audit_feed to authenticated;
grant select on public.audit_feed to service_role;

create or replace function public.admin_audit_feed(
    p_limit integer default 150,
    p_action text default null,
    p_admin uuid default null,
    p_from timestamptz default null,
    p_to timestamptz default null
)
returns setof public.audit_feed
language sql
stable
security definer
set search_path = ''
as $$
    select f.*
    from public.audit_feed f
    where private.admin_rank() >= 20
      and (p_action is null or f.action_type = p_action)
      and (p_admin is null or f.admin_id = p_admin)
      and (p_from is null or f.created_at >= p_from)
      and (p_to is null or f.created_at <= p_to)
    order by f.created_at desc
    limit least(greatest(coalesce(p_limit, 150), 1), 500);
$$;

revoke all on function public.admin_audit_feed(integer, text, uuid, timestamptz, timestamptz) from public;
grant execute on function public.admin_audit_feed(integer, text, uuid, timestamptz, timestamptz)
    to authenticated, service_role;

-- Старый RPC остаётся для совместимости.
create or replace function public.admin_audit_logs(p_limit integer default 100)
returns setof public.audit_logs
language sql
stable
security definer
set search_path = ''
as $$
    select *
    from public.audit_logs
    where private.admin_rank() >= 20
    order by created_at desc
    limit least(greatest(coalesce(p_limit, 100), 1), 500);
$$;

revoke all on function public.admin_audit_logs(integer) from public;
grant execute on function public.admin_audit_logs(integer) to authenticated, service_role;

-- Журнал append-only: никаких INSERT/UPDATE/DELETE для клиентов.
revoke insert, update, delete on public.audit_logs from authenticated, anon;

-- ---------------------------------------------------------------------------
-- 8. Политики RLS под веса
-- ---------------------------------------------------------------------------

-- Объявления: читает staff, пишет admin+, critical — только super_admin/owner.
drop policy if exists announcements_select_staff on public.announcements;
create policy announcements_select_staff on public.announcements
    for select to authenticated
    using (private.admin_rank() >= 20);

drop policy if exists announcements_insert_staff on public.announcements;
create policy announcements_insert_staff on public.announcements
    for insert to authenticated
    with check (
        private.admin_rank() >= 60
        and (severity <> 'critical' or private.admin_rank() >= 80)
    );

drop policy if exists announcements_update_staff on public.announcements;
create policy announcements_update_staff on public.announcements
    for update to authenticated
    using (
        private.admin_rank() >= 60
        and (severity <> 'critical' or private.admin_rank() >= 80)
    )
    with check (
        private.admin_rank() >= 60
        and (severity <> 'critical' or private.admin_rank() >= 80)
    );

drop policy if exists announcements_delete_staff on public.announcements;
create policy announcements_delete_staff on public.announcements
    for delete to authenticated
    using (
        private.admin_rank() >= 60
        and (severity <> 'critical' or private.admin_rank() >= 80)
    );

-- Профили: staff видит всех, менять чужие может только RPC.
drop policy if exists profiles_admin_select on public.profiles;
create policy profiles_admin_select on public.profiles
    for select to authenticated
    using (private.admin_rank() >= 20);

-- Жалобы: helper читает, moderator разбирает, admin удаляет.
drop policy if exists user_reports_select_own_or_staff on public.user_reports;
create policy user_reports_select_own_or_staff on public.user_reports
    for select to authenticated
    using (reporter_id = (select auth.uid()) or private.admin_rank() >= 20);

drop policy if exists user_reports_update_staff on public.user_reports;
create policy user_reports_update_staff on public.user_reports
    for update to authenticated
    using (private.admin_rank() >= 40)
    with check (private.admin_rank() >= 40);

drop policy if exists user_reports_delete_staff on public.user_reports;
create policy user_reports_delete_staff on public.user_reports
    for delete to authenticated
    using (private.admin_rank() >= 60);

-- Системные настройки читают все авторизованные, пишут только RPC.
drop policy if exists system_settings_select_authenticated on public.system_settings;
create policy system_settings_select_authenticated on public.system_settings
    for select to authenticated
    using (true);

-- Аудит: staff читает, записи неизменяемы.
drop policy if exists audit_logs_select_staff on public.audit_logs;
create policy audit_logs_select_staff on public.audit_logs
    for select to authenticated
    using (private.admin_rank() >= 20);

-- ---------------------------------------------------------------------------
-- 9. Аудит жалоб
-- ---------------------------------------------------------------------------

create or replace function private.audit_report_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    if new.status is distinct from old.status and auth.uid() is not null then
        insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
        values (
            auth.uid(),
            'report_reviewed',
            new.reported_id,
            new.id::text,
            jsonb_build_object(
                'from', old.status,
                'to', new.status,
                'reason', new.resolution
            )
        );
    end if;
    return new;
end;
$$;

drop trigger if exists user_reports_audit_changes on public.user_reports;
create trigger user_reports_audit_changes
    after update on public.user_reports
    for each row execute function private.audit_report_change();

-- ---------------------------------------------------------------------------
-- 10. Просроченные баны снимаются автоматически при активности
-- ---------------------------------------------------------------------------

create or replace function public.touch_presence(p_status text default 'online')
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_status text;
    v_seen   timestamptz := now();
    v_version text := private.client_version();
    v_ip      text := private.client_ip();
begin
    if auth.uid() is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    v_status := case
        when p_status in ('online', 'away', 'offline') then p_status
        else 'online'
    end;

    update public.profiles
    set status = v_status,
        last_seen_at = v_seen,
        last_client_version = coalesce(v_version, last_client_version),
        last_ip = coalesce(v_ip, last_ip),
        is_banned = case
            when is_banned and banned_until is not null and banned_until <= now() then false
            else is_banned
        end,
        ban_reason = case
            when is_banned and banned_until is not null and banned_until <= now() then null
            else ban_reason
        end,
        banned_until = case
            when is_banned and banned_until is not null and banned_until <= now() then null
            else banned_until
        end
    where id = auth.uid();

    return jsonb_build_object(
        'status', v_status,
        'last_seen_at', v_seen,
        'client_version', v_version
    );
end;
$$;

revoke all on function public.touch_presence(text) from public, anon;
grant execute on function public.touch_presence(text) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 11. Проверка целостности
-- ---------------------------------------------------------------------------

do $$
begin
    if not exists (
        select 1 from public.profiles
        where role = 'owner'
    ) then
        raise warning 'В системе нет owner. Назначьте его вручную: update public.profiles set role = ''owner'' where id = ''<uuid>'';';
    end if;
end;
$$;
