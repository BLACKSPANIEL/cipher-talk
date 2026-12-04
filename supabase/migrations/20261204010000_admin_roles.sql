-- Cipher Talk — иерархия административных ролей.
--
-- Роли:
--   ga            Главный администратор
--   zga           Заместитель главного администратора
--   senior_admin  Старший администратор
--   admin         Администратор
--   moderator     Модератор
--   user          Обычный пользователь
--
-- `profiles.role` — источник истины. `is_admin` остаётся совместимым флагом
-- (role <> 'user') для клиентов, которые ещё не знают о ролях. Изменять роли
-- может только персонал с достаточным рангом; иерархию проверяет trigger.

alter table public.profiles
    add column if not exists role text not null default 'user';

alter table public.profiles drop constraint if exists profiles_role_check;
alter table public.profiles add constraint profiles_role_check
    check (role in ('user', 'moderator', 'admin', 'senior_admin', 'zga', 'ga'));

-- Совместимость: все, у кого был is_admin, становятся администраторами.
update public.profiles
set role = 'admin'
where is_admin = true and role = 'user';

-- Первый главный администратор. Если профиля ещё нет, запрос просто не
-- сработает: назначьте роль вручную после регистрации.
update public.profiles
set role = 'ga'
where username = 'black_spaniel';

update public.profiles
set is_admin = (role <> 'user');

-- ---------------------------------------------------------------------------
-- Ранги
-- ---------------------------------------------------------------------------

create or replace function private.role_rank(p_role text)
returns integer
language sql
immutable
set search_path = ''
as $$
    select case p_role
        when 'ga' then 5
        when 'zga' then 4
        when 'senior_admin' then 3
        when 'admin' then 2
        when 'moderator' then 1
        else 0
    end;
$$;

comment on function private.role_rank(text) is
    'Числовой ранг административной роли: user 0 … ga 5.';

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

comment on function private.admin_rank(uuid) is
    'Ранг текущего (или указанного) пользователя в административной иерархии.';

revoke all on function private.admin_rank(uuid) from public, anon;
grant execute on function private.admin_rank(uuid) to authenticated, service_role;

create or replace function private.is_admin()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select private.admin_rank() >= 2;
$$;

-- ---------------------------------------------------------------------------
-- Защита ролей и тарифов
-- ---------------------------------------------------------------------------

create or replace function private.guard_profile_privileges()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor_rank  integer;
    target_rank integer;
    new_rank    integer;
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
        return new;
    end if;

    actor_rank := private.admin_rank();
    target_rank := private.admin_rank(old.id);
    new_rank := private.role_rank(new.role);

    -- Обычный пользователь и модератор не меняют привилегированные поля.
    if actor_rank < 2 then
        new.role := old.role;
        new.tier := old.tier;
        new.is_admin := old.is_admin;
        return new;
    end if;

    -- Себе роль и тариф не меняем: это защищает от самоповышения.
    if old.id = auth.uid() then
        new.role := old.role;
        new.tier := old.tier;
        new.is_admin := old.is_admin;
        return new;
    end if;

    -- ГА управляет всеми, кроме собственной строки (проверено выше).
    -- Остальные — только целями строго ниже своего ранга и не могут выдать
    -- роль своего ранга или выше.
    if actor_rank < 5 then
        if target_rank >= actor_rank then
            raise exception 'insufficient privilege: target role is not lower'
                using errcode = '42501';
        end if;
        if new_rank >= actor_rank then
            raise exception 'insufficient privilege: cannot grant this role'
                using errcode = '42501';
        end if;
    end if;

    new.is_admin := (new.role <> 'user');
    return new;
end;
$$;

-- Триггер уже существует с тем же именем; replace функции достаточно.
drop trigger if exists profiles_guard_privileges on public.profiles;
create trigger profiles_guard_privileges
    before insert or update on public.profiles
    for each row execute function private.guard_profile_privileges();

-- ---------------------------------------------------------------------------
-- RLS: объявления и профили
-- ---------------------------------------------------------------------------

drop policy if exists announcements_select_admin on public.announcements;
create policy announcements_select_staff on public.announcements
    for select to authenticated
    using (private.admin_rank() >= 1);

drop policy if exists announcements_insert_admin on public.announcements;
create policy announcements_insert_staff on public.announcements
    for insert to authenticated
    with check (private.admin_rank() >= 2);

drop policy if exists announcements_update_admin on public.announcements;
create policy announcements_update_staff on public.announcements
    for update to authenticated
    using (private.admin_rank() >= 2)
    with check (private.admin_rank() >= 2);

drop policy if exists announcements_delete_admin on public.announcements;
create policy announcements_delete_staff on public.announcements
    for delete to authenticated
    using (private.admin_rank() >= 2);

drop policy if exists profiles_admin_select on public.profiles;
create policy profiles_admin_select on public.profiles
    for select to authenticated
    using (private.admin_rank() >= 1);

drop policy if exists profiles_admin_update on public.profiles;
create policy profiles_admin_update on public.profiles
    for update to authenticated
    using (private.admin_rank() >= 2)
    with check (private.admin_rank() >= 2);

-- ---------------------------------------------------------------------------
-- Метрики: доступны всему персоналу, включая модераторов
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
    if private.admin_rank() < 1 then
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
        ),
        'staff', (select count(*) from public.profiles p where p.role <> 'user')
    ) into result;

    return result;
end;
$$;

comment on function public.admin_metrics() is
    'Сводка для панели администрирования. Доступна персоналу.';

revoke all on function public.admin_metrics() from public, anon;
grant execute on function public.admin_metrics() to authenticated, service_role;
