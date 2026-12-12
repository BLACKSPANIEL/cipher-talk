-- Cipher Talk 1.0.4 — пользовательские паки стикеров (UGC).
--
-- Что меняет миграция:
--   1. public.sticker_packs — паки с автором, видимостью и статусом проверки.
--   2. public.stickers получает pack_id, image_url, status и review_note.
--      Старые 8 официальных стикеров переезжают в официальный пак.
--   3. public.sticker_pack_subscriptions — чужие паки, добавленные себе.
--   4. public.sticker_notifications — уведомления автору об отклонении.
--   5. RLS: чужой UGC виден только после проверки; автор видит свои стикеры
--      любого статуса, модератор — очередь. Прямая запись закрыта, всё идёт
--      через security definer RPC с лимитами и аудитом.
--   6. Storage bucket `stickers`: официальные файлы в official/, пользователь
--      пишет только в user_<uuid>/.
--
-- Лимиты: не больше 5 активных паков на аккаунт, 20 стикеров в паке и
-- 5 новых стикеров за сутки. Аудит пишется в public.audit_logs.

-- ---------------------------------------------------------------------------
-- 1. Паки
-- ---------------------------------------------------------------------------

create table if not exists public.sticker_packs (
    id          uuid primary key default gen_random_uuid(),
    name        text not null,
    author_id   uuid references public.profiles (id) on delete cascade,
    is_official boolean not null default false,
    is_public   boolean not null default true,
    is_approved boolean not null default false,
    is_active   boolean not null default true,
    cover_url   text,
    created_at  timestamptz not null default now(),
    constraint sticker_packs_name_check
        check (char_length(btrim(name)) between 1 and 50),
    constraint sticker_packs_cover_check
        check (cover_url is null or char_length(cover_url) <= 500)
);

comment on table public.sticker_packs is
    'Паки стикеров: официальные и пользовательские (UGC). Новые пользовательские паки уходят на проверку.';

create index if not exists sticker_packs_author_idx
    on public.sticker_packs (author_id, created_at desc);

create index if not exists sticker_packs_public_idx
    on public.sticker_packs (is_public, is_approved, is_active)
    where is_public and is_approved and is_active;

alter table public.sticker_packs enable row level security;

-- ---------------------------------------------------------------------------
-- 2. Стикеры: новые колонки и перенос официального пака
-- ---------------------------------------------------------------------------

alter table public.stickers
    add column if not exists pack_id uuid references public.sticker_packs (id) on delete cascade;

alter table public.stickers
    add column if not exists image_url text;

alter table public.stickers
    add column if not exists status text not null default 'approved';

alter table public.stickers
    add column if not exists review_note text;

alter table public.stickers
    add column if not exists moderated_by uuid references public.profiles (id) on delete set null;

alter table public.stickers
    add column if not exists moderated_at timestamptz;

alter table public.stickers drop constraint if exists stickers_status_check;
alter table public.stickers add constraint stickers_status_check
    check (status in ('pending', 'approved', 'rejected'));

-- UGC-стикеры могут не иметь короткого code: он генерируется сервером.
alter table public.stickers alter column code drop not null;
alter table public.stickers alter column title drop not null;

create index if not exists stickers_pack_idx
    on public.stickers (pack_id, sort_order, created_at);

create index if not exists stickers_pending_idx
    on public.stickers (created_at)
    where status = 'pending';

-- Официальный пак фиксирован по id: клиенты могут ссылаться на него без поиска.
insert into public.sticker_packs (id, name, author_id, is_official, is_public, is_approved, is_active)
values ('00000000-0000-4000-8000-000000000001', 'Cipher Talk', null, true, true, true, true)
on conflict (id) do update
set is_official = true,
    is_public = true,
    is_approved = true,
    is_active = true;

do $$
declare
    official uuid := '00000000-0000-4000-8000-000000000001';
begin
    update public.stickers
    set pack_id = official,
        status = 'approved',
        image_url = coalesce(nullif(image_url, ''), 'official/' || code || '.svg')
    where pack_id is null
       or pack = 'cipher_official';
