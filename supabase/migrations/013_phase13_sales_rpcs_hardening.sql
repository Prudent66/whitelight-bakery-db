-- Phase 13: Recreate the two sales RPCs the app calls so they are guaranteed to
-- exist in the exposed `public` schema with search_path = public, the correct
-- grants, and a PostgREST schema-cache reload.
--
-- The Flutter/Kotlin clients call:
--   * public.create_sales_order(uuid, date, text, jsonb)
--   * public.record_sales_payment(uuid, date, numeric, text, text, text)
--
-- If either function is missing (or PostgREST has a stale schema cache) the app
-- shows a "Could not find the function ... in the schema cache" error. This
-- migration is idempotent: create or replace + notify pgrst reload.

-- ---------------------------------------------------------------------------
-- 1. create_sales_order
-- ---------------------------------------------------------------------------
create or replace function public.create_sales_order(
    p_customer_id uuid,
    p_order_date date,
    p_notes text,
    p_items jsonb
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_customer public.customers%rowtype;
    v_order_id uuid;
    v_line record;
    v_total numeric(14,2);
begin
    select c.* into v_customer from public.customers c where c.id = p_customer_id;
    if not found then
        raise exception 'customer not found';
    end if;
    if not v_customer.is_active then
        raise exception 'customer is inactive';
    end if;
    if not public.can_create_sales_order(v_customer.factory_id) then
        raise exception 'not allowed to create sales orders in this factory';
    end if;
    if p_items is null or pg_catalog.jsonb_array_length(p_items) = 0 then
        raise exception 'a sales order needs at least one item';
    end if;

    insert into public.sales_orders
        (factory_id, customer_id, so_number, order_date, status, notes, created_by)
    values
        (v_customer.factory_id, p_customer_id,
         'SO-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(pg_catalog.nextval('public.sales_order_seq')::text, 6, '0'),
         coalesce(p_order_date, current_date), 'draft', p_notes, auth.uid())
    returning id into v_order_id;

    v_total := 0;
    for v_line in
        select x.item_id, x.quantity, x.unit_price
        from pg_catalog.jsonb_to_recordset(p_items)
            as x(item_id uuid, quantity numeric, unit_price numeric)
    loop
        if not exists (
            select 1 from public.items i where i.id = v_line.item_id and i.is_active
        ) then
            raise exception 'item not found or inactive';
        end if;
        if coalesce(v_line.quantity, 0) <= 0 or coalesce(v_line.unit_price, 0) < 0 then
            raise exception 'quantity must be positive and unit price non-negative';
        end if;
        -- Creation validates against Phase 3 stock; fulfillment re-checks it.
        if public.available_stock(v_customer.factory_id, v_line.item_id) < v_line.quantity then
            raise exception 'insufficient stock for this order line';
        end if;

        insert into public.sales_order_items
            (sales_order_id, factory_id, item_id, quantity_ordered, quantity_delivered, unit_price)
        values
            (v_order_id, v_customer.factory_id, v_line.item_id, v_line.quantity, 0, v_line.unit_price);

        v_total := v_total + v_line.quantity * v_line.unit_price;
    end loop;

    return v_order_id;
end
$$;

-- ---------------------------------------------------------------------------
-- 2. record_sales_payment
-- ---------------------------------------------------------------------------
create or replace function public.record_sales_payment(
    p_customer_id uuid,
    p_payment_date date,
    p_amount numeric,
    p_method text,
    p_reference text,
    p_notes text
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_customer public.customers%rowtype;
    v_payment_id uuid;
begin
    select c.* into v_customer from public.customers c where c.id = p_customer_id;
    if not found then
        raise exception 'customer not found';
    end if;
    if not public.can_record_sales_payment(v_customer.factory_id) then
        raise exception 'not allowed to record payments in this factory';
    end if;
    if coalesce(p_amount, 0) <= 0 then
        raise exception 'payment amount must be positive';
    end if;

    insert into public.sales_payments
        (factory_id, customer_id, payment_number, payment_date, amount, method, reference, notes, created_by)
    values
        (v_customer.factory_id, p_customer_id,
         'SPA-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(pg_catalog.nextval('public.sales_payment_seq')::text, 6, '0'),
         coalesce(p_payment_date, current_date), p_amount, p_method, p_reference, p_notes, auth.uid())
    returning id into v_payment_id;

    return v_payment_id;
end
$$;

-- ---------------------------------------------------------------------------
-- 3. Grants + PostgREST schema reload
-- ---------------------------------------------------------------------------
grant execute on function public.create_sales_order(uuid, date, text, jsonb) to authenticated;
grant execute on function public.record_sales_payment(uuid, date, numeric, text, text, text) to authenticated;

-- Ask PostgREST to refresh its schema cache so the newly (re)created functions
-- are immediately callable without waiting for the periodic reload.
notify pgrst, 'reload schema';

comment on function public.create_sales_order(uuid, date, text, jsonb) is
    'Creates a draft sales order; search_path=public; called by the app.';
comment on function public.record_sales_payment(uuid, date, numeric, text, text, text) is
    'Records a customer payment; search_path=public; called by the app.';