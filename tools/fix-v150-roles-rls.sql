drop policy if exists custom_roles_select_authenticated on public.custom_roles;
drop policy if exists custom_roles_select_staff on public.custom_roles;
create policy custom_roles_select_staff on public.custom_roles
for select to authenticated
using (private.admin_rank() >= 20);

create or replace function public.admin_custom_roles()
returns setof public.custom_roles
language plpgsql
stable
security definer
set search_path = ''
as $$
begin
    perform private.require_weight(20);

    return query select * from public.custom_roles order by weight desc, name asc;
end;
$$;
