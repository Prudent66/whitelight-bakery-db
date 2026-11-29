-- Phase 4: suppliers, purchase orders, goods receipts and supplier payments.
-- Requires 001 (factories, profiles, can_access_factory, set_updated_at) and
-- 003 (items, warehouses, public.apply_stock_movement, stock_ledger).
--
-- Access model:
--   * owner                 -> all 7 factories
--   * factory staff         -> only their assigned factory
--   * anon                  -> no access
-- Goods receipts are posted atomically through public.receive_goods(); they
-- create stock_ledger 'receipt' movements via Phase 3 and can never over-receive
-- or post twice. Invoices are never auto-paid: payment status is derived only
-- from supplier_payments rows.

create extension if not exists pgcrypto;

create sequence if not exists public.purchase_order_seq;
create sequence if not exists public.goods_receipt_seq;
create sequence if not exists public.supplier_payment_seq;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------
create table if not exists public.suppliers (
    id                  uuid primary key default gen_random_uuid(),
    factory_id          uuid not null references public.factories (id) on delete restrict,
    code                text not null,
    name                text not null,
    contact_person      text,
    phone               text,
    email               text,
    address             text,
    payment_terms_days  integer not null default 0 check (payment_terms_days >= 0),
    is_active           boolean not null default true,
    created_at          timestamptz not null default now(),
    updated_at          timestamptz not null default now(),
    unique (factory_id, code)
);

create table if not exists public.purchase_orders (
    id            uuid primary key default gen_random_uuid(),
    factory_id    uuid not null references public.factories (id) on delete restrict,
    supplier_id   uuid not null references public.suppliers (id) on delete restrict,
    po_number     text not null unique,
    order_date    date not null default current_date,
    expected_date date,
    status        text not null default 'draft'
        check (status in ('draft', 'approved', 'partially_received', 'received', 'cancelled')),
    notes         text,
    created_by    uuid references auth.users (id) on delete set null default auth.uid(),
    approved_by   uuid references auth.users (id) on delete set null,
    approved_at   timestamptz,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);

create table if not exists public.purchase_order_items (
    id                 uuid primary key default gen_random_uuid(),
    purchase_order_id  uuid not null references public.purchase_orders (id) on delete cascade,
    factory_id         uuid not null references public.factories (id) on delete restrict,
    item_id            uuid not null references public.items (id) on delete restrict,
    quantity_ordered   numeric(14,3) not null check (quantity_ordered > 0),
    quantity_received  numeric(14,3) not null default 0 check (quantity_received >= 0),
    unit_cost          numeric(14,4) not null check (unit_cost >= 0),
    unique (purchase_order_id, item_id),
    check (quantity_received <= quantity_ordered)
);

create table if not exists public.goods_receipts (
    id                     uuid primary key default gen_random_uuid(),
    factory_id             uuid not null references public.factories (id) on delete restrict,
    supplier_id            uuid not null references public.suppliers (id) on delete restrict,
    purchase_order_id      uuid not null references public.purchase_orders (id) on delete restrict,
    purchase_order_item_id uuid not null references public.purchase_order_items (id) on delete restrict,
    receipt_number         text not null,
    receipt_date           date not null default current_date,
    warehouse_id           uuid not null references public.warehouses (id) on delete restrict,
    quantity               numeric(14,3) not null check (quantity > 0),
    unit_cost              numeric(14,4) not null check (unit_cost >= 0),
    notes                  text,
    created_by             uuid references auth.users (id) on delete set null default auth.uid(),
    created_at             timestamptz not null default now(),
    unique (purchase_order_item_id, receipt_number)
);

create table if not exists public.supplier_payments (
    id             uuid primary key default gen_random_uuid(),
    factory_id     uuid not null references public.factories (id) on delete restrict,
    supplier_id    uuid not null references public.suppliers (id) on delete restrict,
    payment_number text not null unique,
    payment_date   date not null default current_date,
    amount         numeric(14,2) not null check (amount > 0),
    method         text not null check (method in ('cash', 'bank_transfer', 'cheque', 'other')),
    reference      text,
    notes          text,
    created_by     uuid references auth.users (id) on delete set null default auth.uid(),
    created_at     timestamptz not null default now()
);

create index if not exists suppliers_factory_idx on public.suppliers (factory_id, code);
create index if not exists purchase_orders_factory_idx on public.purchase_orders (factory_id, order_date desc);
create index if not exists purchase_order_items_po_idx on public.purchase_order_items (purchase_order_id);
create index if not exists goods_receipts_factory_idx on public.goods_receipts (factory_id, receipt_date desc);
create index if not exists goods_receipts_po_idx on public.goods_receipts (purchase_order_id);
create index if not exists supplier_payments_factory_idx on public.supplier_payments (factory_id, payment_date desc);

