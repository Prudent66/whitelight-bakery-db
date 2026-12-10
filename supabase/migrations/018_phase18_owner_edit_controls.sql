-- Phase 18: Owner-only selective stock resets, granular temporary edit
-- permissions and post-submission re-locking.
--
-- Additive and idempotent. Migrations 001-017 are untouched. All text cleanup
-- uses btrim(...) only (never a catalog trim reference) and the file ends
-- with a PostgREST schema reload.

-- ---------------------------------------------------------------------------
-- 1. Temporary edit grants
-- ---------------------------------------------------------------------------
create table if not exists public.record_edit_grants (
    id          uuid primary key default gen_random_uuid(),
    factory_id  uuid references public.factories (id) on delete cascade,
    role        public.user_role,
    user_id     uuid references auth.users (id) on delete cascade,
    record_type text not null check (record_type in (
        'recipe', 'customer', 'supplier', 'stock', 'purchasing', 'sales', 'production'
    )),
    allow_once  boolean not null default true,
    granted_by  uuid references auth.users (id) on delete set null default auth.uid(),
    granted_at  timestamptz not null default now(),
    expires_at  timestamptz,
    consumed_at timestamptz,
    is_active   boolean not null default true,
    notes       text,
    constraint record_edit_grants_target_present
        check (role is not null or user_id is not null)
);

create index if not exists record_edit_grants_factory_idx
    on public.record_edit_grants (factory_id, record_type, is_active);
create index if not exists record_edit_grants_user_idx
    on public.record_edit_grants (user_id, is_active);
create index if not exists record_edit_grants_role_idx
    on public.record_edit_grants (role, is_active);

alter table public.record_edit_grants enable row level security;

drop policy if exists "record_edit_grants_owner_select" on public.record_edit_grants;
create policy "record_edit_grants_owner_select" on public.record_edit_grants
for select to authenticated
using (public.is_owner());

revoke all on public.record_edit_grants from anon;
grant select on public.record_edit_grants to authenticated;

-- ---------------------------------------------------------------------------
-- 2. Permission helpers
-- ---------------------------------------------------------------------------
create or replace function public.has_record_edit_permission(
    p_factory_id uuid,
    p_record_type text
)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.record_edit_grants g
        join public.profiles p on p.id = auth.uid() and p.is_active
        where g.is_active
          and g.consumed_at is null
          and (g.expires_at is null or g.expires_at > now())
          and (g.factory_id is null or g.factory_id = p_factory_id)
          and btrim(g.record_type) = btrim(p_record_type)
          and (
              g.user_id = auth.uid()
              or (g.user_id is null and g.role = p.role)
          )
    )
$$;

create or replace function public.consume_record_edit_permission(
    p_factory_id uuid,
    p_record_type text
)
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_role public.user_role;
    v_count integer := 0;
begin
    if v_uid is null then
        return 0;
    end if;

    select p.role into v_role
    from public.profiles p
    where p.id = v_uid and p.is_active;

    update public.record_edit_grants g
    set consumed_at = now(),
        is_active = false
    where g.is_active
      and g.allow_once
      and g.consumed_at is null
      and (g.expires_at is null or g.expires_at > now())
      and (g.factory_id is null or g.factory_id = p_factory_id)
      and btrim(g.record_type) = btrim(p_record_type)
      and (
          g.user_id = v_uid
          or (g.user_id is null and g.role = v_role)
      );

    get diagnostics v_count = row_count;
    return v_count;
end
$$;

create or replace function public.consume_record_edit_grant()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    v_factory_id uuid;
    v_record_type text := TG_ARGV[0];
begin
    v_factory_id := case when TG_OP = 'DELETE' then OLD.factory_id else NEW.factory_id end;
    perform public.consume_record_edit_permission(v_factory_id, v_record_type);
    return null;
end
$$;

-- ---------------------------------------------------------------------------
-- 3. Owner grant administration
-- ---------------------------------------------------------------------------
create or replace function public.owner_list_edit_grants(
    p_factory_id uuid default null
)
returns setof public.record_edit_grants
language sql
stable
security definer
set search_path = public
as $$
    select g.*
    from public.record_edit_grants g
    where public.is_owner()
      and (p_factory_id is null or g.factory_id = p_factory_id)
    order by g.granted_at desc
$$;

