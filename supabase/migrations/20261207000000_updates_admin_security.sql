-- Cipher Talk — принудительные обновления, модерация и системные настройки.
--
-- Что добавляет миграция:
--   1. Поля версии в announcements: soft/critical-обновления и kill switch.
--   2. public.system_settings — фича-флаги, лимиты, стоп-слова, тех. работы.
--   3. public.audit_logs + триггеры журнала действий администраторов.
--   4. Модерацию профилей: бан, мут, последняя версия клиента и IP.
--   5. public.check_version() — единая точка проверки обновлений для клиентов.
--   6. Серверную защиту сообщений: бан, мут, антиспам, стоп-слова и
--      минимальная версия клиента из заголовка X-Client-Version.
--
-- Все функции, меняющие привилегированные данные, проверяют ранг роли
-- внутри PostgreSQL. RLS и grants остаются единственной границей доверия.

-- ---------------------------------------------------------------------------
-- 1. Объявления: soft/critical-обновления
-- ---------------------------------------------------------------------------

alter table public.announcements
    add column if not exists severity text not null default 'news',
    add column if not exists target_version text,
    add column if not exists min_version text,
    add column if not exists download_url text,
    add column if not exists platform text not null default 'all';

-- Старые записи с kind = 'update' считаем мягкими обновлениями.
update public.announcements
set severity = 'soft',
    target_version = coalesce(target_version, '1.0.1'),
    min_version = coalesce(min_version, '0.0.0'),
    download_url = coalesce(download_url, 'https://cipher-talk-site.vercel.app/download/')
where kind = 'update' and severity = 'news';

alter table public.announcements drop constraint if exists announcements_severity_check;
alter table public.announcements add constraint announcements_severity_check
    check (severity in ('news', 'soft', 'critical'));

alter table public.announcements drop constraint if exists announcements_platform_check;
alter table public.announcements add constraint announcements_platform_check
    check (platform in ('all', 'windows', 'android', 'web'));

alter table public.announcements drop constraint if exists announcements_update_fields_check;
alter table public.announcements add constraint announcements_update_fields_check
    check (
        severity = 'news'
        or (target_version is not null and btrim(target_version) <> '')
    );

create index if not exists announcements_release_idx
    on public.announcements (severity, platform, is_active, starts_at desc);

-- ---------------------------------------------------------------------------
-- 2. Системные настройки
-- ---------------------------------------------------------------------------

create table if not exists public.system_settings (
    key         text primary key check (char_length(btrim(key)) between 1 and 80),
    value       jsonb not null default '{}'::jsonb,
    description text,
    updated_by  uuid references public.profiles (id) on delete set null,
    updated_at  timestamptz not null default now()
);

comment on table public.system_settings is
    'Фича-флаги, лимиты, стоп-слова и режим тех. работ. Читают все авторизованные, меняют только ГА и ЗГА через RPC.';

insert into public.system_settings (key, value, description) values
    ('features', '{"calls": false, "file_uploads": true, "registration": true}'::jsonb,
     'Фича-флаги клиентов'),
    ('limits', '{"max_file_mb": 25, "messages_per_minute": 30}'::jsonb,
     'Лимиты файлов и антиспама'),
    ('maintenance', '{"enabled": false, "message": ""}'::jsonb,
     'Режим технических работ'),
    ('stop_words', '{"words": []}'::jsonb,
     'Запрещённые слова для сообщений'),
    ('updates', '{"min_version": "0.0.0", "download_url": "https://cipher-talk-site.vercel.app/download/"}'::jsonb,
     'Минимальная версия клиента и ссылка на загрузку')
on conflict (key) do nothing;

create index if not exists system_settings_updated_idx
    on public.system_settings (updated_at desc);

alter table public.system_settings enable row level security;

drop policy if exists system_settings_select_authenticated on public.system_settings;
create policy system_settings_select_authenticated on public.system_settings
    for select to authenticated
    using (true);

-- Запись идёт только через public.admin_set_setting(), поэтому insert/update
-- политик нет: прямой PATCH из PostgREST будет отклонён.
grant select on public.system_settings to authenticated;
grant all on public.system_settings to service_role;

-- ---------------------------------------------------------------------------
-- 3. Аудит
-- ---------------------------------------------------------------------------

