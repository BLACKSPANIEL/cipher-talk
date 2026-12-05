-- Local RLS assertions, used when Docker/Supabase CLI is unavailable.
-- Run via: pwsh tools/test-rls.ps1
--
-- These mirror supabase/tests/0001_rls.test.sql but use plain SQL so they can
-- run against a portable PostgreSQL with the local bootstrap.

\set ON_ERROR_STOP on
set search_path = public, extensions;

create or replace function pg_temp.assert_eq(
    p_actual  bigint,
    p_expected bigint,
    p_label   text
) returns void
language plpgsql
as $$
begin
    if p_actual is distinct from p_expected then
        raise exception 'ASSERT FAILED: % (expected %, got %)',
            p_label, p_expected, p_actual;
    end if;
    raise notice 'ok: %', p_label;
end;
$$;

-- ---------------------------------------------------------------------------
-- Fixtures (as the migration owner, RLS bypassed)
-- ---------------------------------------------------------------------------

insert into auth.users (id, email, raw_user_meta_data) values
    ('00000000-0000-0000-0000-0000000000a1', 'alice@example.com',
     '{"display_name":"Alice"}'),
    ('00000000-0000-0000-0000-0000000000b2', 'bob@example.com',
     '{"display_name":"Bob"}');

insert into public.accounts (id, kind) values
    ('00000000-0000-0000-0000-0000000000c3', 'guest');
insert into public.profiles (id, display_name) values
    ('00000000-0000-0000-0000-0000000000c3', 'Guest');

insert into public.devices (id, user_id, name, platform) values
    ('00000000-0000-0000-0000-0000000000d1',
     '00000000-0000-0000-0000-0000000000a1', 'Alice phone', 'android'),
    ('00000000-0000-0000-0000-0000000000d2',
     '00000000-0000-0000-0000-0000000000b2', 'Bob phone', 'android'),
    ('00000000-0000-0000-0000-0000000000d3',
     '00000000-0000-0000-0000-0000000000c3', 'Guest phone', 'android');

insert into public.device_keys (
    device_id, user_id, identity_key_public, signing_key_public,
    signed_prekey_id, signed_prekey_public, signed_prekey_signature
) values
    ('00000000-0000-0000-0000-0000000000d1',
     '00000000-0000-0000-0000-0000000000a1',
     decode(repeat('11', 32), 'hex'), decode(repeat('12', 32), 'hex'),
     1, decode(repeat('13', 32), 'hex'), decode(repeat('14', 64), 'hex')),
    ('00000000-0000-0000-0000-0000000000d2',
     '00000000-0000-0000-0000-0000000000b2',
     decode(repeat('21', 32), 'hex'), decode(repeat('22', 32), 'hex'),
     1, decode(repeat('23', 32), 'hex'), decode(repeat('24', 64), 'hex')),
    ('00000000-0000-0000-0000-0000000000d3',
     '00000000-0000-0000-0000-0000000000c3',
     decode(repeat('31', 32), 'hex'), decode(repeat('32', 32), 'hex'),
     1, decode(repeat('33', 32), 'hex'), decode(repeat('34', 64), 'hex'));

insert into public.one_time_prekeys (device_id, key_id, public_key) values
    ('00000000-0000-0000-0000-0000000000d1', 1, decode(repeat('41', 32), 'hex')),
    ('00000000-0000-0000-0000-0000000000d2', 1, decode(repeat('42', 32), 'hex')),
    ('00000000-0000-0000-0000-0000000000d3', 1, decode(repeat('43', 32), 'hex'));

insert into public.guest_sessions (id, device_id) values
    ('00000000-0000-0000-0000-0000000000c3',
     '00000000-0000-0000-0000-0000000000d3');

-- Alice — администратор. Флаг ставится владельцем схемы: trigger пропускает
-- операции без auth.uid(), чтобы первого администратора можно было назначить.
-- Назначаем его позже, после проверок обычного пользователя.