create or replace function public.owner_grant_edit_permission(
    p_factory_id uuid,
    p_role text default null,
    p_user_id uuid default null,
    p_record_type text default 'recipe',
    p_allow_once boolean default true,
    p_expires_at timestamptz default null,
    p_notes text default null
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_role public.user_role;
    v_record_type text := lower(btrim(coalesce(p_record_type, '')));
    v_id uuid;
    v_profile public.profiles;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can grant edit permissions';
    end if;

    if p_factory_id is not null
       and not exists (select 1 from public.factories f where f.id = p_factory_id) then
        raise exception 'Factory not found';
    end if;

    if v_record_type not in ('recipe', 'customer', 'supplier', 'stock', 'purchasing', 'sales', 'production') then
        raise exception 'Unsupported record type: %', v_record_type;
    end if;

    if p_role is not null and btrim(p_role) <> '' then
        v_role := lower(btrim(p_role))::public.user_role;
        if v_role = 'owner' then
            raise exception 'Owner already has full edit access';
        end if;
    end if;

    if p_user_id is not null then
        select * into v_profile from public.profiles where id = p_user_id;
        if not found then
            raise exception 'User profile not found';
        end if;
        if v_role is null then
            v_role := v_profile.role;
        end if;
        if p_factory_id is null then
            p_factory_id := v_profile.factory_id;
        end if;
    end if;

    if v_role is null then
        raise exception 'Choose a role or a specific user';
    end if;

    insert into public.record_edit_grants (
        factory_id, role, user_id, record_type, allow_once, expires_at, notes
    ) values (
        p_factory_id, v_role, p_user_id, v_record_type, p_allow_once,
        p_expires_at, nullif(btrim(coalesce(p_notes, '')), '')
    ) returning id into v_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'grant_edit_permission', 'record_edit_grant', v_id::text, p_factory_id,
        jsonb_build_object(
            'record_type', v_record_type,
            'role', v_role,
            'user_id', p_user_id,
            'allow_once', p_allow_once,
            'expires_at', p_expires_at
        )
    );

    return v_id;
end
$$;

create or replace function public.owner_revoke_edit_permission(
    p_grant_id uuid
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_grant public.record_edit_grants;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can revoke edit permissions';
    end if;

    select * into v_grant from public.record_edit_grants where id = p_grant_id;
    if not found then
        raise exception 'Edit permission not found';
    end if;

    update public.record_edit_grants
    set is_active = false,
        consumed_at = coalesce(consumed_at, now())
    where id = p_grant_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'revoke_edit_permission', 'record_edit_grant', p_grant_id::text,
        v_grant.factory_id, jsonb_build_object('record_type', v_grant.record_type)
    );
end
$$;

-- ---------------------------------------------------------------------------
-- 4. Selective owner stock reset
-- ---------------------------------------------------------------------------
create or replace function public.owner_reset_item_stock(
    p_factory_id uuid,
    p_warehouse_id uuid,
    p_item_ids uuid[],
    p_reason text default null
)
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
    v_balance public.inventory_balances;
    v_count integer := 0;
    v_reason text := nullif(btrim(coalesce(p_reason, '')), '');
    v_reset_id uuid := gen_random_uuid();
begin
    if not public.is_owner() then
        raise exception 'Only the owner can reset stock';
    end if;

    if p_factory_id is null or p_warehouse_id is null then
        raise exception 'Choose a factory and warehouse';
    end if;

    if not exists (
        select 1 from public.warehouses w
        where w.id = p_warehouse_id and w.factory_id = p_factory_id
    ) then
        raise exception 'Warehouse does not belong to the selected factory';
    end if;

    if p_item_ids is null or cardinality(p_item_ids) = 0 then
        raise exception 'Select at least one item';
    end if;

    for v_balance in
        select b.*
        from public.inventory_balances b
        where b.factory_id = p_factory_id
          and b.warehouse_id = p_warehouse_id
          and b.item_id = any(p_item_ids)
        order by b.item_id
        for update
    loop
        update public.inventory_balances
        set quantity = 0,
            weighted_avg_cost = 0,
            updated_at = now()
        where id = v_balance.id;

        if v_balance.quantity <> 0 then
            insert into public.stock_ledger (
                factory_id, warehouse_id, item_id, movement_type,
                quantity_change, unit_cost, balance_after,
                reference_type, reference_id, notes
            ) values (
                v_balance.factory_id, v_balance.warehouse_id, v_balance.item_id, 'adjustment',
                -v_balance.quantity, v_balance.weighted_avg_cost, 0,
                'owner_stock_reset', v_reset_id,
                coalesce(v_reason, 'Owner selective stock reset')
            );
        end if;

        v_count := v_count + 1;
    end loop;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_reset_item_stock', 'inventory_balance', v_reset_id::text,
        p_factory_id,
        jsonb_build_object(
            'warehouse_id', p_warehouse_id,
            'item_ids', p_item_ids,
            'reset_rows', v_count,
            'reason', v_reason
        )
    );

    return v_count;
