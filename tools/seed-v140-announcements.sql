update public.announcements
set is_active = false
where severity = 'critical'
  and target_version in ('1.0.2', '1.0.3');

update public.announcements
set download_url = 'https://cipher-talk-sigma.vercel.app/download/'
where download_url like 'https://cipher-talk-site.vercel.app/%';

select severity, target_version, is_active, download_url, left(title, 40)
from public.announcements
order by created_at desc
limit 10;
