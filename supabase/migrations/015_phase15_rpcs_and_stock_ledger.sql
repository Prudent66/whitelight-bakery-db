-- Phase 15: RPC hardening, packaging-aware stock metadata and stock-ledger access.
--
-- This migration is additive and idempotent. It does not recreate any earlier
-- migration (001-014) and keeps every existing table, policy and function.
--
-- Audit performed before writing this file:
--   * create_sales_order  -> existed as public.create_sales_order(uuid, date, text, jsonb)
--   * create_purchase_order -> existed as public.create_purchase_order(uuid, date, date, text, jsonb)
--   * create_recipe       -> existed as public.create_recipe(uuid, text, text, text, uuid, numeric, jsonb)
--   * stock_ledger        -> SELECT was granted in 003, but a stale/missing grant or
--                            PostgREST schema cache can still produce
--                            "permission denied for table stock_ledger".
--   * trim() audit        -> no executable unqualified trim(...) calls remain in
--                            001-014. Every RPC uses btrim(...). New code below
--                            also uses btrim(...) only.
--
-- The Kotlin client calls create_sales_order with p_customer_id, p_order_date,
-- p_notes, p_items and (from Phase 15) an optional p_factory_id. Keeping one
-- canonical function avoids PostgREST "Could not find the function ..." and
-- overload ambiguity errors.

-- ---------------------------------------------------------------------------
-- 0. Remove stale overloads of create_sales_order before recreating the
--    canonical Phase 15 signature. No table/view depends on the old function.
-- ---------------------------------------------------------------------------
do $$
declare
    r record;
begin
    for r in
        select p.oid::regprocedure as signature
        from pg_catalog.pg_proc p
        join pg_catalog.pg_namespace n on n.oid = p.pronamespace
        where n.nspname = 'public'
          and p.proname = 'create_sales_order'
    loop
        execute format('drop function if exists %s', r.signature);
    end loop;
end
$$;