end $$;

alter table public.stickers alter column image_url set not null;

comment on column public.stickers.image_url is
    'URL картинки стикера. Официальные используют official/<code>.svg, UGC — public URL из bucket stickers.';

comment on column public.stickers.status is
    'pending — на модерации, approved — виден всем, rejected — виден только автору.';

-- ---------------------------------------------------------------------------
-- 3. Подписки на чужие паки и уведомления автору
-- ---------------------------------------------------------------------------

create table if not exists public.sticker_pack_subscriptions (
    user_id    uuid not null references public.profiles (id) on delete cascade,
    pack_id    uuid not null references public.sticker_packs (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, pack_id)
);

alter table public.sticker_pack_subscriptions enable row level security;

create table if not exists public.sticker_notifications (
    id         uuid primary key default gen_random_uuid(),
    user_id    uuid not null references public.profiles (id) on delete cascade,
    sticker_id uuid references public.stickers (id) on delete set null,
    pack_id    uuid references public.sticker_packs (id) on delete set null,
    kind       text not null default 'sticker_rejected',
    message    text not null,
    is_read    boolean not null default false,
    created_at timestamptz not null default now(),
    constraint sticker_notifications_kind_check
        check (kind in ('sticker_rejected', 'pack_rejected', 'pack_approved')),
    constraint sticker_notifications_message_check
        check (char_length(message) between 1 and 300)
);

create index if not exists sticker_notifications_user_idx
    on public.sticker_notifications (user_id, created_at desc);

alter table public.sticker_notifications enable row level security;

-- ---------------------------------------------------------------------------
-- 4. Помощники видимости
-- ---------------------------------------------------------------------------

create or replace function private.sticker_pack_owner(p_pack uuid)
returns uuid
language sql
stable
security definer
set search_path = ''
as $$
    select author_id from public.sticker_packs where id = p_pack;
$$;

revoke all on function private.sticker_pack_owner(uuid) from public, anon;
grant execute on function private.sticker_pack_owner(uuid) to authenticated, service_role;

create or replace function private.sticker_pack_visible(p_pack uuid, p_user uuid default auth.uid())
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.sticker_packs p
        where p.id = p_pack
          and (
              (p.is_active and p.is_official)
              or (p.is_active and p.is_public and p.is_approved)
              or p.author_id = p_user
              or private.admin_rank(p_user) >= 20
              or exists (
                  select 1
                  from public.sticker_pack_subscriptions s
                  where s.pack_id = p.id and s.user_id = p_user
              )
          )
    );
$$;

revoke all on function private.sticker_pack_visible(uuid, uuid) from public, anon;
grant execute on function private.sticker_pack_visible(uuid, uuid) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 5. RLS
-- ---------------------------------------------------------------------------

drop policy if exists sticker_packs_select_visible on public.sticker_packs;
create policy sticker_packs_select_visible on public.sticker_packs
    for select to authenticated
    using (private.sticker_pack_visible(id));

drop policy if exists sticker_packs_insert_own on public.sticker_packs;
create policy sticker_packs_insert_own on public.sticker_packs
    for insert to authenticated
    with check (
        author_id = auth.uid()
        and not is_official
        and not is_approved
    );

drop policy if exists sticker_packs_update_own on public.sticker_packs;
create policy sticker_packs_update_own on public.sticker_packs
    for update to authenticated
    using (author_id = auth.uid() or private.admin_rank() >= 40)
    with check (author_id = auth.uid() or private.admin_rank() >= 40);

drop policy if exists sticker_packs_delete_own on public.sticker_packs;
create policy sticker_packs_delete_own on public.sticker_packs
    for delete to authenticated
    using (author_id = auth.uid() or private.admin_rank() >= 40);

drop policy if exists stickers_select_visible on public.stickers;
create policy stickers_select_visible on public.stickers
    for select to authenticated
    using (
        private.sticker_pack_visible(pack_id)
        and (
            status = 'approved'
            or private.admin_rank() >= 20
            or private.sticker_pack_owner(pack_id) = auth.uid()
        )
    );

