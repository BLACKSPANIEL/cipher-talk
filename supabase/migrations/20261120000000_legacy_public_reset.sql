-- Cipher Talk — одноразовый ремонт «старой» hosted-базы.
--
-- Проект xaxqaubpqotzijdmfeol создавался вручную до включения миграций.
-- В нём уже были profiles (без display_name), conversations и messages,
-- но не было accounts, devices и announcements. Из-за этого первая миграция
-- падала на `create table public.profiles`, и схема не обновлялась.
--
-- Эта миграция срабатывает только при точном совпадении со старым состоянием:
--   * public.profiles существует;
--   * в нём нет колонки display_name;
--   * public.accounts отсутствует.
-- На чистой или уже мигрированной базе она ничего не делает.
--
-- Старые строки профилей сохраняются в private.legacy_profiles, чтобы
-- следующая миграция вернула username, тариф и флаг администратора.
-- Остальные старые таблицы удаляются: это согласованный сброс MVP-данных.

do $$
begin
    if to_regclass('public.profiles') is null
       or to_regclass('public.accounts') is not null
       or exists (
           select 1
           from information_schema.columns
           where table_schema = 'public'
             and table_name = 'profiles'
             and column_name = 'display_name'
       ) then
        return;
    end if;

    drop schema if exists private cascade;
    create schema private;
    revoke all on schema private from public;

    create table private.legacy_profiles as
    select id,
           username::text as username,
           status,
           tier,
           is_admin,
           avatar_url,
           updated_at
    from public.profiles;

    drop schema public cascade;
    create schema public;

    grant usage on schema public to anon, authenticated, service_role;
    grant all on schema public to postgres, service_role;
end
$$;
