-- Активное critical-объявление должно блокировать только устаревшие клиенты.
--
-- Первая версия check_version() возвращала critical всем, включая клиентов,
-- которые уже установили target_version. Из-за этого после обновления оверлей
-- не исчезал, пока администратор вручную не выключит объявление. Теперь статус
-- зависит от сравнения версий, а critical влияет только на тех, кто ниже latest
-- или ниже min_version.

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
    current_ver  text := coalesce(p_current_version, '0.0.0');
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
        'https://cipher-talk-site.vercel.app/'
    );

    status := case
        -- Клиент ниже минимума блокируется всегда.
        when private.version_cmp(current_ver, min_version) < 0 then 'critical'
        -- Critical-объявление блокирует только тех, кто ещё не на latest.
        when private.version_cmp(current_ver, latest) < 0
             and release.severity = 'critical' then 'critical'
        when private.version_cmp(current_ver, latest) < 0 then 'soft'
        else 'ok'
    end;

    return jsonb_build_object(
        'status', status,
        'latest', latest,
        'min_version', min_version,
        'download_url', download_url,
        'notes', coalesce(release.body, ''),
        'title', coalesce(release.title, ''),
        'platform', lower(coalesce(p_platform, 'all')),
        'current_version', current_ver,
        'forced', status = 'critical',
        'checked_at', now()
    );
end;
$$;

comment on function public.check_version(text, text) is
    'Возвращает ok / soft / critical для платформы и текущей версии клиента.';

revoke all on function public.check_version(text, text) from public;
grant execute on function public.check_version(text, text) to anon, authenticated, service_role;