-- Объявления: активное, черновик и истёкшее.
insert into public.announcements (id, title, body, kind, is_active, starts_at, ends_at) values
    ('00000000-0000-0000-0000-0000000000e1', 'Плановые работы',
     'Сервер будет недоступен 15 минут.', 'maintenance', true,
     now() - interval '1 hour', now() + interval '1 hour'),
    ('00000000-0000-0000-0000-0000000000e2', 'Черновик обновления',
     'Это объявление ещё не опубликовано.', 'update', false,
     now() - interval '1 hour', null),
    ('00000000-0000-0000-0000-0000000000e3', 'Старое объявление',
     'Срок показа уже истёк.', 'info', true,
     now() - interval '2 days', now() - interval '1 day');

-- ---------------------------------------------------------------------------
-- Alice
-- ---------------------------------------------------------------------------

set role authenticated;
set request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}';

select pg_temp.assert_eq((select count(*) from public.profiles), 3,
    'profile: authenticated directory is readable');
select pg_temp.assert_eq((select count(*) from public.devices), 1,
    'devices: only own row is visible');
select pg_temp.assert_eq((select count(*) from public.device_keys), 3,
    'device_keys: all public bundles are readable');
select pg_temp.assert_eq((select count(*) from public.one_time_prekeys), 1,
    'one_time_prekeys: only own prekeys are visible');
select pg_temp.assert_eq((select count(*) from public.accounts), 1,
    'accounts: only own account is visible');
select pg_temp.assert_eq((select count(*) from public.guest_sessions), 0,
    'guest_sessions: guest rows are hidden from regular users');

do $$
begin
    begin
        insert into public.devices (user_id, name, platform)
        values ('00000000-0000-0000-0000-0000000000b2', 'evil', 'android');
        raise exception 'ASSERT FAILED: devices: insert for another user succeeded';
    exception
        when insufficient_privilege then
            raise notice 'ok: devices: cannot insert a device for another user';
    end;
end;
$$;

do $$
declare n integer;
begin
    update public.profiles set display_name = 'Hacked'
    where id = '00000000-0000-0000-0000-0000000000b2';
    get diagnostics n = row_count;
    if n <> 0 then
        raise exception 'ASSERT FAILED: profiles: updated another profile';
    end if;
    raise notice 'ok: profiles: cannot update another profile';
end;
$$;

do $$
declare n integer;
begin
    delete from public.devices
    where id = '00000000-0000-0000-0000-0000000000d2';
    get diagnostics n = row_count;
    if n <> 0 then
        raise exception 'ASSERT FAILED: devices: deleted another device';
    end if;
    raise notice 'ok: devices: cannot delete another device';
end;
$$;

do $$
begin
    begin
        insert into public.device_keys (
            device_id, user_id, identity_key_public, signing_key_public,
            signed_prekey_id, signed_prekey_public, signed_prekey_signature
        ) values (
            '00000000-0000-0000-0000-0000000000d2',
            '00000000-0000-0000-0000-0000000000a1',
            decode(repeat('51', 32), 'hex'), decode(repeat('52', 32), 'hex'),
            1, decode(repeat('53', 32), 'hex'), decode(repeat('54', 64), 'hex')
        );
        raise exception 'ASSERT FAILED: device_keys: write for another device succeeded';
    exception
        when insufficient_privilege then
            raise notice 'ok: device_keys: cannot write keys for another device';
    end;
end;
$$;

do $$
declare n integer;
begin
    update public.profiles set display_name = 'Alice Updated'
    where id = '00000000-0000-0000-0000-0000000000a1';
    get diagnostics n = row_count;
    if n <> 1 then
        raise exception 'ASSERT FAILED: profiles: owner could not update own profile';
    end if;
    raise notice 'ok: profiles: owner can update own profile';
end;
$$;

-- ---------------------------------------------------------------------------
-- Chats: регрессия на бесконечную рекурсию в RLS
-- ---------------------------------------------------------------------------

