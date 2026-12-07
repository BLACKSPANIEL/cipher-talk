-- Cipher Talk — жалобы на пользователей.
--
-- Что добавляет миграция:
--   1. Таблицу `user_reports` — жалобы из клиентов и с сайта.
--   2. RLS: пожаловаться может любой вошедший, читать и разбирать — персонал.
--   3. Защиту от жалоб на самого себя и дублей в статусе «открыта».
--
-- Жалоба хранит причину и свободный комментарий. Разбор ведётся в панели
-- администрирования: открыта → в работе → решена/отклонена.

create table if not exists public.user_reports (
    id              uuid primary key default gen_random_uuid(),
    reporter_id     uuid not null references public.profiles (id) on delete cascade,
    reported_id     uuid not null references public.profiles (id) on delete cascade,
    conversation_id uuid references public.conversations (id) on delete set null,
    reason          text not null default 'other'
        check (reason in ('spam', 'abuse', 'fraud', 'other')),
    details         text
        check (details is null or char_length(details) <= 2000),
    status          text not null default 'open'
        check (status in ('open', 'reviewing', 'resolved', 'dismissed')),
    resolution      text
        check (resolution is null or char_length(resolution) <= 2000),
    reviewed_by     uuid references public.profiles (id) on delete set null,
    reviewed_at     timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    constraint user_reports_not_self check (reporter_id <> reported_id)
);

-- Один пользователь не может держать несколько открытых жалоб на одного
-- и того же человека. Закрытая жалоба не мешает пожаловаться снова.
create unique index if not exists user_reports_open_unique
    on public.user_reports (reporter_id, reported_id)
    where status in ('open', 'reviewing');

create index if not exists user_reports_status_idx
    on public.user_reports (status, created_at desc);

create index if not exists user_reports_reported_idx
    on public.user_reports (reported_id, created_at desc);

drop trigger if exists user_reports_set_updated_at on public.user_reports;
create trigger user_reports_set_updated_at
    before update on public.user_reports
    for each row execute function private.set_updated_at();

-- ---------------------------------------------------------------------------
-- Разбор жалобы: проверяющий и время фиксируются сервером
-- ---------------------------------------------------------------------------

create or replace function private.guard_report_update()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    -- Автора жалобы и цель менять нельзя: это история обращения.
    new.reporter_id := old.reporter_id;
    new.reported_id := old.reported_id;
    new.conversation_id := old.conversation_id;
    new.reason := old.reason;
    new.details := old.details;
    new.created_at := old.created_at;

    if new.status is distinct from old.status then
        new.reviewed_by := auth.uid();
        new.reviewed_at := now();
    end if;

    return new;
end;
$$;

drop trigger if exists user_reports_guard_update on public.user_reports;
create trigger user_reports_guard_update
    before update on public.user_reports
    for each row execute function private.guard_report_update();

alter table public.user_reports enable row level security;

-- Пожаловаться может только вошедший и только от своего имени.
drop policy if exists user_reports_insert_self on public.user_reports;
create policy user_reports_insert_self on public.user_reports
    for insert to authenticated
    with check (reporter_id = auth.uid() and reported_id <> auth.uid());

-- Автор видит свои жалобы, персонал — все.
drop policy if exists user_reports_select_own_or_staff on public.user_reports;
create policy user_reports_select_own_or_staff on public.user_reports
    for select to authenticated
    using (reporter_id = auth.uid() or private.admin_rank() >= 1);

-- Разбирать жалобы может администратор и выше.
drop policy if exists user_reports_update_staff on public.user_reports;
create policy user_reports_update_staff on public.user_reports
    for update to authenticated
    using (private.admin_rank() >= 2)
    with check (private.admin_rank() >= 2);

drop policy if exists user_reports_delete_staff on public.user_reports;
create policy user_reports_delete_staff on public.user_reports
    for delete to authenticated
    using (private.admin_rank() >= 4);

grant select, insert, update on public.user_reports to authenticated;
grant all on public.user_reports to service_role;

comment on table public.user_reports is
    'Жалобы пользователей друг на друга. Разбираются в панели администрирования.';