drop policy if exists stickers_insert_own_pack on public.stickers;
create policy stickers_insert_own_pack on public.stickers
    for insert to authenticated
    with check (
        private.sticker_pack_owner(pack_id) = auth.uid()
        and private.sticker_pack_visible(pack_id)
    );

drop policy if exists stickers_update_moderation on public.stickers;
create policy stickers_update_moderation on public.stickers
    for update to authenticated
    using (private.admin_rank() >= 40)
    with check (private.admin_rank() >= 40);

drop policy if exists stickers_delete_moderation on public.stickers;
create policy stickers_delete_moderation on public.stickers
    for delete to authenticated
    using (private.admin_rank() >= 40);

drop policy if exists sticker_pack_subscriptions_select_own on public.sticker_pack_subscriptions;
create policy sticker_pack_subscriptions_select_own on public.sticker_pack_subscriptions
    for select to authenticated
    using (user_id = auth.uid() or private.admin_rank() >= 40);

drop policy if exists sticker_pack_subscriptions_insert_own on public.sticker_pack_subscriptions;
create policy sticker_pack_subscriptions_insert_own on public.sticker_pack_subscriptions
    for insert to authenticated
    with check (user_id = auth.uid() and private.sticker_pack_visible(pack_id));

drop policy if exists sticker_pack_subscriptions_delete_own on public.sticker_pack_subscriptions;
create policy sticker_pack_subscriptions_delete_own on public.sticker_pack_subscriptions
    for delete to authenticated
    using (user_id = auth.uid());

drop policy if exists sticker_notifications_select_own on public.sticker_notifications;
create policy sticker_notifications_select_own on public.sticker_notifications
    for select to authenticated
    using (user_id = auth.uid() or private.admin_rank() >= 40);

drop policy if exists sticker_notifications_update_own on public.sticker_notifications;
create policy sticker_notifications_update_own on public.sticker_notifications
    for update to authenticated
    using (user_id = auth.uid())
    with check (user_id = auth.uid());

-- Прямая запись закрыта: клиент не должен обходить лимиты, статусы и аудит.
revoke insert, update, delete on public.sticker_packs from authenticated, anon;
revoke insert, update, delete on public.stickers from authenticated, anon;
revoke insert, update, delete on public.sticker_pack_subscriptions from authenticated, anon;
revoke insert, update, delete on public.sticker_notifications from authenticated, anon;

grant select on public.sticker_packs to authenticated, service_role;
grant select on public.stickers to authenticated, service_role;
grant select on public.sticker_pack_subscriptions to authenticated, service_role;
grant select on public.sticker_notifications to authenticated, service_role;
grant all on public.sticker_packs to service_role;
grant all on public.stickers to service_role;
grant all on public.sticker_pack_subscriptions to service_role;
grant all on public.sticker_notifications to service_role;

-- ---------------------------------------------------------------------------
-- 6. Представления для клиентов
-- ---------------------------------------------------------------------------

create or replace view public.sticker_pack_feed
with (security_invoker = true)
as
    select
        p.id,
        p.name,
        p.author_id,
        p.is_official,
        p.is_public,
        p.is_approved,
        p.is_active,
        p.cover_url,
        p.created_at,
        pr.username as author_username,
        (select count(*) from public.stickers s
          where s.pack_id = p.id and s.status = 'approved') as sticker_count,
        (select count(*) from public.stickers s
          where s.pack_id = p.id and s.status = 'pending') as pending_count,
        exists (
            select 1 from public.sticker_pack_subscriptions sub
            where sub.pack_id = p.id and sub.user_id = auth.uid()
        ) as is_subscribed
    from public.sticker_packs p
    left join public.profiles pr on pr.id = p.author_id;

grant select on public.sticker_pack_feed to authenticated, service_role;

