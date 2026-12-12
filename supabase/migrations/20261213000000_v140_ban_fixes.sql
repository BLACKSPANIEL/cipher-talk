-- Cipher Talk 1.4.0 — исправления бана и отправки сообщений.
--
-- 1. Бан учитывает срок `banned_until`: временный бан истекает сам, а не
--    остаётся навсегда из-за флага is_banned.
-- 2. Отправка сообщения блокируется, если отправитель забанен или в личном
--    чате есть забаненный собеседник. Проверка есть и в RLS, и в trigger.
-- 3. admin_set_ban принимает пустую причину: клиент не должен получать
--    ошибку «укажите причину» при нажатии «Забанить».

create or replace function private.user_is_banned(p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce((
        select p.is_banned
               and (p.banned_until is null or p.banned_until > now())
        from public.profiles p
        where p.id = p_user
    ), false);
$$;

revoke all on function private.user_is_banned(uuid) from public, anon;
grant execute on function private.user_is_banned(uuid) to authenticated, service_role;

create or replace function private.conversation_has_banned(p_conversation uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.conversation_participants cp
        join public.profiles p on p.id = cp.user_id
        where cp.conversation_id = p_conversation
          and p.is_banned
          and (p.banned_until is null or p.banned_until > now())
    );
$$;

revoke all on function private.conversation_has_banned(uuid) from public, anon;
grant execute on function private.conversation_has_banned(uuid) to authenticated, service_role;

create or replace function private.guard_message_insert()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    sender public.profiles%rowtype;
    limits jsonb;
    words jsonb;
    rate integer;
    recent integer;
    word text;
begin
    -- service_role / SQL Editor: доверенная операция.
    if auth.uid() is null then
        return new;
    end if;

    select * into sender from public.profiles where id = new.sender_id;

    if sender.is_banned
       and (sender.banned_until is null or sender.banned_until > now()) then
        raise exception 'account banned: %',
            coalesce(sender.ban_reason, 'обратитесь в поддержку')
            using errcode = '42501';
    end if;

    if sender.muted_until is not null and sender.muted_until > now() then
        raise exception 'account muted until %: %',
            sender.muted_until,
            coalesce(sender.mute_reason, 'отправка сообщений ограничена')
            using errcode = '42501';
    end if;

    if private.conversation_has_banned(new.conversation_id) then
        raise exception 'chat contains banned participant' using errcode = '42501';
    end if;

    perform private.assert_client_version();

    select value into limits from public.system_settings where key = 'limits';
    rate := coalesce((limits ->> 'messages_per_minute')::integer, 0);
    if rate > 0 then
        select count(*) into recent
        from public.messages
        where sender_id = new.sender_id
          and created_at > now() - interval '1 minute';
        if recent >= rate then
            raise exception 'too many messages: limit % per minute', rate
                using errcode = 'P0001';
        end if;
    end if;

    select value into words from public.system_settings where key = 'stop_words';
    if words is not null and jsonb_typeof(words -> 'words') = 'array' then
        for word in select jsonb_array_elements_text(words -> 'words') loop
            if btrim(word) <> '' and new.content ilike '%' || btrim(word) || '%' then
                raise exception 'message contains a forbidden word' using errcode = 'P0001';
            end if;
        end loop;
    end if;

    return new;
end;
$$;

drop trigger if exists messages_guard_insert on public.messages;
create trigger messages_guard_insert
    before insert on public.messages
    for each row execute function private.guard_message_insert();

drop policy if exists messages_insert_member on public.messages;
create policy messages_insert_member on public.messages
    for insert to authenticated
    with check (
        sender_id = (select auth.uid())
        and private.is_conversation_member(conversation_id)
        and not private.user_is_banned((select auth.uid()))
        and not private.conversation_has_banned(conversation_id)
    );

create or replace function public.admin_set_ban(
    p_user uuid,
    p_banned boolean,
    p_reason text default null
)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    target public.profiles%rowtype;
    updated public.profiles%rowtype;
    reason text := coalesce(nullif(btrim(coalesce(p_reason, '')), ''), 'Нарушение правил');
begin
    if coalesce(p_banned, false) then
        return public.admin_ban_user(p_user, null, reason);
    end if;

    perform private.require_weight(60);
    select * into target from public.profiles where id = p_user for update;
    if not found then
        raise exception 'пользователь не найден' using errcode = 'P0002';
    end if;
    if target.role = 'owner' then
        raise exception 'нельзя менять owner' using errcode = '42501';
    end if;
    if private.admin_rank() <= private.role_rank(target.role) then
        raise exception 'недостаточно прав: цель не ниже по роли' using errcode = '42501';
    end if;

    perform set_config('cipher.privileged_op', 'on', true);
    update public.profiles
    set is_banned = false,
        ban_reason = null,
        banned_at = null,
        banned_by = null,
        banned_until = null
    where id = p_user
    returning * into updated;
    perform set_config('cipher.privileged_op', 'off', true);

    insert into public.audit_logs (admin_id, action_type, target_user, metadata)
    values (actor, 'user_unbanned', p_user, '{}'::jsonb);

    return updated;
end;
$$;

revoke all on function public.admin_set_ban(uuid, boolean, text) from public, anon;
grant execute on function public.admin_set_ban(uuid, boolean, text)
    to authenticated, service_role;

notify pgrst, 'reload schema';