-- One ledger 'receipt' movement per goods receipt row; prevents double posting.
create unique index if not exists stock_ledger_goods_receipt_posting_idx
    on public.stock_ledger (reference_type, reference_id, movement_type)
    where reference_type = 'goods_receipt';

-- ---------------------------------------------------------------------------
-- Role helpers
-- ---------------------------------------------------------------------------
create or replace function public.can_create_purchase_order(p_factory_id uuid)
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
                  and p.role in ('factory_manager', 'store_keeper')
                  and p.factory_id = p_factory_id
            )
        )
$$;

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

create or replace function public.can_post_goods_receipt(p_factory_id uuid)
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
                  and p.role in ('factory_manager', 'store_keeper')
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.can_manage_supplier_payments(p_factory_id uuid)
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
                  and p.role = 'accounts_payroll_officer'
                  and p.factory_id = p_factory_id
            )
        )
$$;

-- ---------------------------------------------------------------------------
-- Integrity guards
-- ---------------------------------------------------------------------------
create or replace function public.set_po_item_factory()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    select po.factory_id into new.factory_id
    from public.purchase_orders po
    where po.id = new.purchase_order_id;
    return new;
end
$$;

drop trigger if exists purchase_order_items_set_factory on public.purchase_order_items;
create trigger purchase_order_items_set_factory
before insert or update of purchase_order_id on public.purchase_order_items
for each row execute function public.set_po_item_factory();

create or replace function public.purchase_order_status_guard()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if old.status in ('received', 'cancelled') then
        raise exception 'received or cancelled purchase orders are final';
    end if;
    if new.status = 'approved' and old.status <> 'draft' then
        raise exception 'only draft purchase orders can be approved';
    end if;
    if new.status in ('partially_received', 'received')
       and old.status not in ('approved', 'partially_received') then
        raise exception 'only approved purchase orders can be received';
    end if;
    if new.status = 'cancelled' and old.status not in ('draft', 'approved') then
        raise exception 'only draft or approved purchase orders can be cancelled';
    end if;
    new.updated_at := now();
    return new;
end
$$;

drop trigger if exists purchase_orders_status_guard on public.purchase_orders;
create trigger purchase_orders_status_guard
before update on public.purchase_orders
for each row execute function public.purchase_order_status_guard();

create or replace function public.reject_goods_receipt_mutation()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    raise exception 'goods receipts are immutable; post a new receipt or stock adjustment instead';
end
$$;

drop trigger if exists goods_receipts_immutable on public.goods_receipts;
create trigger goods_receipts_immutable
before update or delete on public.goods_receipts
for each row execute function public.reject_goods_receipt_mutation();

drop trigger if exists suppliers_set_updated_at on public.suppliers;
create trigger suppliers_set_updated_at
before update on public.suppliers
for each row execute function public.set_updated_at();

-- ---------------------------------------------------------------------------
-- Atomic RPCs
-- ---------------------------------------------------------------------------
create or replace function public.create_purchase_order(
    p_supplier_id uuid,
    p_order_date date,
    p_expected_date date,
    p_notes text,
    p_items jsonb
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_supplier public.suppliers%rowtype;
    v_po_id uuid;
    v_line record;
begin
    select s.* into v_supplier from public.suppliers s where s.id = p_supplier_id;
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
         coalesce(p_order_date, current_date), p_expected_date, 'draft', p_notes, auth.uid())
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
            (v_po_id, v_supplier.factory_id, v_line.item_id, v_line.quantity, 0, v_line.unit_cost);
    end loop;

    return v_po_id;
end
$$;