create table if not exists public.audit_logs (
    id          uuid primary key default gen_random_uuid(),
    admin_id    uuid references public.profiles (id) on delete set null,
    action_type text not null check (char_length(btrim(action_type)) between 1 and 80),
    target_user uuid references public.profiles (id) on delete set null,
    target_id   text,
    metadata    jsonb not null default '{}'::jsonb,
    created_at  timestamptz not null default now()
);

create index if not exists audit_logs_created_idx
    on public.audit_logs (created_at desc);

create index if not exists audit_logs_admin_idx
    on public.audit_logs (admin_id, created_at desc);

alter table public.audit_logs enable row level security;

drop policy if exists audit_logs_select_staff on public.audit_logs;
create policy audit_logs_select_staff on public.audit_logs
    for select to authenticated
    using (private.admin_rank() >= 1);

-- Журнал неизменяем: insert делает только security definer триггер.
grant select on public.audit_logs to authenticated;
grant all on public.audit_logs to service_role;

-- ---------------------------------------------------------------------------
-- 4. Профили: бан, мут, сведения о клиенте
-- ---------------------------------------------------------------------------

alter table public.profiles
    add column if not exists is_banned boolean not null default false,
    add column if not exists ban_reason text,
    add column if not exists banned_at timestamptz,
    add column if not exists banned_by uuid references public.profiles (id) on delete set null,
    add column if not exists muted_until timestamptz,
    add column if not exists mute_reason text,
    add column if not exists muted_by uuid references public.profiles (id) on delete set null,
    add column if not exists last_client_version text,
    add column if not exists last_ip text;

create index if not exists profiles_banned_idx
    on public.profiles (is_banned) where is_banned;

-- ---------------------------------------------------------------------------
-- 5. Версии и заголовки запроса
-- ---------------------------------------------------------------------------

create or replace function private.client_version()
returns text
language sql
stable
set search_path = ''
as $$
    select nullif(
        coalesce(nullif(current_setting('request.headers', true), ''), '{}')::jsonb
            ->> 'x-client-version',
        ''
    );
$$;

create or replace function private.client_ip()
returns text
language sql
stable
set search_path = ''
as $$
    select nullif(
        coalesce(nullif(current_setting('request.headers', true), ''), '{}')::jsonb
            ->> 'x-forwarded-for',
        ''
    );
$$;

create or replace function private.platform_header()
returns text
language sql
stable
set search_path = ''
as $$
    select lower(nullif(
        coalesce(nullif(current_setting('request.headers', true), ''), '{}')::jsonb
            ->> 'x-client-platform',
        ''
    ));
$$;

create or replace function private.version_cmp(p_left text, p_right text)
returns integer
language plpgsql
immutable
set search_path = ''
as $$
declare
    left_parts  text[] := string_to_array(coalesce(p_left, '0'), '.');
    right_parts text[] := string_to_array(coalesce(p_right, '0'), '.');
    a integer;
    b integer;
    i integer;
begin
    for i in 1..4 loop
        a := coalesce(
            nullif(regexp_replace(coalesce(left_parts[i], ''), '[^0-9]', '', 'g'), '')::integer,
            0
        );
        b := coalesce(
            nullif(regexp_replace(coalesce(right_parts[i], ''), '[^0-9]', '', 'g'), '')::integer,
            0
        );
        if a < b then
            return -1;
        end if;
        if a > b then
            return 1;
        end if;
    end loop;
    return 0;
end;
$$;

comment on function private.version_cmp(text, text) is
    'Сравнивает версии вида 1.0.10 и 1.0.9 по числовым частям.';

create or replace function private.version_max(p_left text, p_right text)
returns text
language sql
immutable
set search_path = ''
as $$
    select case
        when private.version_cmp(p_left, p_right) >= 0 then coalesce(p_left, '0.0.0')
        else coalesce(p_right, '0.0.0')
    end;
$$;

create or replace function private.minimum_client_version()
returns text
language sql
stable
security definer
set search_path = ''
as $$
    with configured as (
        select coalesce(value ->> 'min_version', '0.0.0') as version
        from public.system_settings
        where key = 'updates'
    ),
    critical as (
        select coalesce(max(a.min_version), '0.0.0') as version
        from public.announcements a
        where a.severity = 'critical'
          and a.is_active
          and now() >= a.starts_at
          and (a.ends_at is null or now() < a.ends_at)
    )
    select private.version_max(
        (select version from configured),
        (select version from critical)
    );
