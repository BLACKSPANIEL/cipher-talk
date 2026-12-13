-- Канонические и кастомные роли в одной таблице `public.roles`.
--
--_owner имеет вес 100, поэтому CHECK допускает 0..100 (в ТЗ указано 0..99 —
-- для owner сделано исключение). Старая таблица `custom_roles` остаётся для
-- обратной совместимости, но Admin Desktop работает с `roles`.

create table if not exists public.roles (
    id uuid primary key default gen_random_uuid(),
    name text not null unique check (char_length(btrim(name)) between 2 and 40),
    weight integer not null check (weight >= 0 and weight <= 100),
    color text not null default '#22c55e' check (color ~ '^#[0-9a-fA-F]{6}$'),
    permissions jsonb not null default '{}'::jsonb,
    is_system boolean not null default false,
    created_at timestamptz not null default now()
);

alter table public.roles enable row level security;

drop policy if exists roles_select_authenticated on public.roles;
create policy roles_select_authenticated on public.roles
for select to authenticated
using (true);

revoke insert, update, delete on public.roles from authenticated, anon;
grant select on public.roles to authenticated;

insert into public.roles (id, name, weight, color, permissions, is_system)
values
    ('10000000-0000-4000-8000-000000000001', 'owner', 100, '#f59e0b', '{
        "can_ban": true, "can_mute": true, "can_delete_messages": true,
        "can_moderate_stickers": true, "can_view_audit": true, "can_manage_tickets": true
    }'::jsonb, true),
    ('10000000-0000-4000-8000-000000000002', 'super_admin', 80, '#f97316', '{
        "can_ban": true, "can_mute": true, "can_delete_messages": true,
        "can_moderate_stickers": true, "can_view_audit": true, "can_manage_tickets": true
    }'::jsonb, true),
    ('10000000-0000-4000-8000-000000000003', 'admin', 60, '#22c55e', '{
        "can_ban": true, "can_mute": true, "can_delete_messages": true,
        "can_moderate_stickers": true, "can_view_audit": true, "can_manage_tickets": true
    }'::jsonb, true),
    ('10000000-0000-4000-8000-000000000004', 'moderator', 40, '#3b82f6', '{
        "can_ban": false, "can_mute": true, "can_delete_messages": true,
        "can_moderate_stickers": true, "can_view_audit": true, "can_manage_tickets": false
    }'::jsonb, true),
    ('10000000-0000-4000-8000-000000000005', 'helper', 20, '#a855f7', '{
        "can_ban": false, "can_mute": true, "can_delete_messages": false,
        "can_moderate_stickers": false, "can_view_audit": true, "can_manage_tickets": false
    }'::jsonb, true),
    ('10000000-0000-4000-8000-000000000006', 'user', 0, '#64748b', '{
        "can_ban": false, "can_mute": false, "can_delete_messages": false,
        "can_moderate_stickers": false, "can_view_audit": false, "can_manage_tickets": false
    }'::jsonb, true)
on conflict (name) do update
set weight = excluded.weight,
    color = excluded.color,
    permissions = excluded.permissions,
    is_system = true;

alter table public.profiles
    add column if not exists role_id uuid references public.roles (id) on delete set null;

update public.profiles p
set role_id = r.id
from public.roles r
where p.role_id is null and r.name = p.role and r.is_system;

create or replace function public.create_custom_role(
    p_name text,
    p_weight integer,
    p_color text,
    p_permissions jsonb
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    new_id uuid;
    clean_name text := btrim(p_name);
    clean_color text := coalesce(nullif(btrim(p_color), ''), '#22c55e');
    perms jsonb := coalesce(p_permissions, '{}'::jsonb);
begin
    if private.admin_rank() < 100 then
        raise exception 'Только Владелец может создавать роли' using errcode = '42501';
    end if;
    if clean_name is null or char_length(clean_name) not between 2 and 40 then
        raise exception 'Некорректное название роли' using errcode = '22023';
    end if;
    if p_weight is null or p_weight < 1 or p_weight > 99 then
        raise exception 'Вес кастомной роли должен быть от 1 до 99' using errcode = '22023';
    end if;
    if clean_color !~ '^#[0-9a-fA-F]{6}$' then
        raise exception 'Цвет должен быть в формате #RRGGBB' using errcode = '22023';
    end if;

    perms := jsonb_build_object(
        'can_ban', coalesce((perms ->> 'can_ban')::boolean, false),
        'can_mute', coalesce((perms ->> 'can_mute')::boolean, false),
        'can_delete_messages', coalesce((perms ->> 'can_delete_messages')::boolean, false),
        'can_moderate_stickers', coalesce((perms ->> 'can_moderate_stickers')::boolean, false),
        'can_view_audit', coalesce((perms ->> 'can_view_audit')::boolean, false),
        'can_manage_tickets', coalesce((perms ->> 'can_manage_tickets')::boolean, false)
    );

    insert into public.roles (name, weight, color, permissions, is_system)
    values (clean_name, p_weight, clean_color, perms, false)
    returning id into new_id;

    insert into public.audit_logs (admin_id, action_type, target_id, metadata)
    values (actor, 'role_created', new_id::text,
            jsonb_build_object('name', clean_name, 'weight', p_weight, 'permissions', perms));

    return new_id;
end;
$$;

revoke all on function public.create_custom_role(text, integer, text, jsonb) from public, anon;
grant execute on function public.create_custom_role(text, integer, text, jsonb) to authenticated, service_role;

create or replace function public.assign_user_role(p_user_id uuid, p_role_id uuid)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    target public.profiles%rowtype;
    assigned public.roles%rowtype;
begin
    if private.admin_rank() < 100 then
        raise exception 'Только Владелец может назначать роли' using errcode = '42501';
    end if;

    select * into target from public.profiles where id = p_user_id;
    if not found then
        raise exception 'Пользователь не найден' using errcode = 'P0002';
    end if;
    select * into assigned from public.roles where id = p_role_id;
    if not found then
        raise exception 'Роль не найдена' using errcode = 'P0002';
    end if;
    if assigned.weight >= 100 and p_user_id <> actor then
        raise exception 'Роль owner назначать запрещено' using errcode = '42501';
    end if;

    perform set_config('cipher.privileged_op', 'on', true);

    update public.profiles
    set role_id = p_role_id,
        role = case when assigned.is_system then assigned.name else target.role end
    where id = p_user_id
    returning * into target;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'role_assigned', p_user_id, p_role_id::text,
            jsonb_build_object('role', assigned.name, 'weight', assigned.weight));

    return target;
end;
$$;

revoke all on function public.assign_user_role(uuid, uuid) from public, anon;
grant execute on function public.assign_user_role(uuid, uuid) to authenticated, service_role;

-- Права текущего пользователя из roles.permissions — единый источник для
-- клиентов и админки (hasPermission в Svelte/Kotlin читает этот RPC).
create or replace function public.user_permissions()
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(
        (select r.permissions
         from public.profiles p
         join public.roles r on r.id = p.role_id
         where p.id = auth.uid()),
        (select r.permissions
         from public.profiles p
         join public.roles r on r.name = p.role
         where p.id = auth.uid()),
        '{}'::jsonb
    );
$$;

revoke all on function public.user_permissions() from public, anon;
grant execute on function public.user_permissions() to authenticated, service_role;
