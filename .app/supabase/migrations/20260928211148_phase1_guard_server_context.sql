create or replace function public.guard_profile_privileges()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  -- Trusted server-side context (migrations / provisioning): allow.
  if auth.uid() is null then
    return new;
  end if;
  if not coalesce(public.is_owner(), false) then
    if new.role_id is distinct from old.role_id
       or new.factory_id is distinct from old.factory_id
       or new.status is distinct from old.status
       or new.email is distinct from old.email then
      raise exception 'Only the Owner can change role, factory assignment, or account status';
    end if;
  end if;
  return new;
end;
$$;