create or replace view public.sticker_moderation_feed
with (security_invoker = true)
as
    select
        s.id,
        s.pack_id,
        s.code,
        s.title,
        s.image_url,
        s.status,
        s.review_note,
        s.created_at,
        p.name as pack_name,
        p.author_id,
        p.is_official,
        pr.username as author_username
    from public.stickers s
    join public.sticker_packs p on p.id = s.pack_id
    left join public.profiles pr on pr.id = p.author_id;

grant select on public.sticker_moderation_feed to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 7. RPC: паки и стикеры
-- ---------------------------------------------------------------------------

create or replace function public.create_user_sticker_pack(
    p_name text,
    p_cover_url text default null
)
returns public.sticker_packs
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    clean text := btrim(coalesce(p_name, ''));
    active_count integer;
    created public.sticker_packs%rowtype;
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    if char_length(clean) < 1 or char_length(clean) > 50 then
        raise exception 'Название пака: от 1 до 50 символов' using errcode = '22023';
    end if;

    if p_cover_url is not null and btrim(p_cover_url) <> '' then
        if char_length(p_cover_url) > 500
           or p_cover_url not like ('user_' || actor::text || '/%') then
            raise exception 'Обложка должна лежать в вашей папке' using errcode = '22023';
        end if;
    end if;

    select count(*) into active_count
    from public.sticker_packs
    where author_id = actor and is_active;

    if active_count >= 5 then
        raise exception 'Лимит: не больше 5 активных паков на аккаунт' using errcode = '22023';
    end if;

    insert into public.sticker_packs (name, author_id, cover_url)
    values (
        clean,
        actor,
        nullif(btrim(coalesce(p_cover_url, '')), '')
    )
    returning * into created;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'sticker_pack_created', actor, created.id::text,
            jsonb_build_object('name', clean));

    return created;
end;
$$;

revoke all on function public.create_user_sticker_pack(text, text) from public, anon;
grant execute on function public.create_user_sticker_pack(text, text) to authenticated, service_role;

create or replace function public.update_sticker_pack(
    p_pack uuid,
    p_name text default null,
    p_cover_url text default null,
    p_public boolean default null
)
returns public.sticker_packs
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_weight integer := private.admin_rank();
    pack public.sticker_packs%rowtype;
    clean text;
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    select * into pack from public.sticker_packs where id = p_pack for update;
    if not found then
        raise exception 'Пак не найден' using errcode = 'P0002';
    end if;
    if pack.author_id is distinct from actor and actor_weight < 40 then
        raise exception 'Менять пак может только автор или модератор' using errcode = '42501';
    end if;

    clean := coalesce(nullif(btrim(coalesce(p_name, '')), ''), pack.name);
    if char_length(clean) < 1 or char_length(clean) > 50 then
        raise exception 'Название пака: от 1 до 50 символов' using errcode = '22023';
    end if;

    if p_cover_url is not null and btrim(p_cover_url) <> '' then
        if char_length(p_cover_url) > 500 then
            raise exception 'Слишком длинная ссылка обложки' using errcode = '22023';
        end if;
        if actor_weight < 40
           and p_cover_url not like ('user_' || actor::text || '/%') then
            raise exception 'Обложка должна лежать в вашей папке' using errcode = '22023';
        end if;
    end if;

    update public.sticker_packs
    set name = clean,
        cover_url = case
            when p_cover_url is null then cover_url
            else nullif(btrim(p_cover_url), '')
        end,
        is_public = coalesce(p_public, is_public)
    where id = p_pack
    returning * into pack;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'sticker_pack_updated', pack.author_id, pack.id::text,
            jsonb_build_object('name', pack.name));

    return pack;
end;
$$;

revoke all on function public.update_sticker_pack(uuid, text, text, boolean) from public, anon;
grant execute on function public.update_sticker_pack(uuid, text, text, boolean)
    to authenticated, service_role;

