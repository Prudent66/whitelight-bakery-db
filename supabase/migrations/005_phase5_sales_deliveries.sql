-- Phase 5: customers/distributors, sales orders, payments, deliveries and
-- top-distributor sales summaries.
-- Requires 001 (factories, profiles, can_access_factory, set_updated_at) and
-- 003 (items, warehouses, public.apply_stock_movement, inventory_balances).
--
-- Access model:
--   * owner                 -> all 7 factories
--   * factory staff         -> only their assigned factory
--   * anon                  -> no access
-- A driver assignment only moves a delivery to 'dispatched'. Stock is issued and
-- the delivery becomes 'delivered' exclusively through complete_delivery().
-- Customer balances are derived from delivered value minus recorded payments.

create extension if not exists pgcrypto;

create sequence if not exists public.sales_order_seq;
create sequence if not exists public.sales_payment_seq;
create sequence if not exists public.delivery_seq;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------
create table if not exists public.customers (
    id             uuid primary key default gen_random_uuid(),
    factory_id     uuid not null references public.factories (id) on delete restrict,
    code           text not null,
    name           text not null,
    customer_type  text not null default 'retailer'
        check (customer_type in ('retailer', 'distributor', 'wholesaler', 'other')),
    is_distributor boolean not null default false,
    credit_limit   numeric(14,2) not null default 0 check (credit_limit >= 0),
    contact_person text,
    phone          text,
    email          text,
    address        text,
    is_active      boolean not null default true,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    unique (factory_id, code)
);

create table if not exists public.sales_orders (
    id            uuid primary key default gen_random_uuid(),
    factory_id    uuid not null references public.factories (id) on delete restrict,
    customer_id   uuid not null references public.customers (id) on delete restrict,
    so_number     text not null unique,
    order_date    date not null default current_date,
    status        text not null default 'draft'
        check (status in ('draft', 'confirmed', 'partially_delivered', 'delivered', 'cancelled')),
    notes         text,
    created_by    uuid references auth.users (id) on delete set null default auth.uid(),
    confirmed_by  uuid references auth.users (id) on delete set null,
    confirmed_at  timestamptz,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);

create table if not exists public.sales_order_items (
    id                 uuid primary key default gen_random_uuid(),
    sales_order_id     uuid not null references public.sales_orders (id) on delete cascade,
    factory_id         uuid not null references public.factories (id) on delete restrict,
    item_id            uuid not null references public.items (id) on delete restrict,
    quantity_ordered   numeric(14,3) not null check (quantity_ordered > 0),
    quantity_delivered numeric(14,3) not null default 0 check (quantity_delivered >= 0),
    unit_price         numeric(14,4) not null check (unit_price >= 0),
    unique (sales_order_id, item_id),
    check (quantity_delivered <= quantity_ordered)
);

create table if not exists public.sales_payments (
    id             uuid primary key default gen_random_uuid(),
    factory_id     uuid not null references public.factories (id) on delete restrict,
    customer_id    uuid not null references public.customers (id) on delete restrict,
    payment_number text not null unique,
    payment_date   date not null default current_date,
    amount         numeric(14,2) not null check (amount > 0),
    method         text not null check (method in ('cash', 'bank_transfer', 'cheque', 'pos', 'other')),
    reference      text,
    notes          text,
    created_by     uuid references auth.users (id) on delete set null default auth.uid(),
    created_at     timestamptz not null default now()
);

create table if not exists public.deliveries (
    id                 uuid primary key default gen_random_uuid(),
    factory_id         uuid not null references public.factories (id) on delete restrict,
    sales_order_id     uuid not null references public.sales_orders (id) on delete restrict,
    customer_id        uuid not null references public.customers (id) on delete restrict,
    sales_order_item_id uuid not null references public.sales_order_items (id) on delete restrict,
    delivery_number    text not null,
    delivery_date      date not null default current_date,
    warehouse_id       uuid not null references public.warehouses (id) on delete restrict,
    quantity           numeric(14,3) not null check (quantity > 0),
    unit_cost          numeric(14,4) not null default 0 check (unit_cost >= 0),
    unit_price         numeric(14,4) not null check (unit_price >= 0),
    driver_name        text,
    status             text not null default 'scheduled'
        check (status in ('scheduled', 'dispatched', 'delivered', 'cancelled')),
    notes              text,
    created_by         uuid references auth.users (id) on delete set null default auth.uid(),
    delivered_at       timestamptz,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now(),
    unique (sales_order_item_id, delivery_number)
);

