-- Поддержка и кастомные роли (1.5.0).
--
-- Тикеты: пользователь видит только свои, staff (вес >= 20) — все через RPC.
-- Изменять статус/ответ может только вес >= 40; каждое действие пишется в аудит.
-- Кастомные роли создаёт и назначает только owner (вес 100).

create table if not exists public.support_tickets (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles (id) on delete cascade,
    subject text not null check (char_length(btrim(subject)) between 1 and 120),
    message text not null check (char_length(btrim(message)) between 1 and 8000),
    status text not null default 'open' check (status in ('open', 'in_progress', 'closed')),
    admin_reply text check (admin_reply is null or char_length(btrim(admin_reply)) <= 8000),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists support_tickets_user_idx
    on public.support_tickets (user_id, created_at desc);
create index if not exists support_tickets_status_idx
    on public.support_tickets (status, created_at desc);

alter table public.support_tickets enable row level security;

drop policy if exists support_tickets_select_own_or_staff on public.support_tickets;
create policy support_tickets_select_own_or_staff on public.support_tickets
for select to authenticated
using (auth.uid() = user_id or private.admin_rank() >= 20);

drop policy if exists support_tickets_insert_own on public.support_tickets;
create policy support_tickets_insert_own on public.support_tickets
for insert to authenticated
with check (auth.uid() = user_id and status = 'open' and admin_reply is null);

-- Прямые UPDATE/DELETE запрещены: только RPC с проверкой веса и аудитом.
revoke update, delete on public.support_tickets from authenticated, anon;
grant select, insert on public.support_tickets to authenticated;

create table if not exists public.support_ticket_notifications (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles (id) on delete cascade,
    ticket_id uuid not null references public.support_tickets (id) on delete cascade,
    message text not null,
    is_read boolean not null default false,
    created_at timestamptz not null default now()
);

create index if not exists support_ticket_notifications_user_idx
    on public.support_ticket_notifications (user_id, created_at desc);

alter table public.support_ticket_notifications enable row level security;

drop policy if exists support_ticket_notifications_own on public.support_ticket_notifications;
create policy support_ticket_notifications_own on public.support_ticket_notifications
for select to authenticated
using (auth.uid() = user_id);

revoke update, delete on public.support_ticket_notifications from authenticated, anon;
grant select on public.support_ticket_notifications to authenticated;

create or replace function public.my_support_tickets()
returns setof public.support_tickets
language sql
stable
security invoker
set search_path = ''
as $$
    select * from public.support_tickets
    where user_id = auth.uid()
    order by created_at desc;
$$;

revoke all on function public.my_support_tickets() from public, anon;
grant execute on function public.my_support_tickets() to authenticated, service_role;

create or replace function public.my_support_notifications()
returns table (
    id uuid,
    ticket_id uuid,
    subject text,
    message text,
    is_read boolean,
    created_at timestamptz
)
language sql
stable
security invoker
set search_path = ''
as $$
    select n.id, n.ticket_id, t.subject, n.message, n.is_read, n.created_at
    from public.support_ticket_notifications n
    join public.support_tickets t on t.id = n.ticket_id
    where n.user_id = auth.uid()
    order by n.created_at desc;
$$;

revoke all on function public.my_support_notifications() from public, anon;
grant execute on function public.my_support_notifications() to authenticated, service_role;

-- Staff-ленда тикетов с данными пользователя.
create or replace function public.admin_support_tickets(p_status text default null)
returns table (
    id uuid,
    user_id uuid,
    username text,
    display_name text,
    subject text,
    message text,
    status text,
    admin_reply text,
    created_at timestamptz,
    updated_at timestamptz
)
language plpgsql
stable
security definer
set search_path = ''
as $$
begin
    perform private.require_weight(20);

    if p_status is not null and p_status not in ('open', 'in_progress', 'closed') then
        raise exception 'unknown ticket status: %', p_status using errcode = '22023';
    end if;

    return query
    select t.id, t.user_id,
           coalesce(p.username, ''),
           coalesce(p.display_name, ''),
           t.subject, t.message, t.status, t.admin_reply, t.created_at, t.updated_at
    from public.support_tickets t
    left join public.profiles p on p.id = t.user_id
    where p_status is null or t.status = p_status
    order by
        case t.status when 'open' then 0 when 'in_progress' then 1 else 2 end,
        t.created_at desc;
end;
$$;

revoke all on function public.admin_support_tickets(text) from public, anon;
grant execute on function public.admin_support_tickets(text) to authenticated, service_role;

-- Изменение статуса и ответ админа. Ответ создаёт уведомление пользователю.
create or replace function public.admin_support_ticket_update(
    p_ticket_id uuid,
    p_status text default null,
    p_reply text default null
)
returns public.support_tickets
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    ticket public.support_tickets%rowtype;
    next_status text;
    clean_reply text;
begin
    perform private.require_weight(40);

    if p_status is not null and p_status not in ('open', 'in_progress', 'closed') then
        raise exception 'unknown ticket status: %', p_status using errcode = '22023';
    end if;
    if p_reply is not null and char_length(btrim(p_reply)) > 8000 then
        raise exception 'reply is too long' using errcode = '22023';
    end if;

    select * into ticket from public.support_tickets where id = p_ticket_id;
    if not found then
        raise exception 'ticket not found' using errcode = 'P0002';
    end if;

    next_status := coalesce(p_status, ticket.status);
    clean_reply := case
        when p_reply is null then ticket.admin_reply
        else nullif(btrim(p_reply), '')
    end;

    update public.support_tickets
    set status = next_status,
        admin_reply = clean_reply,
        updated_at = now()
    where id = p_ticket_id
    returning * into ticket;

    if p_reply is not null and nullif(btrim(p_reply), '') is not null then
        insert into public.support_ticket_notifications (user_id, ticket_id, message)
        values (
            ticket.user_id,
            ticket.id,
            'Ответ по обращению «' || ticket.subject || '»: ' || btrim(p_reply)
        );
    end if;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (
        actor,
        'support_ticket_updated',
        ticket.user_id,
        ticket.id::text,
        jsonb_build_object(
            'status', next_status,
            'replied', p_reply is not null and nullif(btrim(p_reply), '') is not null
        )
    );

    return ticket;
end;
$$;

revoke all on function public.admin_support_ticket_update(uuid, text, text) from public, anon;
grant execute on function public.admin_support_ticket_update(uuid, text, text) to authenticated, service_role;

-- Кастомные роли: только owner может создавать, назначать и удалять.
create table if not exists public.custom_roles (
    id uuid primary key default gen_random_uuid(),
    name text not null unique check (char_length(btrim(name)) between 2 and 40),
    weight integer not null check (weight between 0 and 99),
    color text not null default '#22c55e' check (color ~ '^#[0-9a-fA-F]{6}$'),
    permissions jsonb not null default '{
        "can_ban": false,
        "can_delete_messages": false,
        "can_create_stickers": false,
        "can_audit": false,
        "can_support": false
    }'::jsonb,
    created_by uuid references public.profiles (id) on delete set null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table public.custom_roles enable row level security;

drop policy if exists custom_roles_select_authenticated on public.custom_roles;
drop policy if exists custom_roles_select_staff on public.custom_roles;
create policy custom_roles_select_staff on public.custom_roles
for select to authenticated
using (private.admin_rank() >= 20);

revoke insert, update, delete on public.custom_roles from authenticated, anon;
grant select on public.custom_roles to authenticated;

alter table public.profiles
    add column if not exists custom_role_id uuid references public.custom_roles (id) on delete set null;

create or replace function public.admin_custom_roles()
returns setof public.custom_roles
language plpgsql
stable
security definer
set search_path = ''
as $$
begin
    perform private.require_weight(20);

    return query select * from public.custom_roles order by weight desc, name asc;
end;
$$;

revoke all on function public.admin_custom_roles() from public, anon;
grant execute on function public.admin_custom_roles() to authenticated, service_role;

create or replace function public.admin_create_custom_role(
    p_name text,
    p_weight integer,
    p_color text default '#22c55e',
    p_permissions jsonb default '{}'::jsonb
)
returns public.custom_roles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    clean_name text := btrim(p_name);
    clean_color text := coalesce(nullif(btrim(p_color), ''), '#22c55e');
    perms jsonb := coalesce(p_permissions, '{}'::jsonb);
    created public.custom_roles%rowtype;
begin
    if private.admin_rank() < 100 then
        raise exception 'only owner can create custom roles' using errcode = '42501';
    end if;
    if clean_name is null or char_length(clean_name) not between 2 and 40 then
        raise exception 'invalid role name' using errcode = '22023';
    end if;
    if p_weight is null or p_weight not between 0 and 99 then
        raise exception 'weight must be between 0 and 99' using errcode = '22023';
    end if;
    if clean_color !~ '^#[0-9a-fA-F]{6}$' then
        raise exception 'color must be a #RRGGBB hex value' using errcode = '22023';
    end if;

    perms := jsonb_build_object(
        'can_ban', coalesce((perms ->> 'can_ban')::boolean, false),
        'can_delete_messages', coalesce((perms ->> 'can_delete_messages')::boolean, false),
        'can_create_stickers', coalesce((perms ->> 'can_create_stickers')::boolean, false),
        'can_audit', coalesce((perms ->> 'can_audit')::boolean, false),
        'can_support', coalesce((perms ->> 'can_support')::boolean, false)
    );

    insert into public.custom_roles (name, weight, color, permissions, created_by)
    values (clean_name, p_weight, clean_color, perms, actor)
    returning * into created;

    insert into public.audit_logs (admin_id, action_type, target_id, metadata)
    values (actor, 'custom_role_created', created.id::text,
            jsonb_build_object('name', clean_name, 'weight', p_weight, 'permissions', perms));

    return created;
end;
$$;

revoke all on function public.admin_create_custom_role(text, integer, text, jsonb) from public, anon;
grant execute on function public.admin_create_custom_role(text, integer, text, jsonb) to authenticated, service_role;

create or replace function public.admin_assign_custom_role(p_user_id uuid, p_role_id uuid)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    target public.profiles%rowtype;
    assigned public.custom_roles%rowtype;
begin
    if private.admin_rank() < 100 then
        raise exception 'only owner can assign custom roles' using errcode = '42501';
    end if;

    select * into target from public.profiles where id = p_user_id;
    if not found then
        raise exception 'user not found' using errcode = 'P0002';
    end if;
    select * into assigned from public.custom_roles where id = p_role_id;
    if not found then
        raise exception 'role not found' using errcode = 'P0002';
    end if;
    if assigned.weight >= 100 then
        raise exception 'custom role weight must be below 100' using errcode = '22023';
    end if;
    if private.admin_rank(target.id) >= 100 then
        raise exception 'cannot change owner role' using errcode = '42501';
    end if;

    perform set_config('cipher.privileged_op', 'on', true);

    update public.profiles
    set custom_role_id = p_role_id
    where id = p_user_id
    returning * into target;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'custom_role_assigned', p_user_id, p_role_id::text,
            jsonb_build_object('role', assigned.name, 'weight', assigned.weight));

    return target;
end;
$$;

revoke all on function public.admin_assign_custom_role(uuid, uuid) from public, anon;
grant execute on function public.admin_assign_custom_role(uuid, uuid) to authenticated, service_role;

create or replace function public.admin_delete_custom_role(p_role_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    removed public.custom_roles%rowtype;
begin
    if private.admin_rank() < 100 then
        raise exception 'only owner can delete custom roles' using errcode = '42501';
    end if;

    select * into removed from public.custom_roles where id = p_role_id;
    if not found then
        raise exception 'role not found' using errcode = 'P0002';
    end if;

    delete from public.custom_roles where id = p_role_id;

    insert into public.audit_logs (admin_id, action_type, target_id, metadata)
    values (actor, 'custom_role_deleted', p_role_id::text,
            jsonb_build_object('name', removed.name, 'weight', removed.weight));
end;
$$;

revoke all on function public.admin_delete_custom_role(uuid) from public, anon;
grant execute on function public.admin_delete_custom_role(uuid) to authenticated, service_role;

grant execute on function private.admin_rank(uuid) to authenticated, service_role;
