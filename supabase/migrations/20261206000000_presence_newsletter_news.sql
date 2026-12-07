-- Cipher Talk — присутствие, подписка на новости и публичные объявления.
--
-- Что добавляет миграция:
--   1. `profiles.last_seen_at` и RPC `touch_presence()` для честного онлайна.
--   2. Таблицу `newsletter_subscribers` и подписку при регистрации.
--   3. RPC `username_available()` — проверка username до создания auth-пользователя.
--   4. Стартовые публичные объявления, которые видят и старые клиенты.
--
-- Присутствие вычисляется по `last_seen_at`: клиент раз в минуту вызывает
-- `touch_presence()`, а списки показывают «В сети», только если отметка свежая.
-- Так пользователь не остаётся «онлайн» навсегда после закрытия приложения.

-- ---------------------------------------------------------------------------
-- 1. Присутствие
-- ---------------------------------------------------------------------------

alter table public.profiles
    add column if not exists last_seen_at timestamptz not null default now();

create index if not exists profiles_last_seen_idx
    on public.profiles (last_seen_at desc);

create or replace function public.touch_presence(p_status text default 'online')
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_status text;
    v_seen   timestamptz := now();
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
        last_seen_at = v_seen
    where id = auth.uid();

    return jsonb_build_object('status', v_status, 'last_seen_at', v_seen);
end;
$$;

comment on function public.touch_presence(text) is
    'Отмечает текущего пользователя в сети. Вызывается клиентами раз в минуту.';

revoke all on function public.touch_presence(text) from public, anon;
grant execute on function public.touch_presence(text) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 2. Подписка на рассылку
-- ---------------------------------------------------------------------------

create table if not exists public.newsletter_subscribers (
    id         uuid primary key default gen_random_uuid(),
    email      extensions.citext not null,
    user_id    uuid references public.profiles (id) on delete set null,
    source     text not null default 'registration'
        check (source in ('registration', 'site', 'settings', 'manual')),
    is_active  boolean not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint newsletter_email_check
        check (email ~* '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$')
);

create unique index if not exists newsletter_subscribers_email_key
    on public.newsletter_subscribers (email);

create index if not exists newsletter_subscribers_active_idx
    on public.newsletter_subscribers (is_active, created_at desc);

drop trigger if exists newsletter_set_updated_at on public.newsletter_subscribers;
create trigger newsletter_set_updated_at
    before update on public.newsletter_subscribers
    for each row execute function private.set_updated_at();

alter table public.newsletter_subscribers enable row level security;

-- Подписаться может любой: форма на сайте работает без входа.
drop policy if exists newsletter_insert_public on public.newsletter_subscribers;
create policy newsletter_insert_public on public.newsletter_subscribers
    for insert to anon, authenticated
    with check (is_active);

-- Читать и менять список может только персонал.
drop policy if exists newsletter_select_staff on public.newsletter_subscribers;
create policy newsletter_select_staff on public.newsletter_subscribers
    for select to authenticated
    using (private.admin_rank() >= 1);

drop policy if exists newsletter_update_staff on public.newsletter_subscribers;
create policy newsletter_update_staff on public.newsletter_subscribers
    for update to authenticated
    using (private.admin_rank() >= 2)
    with check (private.admin_rank() >= 2);

drop policy if exists newsletter_delete_staff on public.newsletter_subscribers;
create policy newsletter_delete_staff on public.newsletter_subscribers
    for delete to authenticated
    using (private.admin_rank() >= 2);

grant insert on public.newsletter_subscribers to anon, authenticated;
grant select, update, delete on public.newsletter_subscribers to authenticated;
grant all on public.newsletter_subscribers to service_role;

-- Управление собственной подпиской из настроек клиента.
create or replace function public.set_newsletter(p_subscribed boolean)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user  uuid := auth.uid();
    v_email text;
begin
    if v_user is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;

    v_email := lower(btrim(coalesce(auth.jwt() ->> 'email', '')));
    if v_email = '' then
        raise exception 'email missing' using errcode = '22023';
    end if;

    if p_subscribed then
        insert into public.newsletter_subscribers (email, user_id, source, is_active)
        values (v_email, v_user, 'settings', true)
        on conflict (email) do update
            set user_id = excluded.user_id,
                is_active = true,
                updated_at = now();
    else
        update public.newsletter_subscribers
        set is_active = false,
            updated_at = now()
        where user_id = v_user;
    end if;

    return p_subscribed;
