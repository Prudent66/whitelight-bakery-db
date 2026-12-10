-- Phase 17: Canonical RPC signatures, btrim-only text handling and a clean
-- PostgREST schema reload for Purchasing, Production and Sales.
--
-- This migration is additive and idempotent. It does not touch migrations
-- 001-016 and never drops a function that a policy depends on. Every function
-- below is recreated with:
--   * set search_path = public   (so unqualified names resolve the same way
--                                 for PostgREST and SQL clients)
--   * btrim(...) only            (PostgreSQL has no pg_catalog.trim(text), so
--                                 an unqualified/prefixed trim() would fail with
--                                 "function pg_catalog.trim(text) does not exist")
--   * the exact parameter names the Kotlin clients send
--
-- Recreating the canonical signatures fixes:
--   * public.record_supplier_payment(...) schema-cache / signature mismatch
--   * public.create_recipe(...) schema-cache / signature mismatch
--   * public.create_sales_order(...) and public.record_sales_payment(...)
--     transient schema-cache errors and stale overloads
--   * dispatch_delivery "function pg_catalog.trim(text) does not exist"

-- ---------------------------------------------------------------------------
-- 1. Purchasing: record_supplier_payment
--    Client: (p_supplier_id, p_payment_date, p_amount, p_method,
--             p_reference, p_notes)
-- ---------------------------------------------------------------------------
create or replace function public.record_supplier_payment(
    p_supplier_id uuid,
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
    v_supplier public.suppliers%rowtype;
    v_payment_id uuid;
begin
    select s.* into v_supplier
    from public.suppliers s
    where s.id = p_supplier_id;
    if not found then
        raise exception 'supplier not found';
    end if;
    if not public.can_manage_supplier_payments(v_supplier.factory_id) then
        raise exception 'only the owner or accounts/payroll officer can record payments';
    end if;
    if coalesce(p_amount, 0) <= 0 then
        raise exception 'payment amount must be positive';
    end if;

    insert into public.supplier_payments
        (factory_id, supplier_id, payment_number, payment_date, amount, method,
         reference, notes, created_by)
    values
        (v_supplier.factory_id, p_supplier_id,
         'PAY-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(
                 pg_catalog.nextval('public.supplier_payment_seq')::text, 6, '0'
             ),
         coalesce(p_payment_date, current_date), p_amount,
         coalesce(nullif(btrim(coalesce(p_method, '')), ''), 'cash'),
         nullif(btrim(coalesce(p_reference, '')), ''),
         nullif(btrim(coalesce(p_notes, '')), ''),
         auth.uid())
    returning id into v_payment_id;

    return v_payment_id;
end
$$;

grant execute on function public.record_supplier_payment(
    uuid, date, numeric, text, text, text
) to authenticated;
revoke all on function public.record_supplier_payment(
    uuid, date, numeric, text, text, text
) from anon;

comment on function public.record_supplier_payment(
    uuid, date, numeric, text, text, text
) is 'Records a supplier payment; search_path=public; btrim-only text handling.';

