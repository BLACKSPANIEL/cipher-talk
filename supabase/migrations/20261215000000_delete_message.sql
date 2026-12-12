-- Cipher Talk 1.4.0 — удаление собственного сообщения.
--
-- Удалять может только автор. RLS и прямые grants на DELETE не выдаются:
-- единственный путь — этот SECURITY DEFINER RPC.

create or replace function public.delete_message(p_message uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor uuid := auth.uid();
    owner uuid;
begin
    if actor is null then
        raise exception 'требуется вход' using errcode = '42501';
    end if;

    select m.sender_id into owner
    from public.messages m
    where m.id = p_message;

    if not found then
        raise exception 'сообщение не найдено' using errcode = 'P0002';
    end if;

    if owner <> actor then
        raise exception 'можно удалять только свои сообщения' using errcode = '42501';
    end if;

    delete from public.messages where id = p_message;
end;
$$;

comment on function public.delete_message(uuid) is
    'Удаляет собственное сообщение автора.';

revoke all on function public.delete_message(uuid) from public, anon;
grant execute on function public.delete_message(uuid) to authenticated, service_role;

notify pgrst, 'reload schema';