-- ---------------------------------------------------------------------------
-- 1. create_sales_order
--
--    Factory scoping:
--      * The customer owns the factory scope of a sales order.
--      * p_factory_id is optional. When supplied (the UI sends the selected
--        factory), it must match the customer's factory. When the owner is on
--        "All Factories", the client sends null and the customer's factory is
--        used, so stock is never checked against a null/global factory.
--      * Only active finished products may be ordered.
-- ---------------------------------------------------------------------------
create or replace function public.create_sales_order(
    p_customer_id uuid,
    p_order_date date,
    p_notes text,
    p_items jsonb,
    p_factory_id uuid default null
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_customer public.customers%rowtype;
    v_factory_id uuid;
    v_order_id uuid;
    v_line record;
    v_available numeric;
begin
    select c.* into v_customer
    from public.customers c
    where c.id = p_customer_id;
    if not found then
        raise exception 'customer not found';
    end if;
    if not v_customer.is_active then
        raise exception 'customer is inactive';
    end if;

    v_factory_id := v_customer.factory_id;
    if v_factory_id is null then
        raise exception 'customer is not linked to a factory';
    end if;
    if p_factory_id is not null and p_factory_id <> v_factory_id then
        raise exception
            'selected factory does not match the customer factory; choose a customer in the selected factory';
    end if;

    if not public.can_create_sales_order(v_factory_id) then
        raise exception 'not allowed to create sales orders in this factory';
    end if;
    if p_items is null or pg_catalog.jsonb_array_length(p_items) = 0 then
        raise exception 'a sales order needs at least one item';
    end if;

    insert into public.sales_orders
        (factory_id, customer_id, so_number, order_date, status, notes, created_by)
    values
        (v_factory_id, p_customer_id,
         'SO-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(pg_catalog.nextval('public.sales_order_seq')::text, 6, '0'),
         coalesce(p_order_date, current_date), 'draft',
         nullif(btrim(coalesce(p_notes, '')), ''), auth.uid())
    returning id into v_order_id;

    for v_line in
        select x.item_id, x.quantity, x.unit_price
        from pg_catalog.jsonb_to_recordset(p_items)
            as x(item_id uuid, quantity numeric, unit_price numeric)
    loop
        if not exists (
            select 1
            from public.items i
            where i.id = v_line.item_id
              and i.is_active
              and (
                  i.kind = 'finished_product'
                  or pg_catalog.upper(pg_catalog.btrim(i.code)) like 'FG-%'
              )
        ) then
            raise exception 'sales orders can only contain active finished products';
        end if;
        if coalesce(v_line.quantity, 0) <= 0 or coalesce(v_line.unit_price, 0) < 0 then
            raise exception 'quantity must be positive and unit price non-negative';
        end if;

        -- Check the customer's factory (never a null "All Factories" scope).
        v_available := public.available_stock(v_factory_id, v_line.item_id);
        if v_available < v_line.quantity then
            raise exception
                'insufficient stock for this order line (available %, requested %)',
                v_available, v_line.quantity;
        end if;

        insert into public.sales_order_items
            (sales_order_id, factory_id, item_id, quantity_ordered, quantity_delivered, unit_price)
        values
            (v_order_id, v_factory_id, v_line.item_id, v_line.quantity, 0, v_line.unit_price);
    end loop;

    return v_order_id;
end
$$;

comment on function public.create_sales_order(uuid, date, text, jsonb, uuid) is
    'Creates a draft sales order. p_factory_id is optional; null means the customer factory. Only active finished products are accepted.';

-- ---------------------------------------------------------------------------
-- 2. create_purchase_order
--    Recreated with explicit optional defaults so Android and Desktop can call
--    it with or without expected_date / notes. search_path is public so the
--    PostgREST schema cache exposes it consistently.
-- ---------------------------------------------------------------------------
create or replace function public.create_purchase_order(
    p_supplier_id uuid,
    p_order_date date,
    p_expected_date date default null,
    p_notes text default null,
    p_items jsonb default null
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_supplier public.suppliers%rowtype;
    v_po_id uuid;
    v_line record;
begin
    select s.* into v_supplier
    from public.suppliers s
    where s.id = p_supplier_id;
    if not found then
        raise exception 'supplier not found';
    end if;
    if not v_supplier.is_active then
        raise exception 'supplier is inactive';
    end if;
    if not public.can_create_purchase_order(v_supplier.factory_id) then
        raise exception 'not allowed to create purchase orders in this factory';
    end if;
    if p_items is null or pg_catalog.jsonb_array_length(p_items) = 0 then
        raise exception 'a purchase order needs at least one item';
    end if;

    insert into public.purchase_orders
        (factory_id, supplier_id, po_number, order_date, expected_date, status, notes, created_by)
    values
        (v_supplier.factory_id, p_supplier_id,
         'PO-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(pg_catalog.nextval('public.purchase_order_seq')::text, 6, '0'),
         coalesce(p_order_date, current_date), p_expected_date, 'draft',
         nullif(btrim(coalesce(p_notes, '')), ''), auth.uid())
    returning id into v_po_id;

    for v_line in
        select x.item_id, x.quantity, x.unit_cost
        from pg_catalog.jsonb_to_recordset(p_items)
            as x(item_id uuid, quantity numeric, unit_cost numeric)
    loop
        if not exists (
            select 1 from public.items i where i.id = v_line.item_id and i.is_active
        ) then
            raise exception 'item not found or inactive';
        end if;
        if coalesce(v_line.quantity, 0) <= 0 or coalesce(v_line.unit_cost, 0) < 0 then
            raise exception 'quantity must be positive and unit cost non-negative';
        end if;

        insert into public.purchase_order_items
            (purchase_order_id, factory_id, item_id, quantity_ordered, quantity_received, unit_cost)
        values
            (v_po_id, v_supplier.factory_id, v_line.item_id,
             v_line.quantity, 0, v_line.unit_cost);
    end loop;

    return v_po_id;
end
$$;

comment on function public.create_purchase_order(uuid, date, date, text, jsonb) is
    'Creates a draft purchase order. expected_date and notes are optional; called by Android and Desktop.';

-- ---------------------------------------------------------------------------
-- 3. available_stock: factory-scoped, security definer, explicitly granted.
-- ---------------------------------------------------------------------------
create or replace function public.available_stock(p_factory_id uuid, p_item_id uuid)
returns numeric
language sql
stable
security definer
set search_path = public
as $$
    select coalesce(pg_catalog.sum(b.quantity), 0)
    from public.inventory_balances b
    where b.factory_id = p_factory_id
      and b.item_id = p_item_id
$$;

-- ---------------------------------------------------------------------------
-- 3b. Inter-factory transfers may only move raw materials. The clients filter
--     the picker, and this trigger keeps the rule true for every caller.
-- ---------------------------------------------------------------------------
create or replace function public.enforce_transfer_raw_material()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    v_item public.items%rowtype;
begin
    select i.* into v_item from public.items i where i.id = new.item_id;
    if not found then
        raise exception 'transfer item not found';
    end if;
    if not (
        v_item.kind = 'raw_material'
        or pg_catalog.upper(pg_catalog.btrim(v_item.code)) like 'RAW-%'
    ) then
        raise exception 'inter-factory transfers can only move raw materials';
    end if;
    return new;
end
$$;

drop trigger if exists inter_factory_transfers_raw_material_only on public.inter_factory_transfers;
create trigger inter_factory_transfers_raw_material_only
before insert on public.inter_factory_transfers
for each row execute function public.enforce_transfer_raw_material();

-- ---------------------------------------------------------------------------
-- 4. stock_ledger + inventory_balances permissions and RLS
--
--    The ledger is append-only: clients get SELECT only. Writes still happen
--    exclusively through the security-definer stock RPCs. Re-granting SELECT
--    and recreating the policy makes the table usable for the owner and every
--    authorised factory role even if an earlier deployment missed a grant.
--    Inventory balances are readable by every authorised factory role (not just
--    the stock module) so live availability appears in sales, purchasing,
--    recipes and transfer pickers.
-- ---------------------------------------------------------------------------
alter table public.stock_ledger enable row level security;
alter table public.inventory_balances enable row level security;

grant usage on schema public to authenticated;
grant select on public.stock_ledger to authenticated;
grant select on public.inventory_balances to authenticated;

drop policy if exists "stock_ledger_select_scoped" on public.stock_ledger;
create policy "stock_ledger_select_scoped" on public.stock_ledger
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('stock')
);

drop policy if exists "inventory_balances_select_scoped" on public.inventory_balances;
create policy "inventory_balances_select_scoped" on public.inventory_balances
for select to authenticated
using (
    public.can_access_factory(factory_id)
);

-- ---------------------------------------------------------------------------
-- 5. Grants for every RPC touched by Phase 15. Explicit grants keep PostgREST
--    from returning "permission denied for function" after a schema reload.
-- ---------------------------------------------------------------------------
grant execute on function public.create_sales_order(uuid, date, text, jsonb, uuid) to authenticated;
grant execute on function public.create_purchase_order(uuid, date, date, text, jsonb) to authenticated;
grant execute on function public.create_recipe(uuid, text, text, text, uuid, numeric, jsonb) to authenticated;
grant execute on function public.available_stock(uuid, uuid) to authenticated;
grant execute on function public.can_create_sales_order(uuid) to authenticated;
grant execute on function public.can_create_purchase_order(uuid) to authenticated;

revoke all on function public.create_sales_order(uuid, date, text, jsonb, uuid) from anon;
revoke all on function public.create_purchase_order(uuid, date, date, text, jsonb) from anon;
revoke all on function public.create_recipe(uuid, text, text, text, uuid, numeric, jsonb) from anon;
revoke all on function public.available_stock(uuid, uuid) from anon;

-- ---------------------------------------------------------------------------
-- 6. PostgREST schema cache reload.
-- ---------------------------------------------------------------------------
notify pgrst, 'reload schema';