-- INSERT ... RETURNING проверяет SELECT-политику на только что созданной
-- строке. Именно этот путь отвечал HTTP 500 до исправления.
do $$
declare
    v_conversation uuid;
begin
    insert into public.conversations (is_group) values (false)
    returning id into v_conversation;

    insert into public.conversation_participants (conversation_id, user_id)
    values
        (v_conversation, '00000000-0000-0000-0000-0000000000a1'),
        (v_conversation, '00000000-0000-0000-0000-0000000000b2');

    insert into public.messages (conversation_id, sender_id, content)
    values (v_conversation, '00000000-0000-0000-0000-0000000000a1', 'hello bob');

    perform set_config('test.conversation_id', v_conversation::text, false);

    raise notice 'ok: conversations: insert returning works without recursion';
end;
$$;

select pg_temp.assert_eq((select count(*) from public.conversations), 1,
    'conversations: member sees own chat');
select pg_temp.assert_eq((select count(*) from public.conversation_participants), 2,
    'participants: member sees both participants');
select pg_temp.assert_eq((select count(*) from public.messages), 1,
    'messages: member sees chat messages');

-- ---------------------------------------------------------------------------
-- Bob: второй участник
-- ---------------------------------------------------------------------------

set request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000b2","role":"authenticated"}';

select pg_temp.assert_eq((select count(*) from public.conversations), 1,
    'conversations: second participant sees the chat');
select pg_temp.assert_eq((select count(*) from public.conversation_participants), 2,
    'participants: second participant sees both participants');
select pg_temp.assert_eq((select count(*) from public.messages), 1,
    'messages: second participant sees messages');

insert into public.messages (conversation_id, sender_id, content)
values (
    current_setting('test.conversation_id')::uuid,
    '00000000-0000-0000-0000-0000000000b2',
    'hi alice'
);

select pg_temp.assert_eq((select count(*) from public.messages), 2,
    'messages: participant can send a message');

do $$
begin
    begin
        insert into public.messages (conversation_id, sender_id, content)
        values (
            current_setting('test.conversation_id')::uuid,
            '00000000-0000-0000-0000-0000000000a1',
            'spoofed'
        );
        raise exception 'ASSERT FAILED: messages: spoofed sender_id accepted';
    exception
        when insufficient_privilege then
            raise notice 'ok: messages: cannot spoof sender_id';
    end;
end;
$$;

-- ---------------------------------------------------------------------------
-- Bob (не админ): объявления и привилегированные поля
-- ---------------------------------------------------------------------------

select pg_temp.assert_eq((select count(*) from public.announcements), 1,
    'announcements: non-admin sees only the live notice');

do $$
begin
    begin
        insert into public.announcements (title, body)
        values ('Подделка', 'Обычный пользователь не должен писать объявления.');
        raise exception 'ASSERT FAILED: announcements: non-admin insert succeeded';
    exception
        when insufficient_privilege then
            raise notice 'ok: announcements: non-admin cannot insert';
    end;
end;
$$;

do $$
declare n integer;
begin
    update public.profiles
    set tier = 'elite', is_admin = true
    where id = '00000000-0000-0000-0000-0000000000b2';
    get diagnostics n = row_count;

    if n <> 1 then
        raise exception 'ASSERT FAILED: profiles: own update affected % rows', n;
    end if;

    if exists (
        select 1 from public.profiles
        where id = '00000000-0000-0000-0000-0000000000b2'
          and (tier <> 'free' or is_admin or role <> 'user')
    ) then
        raise exception 'ASSERT FAILED: guard allowed tier/is_admin/role escalation';
    end if;

    raise notice 'ok: profiles: guard resets tier/is_admin/role for non-admin';
end;
$$;

do $$
begin
    begin
        perform public.admin_metrics();
        raise exception 'ASSERT FAILED: non-admin called admin_metrics';
    exception
        when insufficient_privilege then
            raise notice 'ok: admin_metrics: non-admin is denied';
    end;
