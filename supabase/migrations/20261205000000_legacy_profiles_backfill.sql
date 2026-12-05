-- Cipher Talk — возврат профилей после сброса старой hosted-схемы.
--
-- Предыдущая миграция сохранила строки legacy-профилей в
-- private.legacy_profiles. Здесь они переносятся в новую public.profiles
-- вместе с username, тарифом и признаком администратора. Пользователи
-- auth.users без старого профиля тоже получают строку.
--
-- На чистой базе private.legacy_profiles отсутствует, и миграция ничего
-- не делает.

do $$
begin
    if to_regclass('private.legacy_profiles') is null then
        return;
    end if;

    insert into public.accounts (id, kind)
    select id, 'user'
    from private.legacy_profiles
    on conflict (id) do nothing;

    insert into public.profiles (
        id, display_name, username, avatar_url, status, tier, is_admin, role,
        created_at, updated_at
    )
    select u.id,
           left(coalesce(
               nullif(u.raw_user_meta_data ->> 'display_name', ''),
               nullif(l.username, ''),
               nullif(split_part(coalesce(u.email, ''), '@', 1), ''),
               'User'
           ), 64),
           case
               when l.username ~ '^[a-z0-9_]{3,32}$' then l.username
               else null
           end,
           l.avatar_url,
           case
               when l.status in ('online', 'offline', 'away') then l.status
               else 'online'
           end,
           case
               when l.tier in ('free', 'plus', 'elite') then l.tier
               else 'free'
           end,
           coalesce(l.is_admin, false),
           case when coalesce(l.is_admin, false) then 'admin' else 'user' end,
           coalesce(l.updated_at, now()),
           coalesce(l.updated_at, now())
    from private.legacy_profiles l
    join auth.users u on u.id = l.id
    on conflict (id) do nothing;

    insert into public.accounts (id, kind)
    select u.id, 'user'
    from auth.users u
    on conflict (id) do nothing;

    insert into public.profiles (id, display_name)
    select u.id,
           left(coalesce(
               nullif(u.raw_user_meta_data ->> 'display_name', ''),
               nullif(split_part(coalesce(u.email, ''), '@', 1), ''),
               'User'
           ), 64)
    from auth.users u
    on conflict (id) do nothing;

    update public.profiles
    set role = 'ga'
    where lower(username::text) = 'black_spaniel';

    drop table private.legacy_profiles;
end
$$;