end
$$;

-- ---------------------------------------------------------------------------
-- 5. Owner corrections for append-only transaction records
-- ---------------------------------------------------------------------------
create or replace function public.owner_update_sales_payment(
    p_payment_id uuid,
    p_payment_date date,
    p_amount numeric,
    p_method text,
    p_reference text default null,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.sales_payments;
    v_method text := lower(btrim(coalesce(p_method, '')));
begin
    if not public.is_owner() then
        raise exception 'Only the owner can correct sales payments';
    end if;
    if p_amount is null or p_amount <= 0 then
        raise exception 'Payment amount must be greater than zero';
    end if;
    if v_method not in ('cash', 'bank_transfer', 'cheque', 'pos', 'other') then
        raise exception 'Unsupported payment method';
    end if;

    select * into v_row from public.sales_payments where id = p_payment_id for update;
    if not found then
        raise exception 'Sales payment not found';
    end if;

    update public.sales_payments
    set payment_date = coalesce(p_payment_date, payment_date),
        amount = p_amount,
        method = v_method,
        reference = nullif(btrim(coalesce(p_reference, '')), ''),
        notes = nullif(btrim(coalesce(p_notes, '')), '')
    where id = p_payment_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_correct_sales_payment', 'sales_payment', p_payment_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_amount', v_row.amount, 'new_amount', p_amount,
            'old_method', v_row.method, 'new_method', v_method
        )
    );
end
$$;

create or replace function public.owner_update_supplier_payment(
    p_payment_id uuid,
    p_payment_date date,
    p_amount numeric,
    p_method text,
    p_reference text default null,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.supplier_payments;
    v_method text := lower(btrim(coalesce(p_method, '')));
begin
    if not public.is_owner() then
        raise exception 'Only the owner can correct supplier payments';
    end if;
    if p_amount is null or p_amount <= 0 then
        raise exception 'Payment amount must be greater than zero';
    end if;
    if v_method not in ('cash', 'bank_transfer', 'cheque', 'other') then
        raise exception 'Unsupported payment method';
    end if;

    select * into v_row from public.supplier_payments where id = p_payment_id for update;
    if not found then
        raise exception 'Supplier payment not found';
    end if;

    update public.supplier_payments
    set payment_date = coalesce(p_payment_date, payment_date),
        amount = p_amount,
        method = v_method,
        reference = nullif(btrim(coalesce(p_reference, '')), ''),
        notes = nullif(btrim(coalesce(p_notes, '')), '')
    where id = p_payment_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_correct_supplier_payment', 'supplier_payment', p_payment_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_amount', v_row.amount, 'new_amount', p_amount,
            'old_method', v_row.method, 'new_method', v_method
        )
    );
end
$$;

create or replace function public.owner_update_sales_order(
    p_sales_order_id uuid,
    p_order_date date,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.sales_orders;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can correct sales orders';
    end if;

    select * into v_row from public.sales_orders where id = p_sales_order_id for update;
    if not found then
        raise exception 'Sales order not found';
    end if;

    update public.sales_orders
    set order_date = coalesce(p_order_date, order_date),
        notes = nullif(btrim(coalesce(p_notes, '')), ''),
        updated_at = now()
    where id = p_sales_order_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_correct_sales_order', 'sales_order', p_sales_order_id::text,
        v_row.factory_id, jsonb_build_object('old_order_date', v_row.order_date, 'new_order_date', p_order_date)
    );
end
$$;

create or replace function public.owner_update_purchase_order(
    p_purchase_order_id uuid,
    p_order_date date,
    p_expected_date date default null,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.purchase_orders;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can correct purchase orders';
    end if;

    select * into v_row from public.purchase_orders where id = p_purchase_order_id for update;
    if not found then
        raise exception 'Purchase order not found';
    end if;

    update public.purchase_orders
    set order_date = coalesce(p_order_date, order_date),
        expected_date = coalesce(p_expected_date, expected_date),
        notes = nullif(btrim(coalesce(p_notes, '')), ''),
        updated_at = now()
    where id = p_purchase_order_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_correct_purchase_order', 'purchase_order', p_purchase_order_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_order_date', v_row.order_date, 'new_order_date', p_order_date,
            'old_expected_date', v_row.expected_date, 'new_expected_date', p_expected_date
        )
    );