end;
$$;

-- ---------------------------------------------------------------------------
-- Alice (ГА): видит черновики, пишет объявления, управляет ролями
-- ---------------------------------------------------------------------------

-- Назначаем главного администратора без auth.uid(): так же поступает SQL Editor.
reset role;
set request.jwt.claims = '{}';
update public.profiles
set role = 'ga'
where id = '00000000-0000-0000-0000-0000000000a1';
set role authenticated;
set request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}';

-- ГА может менять себе тариф, но роль остаётся прежней.
update public.profiles
set role = 'user', tier = 'elite'
where id = '00000000-0000-0000-0000-0000000000a1';

select pg_temp.assert_eq(
    (select count(*) from public.profiles
     where id = '00000000-0000-0000-0000-0000000000a1'
       and role = 'ga' and tier = 'elite' and is_admin),
    1,
    'profiles: GA can change own tier but not own role'
);

select pg_temp.assert_eq((select count(*) from public.announcements), 3,
    'announcements: GA sees drafts and expired notices');

insert into public.announcements (id, title, body, kind)
values (
    '00000000-0000-0000-0000-0000000000e4',
    'Обновление клиента',
    'Вышла новая debug-сборка.',
    'update'
);

select pg_temp.assert_eq((select count(*) from public.announcements), 4,
    'announcements: GA can create a notice');

-- ГА может назначить Боба администратором и выдать тариф.
update public.profiles
set role = 'admin', tier = 'elite'
where id = '00000000-0000-0000-0000-0000000000b2';

select pg_temp.assert_eq(
    (select count(*) from public.profiles
     where id = '00000000-0000-0000-0000-0000000000b2'
       and role = 'admin' and tier = 'elite' and is_admin),
    1,
    'profiles: GA can set another role and tier'
);

select pg_temp.assert_eq(
    (public.admin_metrics() ->> 'users')::bigint,
    3,
    'admin_metrics: users count'
);

select pg_temp.assert_eq(
    (public.admin_metrics() ->> 'active_announcements')::bigint,
    2,
    'admin_metrics: only live notices are counted as active'
);

select pg_temp.assert_eq(
    (public.admin_metrics() ->> 'staff')::bigint,
    2,
    'admin_metrics: staff count'
);

-- ---------------------------------------------------------------------------
-- Bob (админ): видит черновики, пишет, но не управляет равными и высшими
-- ---------------------------------------------------------------------------

set request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000b2","role":"authenticated"}';

select pg_temp.assert_eq((select count(*) from public.announcements), 4,
    'announcements: admin sees drafts');

do $$
begin
    begin
        update public.profiles set role = 'user'
        where id = '00000000-0000-0000-0000-0000000000a1';
        raise exception 'ASSERT FAILED: admin changed a higher role';
    exception
        when insufficient_privilege then
            raise notice 'ok: profiles: admin cannot change a higher role';
    end;
end;
$$;

do $$
begin
    update public.profiles set role = 'ga'
    where id = '00000000-0000-0000-0000-0000000000b2';

    if exists (
        select 1 from public.profiles
        where id = '00000000-0000-0000-0000-0000000000b2'
          and role <> 'admin'
    ) then
        raise exception 'ASSERT FAILED: admin promoted self';
    end if;

    raise notice 'ok: profiles: admin cannot change own role';
end;
$$;

do $$
begin
    begin
        update public.profiles set role = 'admin'
        where id = '00000000-0000-0000-0000-0000000000c3';
        raise exception 'ASSERT FAILED: admin granted an equal role';
    exception
        when insufficient_privilege then
            raise notice 'ok: profiles: admin cannot grant an equal role';
    end;
end;
$$;

update public.profiles
set role = 'moderator'
where id = '00000000-0000-0000-0000-0000000000c3';

select pg_temp.assert_eq(
    (select count(*) from public.profiles
     where id = '00000000-0000-0000-0000-0000000000c3'
       and role = 'moderator' and is_admin),
    1,
    'profiles: admin can grant moderator'
);

