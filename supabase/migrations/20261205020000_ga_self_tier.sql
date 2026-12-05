-- ГА может менять тариф в собственной строке.
--
-- Раньше триггер `private.guard_profile_privileges()` запрещал любые
-- изменения привилегированных полей в своей записи: это защищает от
-- самоповышения роли, но мешает главному администратору управлять своим
-- тарифом. Теперь роль по-прежнему нельзя менять себе никому, а тариф
-- себе может менять только ГА (ранг 5). Остальные сотрудники получают
-- прежнее поведение.

create or replace function private.guard_profile_privileges()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    actor_rank  integer;
    target_rank integer;
    new_rank    integer;
begin
    -- SQL Editor / service_role: доверяем, но поддерживаем is_admin в синхроне.
    if auth.uid() is null then
        new.is_admin := (new.role <> 'user');
        return new;
    end if;

    if tg_op = 'INSERT' then
        new.role := 'user';
        new.tier := 'free';
        new.is_admin := false;
        return new;
    end if;

    actor_rank := private.admin_rank();
    target_rank := private.admin_rank(old.id);
    new_rank := private.role_rank(new.role);

    -- Обычный пользователь и модератор не меняют привилегированные поля.
    if actor_rank < 2 then
        new.role := old.role;
        new.tier := old.tier;
        new.is_admin := old.is_admin;
        return new;
    end if;

    -- Себе роль не меняем: это защищает от самоповышения и потери доступа.
    -- Тариф себе разрешён только ГА; остальным оставляем прежнее значение.
    if old.id = auth.uid() then
        new.role := old.role;
        new.is_admin := old.is_admin;
        if actor_rank < 5 then
            new.tier := old.tier;
        end if;
        return new;
    end if;

    -- ГА управляет всеми, кроме собственной строки (проверено выше).
    -- Остальные — только целями строго ниже своего ранга и не могут выдать
    -- роль своего ранга или выше.
    if actor_rank < 5 then
        if target_rank >= actor_rank then
            raise exception 'insufficient privilege: target role is not lower'
                using errcode = '42501';
        end if;
        if new_rank >= actor_rank then
            raise exception 'insufficient privilege: cannot grant this role'
                using errcode = '42501';
        end if;
    end if;

    new.is_admin := (new.role <> 'user');
    return new;
end;
$$;
