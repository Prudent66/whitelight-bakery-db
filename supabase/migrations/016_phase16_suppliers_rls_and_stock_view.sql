-- Phase 16: Suppliers RLS fix.
--
-- Fix: "new row violates row-level security policy for table suppliers"
-- - Uses btrim(...) only, never pg_catalog.trim(...).
-- - Owner, factory managers and store keepers (the same roles that can open the
--   in-app supplier form) can insert/update/delete suppliers for their factory.
-- - Idempotent: creates or replaces functions, then drops and recreates
--   policies. It never recreates or edits migrations 001-015.
--
-- The client gate (Kotlin canCreatePurchaseOrders) lets owner, factory_manager
-- and store_keeper open the supplier form. The old write policy only allowed
-- owner + factory_manager (can_manage_purchasing), so a store_keeper insert was
-- rejected by RLS. can_maintain_suppliers below matches the client gate.

-- ---------------------------------------------------------------------------
-- 1. Policy check functions (must exist before policies reference them).
--    create-or-replace keeps existing grants/dependencies intact; dropping
--    these functions would fail because RLS policies reference them.
-- ---------------------------------------------------------------------------
create or replace function public.can_manage_purchasing(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role = 'factory_manager'
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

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

-- Supplier maintenance mirrors the client permission that gates the form:
-- owner, factory manager and store keeper. `p.factory_id is null` keeps
-- unassigned-but-active purchasing users working while the owner sets them up.
create or replace function public.can_maintain_suppliers(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role in ('factory_manager', 'store_keeper')
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

grant execute on function public.can_maintain_suppliers(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- 2. Enable RLS and recreate the supplier policies.
-- ---------------------------------------------------------------------------
alter table public.suppliers enable row level security;

drop policy if exists "suppliers_select_scoped" on public.suppliers;
create policy "suppliers_select_scoped" on public.suppliers
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "suppliers_write_scoped" on public.suppliers;
create policy "suppliers_write_scoped" on public.suppliers
for all to authenticated
using (public.can_maintain_suppliers(factory_id))
with check (public.can_maintain_suppliers(factory_id));

-- ---------------------------------------------------------------------------
-- 3. Refresh the PostgREST schema cache so the new policies take effect.
-- ---------------------------------------------------------------------------
notify pgrst, 'reload schema';