create or replace function public.delete_sticker_pack(p_pack uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_weight integer := private.admin_rank();
    pack public.sticker_packs%rowtype;
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    select * into pack from public.sticker_packs where id = p_pack for update;
    if not found then
        raise exception 'Пак не найден' using errcode = 'P0002';
    end if;
    if pack.author_id is distinct from actor and actor_weight < 40 then
        raise exception 'Удалить пак может только автор или модератор' using errcode = '42501';
    end if;
    if pack.is_official and actor_weight < 80 then
        raise exception 'Официальный пак удаляет только владелец или гл. админ' using errcode = '42501';
    end if;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'sticker_pack_deleted', pack.author_id, pack.id::text,
            jsonb_build_object('name', pack.name, 'official', pack.is_official));

    delete from public.sticker_packs where id = p_pack;
end;
$$;

revoke all on function public.delete_sticker_pack(uuid) from public, anon;
grant execute on function public.delete_sticker_pack(uuid) to authenticated, service_role;

create or replace function public.add_sticker_to_pack(
    p_pack uuid,
    p_image_url text,
    p_title text default null
)
returns public.stickers
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_weight integer := private.admin_rank();
    pack public.sticker_packs%rowtype;
    total integer;
    today integer;
    clean_url text := btrim(coalesce(p_image_url, ''));
    clean_title text;
    new_code text;
    created public.stickers%rowtype;
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    select * into pack from public.sticker_packs where id = p_pack for update;
    if not found then
        raise exception 'Пак не найден' using errcode = 'P0002';
    end if;
    if not pack.is_active then
        raise exception 'Пак скрыт и недоступен для новых стикеров' using errcode = '22023';
    end if;
    if pack.author_id is distinct from actor and actor_weight < 60 then
        raise exception 'Добавлять стикеры может только владелец пака' using errcode = '42501';
    end if;

    if clean_url = '' or char_length(clean_url) > 500 then
        raise exception 'Некорректная ссылка на изображение' using errcode = '22023';
    end if;
    if not (
        clean_url like ('user_' || actor::text || '/%')
        or (actor_weight >= 60 and clean_url like 'official/%')
    ) then
        raise exception 'Файл должен лежать в вашей папке' using errcode = '42501';
    end if;

    select count(*) into total from public.stickers where pack_id = p_pack;
    if total >= 20 then
        raise exception 'Лимит: не больше 20 стикеров в паке' using errcode = '22023';
    end if;

    if pack.author_id is not null then
        select count(*) into today
        from public.stickers s
        join public.sticker_packs p on p.id = s.pack_id
        where p.author_id = actor
          and s.created_at > now() - interval '1 day';
        if today >= 5 then
            raise exception 'Лимит: не больше 5 новых стикеров в сутки' using errcode = '22023';
        end if;
    end if;

    clean_title := left(coalesce(nullif(btrim(coalesce(p_title, '')), ''), pack.name), 80);
    new_code := 'u_' || replace(substr(gen_random_uuid()::text, 1, 13), '-', '');

    insert into public.stickers (pack_id, code, title, image_url, status, sort_order)
    values (
        p_pack,
        new_code,
        clean_title,
        clean_url,
        case when actor_weight >= 40 then 'approved' else 'pending' end,
        coalesce((select max(sort_order) + 10 from public.stickers where pack_id = p_pack), 10)
    )
    returning * into created;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'sticker_submitted', pack.author_id, created.id::text,
            jsonb_build_object('pack', pack.name, 'status', created.status));

    return created;
end;
$$;

revoke all on function public.add_sticker_to_pack(uuid, text, text) from public, anon;
grant execute on function public.add_sticker_to_pack(uuid, text, text)
    to authenticated, service_role;

create or replace function public.moderate_sticker(
    p_sticker uuid,
    p_approve boolean,
    p_reason text default null
)
returns public.stickers
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    sticker public.stickers%rowtype;
    pack public.sticker_packs%rowtype;
    next_status text := case when p_approve then 'approved' else 'rejected' end;
    note text := nullif(btrim(coalesce(p_reason, '')), '');
