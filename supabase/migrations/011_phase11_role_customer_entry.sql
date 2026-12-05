-- Phase 11: allow the Sales / Delivery Officer to create customers.
--
-- Phase 5 only allowed owner and factory-manager accounts to write customers,
-- which made "New customer" a dead end for the sales desk even though the same
-- role can create sales orders and record customer payments. Keep the existing
-- read policy from Phase 9 and narrow the write policy to the customer desk.

create or replace function public.can_manage_customers(p_factory_id uuid)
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
                select 1
                from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.role in ('factory_manager', 'sales_delivery_officer')
                  and p.factory_id = p_factory_id
            )
        )
$$;

drop policy if exists "customers_write_scoped" on public.customers;
create policy "customers_write_scoped" on public.customers
for all to authenticated
using (public.can_manage_customers(factory_id))
with check (public.can_manage_customers(factory_id));

grant execute on function public.can_manage_customers(uuid) to authenticated;

-- Transfer requests are raised by site staff, but the destination warehouse is
-- in another factory. Stock roles may read warehouse labels without gaining
-- access to the other factory's balances or operational records.
create or replace function public.can_view_transfer_destinations()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or exists (
            select 1
            from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.role in ('factory_manager', 'production_supervisor', 'store_keeper')
        )
$$;

drop policy if exists "warehouses_select_scoped" on public.warehouses;
create policy "warehouses_select_scoped" on public.warehouses
for select to authenticated
using (
    public.can_access_factory(factory_id)
    or public.can_view_transfer_destinations()
);

grant execute on function public.can_view_transfer_destinations() to authenticated;
