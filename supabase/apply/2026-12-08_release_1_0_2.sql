-- Публикация релиза 1.0.2 на hosted-проекте.
--
-- Старое объявление 1.0.1 выключается, вместо него создаются отдельные
-- soft-объявления для Android и Windows с прямыми ссылками на файлы.
-- Скрипт идемпотентен: повторный запуск не создаёт дубликаты.
-- Выполняется без явной транзакции: каждое изменение коммитится отдельно,
-- чтобы блокировки строк не мешали обновлению живого сайта.

update public.announcements
set is_active = false,
    updated_at = now()
where id = 'a1000000-0000-4000-8000-000000000001';

update public.announcements
set severity = 'critical',
    min_version = '1.0.2',
    updated_at = now()
where target_version = '1.0.2'
  and platform in ('android', 'windows')
  and is_active;

insert into public.announcements (
    title, body, kind, severity, platform,
    target_version, min_version, download_url,
    is_active, starts_at
)
select
    'Cipher Talk 1.0.2 — обновление Android',
    'В версии 1.0.2 появились проверка обновлений при запуске, ' ||
    'критические уведомления, поиск людей, действия с чатами и новые ' ||
    'настройки. Скачайте APK и установите поверх текущей версии.',
    'update', 'critical', 'android',
    '1.0.2', '1.0.2',
    'https://cipher-talk-site.vercel.app/downloads/cipher-talk-1.0.2.apk',
    true, now()
where not exists (
    select 1 from public.announcements
    where target_version = '1.0.2'
      and platform = 'android'
      and is_active
);

insert into public.announcements (
    title, body, kind, severity, platform,
    target_version, min_version, download_url,
    is_active, starts_at
)
select
    'Cipher Talk 1.0.2 — обновление Windows',
    'В версии 1.0.2 появились проверка обновлений при запуске, ' ||
    'критические уведомления, управление пользователями и жалобами, ' ||
    'системные настройки и журнал аудита. Установите новую версию поверх старой.',
    'update', 'critical', 'windows',
    '1.0.2', '1.0.2',
    'https://cipher-talk-site.vercel.app/downloads/CipherTalk-Setup-1.0.2.exe',
    true, now()
where not exists (
    select 1 from public.announcements
    where target_version = '1.0.2'
      and platform = 'windows'
      and is_active
);