end
$$;

-- ---------------------------------------------------------------------------
-- 6. Post-submission locking for directly written master data
-- ---------------------------------------------------------------------------
drop policy if exists "recipes_write_scoped" on public.recipes;
drop policy if exists "recipes_insert_scoped" on public.recipes;
drop policy if exists "recipes_edit_scoped" on public.recipes;
drop policy if exists "recipes_delete_scoped" on public.recipes;
create policy "recipes_insert_scoped" on public.recipes
for insert to authenticated
with check (public.can_manage_production(factory_id));
create policy "recipes_edit_scoped" on public.recipes
for update to authenticated
using (public.is_owner() or public.has_record_edit_permission(factory_id, 'recipe'))
with check (public.is_owner() or public.has_record_edit_permission(factory_id, 'recipe'));
create policy "recipes_delete_scoped" on public.recipes
for delete to authenticated
using (public.is_owner() or public.has_record_edit_permission(factory_id, 'recipe'));

drop policy if exists "customers_write_scoped" on public.customers;
drop policy if exists "customers_insert_scoped" on public.customers;
drop policy if exists "customers_edit_scoped" on public.customers;
drop policy if exists "customers_delete_scoped" on public.customers;
create policy "customers_insert_scoped" on public.customers
for insert to authenticated
with check (public.can_manage_sales(factory_id));
create policy "customers_edit_scoped" on public.customers
for update to authenticated
using (public.is_owner() or public.has_record_edit_permission(factory_id, 'customer'))
with check (public.is_owner() or public.has_record_edit_permission(factory_id, 'customer'));
create policy "customers_delete_scoped" on public.customers
for delete to authenticated
using (public.is_owner() or public.has_record_edit_permission(factory_id, 'customer'));

drop policy if exists "suppliers_write_scoped" on public.suppliers;
drop policy if exists "suppliers_insert_scoped" on public.suppliers;
drop policy if exists "suppliers_edit_scoped" on public.suppliers;
drop policy if exists "suppliers_delete_scoped" on public.suppliers;
create policy "suppliers_insert_scoped" on public.suppliers
for insert to authenticated
with check (public.can_manage_purchasing(factory_id));
create policy "suppliers_edit_scoped" on public.suppliers
for update to authenticated
using (public.is_owner() or public.has_record_edit_permission(factory_id, 'supplier'))
with check (public.is_owner() or public.has_record_edit_permission(factory_id, 'supplier'));
create policy "suppliers_delete_scoped" on public.suppliers
for delete to authenticated
using (public.is_owner() or public.has_record_edit_permission(factory_id, 'supplier'));

drop trigger if exists recipes_consume_edit_grant on public.recipes;
create trigger recipes_consume_edit_grant
after update or delete on public.recipes
for each row execute function public.consume_record_edit_grant('recipe');

drop trigger if exists customers_consume_edit_grant on public.customers;
create trigger customers_consume_edit_grant
after update or delete on public.customers
for each row execute function public.consume_record_edit_grant('customer');

drop trigger if exists suppliers_consume_edit_grant on public.suppliers;
create trigger suppliers_consume_edit_grant
after update or delete on public.suppliers
for each row execute function public.consume_record_edit_grant('supplier');

-- ---------------------------------------------------------------------------
-- 7. Grants and schema reload
-- ---------------------------------------------------------------------------
grant execute on function public.has_record_edit_permission(uuid, text) to authenticated;
grant execute on function public.consume_record_edit_permission(uuid, text) to authenticated;
grant execute on function public.owner_list_edit_grants(uuid) to authenticated;
grant execute on function public.owner_grant_edit_permission(uuid, text, uuid, text, boolean, timestamptz, text) to authenticated;
grant execute on function public.owner_revoke_edit_permission(uuid) to authenticated;
grant execute on function public.owner_reset_item_stock(uuid, uuid, uuid[], text) to authenticated;
grant execute on function public.owner_update_sales_payment(uuid, date, numeric, text, text, text) to authenticated;
grant execute on function public.owner_update_supplier_payment(uuid, date, numeric, text, text, text) to authenticated;
grant execute on function public.owner_update_sales_order(uuid, date, text) to authenticated;
grant execute on function public.owner_update_purchase_order(uuid, date, date, text) to authenticated;

notify pgrst, 'reload schema';