create or replace function public.approve_purchase_order(p_purchase_order_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_po public.purchase_orders%rowtype;
begin
    select po.* into v_po
    from public.purchase_orders po where po.id = p_purchase_order_id for update;
    if not found then
        raise exception 'purchase order not found';
    end if;
    if not public.can_manage_purchasing(v_po.factory_id) then
        raise exception 'only the owner or factory manager can approve purchase orders';
    end if;
    if v_po.status <> 'draft' then
        raise exception 'only draft purchase orders can be approved';
    end if;

    update public.purchase_orders po
    set status = 'approved', approved_by = auth.uid(), approved_at = now()
    where po.id = p_purchase_order_id;
end
$$;

create or replace function public.cancel_purchase_order(p_purchase_order_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_po public.purchase_orders%rowtype;
begin
    select po.* into v_po
    from public.purchase_orders po where po.id = p_purchase_order_id for update;
    if not found then
        raise exception 'purchase order not found';
    end if;
    if not (
        public.can_manage_purchasing(v_po.factory_id)
        or (v_po.created_by = auth.uid() and v_po.status = 'draft')
    ) then
        raise exception 'not allowed to cancel this purchase order';
    end if;

    update public.purchase_orders po
    set status = 'cancelled'
    where po.id = p_purchase_order_id and po.status in ('draft', 'approved');
    if not found then
        raise exception 'only draft or approved purchase orders can be cancelled';
    end if;
end
$$;

/** Posts one or more partial deliveries atomically, including stock movements. */
create or replace function public.receive_goods(
    p_purchase_order_id uuid,
    p_warehouse_id uuid,
    p_receipt_date date,
    p_lines jsonb,
    p_notes text default null
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_po public.purchase_orders%rowtype;
    v_warehouse public.warehouses%rowtype;
    v_receipt_number text;
    v_line record;
    v_item public.purchase_order_items%rowtype;
    v_remaining numeric(14,3);
    v_receipt_id uuid;
    v_all_received boolean;
begin
    select po.* into v_po
    from public.purchase_orders po where po.id = p_purchase_order_id for update;
    if not found then
        raise exception 'purchase order not found';
    end if;
    if v_po.status not in ('approved', 'partially_received') then
        raise exception 'only approved or partially received orders can be received';
    end if;
    if not public.can_post_goods_receipt(v_po.factory_id) then
        raise exception 'not allowed to receive goods in this factory';
    end if;

    select w.* into v_warehouse from public.warehouses w where w.id = p_warehouse_id;
    if not found or v_warehouse.factory_id <> v_po.factory_id then
        raise exception 'warehouse must belong to the purchase order factory';
    end if;
    if p_lines is null or pg_catalog.jsonb_array_length(p_lines) = 0 then
        raise exception 'at least one received line is required';
    end if;

    v_receipt_number := 'GR-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
        pg_catalog.lpad(pg_catalog.nextval('public.goods_receipt_seq')::text, 6, '0');

    for v_line in
        select x.purchase_order_item_id, x.quantity
        from pg_catalog.jsonb_to_recordset(p_lines)
            as x(purchase_order_item_id uuid, quantity numeric)
    loop
        if coalesce(v_line.quantity, 0) <= 0 then
            raise exception 'received quantity must be positive';
        end if;

        select poi.* into v_item
        from public.purchase_order_items poi
        where poi.id = v_line.purchase_order_item_id
          and poi.purchase_order_id = p_purchase_order_id
        for update;
        if not found then
            raise exception 'line does not belong to this purchase order';
        end if;

        v_remaining := v_item.quantity_ordered - v_item.quantity_received;
        if v_line.quantity > v_remaining then
            raise exception 'cannot receive more than the outstanding quantity';
        end if;

        insert into public.goods_receipts
            (factory_id, supplier_id, purchase_order_id, purchase_order_item_id,
             receipt_number, receipt_date, warehouse_id, quantity, unit_cost, notes, created_by)
        values
            (v_po.factory_id, v_po.supplier_id, p_purchase_order_id, v_item.id,
             v_receipt_number, coalesce(p_receipt_date, current_date), p_warehouse_id,
             v_line.quantity, v_item.unit_cost, p_notes, auth.uid())
        returning id into v_receipt_id;

        update public.purchase_order_items poi
        set quantity_received = poi.quantity_received + v_line.quantity
        where poi.id = v_item.id;

        perform public.apply_stock_movement(
            v_po.factory_id, p_warehouse_id, v_item.item_id,
            'receipt', v_line.quantity, v_item.unit_cost,
            'goods_receipt', v_receipt_id,
            'Goods receipt ' || v_receipt_number
        );
    end loop;

    select pg_catalog.bool_and(poi.quantity_received >= poi.quantity_ordered)
    into v_all_received
    from public.purchase_order_items poi
    where poi.purchase_order_id = p_purchase_order_id;

    update public.purchase_orders po
    set status = case when v_all_received then 'received' else 'partially_received' end
    where po.id = p_purchase_order_id;

    return v_receipt_number;
end
$$;

/** Payments are explicit records; no invoice/payment status is inferred here. */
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
set search_path = ''
as $$
declare
    v_supplier public.suppliers%rowtype;
    v_payment_id uuid;
begin
    select s.* into v_supplier from public.suppliers s where s.id = p_supplier_id;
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
        (factory_id, supplier_id, payment_number, payment_date, amount, method, reference, notes, created_by)
    values
        (v_supplier.factory_id, p_supplier_id,
         'PAY-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(pg_catalog.nextval('public.supplier_payment_seq')::text, 6, '0'),
         coalesce(p_payment_date, current_date), p_amount, p_method, p_reference, p_notes, auth.uid())
    returning id into v_payment_id;

    return v_payment_id;
end
$$;

/** Derived balances: received value minus recorded payments; never a stored paid flag. */
create or replace function public.supplier_balances(p_factory_id uuid default null)
returns table (
    supplier_id uuid,
    supplier_code text,
    supplier_name text,
    received_total numeric,
    paid_total numeric,
    outstanding numeric
)
language sql
stable
security definer
set search_path = ''
as $$
    with received as (
        select gr.supplier_id, pg_catalog.sum(gr.quantity * gr.unit_cost) as total
        from public.goods_receipts gr
        group by gr.supplier_id
    ),
    paid as (
        select sp.supplier_id, pg_catalog.sum(sp.amount) as total
        from public.supplier_payments sp
        group by sp.supplier_id
    )
    select s.id, s.code, s.name,
        coalesce(received.total, 0),
        coalesce(paid.total, 0),
        coalesce(received.total, 0) - coalesce(paid.total, 0)
    from public.suppliers s
    left join received on received.supplier_id = s.id
    left join paid on paid.supplier_id = s.id
    where public.can_access_factory(s.factory_id)
      and (p_factory_id is null or s.factory_id = p_factory_id)
    order by s.code
$$;

-- ---------------------------------------------------------------------------
-- Row Level Security
-- ---------------------------------------------------------------------------
alter table public.suppliers             enable row level security;
alter table public.purchase_orders       enable row level security;
alter table public.purchase_order_items  enable row level security;
alter table public.goods_receipts        enable row level security;
alter table public.supplier_payments     enable row level security;

drop policy if exists "suppliers_select_scoped" on public.suppliers;
create policy "suppliers_select_scoped" on public.suppliers
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "suppliers_write_scoped" on public.suppliers;
create policy "suppliers_write_scoped" on public.suppliers
for all to authenticated
using (public.can_manage_purchasing(factory_id))
with check (public.can_manage_purchasing(factory_id));

drop policy if exists "purchase_orders_select_scoped" on public.purchase_orders;
create policy "purchase_orders_select_scoped" on public.purchase_orders
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "purchase_order_items_select_scoped" on public.purchase_order_items;
create policy "purchase_order_items_select_scoped" on public.purchase_order_items
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "goods_receipts_select_scoped" on public.goods_receipts;
create policy "goods_receipts_select_scoped" on public.goods_receipts
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "supplier_payments_select_scoped" on public.supplier_payments;
create policy "supplier_payments_select_scoped" on public.supplier_payments
for select to authenticated
using (public.can_access_factory(factory_id));

-- No write policies on POs/items/receipts/payments: all writes go through RPCs.

-- ---------------------------------------------------------------------------
-- Grants: anon gets nothing; clients get reads + the RPCs below.
-- ---------------------------------------------------------------------------
grant usage on schema public to authenticated;
grant select, insert, update, delete on public.suppliers to authenticated;
grant select on public.purchase_orders, public.purchase_order_items,
    public.goods_receipts, public.supplier_payments to authenticated;
grant usage, select on all sequences in schema public to authenticated;

grant execute on function public.can_create_purchase_order(uuid) to authenticated;
grant execute on function public.can_manage_purchasing(uuid) to authenticated;
grant execute on function public.can_post_goods_receipt(uuid) to authenticated;
grant execute on function public.can_manage_supplier_payments(uuid) to authenticated;
grant execute on function public.create_purchase_order(uuid, date, date, text, jsonb) to authenticated;
grant execute on function public.approve_purchase_order(uuid) to authenticated;
grant execute on function public.cancel_purchase_order(uuid) to authenticated;
grant execute on function public.receive_goods(uuid, uuid, date, jsonb, text) to authenticated;
grant execute on function public.record_supplier_payment(uuid, date, numeric, text, text, text) to authenticated;
grant execute on function public.supplier_balances(uuid) to authenticated;

revoke all on public.suppliers, public.purchase_orders, public.purchase_order_items,
    public.goods_receipts, public.supplier_payments from anon;

-- Frozen factories/warehouses and all earlier migrations remain unchanged.
-- No supplier or payment seed data: all purchasing records are entered by staff.