create index if not exists customers_factory_idx on public.customers (factory_id, code);
create index if not exists sales_orders_factory_idx on public.sales_orders (factory_id, order_date desc);
create index if not exists sales_order_items_order_idx on public.sales_order_items (sales_order_id);
create index if not exists sales_payments_factory_idx on public.sales_payments (factory_id, payment_date desc);
create index if not exists deliveries_factory_idx on public.deliveries (factory_id, delivery_date desc);
create index if not exists deliveries_order_idx on public.deliveries (sales_order_id);

-- One 'issue' ledger movement per delivered line; blocks duplicate stock posting.
create unique index if not exists stock_ledger_sales_delivery_posting_idx
    on public.stock_ledger (reference_type, reference_id, movement_type)
    where reference_type = 'sales_delivery';

-- ---------------------------------------------------------------------------
-- Helpers
-- ---------------------------------------------------------------------------
create or replace function public.can_manage_sales(p_factory_id uuid)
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

create or replace function public.can_create_sales_order(p_factory_id uuid)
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
                  and p.role in ('factory_manager', 'sales_delivery_officer')
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.can_record_sales_payment(p_factory_id uuid)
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
                  and p.role in ('accounts_payroll_officer', 'sales_delivery_officer')
                  and p.factory_id = p_factory_id
            )
        )
$$;

/** Stock visible to a factory, read from Phase 3 inventory balances. */
create or replace function public.available_stock(p_factory_id uuid, p_item_id uuid)
returns numeric
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(pg_catalog.sum(b.quantity), 0)
    from public.inventory_balances b
    where b.factory_id = p_factory_id and b.item_id = p_item_id
$$;

-- ---------------------------------------------------------------------------
-- Integrity guards
-- ---------------------------------------------------------------------------
create or replace function public.set_sales_item_factory()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    select so.factory_id into new.factory_id
    from public.sales_orders so
    where so.id = new.sales_order_id;
    return new;
end
$$;

drop trigger if exists sales_order_items_set_factory on public.sales_order_items;
create trigger sales_order_items_set_factory
before insert or update of sales_order_id on public.sales_order_items
for each row execute function public.set_sales_item_factory();

create or replace function public.sales_order_status_guard()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if old.status in ('delivered', 'cancelled') then
        raise exception 'delivered or cancelled sales orders are final';
    end if;
    if new.status = 'confirmed' and old.status <> 'draft' then
        raise exception 'only draft sales orders can be confirmed';
    end if;
    if new.status in ('partially_delivered', 'delivered')
       and old.status not in ('confirmed', 'partially_delivered') then
        raise exception 'only confirmed sales orders can be delivered';
    end if;
    if new.status = 'cancelled' and old.status not in ('draft', 'confirmed') then
        raise exception 'only draft or confirmed sales orders can be cancelled';
    end if;
    new.updated_at := now();
    return new;
end
$$;

drop trigger if exists sales_orders_status_guard on public.sales_orders;
create trigger sales_orders_status_guard
before update on public.sales_orders
for each row execute function public.sales_order_status_guard();

create or replace function public.delivery_status_guard()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if old.status in ('delivered', 'cancelled') then
        raise exception 'delivered or cancelled deliveries are final';
    end if;
    if new.status = 'dispatched' and old.status <> 'scheduled' then
        raise exception 'only scheduled deliveries can be dispatched';
    end if;
    if new.status = 'delivered' and old.status <> 'dispatched' then
        raise exception 'only dispatched deliveries can be marked delivered';
    end if;
    if new.status = 'cancelled' and old.status not in ('scheduled', 'dispatched') then
        raise exception 'only scheduled or dispatched deliveries can be cancelled';
    end if;
    new.updated_at := now();
    return new;