begin
    perform private.require_weight(40);

    select * into sticker from public.stickers where id = p_sticker for update;
    if not found then
        raise exception 'Стикер не найден' using errcode = 'P0002';
    end if;

    select * into pack from public.sticker_packs where id = sticker.pack_id;

    update public.stickers
    set status = next_status,
        review_note = note,
        moderated_by = actor,
        moderated_at = now()
    where id = p_sticker
    returning * into sticker;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'sticker_moderated', pack.author_id, sticker.id::text,
            jsonb_build_object(
                'status', next_status,
                'pack', pack.name,
                'reason', note
            ));

    if not p_approve and pack.author_id is not null and pack.author_id <> actor then
        insert into public.sticker_notifications (user_id, sticker_id, pack_id, kind, message)
        values (
            pack.author_id,
            sticker.id,
            pack.id,
            'sticker_rejected',
            left('Стикер в паке «' || pack.name || '» отклонён'
                 || case when note is not null then ': ' || note else '.' end, 300)
        );
    end if;

    return sticker;
end;
$$;

revoke all on function public.moderate_sticker(uuid, boolean, text) from public, anon;
grant execute on function public.moderate_sticker(uuid, boolean, text)
    to authenticated, service_role;

create or replace function public.moderate_sticker_pack(
    p_pack uuid,
    p_approve boolean,
    p_reason text default null
)
returns public.sticker_packs
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    pack public.sticker_packs%rowtype;
    note text := nullif(btrim(coalesce(p_reason, '')), '');
    next_status text := case when p_approve then 'approved' else 'rejected' end;
begin
    perform private.require_weight(40);

    select * into pack from public.sticker_packs where id = p_pack for update;
    if not found then
        raise exception 'Пак не найден' using errcode = 'P0002';
    end if;
    if pack.is_official and not p_approve then
        raise exception 'Официальный пак нельзя отклонить' using errcode = '22023';
    end if;

    update public.sticker_packs
    set is_approved = p_approve
    where id = p_pack
    returning * into pack;

    update public.stickers
    set status = next_status,
        review_note = note,
        moderated_by = actor,
        moderated_at = now()
    where pack_id = p_pack
      and status <> next_status;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'sticker_pack_moderated', pack.author_id, pack.id::text,
            jsonb_build_object(
                'name', pack.name,
                'status', next_status,
                'reason', note
            ));

    if pack.author_id is not null and pack.author_id <> actor then
        insert into public.sticker_notifications (user_id, pack_id, kind, message)
        values (
            pack.author_id,
            pack.id,
            case when p_approve then 'pack_approved' else 'pack_rejected' end,
            left(case
                when p_approve then 'Пак «' || pack.name || '» одобрен и опубликован.'
                else 'Пак «' || pack.name || '» отклонён'
                     || case when note is not null then ': ' || note else '.' end
            end, 300)
        );
    end if;

    return pack;
end;
$$;

revoke all on function public.moderate_sticker_pack(uuid, boolean, text) from public, anon;
grant execute on function public.moderate_sticker_pack(uuid, boolean, text)
    to authenticated, service_role;

create or replace function public.set_sticker_pack_official(
    p_pack uuid,
    p_official boolean
)
returns public.sticker_packs
language plpgsql
security definer
set search_path = ''
as $$
declare
    pack public.sticker_packs%rowtype;
begin
    perform private.require_weight(60);

    update public.sticker_packs
    set is_official = p_official,
        is_approved = case when p_official then true else is_approved end,
        is_active = true,
        is_public = true
    where id = p_pack
    returning * into pack;

    if not found then
        raise exception 'Пак не найден' using errcode = 'P0002';
    end if;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (auth.uid(), 'sticker_pack_official', pack.author_id, pack.id::text,
            jsonb_build_object('name', pack.name, 'official', p_official));

    return pack;
end;
$$;

revoke all on function public.set_sticker_pack_official(uuid, boolean) from public, anon;
grant execute on function public.set_sticker_pack_official(uuid, boolean)
    to authenticated, service_role;

