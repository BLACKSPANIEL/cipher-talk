insert into public.system_settings (key, value, updated_at)
values (
    'updates',
    '{"min_version":"1.4.0","download_url":"https://cipher-talk-sigma.vercel.app/download/"}'::jsonb,
    now()
)
on conflict (key) do update
set value = excluded.value,
    updated_at = now();

update public.system_settings
set value = jsonb_set(coalesce(value, '{}'::jsonb), '{enabled}', 'false'::jsonb),
    updated_at = now()
where key = 'maintenance';

select key, value
from public.system_settings
where key in ('updates', 'maintenance')
order by key;