end
$$;

drop trigger if exists deliveries_status_guard on public.deliveries;
create trigger deliveries_status_guard
before update on public.deliveries
for each row execute function public.delivery_status_guard();

drop trigger if exists customers_set_updated_at on public.customers;
create trigger customers_set_updated_at
before update on public.customers
for each row execute function public.set_updated_at();

-- ---------------------------------------------------------------------------
-- Atomic RPCs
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
set search_path = ''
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

create or replace function public.confirm_sales_order(p_sales_order_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_order public.sales_orders%rowtype;
    v_customer public.customers%rowtype;
    v_outstanding numeric(14,2);
    v_total numeric(14,2);
begin
    select so.* into v_order
    from public.sales_orders so where so.id = p_sales_order_id for update;
    if not found then
        raise exception 'sales order not found';
    end if;
    if not public.can_manage_sales(v_order.factory_id) then
        raise exception 'only the owner or factory manager can confirm sales orders';
    end if;
    if v_order.status <> 'draft' then
        raise exception 'only draft sales orders can be confirmed';
    end if;

    select c.* into v_customer from public.customers c where c.id = v_order.customer_id;
    select coalesce(pg_catalog.sum(soi.quantity_ordered * soi.unit_price), 0) into v_total
    from public.sales_order_items soi where soi.sales_order_id = p_sales_order_id;

    if v_customer.credit_limit > 0 then
        select coalesce(pg_catalog.sum(d.quantity * d.unit_price), 0)
               - coalesce((select pg_catalog.sum(sp.amount) from public.sales_payments sp
                            where sp.customer_id = v_order.customer_id), 0)
        into v_outstanding
        from public.deliveries d
        where d.customer_id = v_order.customer_id and d.status = 'delivered';
        if coalesce(v_outstanding, 0) + v_total > v_customer.credit_limit then
            raise exception 'order would exceed the customer credit limit';
        end if;
    end if;

    update public.sales_orders so
    set status = 'confirmed', confirmed_by = auth.uid(), confirmed_at = now()
    where so.id = p_sales_order_id;
end
$$;

create or replace function public.cancel_sales_order(p_sales_order_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_order public.sales_orders%rowtype;
begin
    select so.* into v_order
    from public.sales_orders so where so.id = p_sales_order_id for update;
    if not found then
        raise exception 'sales order not found';
    end if;
    if not (
        public.can_manage_sales(v_order.factory_id)
        or (v_order.created_by = auth.uid() and v_order.status = 'draft')
    ) then
        raise exception 'not allowed to cancel this sales order';
    end if;

    update public.sales_orders so
    set status = 'cancelled'
    where so.id = p_sales_order_id and so.status in ('draft', 'confirmed');
    if not found then
        raise exception 'only draft or confirmed sales orders can be cancelled';
    end if;
end
$$;

/** Schedules one or more delivery lines; driver assignment comes later. */
create or replace function public.create_delivery(
    p_sales_order_id uuid,
    p_warehouse_id uuid,
    p_delivery_date date,
    p_lines jsonb,
    p_notes text default null
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_order public.sales_orders%rowtype;
    v_warehouse public.warehouses%rowtype;
    v_delivery_number text;
    v_line record;
    v_item public.sales_order_items%rowtype;
    v_scheduled numeric(14,3);
    v_available numeric(14,3);
begin
    select so.* into v_order
    from public.sales_orders so where so.id = p_sales_order_id for update;
    if not found then
        raise exception 'sales order not found';
    end if;
    if v_order.status not in ('confirmed', 'partially_delivered') then
        raise exception 'only confirmed sales orders can be delivered';
    end if;
    if not public.can_create_sales_order(v_order.factory_id) then
        raise exception 'not allowed to deliver in this factory';
    end if;

    select w.* into v_warehouse from public.warehouses w where w.id = p_warehouse_id;
    if not found or v_warehouse.factory_id <> v_order.factory_id then
        raise exception 'warehouse must belong to the sales order factory';
    end if;
    if p_lines is null or pg_catalog.jsonb_array_length(p_lines) = 0 then
        raise exception 'at least one delivery line is required';
    end if;

    v_delivery_number := 'DEL-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
        pg_catalog.lpad(pg_catalog.nextval('public.delivery_seq')::text, 6, '0');

    for v_line in
        select x.sales_order_item_id, x.quantity
        from pg_catalog.jsonb_to_recordset(p_lines)
            as x(sales_order_item_id uuid, quantity numeric)
    loop
        if coalesce(v_line.quantity, 0) <= 0 then
            raise exception 'delivery quantity must be positive';
        end if;

        select soi.* into v_item
        from public.sales_order_items soi
        where soi.id = v_line.sales_order_item_id
          and soi.sales_order_id = p_sales_order_id
        for update;
        if not found then
            raise exception 'line does not belong to this sales order';
        end if;

        select coalesce(pg_catalog.sum(d.quantity), 0) into v_scheduled
        from public.deliveries d
        where d.sales_order_item_id = v_item.id and d.status <> 'cancelled';
        if v_scheduled + v_line.quantity > v_item.quantity_ordered then
            raise exception 'cannot schedule more than the outstanding order quantity';
        end if;

        select coalesce(pg_catalog.sum(b.quantity), 0) into v_available
        from public.inventory_balances b
        where b.warehouse_id = p_warehouse_id and b.item_id = v_item.item_id;
        if v_available < v_line.quantity then
            raise exception 'insufficient stock for this delivery line';
        end if;

        insert into public.deliveries
            (factory_id, sales_order_id, customer_id, sales_order_item_id,
             delivery_number, delivery_date, warehouse_id, quantity, unit_cost,
             unit_price, status, notes, created_by)
        values
            (v_order.factory_id, p_sales_order_id, v_order.customer_id, v_item.id,
             v_delivery_number, coalesce(p_delivery_date, current_date), p_warehouse_id,
             v_line.quantity, 0, v_item.unit_price, 'scheduled', p_notes, auth.uid());
    end loop;

    return v_delivery_number;
end
$$;

/** Assigning a driver dispatches, but never delivers. */
create or replace function public.dispatch_delivery(
    p_delivery_id uuid,
    p_driver_name text
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_delivery public.deliveries%rowtype;
begin
    select d.* into v_delivery
    from public.deliveries d where d.id = p_delivery_id for update;
    if not found then
        raise exception 'delivery not found';
    end if;
    if not public.can_create_sales_order(v_delivery.factory_id) then
        raise exception 'not allowed to dispatch deliveries in this factory';
    end if;
    if v_delivery.status <> 'scheduled' then
        raise exception 'only scheduled deliveries can be dispatched';
    end if;
    if p_driver_name is null or pg_catalog.length(pg_catalog.trim(p_driver_name)) = 0 then
        raise exception 'a driver name is required to dispatch';
    end if;

    update public.deliveries d
    set status = 'dispatched', driver_name = pg_catalog.trim(p_driver_name)
    where d.delivery_number = v_delivery.delivery_number and d.status = 'scheduled';
end
$$;

/** Issues stock through Phase 3 and marks the whole delivery delivered atomically. */
create or replace function public.complete_delivery(p_delivery_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_first public.deliveries%rowtype;
    v_line public.deliveries%rowtype;
    v_unit_cost numeric(14,4);
    v_all_delivered boolean;
begin
    select d.* into v_first
    from public.deliveries d where d.id = p_delivery_id for update;
    if not found then
        raise exception 'delivery not found';
    end if;
    if not public.can_create_sales_order(v_first.factory_id) then
        raise exception 'not allowed to complete deliveries in this factory';
    end if;
    if v_first.status <> 'dispatched' then
        raise exception 'only dispatched deliveries can be completed';
    end if;

    for v_line in
        select d.* from public.deliveries d
        where d.delivery_number = v_first.delivery_number
        for update
    loop
        if v_line.status <> 'dispatched' then
            raise exception 'all lines must be dispatched before completion';
        end if;

        select coalesce(b.weighted_avg_cost, 0) into v_unit_cost
        from public.inventory_balances b
        where b.warehouse_id = v_line.warehouse_id and b.item_id = (
            select soi.item_id from public.sales_order_items soi where soi.id = v_line.sales_order_item_id
        );
        if coalesce(v_unit_cost, 0) = 0 and not exists (
            select 1 from public.inventory_balances b
            where b.warehouse_id = v_line.warehouse_id
              and b.item_id = (select soi.item_id from public.sales_order_items soi where soi.id = v_line.sales_order_item_id)
        ) then
            raise exception 'no stock balance for this delivery line';
        end if;

        perform public.apply_stock_movement(
            v_line.factory_id, v_line.warehouse_id,
            (select soi.item_id from public.sales_order_items soi where soi.id = v_line.sales_order_item_id),
            'issue', -v_line.quantity, v_unit_cost,
            'sales_delivery', v_line.id,
            'Sales delivery ' || v_line.delivery_number
        );

        update public.deliveries d
        set status = 'delivered', unit_cost = v_unit_cost, delivered_at = now()
        where d.id = v_line.id;

        update public.sales_order_items soi
        set quantity_delivered = soi.quantity_delivered + v_line.quantity
        where soi.id = v_line.sales_order_item_id;
    end loop;

    select pg_catalog.bool_and(soi.quantity_delivered >= soi.quantity_ordered)
    into v_all_delivered
    from public.sales_order_items soi
    where soi.sales_order_id = v_first.sales_order_id;

    update public.sales_orders so
    set status = case when v_all_delivered then 'delivered' else 'partially_delivered' end
    where so.id = v_first.sales_order_id;

    return v_first.delivery_number;
end
$$;

create or replace function public.cancel_delivery(p_delivery_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_delivery public.deliveries%rowtype;
begin
    select d.* into v_delivery
    from public.deliveries d where d.id = p_delivery_id for update;
    if not found then
        raise exception 'delivery not found';
    end if;
    if not (
        public.can_manage_sales(v_delivery.factory_id)
        or (v_delivery.created_by = auth.uid() and v_delivery.status = 'scheduled')
    ) then
        raise exception 'not allowed to cancel this delivery';
    end if;

    update public.deliveries d
    set status = 'cancelled'
    where d.delivery_number = v_delivery.delivery_number
      and d.status in ('scheduled', 'dispatched');
    if not found then
        raise exception 'only scheduled or dispatched deliveries can be cancelled';
    end if;
end
$$;

/** Payments are explicit; balances below are derived, never a stored paid flag. */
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
set search_path = ''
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

/** Derived customer balances: delivered sales value minus recorded payments. */
create or replace function public.customer_balances(p_factory_id uuid default null)
returns table (
    customer_id uuid,
    customer_code text,
    customer_name text,
    is_distributor boolean,
    delivered_total numeric,
    paid_total numeric,
    outstanding numeric,
    credit_limit numeric
)
language sql
stable
security definer
set search_path = ''
as $$
    with delivered as (
        select d.customer_id, pg_catalog.sum(d.quantity * d.unit_price) as total
        from public.deliveries d
        where d.status = 'delivered'
        group by d.customer_id
    ),
    paid as (
        select sp.customer_id, pg_catalog.sum(sp.amount) as total
        from public.sales_payments sp
        group by sp.customer_id
    )
    select c.id, c.code, c.name, c.is_distributor,
        coalesce(delivered.total, 0),
        coalesce(paid.total, 0),
        coalesce(delivered.total, 0) - coalesce(paid.total, 0),
        c.credit_limit
    from public.customers c
    left join delivered on delivered.customer_id = c.id
    left join paid on paid.customer_id = c.id
    where public.can_access_factory(c.factory_id)
      and (p_factory_id is null or c.factory_id = p_factory_id)
    order by c.code
$$;

/** Top distributor sales by delivered value, with derived payment status. */
create or replace function public.top_distributor_sales(
    p_factory_id uuid default null,
    p_limit integer default 10
)
returns table (
    customer_id uuid,
    customer_code text,
    customer_name text,
    delivered_value numeric,
    paid numeric,
    outstanding numeric
)
language sql
stable
security definer
set search_path = ''
as $$
    with delivered as (
        select d.customer_id, pg_catalog.sum(d.quantity * d.unit_price) as total
        from public.deliveries d
        where d.status = 'delivered'
        group by d.customer_id
    ),
    paid as (
        select sp.customer_id, pg_catalog.sum(sp.amount) as total
        from public.sales_payments sp
        group by sp.customer_id
    )
    select c.id, c.code, c.name,
        coalesce(delivered.total, 0),
        coalesce(paid.total, 0),
        coalesce(delivered.total, 0) - coalesce(paid.total, 0)
    from public.customers c
    left join delivered on delivered.customer_id = c.id
    left join paid on paid.customer_id = c.id
    where c.is_distributor
      and public.can_access_factory(c.factory_id)
      and (p_factory_id is null or c.factory_id = p_factory_id)
    order by coalesce(delivered.total, 0) desc, c.code
    limit pg_catalog.greatest(coalesce(p_limit, 10), 1)
$$;

-- ---------------------------------------------------------------------------
-- Row Level Security
-- ---------------------------------------------------------------------------
alter table public.customers         enable row level security;
alter table public.sales_orders      enable row level security;
alter table public.sales_order_items enable row level security;
alter table public.sales_payments    enable row level security;
alter table public.deliveries        enable row level security;

drop policy if exists "customers_select_scoped" on public.customers;
create policy "customers_select_scoped" on public.customers
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "customers_write_scoped" on public.customers;
create policy "customers_write_scoped" on public.customers
for all to authenticated
using (public.can_manage_sales(factory_id))
with check (public.can_manage_sales(factory_id));

drop policy if exists "sales_orders_select_scoped" on public.sales_orders;
create policy "sales_orders_select_scoped" on public.sales_orders
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "sales_order_items_select_scoped" on public.sales_order_items;
create policy "sales_order_items_select_scoped" on public.sales_order_items
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "sales_payments_select_scoped" on public.sales_payments;
create policy "sales_payments_select_scoped" on public.sales_payments
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "deliveries_select_scoped" on public.deliveries;
create policy "deliveries_select_scoped" on public.deliveries
for select to authenticated
using (public.can_access_factory(factory_id));

-- No write policies on orders/items/payments/deliveries: all writes go through RPCs.

-- ---------------------------------------------------------------------------
-- Grants: anon gets nothing; clients get reads + the RPCs below.
-- ---------------------------------------------------------------------------
grant usage on schema public to authenticated;
grant select, insert, update, delete on public.customers to authenticated;
grant select on public.sales_orders, public.sales_order_items,
    public.sales_payments, public.deliveries to authenticated;
grant usage, select on all sequences in schema public to authenticated;

grant execute on function public.can_manage_sales(uuid) to authenticated;
grant execute on function public.can_create_sales_order(uuid) to authenticated;
grant execute on function public.can_record_sales_payment(uuid) to authenticated;
grant execute on function public.available_stock(uuid, uuid) to authenticated;
grant execute on function public.create_sales_order(uuid, date, text, jsonb) to authenticated;
grant execute on function public.confirm_sales_order(uuid) to authenticated;
grant execute on function public.cancel_sales_order(uuid) to authenticated;
grant execute on function public.create_delivery(uuid, uuid, date, jsonb, text) to authenticated;
grant execute on function public.dispatch_delivery(uuid, text) to authenticated;
grant execute on function public.complete_delivery(uuid) to authenticated;
grant execute on function public.cancel_delivery(uuid) to authenticated;
grant execute on function public.record_sales_payment(uuid, date, numeric, text, text, text) to authenticated;
grant execute on function public.customer_balances(uuid) to authenticated;
grant execute on function public.top_distributor_sales(uuid, integer) to authenticated;

revoke all on public.customers, public.sales_orders, public.sales_order_items,
    public.sales_payments, public.deliveries from anon;

-- Frozen factories/warehouses and migrations 001-004 remain unchanged.
-- No seed rows: customers, orders, payments and deliveries are entered by staff.