create or replace function public.set_sticker_pack_active(
    p_pack uuid,
    p_active boolean
)
returns public.sticker_packs
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    actor_weight integer := private.admin_rank();
    pack public.sticker_packs%rowtype;
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    select * into pack from public.sticker_packs where id = p_pack for update;
    if not found then
        raise exception 'Пак не найден' using errcode = 'P0002';
    end if;
    if pack.author_id is distinct from actor and actor_weight < 40 then
        raise exception 'Скрывать пак может только автор или модератор' using errcode = '42501';
    end if;
    if pack.is_official and actor_weight < 60 then
        raise exception 'Официальный пак скрывает админ или выше' using errcode = '42501';
    end if;

    update public.sticker_packs set is_active = p_active
    where id = p_pack
    returning * into pack;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'sticker_pack_hidden', pack.author_id, pack.id::text,
            jsonb_build_object('name', pack.name, 'active', p_active));

    return pack;
end;
$$;

revoke all on function public.set_sticker_pack_active(uuid, boolean) from public, anon;
grant execute on function public.set_sticker_pack_active(uuid, boolean)
    to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 8. RPC: подписки, шаринг и уведомления
-- ---------------------------------------------------------------------------

create or replace function public.subscribe_sticker_pack(p_pack uuid)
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
    if not private.sticker_pack_visible(p_pack, actor) then
        raise exception 'Пак недоступен' using errcode = '42501';
    end if;

    insert into public.sticker_pack_subscriptions (user_id, pack_id)
    values (actor, p_pack)
    on conflict (user_id, pack_id) do nothing;
end;
$$;

revoke all on function public.subscribe_sticker_pack(uuid) from public, anon;
grant execute on function public.subscribe_sticker_pack(uuid) to authenticated, service_role;

