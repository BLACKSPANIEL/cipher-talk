-- Cipher Talk — MVP chat schema.
--
-- Добавляет к Stage 0 простые таблицы чатов из ТЗ:
--   conversations, conversation_participants, messages.
-- Шифрование в этой итерации не используется: `messages.content` хранится
-- открытым текстом. Переход на E2E (AES-256-GCM) — отдельная миграция.
--
-- Профиль расширяется полями, которые ждут клиенты:
--   avatar_url, status, tier, is_admin.
-- `display_name` получает значение по умолчанию, чтобы upsert из клиентов
-- (без этого поля) не падал на NOT NULL.

-- ---------------------------------------------------------------------------
-- Profiles: поля MVP
-- ---------------------------------------------------------------------------

alter table public.profiles
    alter column display_name set default 'User';

alter table public.profiles
    add column if not exists avatar_url text,
    add column if not exists status     text not null default 'online',
    add column if not exists tier       text not null default 'free',
    add column if not exists is_admin   boolean not null default false;

alter table public.profiles
    drop constraint if exists profiles_status_check,
    add constraint profiles_status_check
        check (status in ('online', 'offline', 'away'));

alter table public.profiles
    drop constraint if exists profiles_tier_check,
    add constraint profiles_tier_check
        check (tier in ('free', 'plus'));

-- Каталог пользователей: по username ищут собеседника, поэтому профили
-- читаются всеми авторизованными. Секретов в таблице нет.
drop policy if exists profiles_select_own on public.profiles;
drop policy if exists profiles_select_authenticated on public.profiles;

create policy profiles_select_authenticated on public.profiles
    for select to authenticated
    using (true);

drop policy if exists profiles_insert_own on public.profiles;

create policy profiles_insert_own on public.profiles
    for insert to authenticated
    with check (id = (select auth.uid()));

-- ---------------------------------------------------------------------------
-- Conversations
-- ---------------------------------------------------------------------------

create table if not exists public.conversations (
    id         uuid primary key default gen_random_uuid(),
    is_group   boolean not null default false,
    title      text check (title is null or char_length(btrim(title)) between 1 and 128),
    created_by uuid not null default auth.uid() references public.profiles (id) on delete cascade,
    created_at timestamptz not null default now()
);

comment on table public.conversations is
    'Chat rooms. Direct chats have is_group = false and two participants.';

create index if not exists conversations_created_at_idx
    on public.conversations (created_at desc);

create table if not exists public.conversation_participants (
    conversation_id uuid not null references public.conversations (id) on delete cascade,
    user_id         uuid not null references public.profiles (id) on delete cascade,
    joined_at       timestamptz not null default now(),
    primary key (conversation_id, user_id)
);

create index if not exists conversation_participants_user_idx
    on public.conversation_participants (user_id);

-- ---------------------------------------------------------------------------
-- Messages
-- ---------------------------------------------------------------------------

create table if not exists public.messages (
    id              uuid primary key default gen_random_uuid(),
    conversation_id uuid not null references public.conversations (id) on delete cascade,
    sender_id       uuid not null references public.profiles (id) on delete cascade,
    content         text not null check (char_length(content) between 1 and 8000),
    created_at      timestamptz not null default now()
);

create index if not exists messages_conversation_created_idx
    on public.messages (conversation_id, created_at);

-- ---------------------------------------------------------------------------
-- Helper functions (security definer, чтобы не рекурсировать в RLS)
-- ---------------------------------------------------------------------------

create or replace function private.is_conversation_member(p_conversation_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.conversation_participants p
        where p.conversation_id = p_conversation_id
          and p.user_id = auth.uid()
    );
$$;

create or replace function private.is_conversation_creator(p_conversation_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.conversations c
        where c.id = p_conversation_id
          and c.created_by = auth.uid()
    );
$$;

-- ---------------------------------------------------------------------------
-- RLS
-- ---------------------------------------------------------------------------

alter table public.conversations enable row level security;
alter table public.conversation_participants enable row level security;
alter table public.messages enable row level security;

drop policy if exists conversations_select_member on public.conversations;
create policy conversations_select_member on public.conversations
    for select to authenticated
    using (
        private.is_conversation_member(id)
        or created_by = (select auth.uid())
    );

drop policy if exists conversations_insert_authenticated on public.conversations;
create policy conversations_insert_authenticated on public.conversations
    for insert to authenticated
    with check (created_by = (select auth.uid()));

drop policy if exists participants_select_member on public.conversation_participants;
create policy participants_select_member on public.conversation_participants
    for select to authenticated
    using (private.is_conversation_member(conversation_id));

-- Создатель чата добавляет собеседника; остальные могут добавить только себя.
drop policy if exists participants_insert_self_or_creator on public.conversation_participants;
create policy participants_insert_self_or_creator on public.conversation_participants
    for insert to authenticated
    with check (
        user_id = (select auth.uid())
        or private.is_conversation_creator(conversation_id)
    );

drop policy if exists participants_delete_self on public.conversation_participants;
create policy participants_delete_self on public.conversation_participants
    for delete to authenticated
    using (user_id = (select auth.uid()));

drop policy if exists messages_select_member on public.messages;
create policy messages_select_member on public.messages
    for select to authenticated
    using (private.is_conversation_member(conversation_id));

drop policy if exists messages_insert_member on public.messages;
create policy messages_insert_member on public.messages
    for insert to authenticated
    with check (
        sender_id = (select auth.uid())
        and private.is_conversation_member(conversation_id)
    );

-- ---------------------------------------------------------------------------
-- Privileges
-- ---------------------------------------------------------------------------

revoke all on public.conversations, public.conversation_participants, public.messages
    from anon;

grant select, insert on public.conversations to authenticated;
grant select, insert, delete on public.conversation_participants to authenticated;
grant select, insert on public.messages to authenticated;

grant all on public.conversations, public.conversation_participants, public.messages
    to service_role;

grant execute on function private.is_conversation_member(uuid) to authenticated, service_role;
grant execute on function private.is_conversation_creator(uuid) to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- Realtime
-- ---------------------------------------------------------------------------

do $$
begin
    if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
        begin
            alter publication supabase_realtime add table public.messages;
        exception when duplicate_object then null;
        end;
        begin
            alter publication supabase_realtime add table public.conversations;
        exception when duplicate_object then null;
        end;
        begin
            alter publication supabase_realtime add table public.conversation_participants;
        exception when duplicate_object then null;
        end;
    end if;
end;
$$;
