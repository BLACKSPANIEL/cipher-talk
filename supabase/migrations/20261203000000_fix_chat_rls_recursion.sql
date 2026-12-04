-- Cipher Talk — исправление рекурсии в RLS для чатов.
--
-- Симптом: POST /rest/v1/conversations с `return=representation` отвечает
--   HTTP 500: infinite recursion detected in policy for relation
--   "conversation_participants"
--
-- Причина: политика на conversation_participants проверяет членство через
-- запрос к самой же таблице. Если проверка выполняется под действием RLS
-- (например, осталась политика из более раннего варианта SQL), PostgreSQL
-- зацикливается.
--
-- Что делает миграция:
--   1. Удаляет ВСЕ политики с трёх таблиц чатов, включая забытые политики
--      от предыдущих применений, — они и создают рекурсию.
--   2. Создаёт приватное представление, принадлежащее владельцу таблиц:
--      чтение через него не запускает политику conversation_participants.
--   3. Пересоздаёт helper-функции как SECURITY DEFINER поверх этого
--      представления. Рекурсия невозможна даже при неожиданном владельце
--      функции.
--   4. Заново создаёт политики и права.
--
-- Миграция идемпотентна: её можно применять повторно.

-- ---------------------------------------------------------------------------
-- 1. Удалить все существующие политики на таблицах чатов
-- ---------------------------------------------------------------------------

do $$
declare
    p record;
begin
    for p in
        select policyname, tablename
        from pg_policies
        where schemaname = 'public'
          and tablename in ('conversations', 'conversation_participants', 'messages')
    loop
        execute format(
            'drop policy if exists %I on public.%I',
            p.policyname,
            p.tablename
        );
    end loop;
end;
$$;

-- ---------------------------------------------------------------------------
-- 2. Приватное представление для проверки членства
-- ---------------------------------------------------------------------------
-- В проектах, где применялся только чат-блок SQL, схемы private ещё нет.
-- Она нужна для helper-функций и не публикуется через PostgREST.
create schema if not exists private;

-- В упрощённой схеме чата не было колонки автора. Без неё нельзя отличить
-- создателя личного чата от постороннего при добавлении второго участника.
-- DEFAULT auth.uid() заполняет её при INSERT из клиента.
alter table public.conversations
    add column if not exists created_by uuid default auth.uid();

-- Старые чаты: автором считаем первого участника.
update public.conversations c
set created_by = (
    select p.user_id
    from public.conversation_participants p
    where p.conversation_id = c.id
    limit 1
)
where c.created_by is null;

-- security_invoker = false: запрос выполняется с правами владельца
-- представления (владельца таблиц), поэтому RLS самой таблицы
-- conversation_participants не применяется и рекурсии не возникает.
-- Схема private не публикуется через PostgREST (config.toml: public,
-- graphql_public), так что клиенты это представление не видят.

create or replace view private.conversation_participants_lookup
with (security_invoker = false) as
select conversation_id, user_id
from public.conversation_participants;

grant usage on schema private to authenticated, service_role;
grant select on private.conversation_participants_lookup to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 3. Helper-функции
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
        from private.conversation_participants_lookup p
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

comment on function private.is_conversation_member(uuid) is
    'Членство в чате. Читает приватное представление, чтобы не рекурсировать в RLS.';
comment on function private.is_conversation_creator(uuid) is
    'Создатель чата: может добавить второго участника в личный чат.';

grant execute on function private.is_conversation_member(uuid)
    to authenticated, service_role;
grant execute on function private.is_conversation_creator(uuid)
    to authenticated, service_role;

-- ---------------------------------------------------------------------------
-- 4. Политики
-- ---------------------------------------------------------------------------

alter table public.conversations enable row level security;
alter table public.conversation_participants enable row level security;
alter table public.messages enable row level security;

-- Чаты видны участникам и создателю. Создатель видит чат сразу после
-- INSERT, ещё до добавления participant-строк.
create policy conversations_select_member on public.conversations
    for select to authenticated
    using (
        private.is_conversation_member(id)
        or created_by = (select auth.uid())
    );

create policy conversations_insert_authenticated on public.conversations
    for insert to authenticated
    with check (created_by = (select auth.uid()));

-- Участники видны всем участникам чата; свои строки — всегда.
create policy participants_select_member on public.conversation_participants
    for select to authenticated
    using (
        user_id = (select auth.uid())
        or private.is_conversation_member(conversation_id)
    );

-- Создатель чата добавляет собеседника. Пользователь не может добавить
-- себя в чужой чат: иначе любой, кто узнал UUID, получил бы доступ к переписке.
create policy participants_insert_creator on public.conversation_participants
    for insert to authenticated
    with check (private.is_conversation_creator(conversation_id));

create policy participants_delete_self on public.conversation_participants
    for delete to authenticated
    using (user_id = (select auth.uid()));

create policy messages_select_member on public.messages
    for select to authenticated
    using (private.is_conversation_member(conversation_id));

create policy messages_insert_member on public.messages
    for insert to authenticated
    with check (
        sender_id = (select auth.uid())
        and private.is_conversation_member(conversation_id)
    );

-- ---------------------------------------------------------------------------
-- 5. Права
-- ---------------------------------------------------------------------------

revoke all on public.conversations, public.conversation_participants, public.messages
    from anon;

grant select, insert on public.conversations to authenticated;
grant select, insert, delete on public.conversation_participants to authenticated;
grant select, insert on public.messages to authenticated;

grant all on public.conversations, public.conversation_participants, public.messages
    to service_role;

grant select on private.conversation_participants_lookup to service_role;

-- PostgREST кэширует схему; после DDL просим перечитать её.
notify pgrst, 'reload schema';
