-- Cipher Talk 1.0.3.1 — официальный набор стикеров (read-only).
--
-- Стикеры создаёт только команда: клиенты могут читать каталог и
-- отправлять `sticker_id`, но не добавлять свои паки, не редактировать
-- и не удалять официальные. Каталог неизменяем для authenticated.

create table if not exists public.stickers (
    id          uuid primary key default gen_random_uuid(),
    code        text not null unique,
    title       text not null,
    pack        text not null default 'cipher_official',
    sort_order  integer not null default 0,
    is_active   boolean not null default true,
    created_at  timestamptz not null default now(),
    constraint stickers_code_check check (code ~ '^[a-z0-9_]{2,32}$'),
    constraint stickers_title_check check (char_length(title) between 1 and 80)
);

comment on table public.stickers is
    'Официальный набор стикеров Cipher Talk. Только чтение для клиентов.';

alter table public.stickers enable row level security;

drop policy if exists stickers_select_authenticated on public.stickers;
create policy stickers_select_authenticated on public.stickers
    for select to authenticated
    using (is_active);

-- Никаких INSERT/UPDATE/DELETE из клиента: каталог ведёт команда
-- через service_role или SQL Editor.
revoke insert, update, delete on public.stickers from authenticated, anon;
grant select on public.stickers to authenticated, service_role;

insert into public.stickers (code, title, pack, sort_order)
values
    ('hi',    'Привет',        'cipher_official', 10),
    ('ok',    'Ок',            'cipher_official', 20),
    ('love',  'Любовь',        'cipher_official', 30),
    ('lol',   'Смех',          'cipher_official', 40),
    ('sad',   'Грусть',        'cipher_official', 50),
    ('angry', 'Злость',        'cipher_official', 60),
    ('think', 'Задумчивость',  'cipher_official', 70),
    ('party', 'Праздник',      'cipher_official', 80)
on conflict (code) do update
set title = excluded.title,
    pack = excluded.pack,
    sort_order = excluded.sort_order,
    is_active = true;

-- Стикер-сообщение хранит ссылку на каталог, а текст остаётся пустым.
alter table public.messages
    add column if not exists sticker_id uuid references public.stickers (id) on delete set null;

create index if not exists messages_sticker_idx
    on public.messages (sticker_id)
    where sticker_id is not null;

alter table public.messages drop constraint if exists messages_content_check;
alter table public.messages add constraint messages_content_check
    check (
        char_length(content) between 0 and 8000
        and (char_length(content) >= 1 or sticker_id is not null)
    );

comment on column public.messages.sticker_id is
    'Ссылка на стикер официального пака; content при этом пустой.';