-- Админ может писать объявления; удаляем тестовую запись, чтобы не менять
-- ожидаемые счётчики ниже.
insert into public.announcements (id, title, body)
values (
    '00000000-0000-0000-0000-0000000000e5',
    'Проверка прав',
    'Администратор может создавать объявления.'
);

select pg_temp.assert_eq((select count(*) from public.announcements), 5,
    'announcements: admin can create a notice');

delete from public.announcements
where id = '00000000-0000-0000-0000-0000000000e5';

-- ---------------------------------------------------------------------------
-- Bob (модератор): видит черновики и метрики, но не пишет
-- ---------------------------------------------------------------------------

set request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}';
update public.profiles set role = 'moderator'
where id = '00000000-0000-0000-0000-0000000000b2';

set request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000b2","role":"authenticated"}';

select pg_temp.assert_eq((select count(*) from public.announcements), 4,
    'announcements: moderator sees drafts');

do $$
begin
    begin
        insert into public.announcements (title, body)
        values ('Модератор', 'Модератор не должен писать объявления.');
        raise exception 'ASSERT FAILED: moderator inserted an announcement';
    exception
        when insufficient_privilege then
            raise notice 'ok: announcements: moderator is read-only';
    end;
end;
$$;

select pg_temp.assert_eq(
    (public.admin_metrics() ->> 'staff')::bigint,
    3,
    'admin_metrics: moderator can read metrics'
);

-- ---------------------------------------------------------------------------
-- Guest: посторонний не видит чужой чат
-- ---------------------------------------------------------------------------

set request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000c3","role":"authenticated","is_guest":true}';

select pg_temp.assert_eq((select count(*) from public.guest_sessions), 1,
    'guest_sessions: guest sees own session');
select pg_temp.assert_eq((select count(*) from public.profiles), 3,
    'profiles: guest sees the public directory');
select pg_temp.assert_eq((select count(*) from public.conversations), 0,
    'conversations: outsider sees nothing');
select pg_temp.assert_eq((select count(*) from public.conversation_participants), 0,
    'participants: outsider sees nothing');
select pg_temp.assert_eq((select count(*) from public.messages), 0,
    'messages: outsider sees nothing');

-- ---------------------------------------------------------------------------
-- Anonymous
-- ---------------------------------------------------------------------------

set role anon;
set request.jwt.claims = '{}';

do $$
begin
    begin
        perform * from public.profiles;
        raise exception 'ASSERT FAILED: anon can read profiles';
    exception
        when insufficient_privilege then
            raise notice 'ok: anon: no table privileges on profiles';
    end;
end;
$$;

select pg_temp.assert_eq((select count(*) from public.announcements), 2,
    'announcements: anon sees live notices for the public banner');

do $$
begin
    begin
        insert into public.announcements (title, body)
        values ('Аноним', 'Аноним не должен писать объявления.');
        raise exception 'ASSERT FAILED: anon inserted an announcement';
    exception
        when insufficient_privilege then
            raise notice 'ok: anon: cannot write announcements';
    end;
end;
$$;

-- ---------------------------------------------------------------------------
-- Service role
-- ---------------------------------------------------------------------------

set role service_role;
set request.jwt.claims = '{"role":"service_role"}';

select pg_temp.assert_eq((select count(*) from public.profiles), 3,
    'service_role: can read all profiles for maintenance');
select pg_temp.assert_eq((select count(*) from public.conversations), 1,
    'service_role: can read all conversations');
select pg_temp.assert_eq((select count(*) from public.conversation_participants), 2,
    'service_role: can read all participants');
select pg_temp.assert_eq((select count(*) from public.messages), 2,
    'service_role: can read all messages');
select pg_temp.assert_eq((select count(*) from public.announcements), 4,
    'service_role: can read all announcements');

reset role;
select 'RLS assertions passed' as result;