-- ---------------------------------------------------------------------------
-- 2. Production: create_recipe
--    Client: (p_factory_id, p_code, p_name, p_description,
--             p_output_item_id, p_output_quantity, p_ingredients)
--    Ingredient quantities are stored exactly as submitted by the form.
-- ---------------------------------------------------------------------------
create or replace function public.create_recipe(
    p_factory_id uuid,
    p_code text,
    p_name text,
    p_description text,
    p_output_item_id uuid,
    p_output_quantity numeric,
    p_ingredients jsonb
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_recipe_id uuid;
    v_kind text;
    v_item_code text;
    v_item_name text;
    v_code text;
    v_name text;
    v_line record;
    v_sort integer := 0;
begin
    if p_factory_id is null or not public.can_manage_production(p_factory_id) then
        raise exception 'not allowed to create recipes in this factory';
    end if;
    if coalesce(p_output_quantity, 0) <= 0 then
        raise exception 'standard output quantity must be positive';
    end if;

    select i.kind, i.code, i.name
    into v_kind, v_item_code, v_item_name
    from public.items i
    where i.id = p_output_item_id and i.is_active;
    if coalesce(v_kind, '') <> 'finished_product' then
        raise exception 'recipe output must be an active finished product';
    end if;

    if p_code is null or btrim(p_code) = '' then
        v_code := 'RCP-' || coalesce(nullif(btrim(v_item_code), ''), 'GEN') || '-' ||
            pg_catalog.to_char(
                pg_catalog.clock_timestamp(), 'YYYYMMDDHH24MISSUS'
            );
    else
        v_code := btrim(p_code);
    end if;
    if p_name is null or btrim(p_name) = '' then
        v_name := coalesce(nullif(btrim(v_item_name), ''), 'Recipe') || ' recipe';
    else
        v_name := btrim(p_name);
    end if;

    if p_ingredients is null
       or pg_catalog.jsonb_array_length(p_ingredients) = 0 then
        raise exception 'a recipe needs at least one ingredient';
    end if;

    insert into public.recipes
        (factory_id, code, name, description, output_item_id, output_quantity)
    values
        (p_factory_id, v_code, v_name,
         nullif(btrim(coalesce(p_description, '')), ''),
         p_output_item_id, p_output_quantity)
    returning id into v_recipe_id;

    for v_line in
        select x.item_id, x.quantity,
               coalesce(x.is_optional, false) as is_optional
        from pg_catalog.jsonb_to_recordset(p_ingredients)
            as x(item_id uuid, quantity numeric, is_optional boolean)
    loop
        select i.kind into v_kind
        from public.items i
        where i.id = v_line.item_id and i.is_active;
        if coalesce(v_kind, '') <> 'raw_material' then
            raise exception 'ingredients must be active raw materials';
        end if;
        if coalesce(v_line.quantity, 0) <= 0 then
            raise exception 'ingredient quantity must be positive';
        end if;

        v_sort := v_sort + 1;
        -- Store the exact numeric quantity from the form (base item unit, e.g.
        -- kg). No pack conversion happens here, so the saved value matches the
        -- value the user entered and the client echoes back.
        insert into public.recipe_ingredients
            (recipe_id, factory_id, item_id, quantity, is_optional, sort_order)
        values
            (v_recipe_id, p_factory_id, v_line.item_id, v_line.quantity,
             v_line.is_optional, v_sort);
    end loop;

    return v_recipe_id;
end
$$;

grant execute on function public.create_recipe(
    uuid, text, text, text, uuid, numeric, jsonb
) to authenticated;
revoke all on function public.create_recipe(
    uuid, text, text, text, uuid, numeric, jsonb
) from anon;

comment on function public.create_recipe(
    uuid, text, text, text, uuid, numeric, jsonb
) is 'Creates a recipe and stores ingredient quantities exactly as entered; search_path=public; btrim-only.';

-- ---------------------------------------------------------------------------
-- 3. Sales: create_sales_order
--    Client: (p_customer_id, p_order_date, p_notes, p_items, p_factory_id)
--    The trailing factory id is optional; null means the customer's factory.
--
--    Remove any stale create_sales_order overload (for example the older
--    4-argument definition) first. No table, view or RLS policy depends on this
--    function, so recreating one canonical signature is safe and prevents
--    PostgREST from reporting an ambiguous/missing function.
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
        execute pg_catalog.format('drop function if exists %s', r.signature);
    end loop;
end
$$;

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
    if p_items is null
       or pg_catalog.jsonb_array_length(p_items) = 0 then
        raise exception 'a sales order needs at least one item';
    end if;

    insert into public.sales_orders
        (factory_id, customer_id, so_number, order_date, status, notes, created_by)
    values
        (v_factory_id, p_customer_id,
         'SO-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(
                 pg_catalog.nextval('public.sales_order_seq')::text, 6, '0'
             ),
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
        if coalesce(v_line.quantity, 0) <= 0
           or coalesce(v_line.unit_price, 0) < 0 then
            raise exception 'quantity must be positive and unit price non-negative';
        end if;

        v_available := public.available_stock(v_factory_id, v_line.item_id);
        if v_available < v_line.quantity then
            raise exception
                'insufficient stock for this order line (available %, requested %)',
                v_available, v_line.quantity;
        end if;

        insert into public.sales_order_items
            (sales_order_id, factory_id, item_id, quantity_ordered,
             quantity_delivered, unit_price)
        values
            (v_order_id, v_factory_id, v_line.item_id, v_line.quantity,
             0, v_line.unit_price);
    end loop;

    return v_order_id;
end
$$;

grant execute on function public.create_sales_order(
    uuid, date, text, jsonb, uuid
) to authenticated;
revoke all on function public.create_sales_order(
    uuid, date, text, jsonb, uuid
) from anon;

comment on function public.create_sales_order(
    uuid, date, text, jsonb, uuid
) is 'Creates a draft sales order; p_factory_id optional; search_path=public; btrim-only.';

-- ---------------------------------------------------------------------------
-- 4. Sales: record_sales_payment
--    Client: (p_customer_id, p_payment_date, p_amount, p_method,
--             p_reference, p_notes)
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
    select c.* into v_customer
    from public.customers c
    where c.id = p_customer_id;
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
        (factory_id, customer_id, payment_number, payment_date, amount, method,
         reference, notes, created_by)
    values
        (v_customer.factory_id, p_customer_id,
         'SPA-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(
                 pg_catalog.nextval('public.sales_payment_seq')::text, 6, '0'
             ),
         coalesce(p_payment_date, current_date), p_amount,
         coalesce(nullif(btrim(coalesce(p_method, '')), ''), 'cash'),
         nullif(btrim(coalesce(p_reference, '')), ''),
         nullif(btrim(coalesce(p_notes, '')), ''),
         auth.uid())
    returning id into v_payment_id;

    return v_payment_id;