$$;

create or replace function private.assert_client_version()
returns void
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    min_version text := private.minimum_client_version();
    current_version text := coalesce(private.client_version(), '0.0.0');
begin
    -- 0.0.0 — предохранитель: пока минимальная версия не задана, старые
    -- клиенты без заголовка X-Client-Version продолжают работать.
    if min_version <> '0.0.0'
       and private.version_cmp(current_version, min_version) < 0 then
        -- PostgREST превращает код PT426 в HTTP 426 Upgrade Required.
        raise exception 'upgrade required: minimum client version %', min_version
            using errcode = 'PT426';
    end if;
end;
$$;

-- ---------------------------------------------------------------------------
-- 6. check_version(): публичная проверка обновлений
-- ---------------------------------------------------------------------------

create or replace function public.check_version(
    p_platform text default 'windows',
    p_current_version text default '0.0.0'
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    release      public.announcements%rowtype;
    configured   jsonb;
    min_version  text;
    latest       text;
    status       text;
    download_url text;
begin
    select *
    into release
    from public.announcements a
    where a.severity in ('soft', 'critical')
      and a.is_active
      and now() >= a.starts_at
      and (a.ends_at is null or now() < a.ends_at)
      and a.target_version is not null
      and (a.platform = 'all' or a.platform = lower(coalesce(p_platform, 'all')))
    order by a.starts_at desc
    limit 1;

    select value into configured
    from public.system_settings
    where key = 'updates';

    min_version := private.version_max(
        coalesce(configured ->> 'min_version', '0.0.0'),
        coalesce(release.min_version, '0.0.0')
    );

    -- Если критическое обновление активно, его минимальная версия уже
    -- поднята в private.minimum_client_version().
    min_version := private.version_max(min_version, private.minimum_client_version());

    latest := coalesce(release.target_version, p_current_version, '0.0.0');
    download_url := coalesce(
        release.download_url,
        configured ->> 'download_url',
        'https://cipher-talk-site.vercel.app/download/'
    );

    if private.version_cmp(coalesce(p_current_version, '0.0.0'), min_version) < 0
       or release.severity = 'critical' then
        status := 'critical';
    elsif private.version_cmp(coalesce(p_current_version, '0.0.0'), latest) < 0 then
        status := 'soft';
    else
        status := 'ok';
    end if;

    return jsonb_build_object(
        'status', status,
        'latest', latest,
        'min_version', min_version,
        'download_url', download_url,
        'notes', coalesce(release.body, ''),
        'title', coalesce(release.title, ''),
        'platform', lower(coalesce(p_platform, 'all')),
        'current_version', coalesce(p_current_version, '0.0.0'),
        'forced', status = 'critical',
        'checked_at', now()
    );
end;
$$;

comment on function public.check_version(text, text) is
    'Возвращает ok / soft / critical для платформы и текущей версии клиента.';

revoke all on function public.check_version(text, text) from public;
grant execute on function public.check_version(text, text) to anon, authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 7. Kill switch и системные настройки
-- ---------------------------------------------------------------------------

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
    if private.admin_rank() < 2 then
        raise exception 'admin only' using errcode = '42501';
    end if;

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
    values (
        actor,
        'kill_switch',
        jsonb_build_object('version', target_version, 'announcements', affected)
    );

    return jsonb_build_object('ok', true, 'min_version', target_version, 'announcements', affected);
end;
$$;

revoke all on function public.admin_kill_switch(text) from public;
grant execute on function public.admin_kill_switch(text) to authenticated, service_role;

create or replace function public.admin_set_setting(p_key text, p_value jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
begin
    if private.admin_rank() < 4 then
        raise exception 'га или зга only' using errcode = '42501';
    end if;

    if p_key not in ('features', 'limits', 'maintenance', 'stop_words', 'updates') then
        raise exception 'unknown setting: %', p_key using errcode = '22023';
    end if;

    insert into public.system_settings (key, value, updated_by, updated_at)
    values (p_key, coalesce(p_value, '{}'::jsonb), actor, now())
    on conflict (key) do update
    set value = excluded.value,
        updated_by = excluded.updated_by,
        updated_at = now();

    insert into public.audit_logs (admin_id, action_type, target_id, metadata)
    values (
        actor,
        'setting_changed',
        p_key,
        jsonb_build_object('key', p_key, 'value', p_value)
    );

    return p_value;
end;
$$;

revoke all on function public.admin_set_setting(text, jsonb) from public;
grant execute on function public.admin_set_setting(text, jsonb) to authenticated, service_role;

create or replace function public.admin_settings()
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(jsonb_object_agg(key, value), '{}'::jsonb)
    from public.system_settings;
$$;

revoke all on function public.admin_settings() from public;
grant execute on function public.admin_settings() to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 8. Бан и мут
-- ---------------------------------------------------------------------------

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
    if private.admin_rank() < 2 then
        raise exception 'admin only' using errcode = '42501';
    end if;
    if p_user = actor then
        raise exception 'нельзя забанить себя' using errcode = '22023';
    end if;

    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;
    if private.admin_rank() < 5
       and private.role_rank(target.role) >= private.admin_rank() then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;

    update public.profiles
    set is_banned = coalesce(p_banned, false),
        ban_reason = case when coalesce(p_banned, false) then nullif(btrim(p_reason), '') end,
        banned_at = case when coalesce(p_banned, false) then now() end,
        banned_by = case when coalesce(p_banned, false) then actor end
    where id = p_user
    returning * into updated;

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (
        actor,
        case when coalesce(p_banned, false) then 'user_banned' else 'user_unbanned' end,
        p_user,
        jsonb_build_object('reason', p_reason)
    );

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
    target public.profiles%rowtype;
    updated public.profiles%rowtype;
    until_time timestamptz;
begin
    if private.admin_rank() < 2 then
        raise exception 'admin only' using errcode = '42501';
    end if;
    if p_user = actor then
        raise exception 'нельзя замутить себя' using errcode = '22023';
    end if;

    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;
    if private.admin_rank() < 5
       and private.role_rank(target.role) >= private.admin_rank() then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;

    -- p_minutes = 0 снимает мут; отрицательное значение — бессрочно.
    until_time := case
        when p_minutes is null or p_minutes = 0 then null
        when p_minutes < 0 then now() + interval '100 years'
        else now() + make_interval(mins => p_minutes)
    end;

    update public.profiles
    set muted_until = until_time,
        mute_reason = case when until_time is not null then nullif(btrim(p_reason), '') end,
        muted_by = case when until_time is not null then actor end
    where id = p_user
    returning * into updated;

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

-- ---------------------------------------------------------------------------
-- 9. Серверная защита сообщений
-- ---------------------------------------------------------------------------

create or replace function private.guard_message_insert()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    sender public.profiles%rowtype;
    limits jsonb;
    words jsonb;
    rate integer;
    recent integer;
    word text;
begin
    -- service_role / SQL Editor: доверенная операция.
    if auth.uid() is null then
        return new;
    end if;

    select * into sender from public.profiles where id = new.sender_id;

    if coalesce(sender.is_banned, false) then
        raise exception 'account banned: %',
            coalesce(sender.ban_reason, 'обратитесь в поддержку')
            using errcode = '42501';
    end if;

    if sender.muted_until is not null and sender.muted_until > now() then
        raise exception 'account muted until %: %',
            sender.muted_until,
            coalesce(sender.mute_reason, 'отправка сообщений ограничена')
            using errcode = '42501';
    end if;

    perform private.assert_client_version();

    select value into limits from public.system_settings where key = 'limits';
    rate := coalesce((limits ->> 'messages_per_minute')::integer, 0);
    if rate > 0 then
        select count(*) into recent
        from public.messages
        where sender_id = new.sender_id
          and created_at > now() - interval '1 minute';
        if recent >= rate then
            raise exception 'too many messages: limit % per minute', rate
                using errcode = 'P0001';
        end if;
    end if;

    select value into words from public.system_settings where key = 'stop_words';
    if words is not null and jsonb_typeof(words -> 'words') = 'array' then
        for word in select jsonb_array_elements_text(words -> 'words') loop
            if btrim(word) <> '' and new.content ilike '%' || btrim(word) || '%' then
                raise exception 'message contains a forbidden word' using errcode = 'P0001';
            end if;
        end loop;
    end if;

    return new;
end;
$$;

drop trigger if exists messages_guard_insert on public.messages;
create trigger messages_guard_insert
    before insert on public.messages
    for each row execute function private.guard_message_insert();

-- ---------------------------------------------------------------------------
-- 10. Присутствие: версия и IP клиента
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
        last_ip = coalesce(v_ip, last_ip)
    where id = auth.uid();

    return jsonb_build_object(
        'status', v_status,
        'last_seen_at', v_seen,
        'client_version', v_version
    );
end;
$$;

comment on function public.touch_presence(text) is
    'Отмечает присутствие пользователя, сохраняя версию клиента и IP из заголовков запроса.';

revoke all on function public.touch_presence(text) from public, anon;
grant execute on function public.touch_presence(text) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 11. Журнал: профили, объявления, настройки
-- ---------------------------------------------------------------------------

create or replace function private.audit_profile_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
begin
    if actor is null then
        return new;
    end if;

    if new.role is distinct from old.role then
        insert into public.audit_logs (admin_id, action_type, target_user, metadata)
        values (actor, 'role_changed', new.id,
                jsonb_build_object('from', old.role, 'to', new.role));
    end if;

    if new.tier is distinct from old.tier then
        insert into public.audit_logs (admin_id, action_type, target_user, metadata)
        values (actor, 'tier_changed', new.id,
                jsonb_build_object('from', old.tier, 'to', new.tier));
    end if;

    return new;
end;
$$;

drop trigger if exists profiles_audit_changes on public.profiles;
create trigger profiles_audit_changes
    after update on public.profiles
    for each row execute function private.audit_profile_change();

create or replace function private.audit_announcement_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    payload jsonb;
begin
    if actor is null then
        if tg_op = 'DELETE' then
            return old;
        end if;
        return new;
    end if;

    payload := jsonb_build_object(
        'title', coalesce(new.title, old.title),
        'severity', coalesce(new.severity, old.severity),
        'target_version', coalesce(new.target_version, old.target_version)
    );

    insert into public.audit_logs (admin_id, action_type, target_id, metadata)
    values (
        actor,
        case tg_op
            when 'INSERT' then 'announcement_created'
            when 'UPDATE' then 'announcement_updated'
            else 'announcement_deleted'
        end,
        coalesce(new.id, old.id)::text,
        payload
    );

    if tg_op = 'DELETE' then
        return old;
    end if;
    return new;
end;
$$;

drop trigger if exists announcements_audit_changes on public.announcements;
create trigger announcements_audit_changes
    after insert or update or delete on public.announcements
    for each row execute function private.audit_announcement_change();

-- ---------------------------------------------------------------------------
-- 12. Метрики панели: активные сессии и активность за 24 часа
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

comment on function public.admin_metrics() is
    'Сводка панели: пользователи, активные сессии, сообщения, активность за 24 часа.';

revoke all on function public.admin_metrics() from public, anon;
grant execute on function public.admin_metrics() to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 13. Чтение журнала
-- ---------------------------------------------------------------------------

create or replace function public.admin_audit_logs(p_limit integer default 100)
returns setof public.audit_logs
language sql
stable
security definer
set search_path = ''
as $$
    select *
    from public.audit_logs
    where private.admin_rank() >= 1
    order by created_at desc
    limit least(greatest(coalesce(p_limit, 100), 1), 500);
$$;

revoke all on function public.admin_audit_logs(integer) from public;
grant execute on function public.admin_audit_logs(integer) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 14. Управление чатами и блокировки
-- ---------------------------------------------------------------------------

-- Отметка «история очищена»: старые сообщения перестают быть видны только
-- тому участнику, который очистил чат. Собеседник сохраняет свою историю.
alter table public.conversation_participants
    add column if not exists cleared_at timestamptz;

drop policy if exists messages_select_member on public.messages;
create policy messages_select_member on public.messages
    for select to authenticated
    using (
        private.is_conversation_member(conversation_id)
        and exists (
            select 1
            from public.conversation_participants p
            where p.conversation_id = messages.conversation_id
              and p.user_id = (select auth.uid())
              and (p.cleared_at is null or messages.created_at > p.cleared_at)
        )
    );

-- Чёрный список: блокировка действует на отправку сообщений мне.
create table if not exists public.blocked_users (
    blocker_id uuid not null references public.profiles (id) on delete cascade,
    blocked_id uuid not null references public.profiles (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (blocker_id, blocked_id),
    check (blocker_id <> blocked_id)
);

alter table public.blocked_users enable row level security;

drop policy if exists blocked_users_select_own on public.blocked_users;
create policy blocked_users_select_own on public.blocked_users
    for select to authenticated
    using (blocker_id = (select auth.uid()));

grant select on public.blocked_users to authenticated;
grant all on public.blocked_users to service_role;

create or replace function public.block_user(p_user uuid)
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
    if p_user = actor then
        raise exception 'нельзя заблокировать себя' using errcode = '22023';
    end if;

    insert into public.blocked_users (blocker_id, blocked_id)
    values (actor, p_user)
    on conflict do nothing;

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (actor, 'user_blocked', p_user, '{}'::jsonb);
end;
$$;

revoke all on function public.block_user(uuid) from public;
grant execute on function public.block_user(uuid) to authenticated, service_role;

create or replace function public.unblock_user(p_user uuid)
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

    delete from public.blocked_users
    where blocker_id = actor and blocked_id = p_user;

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (actor, 'user_unblocked', p_user, '{}'::jsonb);
end;
$$;

revoke all on function public.unblock_user(uuid) from public;
grant execute on function public.unblock_user(uuid) to authenticated, service_role;

-- Очистка истории для себя.
create or replace function public.clear_conversation(p_conversation uuid)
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

    update public.conversation_participants
    set cleared_at = now()
    where conversation_id = p_conversation and user_id = actor;

    if not found then
        raise exception 'conversation not found' using errcode = 'P0002';
    end if;
end;
$$;

revoke all on function public.clear_conversation(uuid) from public;
grant execute on function public.clear_conversation(uuid) to authenticated, service_role;

-- Удаление чата у себя: убираем только свою строку участника.
create or replace function public.leave_conversation(p_conversation uuid)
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

    delete from public.conversation_participants
    where conversation_id = p_conversation and user_id = actor;
end;
$$;

revoke all on function public.leave_conversation(uuid) from public;
grant execute on function public.leave_conversation(uuid) to authenticated, service_role;

-- Блокировка получателя: сообщение от заблокированного не сохраняется.
create or replace function private.guard_message_insert()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    sender public.profiles%rowtype;
    limits jsonb;
    words jsonb;
    rate integer;
    recent integer;
    word text;
begin
    -- service_role / SQL Editor: доверенная операция.
    if auth.uid() is null then
        return new;
    end if;

    select * into sender from public.profiles where id = new.sender_id;

    if coalesce(sender.is_banned, false) then
        raise exception 'account banned: %',
            coalesce(sender.ban_reason, 'обратитесь в поддержку')
            using errcode = '42501';
    end if;

    if sender.muted_until is not null and sender.muted_until > now() then
        raise exception 'account muted until %: %',
            sender.muted_until,
            coalesce(sender.mute_reason, 'отправка сообщений ограничена')
            using errcode = '42501';
    end if;

    perform private.assert_client_version();

    -- Получатель заблокировал отправителя: сообщение отклоняется.
    if exists (
        select 1
        from public.conversation_participants p
        join public.blocked_users b
          on b.blocker_id = p.user_id
         and b.blocked_id = new.sender_id
        where p.conversation_id = new.conversation_id
          and p.user_id <> new.sender_id
    ) then
        raise exception 'recipient blocked you' using errcode = '42501';
    end if;

    select value into limits from public.system_settings where key = 'limits';
    rate := coalesce((limits ->> 'messages_per_minute')::integer, 0);
    if rate > 0 then
        select count(*) into recent
        from public.messages
        where sender_id = new.sender_id
          and created_at > now() - interval '1 minute';
        if recent >= rate then
            raise exception 'too many messages: limit % per minute', rate
                using errcode = 'P0001';
        end if;
    end if;

    select value into words from public.system_settings where key = 'stop_words';
    if words is not null and jsonb_typeof(words -> 'words') = 'array' then
        for word in select jsonb_array_elements_text(words -> 'words') loop
            if btrim(word) <> '' and new.content ilike '%' || btrim(word) || '%' then
                raise exception 'message contains a forbidden word' using errcode = 'P0001';
            end if;
        end loop;
    end if;

    return new;
end;
$$;