end;
$$;

create or replace function public.newsletter_subscribed()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.newsletter_subscribers n
        where n.user_id = auth.uid()
          and n.is_active
    );
$$;

revoke all on function public.set_newsletter(boolean) from public, anon;
revoke all on function public.newsletter_subscribed() from public, anon;
grant execute on function public.set_newsletter(boolean) to authenticated, service_role;
grant execute on function public.newsletter_subscribed() to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 3. Проверка username до регистрации
-- ---------------------------------------------------------------------------

create or replace function public.username_available(p_username text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select case
        when lower(btrim(coalesce(p_username, ''))) !~ '^[a-z0-9_]{3,32}$' then false
        else not exists (
            select 1
            from public.profiles p
            where p.username = lower(btrim(p_username))
        )
    end;
$$;

comment on function public.username_available(text) is
    'Свободен ли username. Доступна без входа, чтобы регистрация не падала на RLS.';

revoke all on function public.username_available(text) from public;
grant execute on function public.username_available(text) to anon, authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 4. Регистрация: username из метаданных и подписка
-- ---------------------------------------------------------------------------

create or replace function private.handle_new_auth_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_display_name text;
    v_username     text;
    v_newsletter   boolean;
begin
    v_display_name := coalesce(
        nullif(new.raw_user_meta_data ->> 'display_name', ''),
        nullif(split_part(coalesce(new.email, ''), '@', 1), ''),
        'User'
    );

    -- Username приходит из метаданных регистрации. Если он занят или
    -- не проходит формат, профиль создаётся без username: клиент предложит
    -- свободный вариант после входа.
    v_username := lower(btrim(coalesce(new.raw_user_meta_data ->> 'username', '')));
    if v_username !~ '^[a-z0-9_]{3,32}$' then
        v_username := null;
    elsif exists (
        select 1 from public.profiles p where p.username = v_username
    ) then
        v_username := null;
    end if;

    insert into public.accounts (id, kind) values (new.id, 'user')
    on conflict (id) do nothing;

    insert into public.profiles (id, display_name, username, status, last_seen_at)
    values (new.id, left(v_display_name, 64), v_username, 'online', now())
    on conflict (id) do nothing;

    v_newsletter := coalesce(
        (new.raw_user_meta_data ->> 'newsletter')::boolean,
        false
    );

    if v_newsletter and new.email is not null then
        insert into public.newsletter_subscribers (email, user_id, source, is_active)
        values (lower(new.email), new.id, 'registration', true)
        on conflict (email) do update
            set user_id = excluded.user_id,
                is_active = true,
                updated_at = now();
    end if;

    return new;
end;
$$;

-- ---------------------------------------------------------------------------
-- 5. Стартовые объявления
-- ---------------------------------------------------------------------------
-- Фиксированные id не дают создать дубликат при повторном применении.

insert into public.announcements (
    id, title, body, kind, is_active, starts_at, ends_at
) values (
    'a1000000-0000-4000-8000-000000000001',
    'Cipher Talk 1.0.1 — обновление клиента',
    'Вышло обновление Windows-клиента: установщик с ярлыками, живые настройки, исправленная регистрация с подпиской на новости и честный статус «в сети». Скачайте новую версию в разделе «Загрузка» на сайте.',
    'update',
    true,
    now(),
    null
)
on conflict (id) do nothing;

insert into public.announcements (
    id, title, body, kind, is_active, starts_at, ends_at
) values (
    'a1000000-0000-4000-8000-000000000002',
    'Теперь у проекта есть новости',
    'Все объявления команды — обновления, технические работы и важные изменения — публикуются здесь и на сайте в разделе «Новости». Старые клиенты увидят объявление после входа.',
    'info',
    true,
    now(),
    null
)
on conflict (id) do nothing;

insert into public.announcements (
    id, title, body, kind, is_active, starts_at, ends_at
) values (
    'a1000000-0000-4000-8000-000000000003',
    'Жалобы на пользователей',
    'В чате появилась кнопка «Жалоба»: можно выбрать причину и оставить комментарий. Обращения попадают в раздел «Жалобы» панели администрирования, где команда проверяет их и отмечает решение.',
    'info',
    true,
    now(),
    null
)
on conflict (id) do nothing;
