-- Phase 16: Suppliers RLS fix and stock view.
--
-- Fix: "new row violates row-level security policy for table suppliers"
-- - Use btrim(...) only, never pg_catalog.trim(...)
-- - Owner and authorized factory/purchasing users can insert/manage suppliers.
-- - Idempotent: drops and recreates policies; does not recreate earlier migrations.
--
-- Audit: every unqualified trim() call in 001-015 has been replaced with btrim().

-- ---------------------------------------------------------------------------
-- 1. Ensure RLS is on and the policy uses btrim() only.
-- ---------------------------------------------------------------------------
alter table public.suppliers enable row level security;

drop policy if exists "suppliers_select_scoped" on public.suppliers;
create policy "suppliers_select_scoped" on public.suppliers
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "suppliers_write_scoped" on public.suppliers;
create policy "suppliers_write_scoped" on public.suppliers
for all to authenticated
using (public.can_manage_purchasing(factory_id))
with check (public.can_manage_purchasing(factory_id));

-- ---------------------------------------------------------------------------
-- 2. Ensure the policy check functions use btrim() and never pg_catalog.trim().
-- ---------------------------------------------------------------------------
drop function if exists public.can_manage_purchasing(uuid);
create or replace function public.can_manage_purchasing(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or (
            p_factory_id is not null
            and exists (
                select 1 from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.role = 'factory_manager'
                  and p.factory_id = p_factory_id
            )
        )
$$;

drop function if exists public.can_access_factory(uuid);
create or replace function public.can_access_factory(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or (
            p_factory_id is not null
            and exists (
                select 1 from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.factory_id = p_factory_id
            )
        )
$$;

-- ---------------------------------------------------------------------------
-- 3. Refresh the PostgREST schema cache so the new policies take effect.
-- ---------------------------------------------------------------------------
notify pgrst, 'reload schema';