create or replace function public.unsubscribe_sticker_pack(p_pack uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if auth.uid() is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    delete from public.sticker_pack_subscriptions
    where user_id = auth.uid() and pack_id = p_pack;
end;
$$;

revoke all on function public.unsubscribe_sticker_pack(uuid) from public, anon;
grant execute on function public.unsubscribe_sticker_pack(uuid) to authenticated, service_role;

create or replace function public.share_sticker_pack(
    p_pack uuid,
    p_conversation uuid
)
returns public.messages
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    pack public.sticker_packs%rowtype;
    message public.messages%rowtype;
begin
    if actor is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    if not exists (
        select 1 from public.conversation_participants cp
        where cp.conversation_id = p_conversation and cp.user_id = actor
    ) then
        raise exception 'Вы не участник этого чата' using errcode = '42501';
    end if;

    select * into pack from public.sticker_packs where id = p_pack;
    if not found or not private.sticker_pack_visible(p_pack, actor) then
        raise exception 'Пак недоступен' using errcode = '42501';
    end if;

    insert into public.messages (conversation_id, sender_id, content)
    values (
        p_conversation,
        actor,
        'Пак стикеров «' || pack.name || '»' || E'\n\ncipher://sticker-pack/' || pack.id::text
    )
    returning * into message;

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (actor, 'sticker_pack_shared', pack.author_id, pack.id::text,
            jsonb_build_object('name', pack.name, 'conversation', p_conversation));

    return message;
end;
$$;

revoke all on function public.share_sticker_pack(uuid, uuid) from public, anon;
grant execute on function public.share_sticker_pack(uuid, uuid)
    to authenticated, service_role;

create or replace function public.admin_ban_sticker_author(
    p_sticker uuid,
    p_reason text default null
)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    pack public.sticker_packs%rowtype;
    updated public.profiles%rowtype;
    reason text := left(coalesce(nullif(btrim(coalesce(p_reason, '')), ''), 'Нарушение правил стикеров'), 200);
begin
    perform private.require_weight(60);

    select p.* into pack
    from public.stickers s
    join public.sticker_packs p on p.id = s.pack_id
    where s.id = p_sticker;

    if not found then
        raise exception 'Стикер не найден' using errcode = 'P0002';
    end if;
    if pack.author_id is null then
        raise exception 'У официального пака нет автора' using errcode = '22023';
    end if;

    updated := public.admin_set_ban(pack.author_id, true, reason);

    insert into public.audit_logs (admin_id, action_type, target_user, target_id, metadata)
    values (auth.uid(), 'sticker_author_banned', pack.author_id, pack.id::text,
            jsonb_build_object('name', pack.name, 'reason', reason));

    return updated;
end;
$$;

revoke all on function public.admin_ban_sticker_author(uuid, text) from public, anon;
grant execute on function public.admin_ban_sticker_author(uuid, text)
    to authenticated, service_role;

create or replace function public.mark_sticker_notifications_read()
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if auth.uid() is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    update public.sticker_notifications
    set is_read = true
    where user_id = auth.uid() and not is_read;
end;
$$;

revoke all on function public.mark_sticker_notifications_read() from public, anon;
grant execute on function public.mark_sticker_notifications_read()
    to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 9. Storage bucket `stickers`
-- ---------------------------------------------------------------------------

do $$
begin
    if to_regclass('storage.buckets') is null then
        return;
    end if;

    insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
    values ('stickers', 'stickers', true, 524288, array['image/webp'])
    on conflict (id) do update
    set public = true,
        file_size_limit = 524288,
        allowed_mime_types = array['image/webp'];

    execute 'drop policy if exists stickers_public_read on storage.objects';
    execute $sql$
        create policy stickers_public_read on storage.objects
        for select using (bucket_id = 'stickers')
    $sql$;

    execute 'drop policy if exists stickers_user_insert on storage.objects';
    execute $sql$
        create policy stickers_user_insert on storage.objects
        for insert to authenticated
        with check (
            bucket_id = 'stickers'
            and (
                (storage.foldername(name))[1] = 'user_' || (select auth.uid())::text
                or ((storage.foldername(name))[1] = 'official'
                    and private.admin_rank() >= 60)
            )
        )
    $sql$;

    execute 'drop policy if exists stickers_user_update on storage.objects';
    execute $sql$
        create policy stickers_user_update on storage.objects
        for update to authenticated
        using (
            bucket_id = 'stickers'
            and (
                (storage.foldername(name))[1] = 'user_' || (select auth.uid())::text
                or ((storage.foldername(name))[1] = 'official'
                    and private.admin_rank() >= 60)
            )
        )
    $sql$;

    execute 'drop policy if exists stickers_user_delete on storage.objects';
    execute $sql$
        create policy stickers_user_delete on storage.objects
        for delete to authenticated
        using (
            bucket_id = 'stickers'
            and (
                (storage.foldername(name))[1] = 'user_' || (select auth.uid())::text
                or ((storage.foldername(name))[1] = 'official'
                    and private.admin_rank() >= 60)
            )
        )
    $sql$;
end $$;

-- ---------------------------------------------------------------------------
-- 10. Человекочитаемый аудит
-- ---------------------------------------------------------------------------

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
        when 'sticker_pack_created' then 'Пак стикеров создан'
        when 'sticker_pack_updated' then 'Пак стикеров изменён'
        when 'sticker_pack_deleted' then 'Пак стикеров удалён'
        when 'sticker_submitted' then 'Стикер отправлен на проверку'
        when 'sticker_moderated' then 'Стикер проверен'
        when 'sticker_pack_moderated' then 'Пак проверен'
        when 'sticker_pack_official' then 'Официальный пак'
        when 'sticker_pack_hidden' then 'Видимость пака'
        when 'sticker_pack_shared' then 'Пак отправлен в чат'
        when 'sticker_author_banned' then 'Автор стикеров забанен'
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
        case when p_metadata ->> 'name' is not null
             then '«' || (p_metadata ->> 'name') || '»' end,
        case when p_metadata ->> 'pack' is not null
             then 'пак «' || (p_metadata ->> 'pack') || '»' end,
        case when p_metadata ->> 'status' is not null
             then 'статус ' || (p_metadata ->> 'status') end,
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
