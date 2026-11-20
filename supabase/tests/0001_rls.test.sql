-- pgTAP RLS tests for Stage 0.
-- Run with: supabase test db
--
-- Every assertion runs as the role a real client would use. The fixture is
-- created as the migration owner, which bypasses RLS.

begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;

select plan(16);

-- ---------------------------------------------------------------------------
-- Fixtures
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

-- Security-invoker helpers: RLS applies to the caller, and we can assert on
-- the number of affected rows without a data-modifying CTE in a subquery.
create function pg_temp.try_update_profile(p_id uuid, p_name text) returns integer
language plpgsql
as $$
declare n integer;
begin
    update public.profiles set display_name = p_name where id = p_id;
    get diagnostics n = row_count;
    return n;
end;
$$;

create function pg_temp.try_delete_device(p_id uuid) returns integer
language plpgsql
as $$
declare n integer;
begin
    delete from public.devices where id = p_id;
    get diagnostics n = row_count;
    return n;
end;
$$;

-- ---------------------------------------------------------------------------
-- Alice
-- ---------------------------------------------------------------------------

set local role authenticated;
set local request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}';

select is((select count(*)::int from public.profiles), 1,
          'profile: only own row is visible');
select is((select display_name from public.profiles), 'Alice',
          'profile: own row has the expected value');
select is((select count(*)::int from public.devices), 1,
          'devices: only own row is visible');
select is((select count(*)::int from public.device_keys), 3,
          'device_keys: all public bundles are readable');
select is((select count(*)::int from public.one_time_prekeys), 1,
          'one_time_prekeys: only own prekeys are visible');
select is((select count(*)::int from public.accounts), 1,
          'accounts: only own account is visible');
select is((select count(*)::int from public.guest_sessions), 0,
          'guest_sessions: guest rows are hidden from regular users');

select throws_ok(
    $$ insert into public.devices (user_id, name, platform)
       values ('00000000-0000-0000-0000-0000000000b2', 'evil', 'android') $$,
    '42501', null,
    'devices: cannot insert a device for another user');

select is(
    pg_temp.try_update_profile(
        '00000000-0000-0000-0000-0000000000b2', 'Hacked'),
    0,
    'profiles: cannot update another profile');

select is(
    pg_temp.try_delete_device('00000000-0000-0000-0000-0000000000d2'),
    0,
    'devices: cannot delete another device');

select throws_ok(
    $$ insert into public.device_keys (
           device_id, user_id, identity_key_public, signing_key_public,
           signed_prekey_id, signed_prekey_public, signed_prekey_signature
       ) values (
           '00000000-0000-0000-0000-0000000000d2',
           '00000000-0000-0000-0000-0000000000a1',
           decode(repeat('51', 32), 'hex'), decode(repeat('52', 32), 'hex'),
           1, decode(repeat('53', 32), 'hex'), decode(repeat('54', 64), 'hex')
       ) $$,
    '42501', null,
    'device_keys: cannot write keys for another device');

select is(
    pg_temp.try_update_profile(
        '00000000-0000-0000-0000-0000000000a1', 'Alice Updated'),
    1,
    'profiles: owner can update own profile');

-- ---------------------------------------------------------------------------
-- Guest
-- ---------------------------------------------------------------------------

set local request.jwt.claims =
    '{"sub":"00000000-0000-0000-0000-0000000000c3","role":"authenticated","is_guest":true}';

select is((select count(*)::int from public.guest_sessions), 1,
          'guest_sessions: guest sees own session');
select is((select count(*)::int from public.profiles), 1,
          'profiles: guest cannot read a regular user profile');

-- ---------------------------------------------------------------------------
-- Anonymous
-- ---------------------------------------------------------------------------

set local role anon;
set local request.jwt.claims = '{}';

select throws_ok(
    $$ select * from public.profiles $$,
    '42501', null,
    'anon: no table privileges on profiles');

-- ---------------------------------------------------------------------------
-- Service role
-- ---------------------------------------------------------------------------

set local role service_role;
set local request.jwt.claims = '{"role":"service_role"}';

select is((select count(*)::int from public.profiles), 3,
          'service_role: can read all profiles for maintenance');

select * from finish();
rollback;
