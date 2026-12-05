-- Cipher Talk — гарантированный первый ГА.
--
-- `20261204010000_admin_roles.sql` повышает профиль по username. Если в
-- старой hosted-базе username не сохранился (например, профиль создавался
-- из email), роль оставалась `user`. Эта миграция дополнительно проверяет
-- локальную часть email в auth.users.
--
-- Повышение выполняется только для уже существующих пользователей: новый
-- профиль с таким username по-прежнему получает `user`, поэтому занять
-- аккаунт через регистрацию нельзя.

update public.profiles p
set role = 'ga'
from auth.users u
where u.id = p.id
  and (
      lower(p.username::text) = 'black_spaniel'
      or lower(split_part(coalesce(u.email, ''), '@', 1)) = 'black_spaniel'
  )
  and p.role <> 'ga';

update public.profiles
set is_admin = (role <> 'user')
where is_admin <> (role <> 'user');