end
$$;

grant execute on function public.record_sales_payment(
    uuid, date, numeric, text, text, text
) to authenticated;
revoke all on function public.record_sales_payment(
    uuid, date, numeric, text, text, text
) from anon;

comment on function public.record_sales_payment(
    uuid, date, numeric, text, text, text
) is 'Records a customer payment; search_path=public; btrim-only text handling.';

-- ---------------------------------------------------------------------------
-- 5. Sales: dispatch_delivery (Assign driver / Dispatch)
--    Recreated with btrim and an explicit public search_path. This removes the
--    stale definition that could call the non-existent pg_catalog.trim(text).
-- ---------------------------------------------------------------------------
create or replace function public.dispatch_delivery(
    p_delivery_id uuid,
    p_driver_name text
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_delivery public.deliveries%rowtype;
begin
    select d.* into v_delivery
    from public.deliveries d
    where d.id = p_delivery_id
    for update;
    if not found then
        raise exception 'delivery not found';
    end if;
    if not public.can_create_sales_order(v_delivery.factory_id) then
        raise exception 'not allowed to dispatch deliveries in this factory';
    end if;
    if v_delivery.status <> 'scheduled' then
        raise exception 'only scheduled deliveries can be dispatched';
    end if;
    if p_driver_name is null
       or pg_catalog.length(btrim(p_driver_name)) = 0 then
        raise exception 'a driver name is required to dispatch';
    end if;

    update public.deliveries d
    set status = 'dispatched', driver_name = btrim(p_driver_name)
    where d.delivery_number = v_delivery.delivery_number
      and d.status = 'scheduled';
end
$$;

grant execute on function public.dispatch_delivery(uuid, text) to authenticated;
revoke all on function public.dispatch_delivery(uuid, text) from anon;

comment on function public.dispatch_delivery(uuid, text) is
    'Assigns a driver and marks scheduled deliveries dispatched; btrim-only; search_path=public.';

-- ---------------------------------------------------------------------------
-- 6. Refresh the PostgREST schema cache immediately.
-- ---------------------------------------------------------------------------
notify pgrst, 'reload schema';
