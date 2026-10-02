-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 5 SCHEMA
-- Customers / Sales Orders / Fulfillment / Customer Payments
-- / Sales Returns
-- Integrates with the EXISTING Phase 3 inventory ledger
-- ('sale' and 'sales_return' movement types already exist in
-- the Phase 3 movement check constraint) and follows the
-- Phase 4 purchasing patterns (numbering, guards, RLS, RPCs).
-- Permissions 'customers.view/manage' and 'sales.view/manage'
-- already exist since Phase 1 and are REUSED — no new codes.
-- ============================================================

-- ---------- Customers ----------
create sequence if not exists public.customer_code_seq start 1;

create table if not exists public.customers (
  id uuid primary key default gen_random_uuid(),
  customer_code text not null unique,
  customer_name text not null,
  customer_type text not null default 'walk_in'
    check (customer_type in ('walk_in', 'distributor', 'retailer', 'supermarket', 'business')),
  contact_person text,
  phone text,
  email text,
  address text,
  city text,
  state text,
  credit_enabled boolean not null default false,
  credit_limit numeric(16, 4) not null default 0 check (credit_limit >= 0),
  payment_terms text,
  notes text,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_customer_code()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.customer_code is null or new.customer_code = '' then
    new.customer_code := 'CUS-' || lpad(nextval('public.customer_code_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_customer_code on public.customers;
create trigger trg_assign_customer_code
  before insert on public.customers
  for each row execute function public.assign_customer_code();

-- Customer ↔ factory relationship (a customer may buy from several factories;
-- the master is NOT duplicated per factory)
create table if not exists public.customer_factories (
  customer_id uuid not null references public.customers(id) on delete cascade,
  factory_id uuid not null references public.factories(id) on delete cascade,
  primary key (customer_id, factory_id)
);

-- ---------- Sales Orders ----------
create sequence if not exists public.so_number_seq start 1;

create table if not exists public.sales_orders (
  id uuid primary key default gen_random_uuid(),
  sale_number text not null unique,
  customer_id uuid not null references public.customers(id),
  factory_id uuid not null references public.factories(id),
  sale_type text not null default 'direct'
    check (sale_type in ('direct', 'credit', 'order')),
  sale_date date not null default current_date,
  due_date date,
  requested_delivery_date date,
  -- fulfillment status (payment_status is separate and computed from payments)
  status text not null default 'draft'
    check (status in ('draft', 'confirmed', 'partially_fulfilled', 'fully_fulfilled', 'cancelled', 'reversed')),
  payment_status text not null default 'unpaid'
    check (payment_status in ('unpaid', 'partially_paid', 'paid')),
  subtotal numeric(16, 4) not null default 0 check (subtotal >= 0),
  discount_amount numeric(16, 4) not null default 0 check (discount_amount >= 0),
  total_amount numeric(16, 4) generated always as (subtotal - discount_amount) stored,
  paid_amount numeric(16, 4) not null default 0 check (paid_amount >= 0),
  returned_amount numeric(16, 4) not null default 0 check (returned_amount >= 0),
  notes text,
  created_by uuid references public.profiles(id),
  confirmed_by uuid references public.profiles(id),
  confirmed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (discount_amount <= subtotal)
);

create or replace function public.assign_so_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.sale_number is null or new.sale_number = '' then
    new.sale_number := 'SO-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.so_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_so_number on public.sales_orders;
create trigger trg_assign_so_number
  before insert on public.sales_orders
  for each row execute function public.assign_so_number();

create table if not exists public.sale_lines (
  id uuid primary key default gen_random_uuid(),
  sale_id uuid not null references public.sales_orders(id) on delete cascade,
  item_id uuid not null references public.items(id),
  quantity numeric(14, 4) not null check (quantity > 0),
  unit_id uuid not null references public.units_of_measure(id),
  unit_price numeric(14, 4) not null default 0 check (unit_price >= 0),
  line_discount numeric(14, 4) not null default 0 check (line_discount >= 0),
  line_total numeric(16, 4) generated always as ((quantity * unit_price) - line_discount) stored,
  quantity_fulfilled numeric(14, 4) not null default 0 check (quantity_fulfilled >= 0),
  quantity_returned numeric(14, 4) not null default 0 check (quantity_returned >= 0),
  notes text,
  created_at timestamptz not null default now(),
  check (line_discount <= quantity * unit_price)
);

-- Recompute sale subtotal from its lines
create or replace function public.recalc_sale_totals()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  update public.sales_orders s
  set subtotal = coalesce((
    select sum(l.line_total) from public.sale_lines l where l.sale_id = s.id
  ), 0),
  updated_at = now()
  where s.id = coalesce(new.sale_id, old.sale_id);
  return null;
end;
$$;

drop trigger if exists trg_recalc_sale_totals on public.sale_lines;
create trigger trg_recalc_sale_totals
  after insert or update or delete on public.sale_lines
  for each row execute function public.recalc_sale_totals();

-- Sale header guard: statuses/amounts only through controlled functions;
-- commercial fields frozen once the sale leaves draft
create or replace function public.guard_sale_header()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if new.status is distinct from old.status
       or new.payment_status is distinct from old.payment_status
       or new.paid_amount is distinct from old.paid_amount
       or new.returned_amount is distinct from old.returned_amount then
      raise exception 'Sale status and amounts can only change through the sales functions';
    end if;
    if old.status <> 'draft' then
      if new.customer_id is distinct from old.customer_id
         or new.factory_id is distinct from old.factory_id
         or new.sale_type is distinct from old.sale_type
         or new.sale_date is distinct from old.sale_date
         or new.discount_amount is distinct from old.discount_amount then
        raise exception 'Confirmed sales cannot change customer, factory, type, date or discount; cancel and create a new sale instead';
      end if;
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_sale_header on public.sales_orders;
create trigger trg_guard_sale_header
  before update on public.sales_orders
  for each row execute function public.guard_sale_header();

-- Sale line guard: lines editable only while draft; fulfilled/returned
-- quantities change only through posting functions
create or replace function public.guard_sale_line()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_status text;
begin
  select status into v_status from public.sales_orders where id = coalesce(new.sale_id, old.sale_id);
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if new.quantity_fulfilled is distinct from coalesce(old.quantity_fulfilled, 0)
       or new.quantity_returned is distinct from coalesce(old.quantity_returned, 0) then
      raise exception 'Fulfilled/returned quantities change only through sales posting functions';
    end if;
    if tg_op = 'INSERT' and v_status <> 'draft' then
      raise exception 'Lines cannot be added after a sale leaves draft';
    end if;
    if tg_op = 'UPDATE' and v_status <> 'draft' then
      if new.item_id is distinct from old.item_id
         or new.quantity is distinct from old.quantity
         or new.unit_price is distinct from old.unit_price
         or new.line_discount is distinct from old.line_discount
         or new.unit_id is distinct from old.unit_id then
        raise exception 'Confirmed sale lines cannot be changed; cancel and create a new sale instead';
      end if;
    end if;
    if tg_op = 'DELETE' and v_status <> 'draft' then
      raise exception 'Lines cannot be removed after a sale leaves draft';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_sale_line on public.sale_lines;
create trigger trg_guard_sale_line
  before insert or update or delete on public.sale_lines
  for each row execute function public.guard_sale_line();

-- ---------- Fulfillment (stock-affecting, modeled after goods receipts) ----------
create sequence if not exists public.flf_number_seq start 1;

create table if not exists public.sale_fulfillments (
  id uuid primary key default gen_random_uuid(),
  fulfillment_number text not null unique,
  sale_id uuid not null references public.sales_orders(id),
  factory_id uuid not null references public.factories(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  fulfillment_date date not null default current_date,
  status text not null default 'draft' check (status in ('draft', 'posted', 'cancelled', 'reversed')),
  notes text,
  created_by uuid references public.profiles(id),
  posted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_flf_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.fulfillment_number is null or new.fulfillment_number = '' then
    new.fulfillment_number := 'FLF-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.flf_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_flf_number on public.sale_fulfillments;
create trigger trg_assign_flf_number
  before insert on public.sale_fulfillments
  for each row execute function public.assign_flf_number();

-- Fulfillment header must match its sale; warehouse/location must belong to the factory
create or replace function public.validate_flf_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_sale record;
  v_wh_factory uuid;
  v_loc_wh uuid;
begin
  select customer_id, factory_id, status into v_sale from public.sales_orders where id = new.sale_id;
  if v_sale.customer_id is null then
    raise exception 'Sale not found';
  end if;
  if v_sale.factory_id <> new.factory_id then
    raise exception 'Fulfillment factory must match the sale factory';
  end if;
  if new.status = 'posted' and v_sale.status not in ('confirmed', 'partially_fulfilled', 'fully_fulfilled') then
    raise exception 'Goods can only be fulfilled against a confirmed sale';
  end if;
  select factory_id into v_wh_factory from public.warehouses where id = new.warehouse_id;
  if v_wh_factory is null or v_wh_factory <> new.factory_id then
    raise exception 'Warehouse does not belong to the specified factory';
  end if;
  select warehouse_id into v_loc_wh from public.warehouse_locations where id = new.location_id;
  if v_loc_wh is null or v_loc_wh <> new.warehouse_id then
    raise exception 'Location does not belong to the specified warehouse';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_validate_flf on public.sale_fulfillments;
create trigger trg_validate_flf
  before insert or update on public.sale_fulfillments
  for each row execute function public.validate_flf_refs();

create table if not exists public.sale_fulfillment_lines (
  id uuid primary key default gen_random_uuid(),
  fulfillment_id uuid not null references public.sale_fulfillments(id) on delete cascade,
  sale_line_id uuid not null references public.sale_lines(id),
  item_id uuid not null references public.items(id),
  quantity numeric(14, 4) not null check (quantity > 0),
  lot_number text,
  notes text,
  created_at timestamptz not null default now()
);

-- Line integrity: item matches the sale line, sale line belongs to the
-- fulfillment's sale, lot rules respected
create or replace function public.validate_flf_line()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_line record;
  v_item record;
begin
  select sale_id, item_id into v_line from public.sale_lines where id = new.sale_line_id;
  if v_line.sale_id is null then
    raise exception 'Sale line not found';
  end if;
  if not exists (
    select 1 from public.sale_fulfillments f
    where f.id = new.fulfillment_id and f.sale_id = v_line.sale_id
  ) then
    raise exception 'Fulfillment line does not belong to the fulfillment''s sale';
  end if;
  if new.item_id <> v_line.item_id then
    raise exception 'Fulfillment item does not match the sale line';
  end if;
  select requires_lot into v_item from public.items where id = new.item_id;
  if v_item.requires_lot and coalesce(new.lot_number, '') = '' then
    raise exception 'Item % requires a lot number', new.item_id;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_validate_flf_line on public.sale_fulfillment_lines;
create trigger trg_validate_flf_line
  before insert or update on public.sale_fulfillment_lines
  for each row execute function public.validate_flf_line();

-- ---------- Customer Payments ----------
create sequence if not exists public.rec_number_seq start 1;

create table if not exists public.customer_payments (
  id uuid primary key default gen_random_uuid(),
  payment_number text not null unique,
  customer_id uuid not null references public.customers(id),
  factory_id uuid not null references public.factories(id),
  sale_id uuid not null references public.sales_orders(id),
  payment_date date not null default current_date,
  amount numeric(16, 4) not null check (amount > 0),
  payment_method text not null default 'cash'
    check (payment_method in ('cash', 'bank_transfer', 'pos', 'other')),
  reference text,
  notes text,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now()
);

create or replace function public.assign_rec_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.payment_number is null or new.payment_number = '' then
    new.payment_number := 'REC-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.rec_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_rec_number on public.customer_payments;
create trigger trg_assign_rec_number
  before insert on public.customer_payments
  for each row execute function public.assign_rec_number();

-- ---------- Sales Returns (single line per return, like purchase returns) ----------
create sequence if not exists public.sret_number_seq start 1;

create table if not exists public.sales_returns (
  id uuid primary key default gen_random_uuid(),
  return_number text not null unique,
  sale_id uuid not null references public.sales_orders(id),
  sale_line_id uuid not null references public.sale_lines(id),
  customer_id uuid not null references public.customers(id),
  factory_id uuid not null references public.factories(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  item_id uuid not null references public.items(id),
  quantity numeric(14, 4) not null check (quantity > 0),
  unit_price numeric(14, 4) not null default 0 check (unit_price >= 0),
  lot_number text,
  reason text not null,
  status text not null default 'draft' check (status in ('draft', 'posted', 'cancelled', 'reversed')),
  notes text,
  created_by uuid references public.profiles(id),
  posted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_sret_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.return_number is null or new.return_number = '' then
    new.return_number := 'SRET-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.sret_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_sret_number on public.sales_returns;
create trigger trg_assign_sret_number
  before insert on public.sales_returns
  for each row execute function public.assign_sret_number();

-- Return must match its sale (customer/factory) and its line (item),
-- warehouse/location must belong to the factory, lot rules respected
create or replace function public.validate_sret_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_sale record;
  v_line record;
  v_wh_factory uuid;
  v_loc_wh uuid;
  v_item record;
begin
  select customer_id, factory_id, status into v_sale from public.sales_orders where id = new.sale_id;
  if v_sale.customer_id is null then
    raise exception 'Sale not found';
  end if;
  if v_sale.customer_id <> new.customer_id or v_sale.factory_id <> new.factory_id then
    raise exception 'Return customer/factory must match the original sale';
  end if;
  select sale_id, item_id into v_line from public.sale_lines where id = new.sale_line_id;
  if v_line.sale_id is null or v_line.sale_id <> new.sale_id then
    raise exception 'Return line does not belong to the original sale';
  end if;
  if new.item_id <> v_line.item_id then
    raise exception 'Return item does not match the sale line';
  end if;
  select factory_id into v_wh_factory from public.warehouses where id = new.warehouse_id;
  if v_wh_factory is null or v_wh_factory <> new.factory_id then
    raise exception 'Warehouse does not belong to the specified factory';
  end if;
  select warehouse_id into v_loc_wh from public.warehouse_locations where id = new.location_id;
  if v_loc_wh is null or v_loc_wh <> new.warehouse_id then
    raise exception 'Location does not belong to the specified warehouse';
  end if;
  select requires_lot into v_item from public.items where id = new.item_id;
  if v_item.requires_lot and coalesce(new.lot_number, '') = '' then
    raise exception 'Item % requires a lot number', new.item_id;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_validate_sret on public.sales_returns;
create trigger trg_validate_sret
  before insert or update on public.sales_returns
  for each row execute function public.validate_sret_refs();

-- ---------- Customer outstanding helper ----------
create or replace function public.customer_outstanding(p_customer_id uuid)
returns numeric(16, 4)
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce(sum(s.total_amount - s.paid_amount - s.returned_amount), 0)
  from public.sales_orders s
  where s.customer_id = p_customer_id
    and s.status in ('confirmed', 'partially_fulfilled', 'fully_fulfilled');
$$;

revoke execute on function public.customer_outstanding(uuid) from public, anon;
grant execute on function public.customer_outstanding(uuid) to authenticated;

-- Sales roles need to post stock-affecting fulfillments; grant the EXISTING
-- inventory.manage permission to the sales_manager role (additive only).
insert into public.role_permissions (role_id, permission_id)
select r.id, p.id
from public.roles r
join public.permissions p on p.code = 'inventory.manage'
where r.code = 'sales_manager'
on conflict do nothing;

-- ============================================================
-- POSTING FUNCTIONS (security definer; follow Phase 4 pattern)
-- ============================================================

-- Confirm a sale (draft -> confirmed). Validates lines and credit limit.
create or replace function public.confirm_sale(p_sale_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_sale public.sales_orders;
  v_customer public.customers;
  v_outstanding numeric(16, 4);
  v_line_count int;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('sales.manage'), false) then
      raise exception 'You are not authorized to confirm sales';
    end if;
  end if;

  select * into v_sale from public.sales_orders where id = p_sale_id for update;
  if v_sale.id is null then
    raise exception 'Sale not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_sale.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_sale.status <> 'draft' then
    raise exception 'Only draft sales can be confirmed';
  end if;

  select count(*) into v_line_count from public.sale_lines where sale_id = v_sale.id;
  if v_line_count = 0 then
    raise exception 'Add at least one line before confirming the sale';
  end if;

  select * into v_customer from public.customers where id = v_sale.customer_id;
  if v_customer.status <> 'active' then
    raise exception 'Customer is not active';
  end if;

  -- Credit limit check (only for credit-enabled customers with credit sales)
  if v_customer.credit_enabled and v_sale.sale_type = 'credit' then
    v_outstanding := public.customer_outstanding(v_sale.customer_id);
    if v_outstanding + v_sale.total_amount > v_customer.credit_limit + 0.0001 then
      raise exception 'Credit limit exceeded: outstanding %.2f + this sale %.2f exceeds the limit of %.2f',
        v_outstanding, v_sale.total_amount, v_customer.credit_limit;
    end if;
  end if;

  update public.sales_orders
  set status = 'confirmed', confirmed_by = v_uid, confirmed_at = now(), updated_at = now()
  where id = v_sale.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'confirm', 'sale', v_sale.sale_number,
    jsonb_build_object('customer', v_sale.customer_id, 'factory', v_sale.factory_id,
      'total', v_sale.total_amount, 'sale_type', v_sale.sale_type));

  return v_sale.sale_number;
end;
$$;

-- Cancel a sale (draft/confirmed without fulfillments or payments)
create or replace function public.cancel_sale(p_sale_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_sale public.sales_orders;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('sales.manage'), false) then
      raise exception 'You are not authorized to cancel sales';
    end if;
  end if;

  select * into v_sale from public.sales_orders where id = p_sale_id for update;
  if v_sale.id is null then
    raise exception 'Sale not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_sale.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_sale.status not in ('draft', 'confirmed') then
    raise exception 'Only draft or confirmed sales without fulfillment can be cancelled';
  end if;
  if exists (select 1 from public.sale_fulfillments f where f.sale_id = v_sale.id and f.status = 'posted') then
    raise exception 'Sales with posted fulfillments cannot be cancelled; reverse the fulfillments first';
  end if;
  if v_sale.paid_amount > 0 then
    raise exception 'Sales with payments cannot be cancelled';
  end if;

  update public.sales_orders
  set status = 'cancelled', updated_at = now()
  where id = v_sale.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'cancel', 'sale', v_sale.sale_number,
    jsonb_build_object('customer', v_sale.customer_id));

  return v_sale.sale_number;
end;
$$;

-- Post a fulfillment: creates REAL inventory movements through the EXISTING
-- Phase 3 post_stock_movement ('sale' / direction out). WAC is untouched —
-- outbound goods are valued at the balance's current average cost, which the
-- ledger stores as the sale's cost basis.
create or replace function public.post_sale_fulfillment(p_fulfillment_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_flf public.sale_fulfillments;
  v_sale public.sales_orders;
  v_line record;
  v_fulfilled_total numeric(14, 4);
  v_ordered numeric(14, 4);
  v_already numeric(14, 4);
  v_movement_id uuid;
  v_movements int := 0;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('sales.manage'), false) then
      raise exception 'You are not authorized to post sale fulfillments';
    end if;
  end if;

  select * into v_flf from public.sale_fulfillments where id = p_fulfillment_id for update;
  if v_flf.id is null then
    raise exception 'Fulfillment not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_flf.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_flf.status <> 'draft' then
    raise exception 'Only draft fulfillments can be posted';
  end if;

  select * into v_sale from public.sales_orders where id = v_flf.sale_id for update;
  if v_sale.status not in ('confirmed', 'partially_fulfilled', 'fully_fulfilled') then
    raise exception 'Goods can only be fulfilled against a confirmed sale';
  end if;

  for v_line in
    select l.*, i.requires_lot
    from public.sale_fulfillment_lines l
    join public.items i on i.id = l.item_id
    where l.fulfillment_id = v_flf.id
    for update of l
  loop
    select quantity, quantity_fulfilled into v_ordered, v_already
    from public.sale_lines
    where id = v_line.sale_line_id
    for update;

    -- Never fulfill more than was ordered (and not yet fulfilled)
    if v_already + v_line.quantity > v_ordered + 0.0001 then
      raise exception 'Fulfillment would exceed the ordered quantity for one of the items';
    end if;

    -- Post into the EXISTING inventory ledger ('sale', direction out).
    -- Unit cost is null: the existing function values outbound stock at the
    -- current weighted-average cost and rejects insufficient stock atomically.
    v_movement_id := public.post_stock_movement(
      v_line.item_id, v_flf.factory_id, v_flf.warehouse_id, v_flf.location_id,
      v_line.lot_number, null,
      'sale', 'out', v_line.quantity, null,
      'sale_fulfillment', v_flf.fulfillment_number,
      v_flf.fulfillment_date,
      'Sale ' || v_sale.sale_number || ' fulfillment'
    );
    v_movements := v_movements + 1;

    update public.sale_lines
    set quantity_fulfilled = quantity_fulfilled + v_line.quantity
    where id = v_line.sale_line_id;
  end loop;

  if v_movements = 0 then
    raise exception 'Add at least one fulfillment line before posting';
  end if;

  update public.sale_fulfillments
  set status = 'posted', posted_at = now(), updated_at = now()
  where id = v_flf.id;

  -- Update the sale's fulfillment status
  select coalesce(sum(quantity), 0) into v_fulfilled_total from public.sale_lines where sale_id = v_sale.id;
  update public.sales_orders
  set status = case
    when not exists (
      select 1 from public.sale_lines sl
      where sl.sale_id = v_sale.id and sl.quantity_fulfilled < sl.quantity
    ) then 'fully_fulfilled'
    else 'partially_fulfilled'
  end,
  updated_at = now()
  where id = v_sale.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'post', 'sale_fulfillment', v_flf.fulfillment_number,
    jsonb_build_object('sale', v_sale.sale_number, 'movements', v_movements,
      'factory', v_flf.factory_id));

  return jsonb_build_object('fulfillment_id', v_flf.id, 'movements', v_movements);
end;
$$;

-- Reverse a posted fulfillment via the EXISTING Phase 3 reversal mechanism
create or replace function public.reverse_sale_fulfillment(p_fulfillment_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_flf public.sale_fulfillments;
  v_line record;
  v_rev record;
  v_reversed int := 0;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('sales.manage'), false) then
      raise exception 'You are not authorized to reverse sale fulfillments';
    end if;
  end if;

  select * into v_flf from public.sale_fulfillments where id = p_fulfillment_id for update;
  if v_flf.id is null then
    raise exception 'Fulfillment not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_flf.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_flf.status <> 'posted' then
    raise exception 'Only posted fulfillments can be reversed';
  end if;

  -- A sale with posted returns cannot have its fulfillments reversed
  if exists (
    select 1 from public.sales_returns r
    where r.sale_id = v_flf.sale_id and r.status = 'posted'
  ) then
    raise exception 'This sale has posted returns; fulfillment reversal is not allowed';
  end if;

  for v_line in
    select l.sale_line_id, l.item_id, l.quantity, l.lot_number
    from public.sale_fulfillment_lines l
    where l.fulfillment_id = v_flf.id
  loop
    for v_rev in
      select m.id
      from public.inventory_movements m
      where m.reference_type = 'sale_fulfillment'
        and m.reference_number = v_flf.fulfillment_number
        and m.item_id = v_line.item_id
        and m.status = 'posted'
        and coalesce((select lot_number from public.inventory_lots where id = m.lot_id), '') =
            coalesce(v_line.lot_number, '')
    loop
      perform public.reverse_stock_movement(v_rev.id);
      v_reversed := v_reversed + 1;
    end loop;

    update public.sale_lines
    set quantity_fulfilled = greatest(quantity_fulfilled - v_line.quantity, 0)
    where id = v_line.sale_line_id;
  end loop;

  update public.sale_fulfillments
  set status = 'reversed', updated_at = now()
  where id = v_flf.id;

  update public.sales_orders
  set status = case
    when not exists (
      select 1 from public.sale_lines sl
      where sl.sale_id = v_flf.sale_id and sl.quantity_fulfilled > 0
    ) then 'confirmed'
    else 'partially_fulfilled'
  end,
  updated_at = now()
  where id = v_flf.sale_id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'reverse', 'sale_fulfillment', v_flf.fulfillment_number,
    jsonb_build_object('reversed_movements', v_reversed));

  return jsonb_build_object('reversed_movements', v_reversed);
end;
$$;

-- Record a customer payment (validates outstanding; mirrors Phase 4 payment RPC)
create or replace function public.post_customer_payment(
  p_sale_id uuid,
  p_amount numeric,
  p_payment_date date,
  p_payment_method text,
  p_reference text,
  p_notes text
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_sale public.sales_orders;
  v_pay_number text;
  v_outstanding numeric(16, 4);
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('sales.manage'), false) then
      raise exception 'You are not authorized to record customer payments';
    end if;
  end if;

  select * into v_sale from public.sales_orders where id = p_sale_id for update;
  if v_sale.id is null then
    raise exception 'Sale not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_sale.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_sale.status in ('draft', 'cancelled', 'reversed') then
    raise exception 'Payments can only be recorded against a confirmed sale';
  end if;
  if p_amount is null or p_amount <= 0 then
    raise exception 'Payment amount must be greater than zero';
  end if;
  v_outstanding := v_sale.total_amount - v_sale.paid_amount - v_sale.returned_amount;
  if p_amount > v_outstanding + 0.0001 then
    raise exception 'Payment exceeds the outstanding balance of %.4f', v_outstanding;
  end if;

  insert into public.customer_payments (customer_id, factory_id, sale_id, payment_date,
    amount, payment_method, reference, notes, created_by)
  values (v_sale.customer_id, v_sale.factory_id, v_sale.id, coalesce(p_payment_date, current_date),
    p_amount, coalesce(p_payment_method, 'cash'), p_reference, p_notes, v_uid)
  returning payment_number into v_pay_number;

  update public.sales_orders
  set paid_amount = paid_amount + p_amount,
    payment_status = case
      when paid_amount + p_amount >= total_amount - returned_amount - 0.0001 then 'paid'
      else 'partially_paid'
    end,
    updated_at = now()
  where id = v_sale.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'payment', 'customer_payment', v_pay_number,
    jsonb_build_object('sale', v_sale.sale_number, 'amount', p_amount,
      'customer', v_sale.customer_id));

  return v_pay_number;
end;
$$;

-- Post a sales return: goods return to inventory via the EXISTING ledger
-- ('sales_return' / direction in) at the original sale movement's cost basis.
create or replace function public.post_sales_return(p_return_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_ret public.sales_returns;
  v_sale public.sales_orders;
  v_line record;
  v_cost numeric(14, 4);
  v_movement_id uuid;
  v_return_value numeric(16, 4);
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('sales.manage'), false) then
      raise exception 'You are not authorized to post sales returns';
    end if;
  end if;

  select * into v_ret from public.sales_returns where id = p_return_id for update;
  if v_ret.id is null then
    raise exception 'Return not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_ret.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_ret.status <> 'draft' then
    raise exception 'Only draft returns can be posted';
  end if;

  select * into v_sale from public.sales_orders where id = v_ret.sale_id for update;
  if v_sale.status not in ('confirmed', 'partially_fulfilled', 'fully_fulfilled') then
    raise exception 'Returns can only be posted against a fulfilled sale';
  end if;

  -- Can only return what has actually been fulfilled and not already returned
  select quantity_fulfilled, quantity_returned into v_line
  from public.sale_lines where id = v_ret.sale_line_id for update;
  if v_ret.quantity > v_line.quantity_fulfilled - v_line.quantity_returned + 0.0001 then
    raise exception 'Return quantity exceeds the fulfilled (and not yet returned) quantity';
  end if;

  -- Cost basis: the unit cost recorded on the original outbound sale movement
  select m.unit_cost into v_cost
  from public.inventory_movements m
  where m.reference_type = 'sale_fulfillment'
    and m.reference_number in (
      select f.fulfillment_number from public.sale_fulfillments f
      join public.sale_fulfillment_lines fl on fl.fulfillment_id = f.id
      where f.sale_id = v_ret.sale_id and fl.sale_line_id = v_ret.sale_line_id and f.status = 'posted'
    )
    and m.item_id = v_ret.item_id
    and m.status = 'posted'
    and coalesce((select lot_number from public.inventory_lots where id = m.lot_id), '') =
        coalesce(v_ret.lot_number, '')
  order by m.created_at desc
  limit 1;
  v_cost := coalesce(v_cost, 0);

  v_movement_id := public.post_stock_movement(
    v_ret.item_id, v_ret.factory_id, v_ret.warehouse_id, v_ret.location_id,
    v_ret.lot_number, null,
    'sales_return', 'in', v_ret.quantity, v_cost,
    'sales_return', v_ret.return_number,
    current_date,
    'Sales return for ' || v_sale.sale_number || ': ' || v_ret.reason
  );

  v_return_value := v_ret.quantity * v_ret.unit_price;
  update public.sale_lines
  set quantity_returned = quantity_returned + v_ret.quantity
  where id = v_ret.sale_line_id;

  update public.sales_returns
  set status = 'posted', posted_at = now(), updated_at = now()
  where id = v_ret.id;

  update public.sales_orders
  set returned_amount = returned_amount + v_return_value,
    payment_status = case
      when paid_amount >= total_amount - (returned_amount + v_return_value) - 0.0001 then 'paid'
      when paid_amount > 0 then 'partially_paid'
      else 'unpaid'
    end,
    updated_at = now()
  where id = v_sale.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'post', 'sales_return', v_ret.return_number,
    jsonb_build_object('sale', v_sale.sale_number, 'item', v_ret.item_id,
      'quantity', v_ret.quantity, 'value', v_return_value, 'reason', v_ret.reason));

  return v_ret.return_number;
end;
$$;

-- Reverse a posted sales return via the EXISTING Phase 3 reversal mechanism
create or replace function public.reverse_sales_return(p_return_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_ret public.sales_returns;
  v_rev record;
  v_reversed int := 0;
  v_return_value numeric(16, 4);
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('sales.manage'), false) then
      raise exception 'You are not authorized to reverse sales returns';
    end if;
  end if;

  select * into v_ret from public.sales_returns where id = p_return_id for update;
  if v_ret.id is null then
    raise exception 'Return not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_ret.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_ret.status <> 'posted' then
    raise exception 'Only posted returns can be reversed';
  end if;

  for v_rev in
    select m.id
    from public.inventory_movements m
    where m.reference_type = 'sales_return'
      and m.reference_number = v_ret.return_number
      and m.status = 'posted'
  loop
    perform public.reverse_stock_movement(v_rev.id);
    v_reversed := v_reversed + 1;
  end loop;

  v_return_value := v_ret.quantity * v_ret.unit_price;

  update public.sale_lines
  set quantity_returned = greatest(quantity_returned - v_ret.quantity, 0)
  where id = v_ret.sale_line_id;

  update public.sales_returns
  set status = 'reversed', updated_at = now()
  where id = v_ret.id;

  update public.sales_orders
  set returned_amount = greatest(returned_amount - v_return_value, 0),
    payment_status = case
      when paid_amount >= total_amount - greatest(returned_amount - v_return_value, 0) - 0.0001
        and paid_amount > 0 then 'paid'
      when paid_amount > 0 then 'partially_paid'
      else 'unpaid'
    end,
    updated_at = now()
  where id = v_ret.sale_id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'reverse', 'sales_return', v_ret.return_number,
    jsonb_build_object('reversed_movements', v_reversed, 'value', v_return_value));

  return jsonb_build_object('reversed_movements', v_reversed);
end;
$$;

-- ---------- Function grants ----------
revoke execute on function public.confirm_sale(uuid) from public, anon;
revoke execute on function public.cancel_sale(uuid) from public, anon;
revoke execute on function public.post_sale_fulfillment(uuid) from public, anon;
revoke execute on function public.reverse_sale_fulfillment(uuid) from public, anon;
revoke execute on function public.post_customer_payment(uuid, numeric, date, text, text, text) from public, anon;
revoke execute on function public.post_sales_return(uuid) from public, anon;
revoke execute on function public.reverse_sales_return(uuid) from public, anon;
grant execute on function public.confirm_sale(uuid) to authenticated;
grant execute on function public.cancel_sale(uuid) to authenticated;
grant execute on function public.post_sale_fulfillment(uuid) to authenticated;
grant execute on function public.reverse_sale_fulfillment(uuid) to authenticated;
grant execute on function public.post_customer_payment(uuid, numeric, date, text, text, text) to authenticated;
grant execute on function public.post_sales_return(uuid) to authenticated;
grant execute on function public.reverse_sales_return(uuid) to authenticated;

-- ============================================================
-- ROW LEVEL SECURITY
-- ============================================================

alter table public.customers enable row level security;
alter table public.customer_factories enable row level security;
alter table public.sales_orders enable row level security;
alter table public.sale_lines enable row level security;
alter table public.sale_fulfillments enable row level security;
alter table public.sale_fulfillment_lines enable row level security;
alter table public.customer_payments enable row level security;
alter table public.sales_returns enable row level security;

-- Customers: visible to users with customers.view who can access at least
-- one linked factory (Owner sees all via all factory relationships)
create policy customers_select on public.customers
  for select to authenticated using (
    public.has_permission('customers.view')
    and (
      not exists (select 1 from public.customer_factories cf where cf.customer_id = id)
      or exists (
        select 1 from public.customer_factories cf
        where cf.customer_id = id and public.can_access_factory(cf.factory_id)
      )
    )
  );
create policy customers_insert on public.customers
  for insert to authenticated with check (public.has_permission('customers.manage'));
create policy customers_update on public.customers
  for update to authenticated
  using (public.has_permission('customers.manage'))
  with check (public.has_permission('customers.manage'));
-- No delete: customers with history are deactivated instead.

create policy cf_select on public.customer_factories
  for select to authenticated using (
    public.has_permission('customers.view') and public.can_access_factory(factory_id)
  );
create policy cf_insert on public.customer_factories
  for insert to authenticated with check (
    public.has_permission('customers.manage') and public.can_access_factory(factory_id)
  );
create policy cf_delete on public.customer_factories
  for delete to authenticated using (
    public.has_permission('customers.manage') and public.can_access_factory(factory_id)
  );

-- Sales orders (factory-scoped)
create policy sales_select on public.sales_orders
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('sales.view')
  );
create policy sales_insert on public.sales_orders
  for insert to authenticated with check (
    public.has_permission('sales.manage') and public.can_access_factory(factory_id)
  );
create policy sales_update on public.sales_orders
  for update to authenticated
  using (public.has_permission('sales.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('sales.manage') and public.can_access_factory(factory_id));
create policy sales_delete on public.sales_orders
  for delete to authenticated using (
    public.has_permission('sales.manage')
    and public.can_access_factory(factory_id)
    and status = 'draft'
  );

create policy sale_lines_select on public.sale_lines
  for select to authenticated using (
    exists (
      select 1 from public.sales_orders s
      where s.id = sale_id
        and public.can_access_factory(s.factory_id)
        and public.has_permission('sales.view')
    )
  );
create policy sale_lines_insert on public.sale_lines
  for insert to authenticated with check (
    exists (
      select 1 from public.sales_orders s
      where s.id = sale_id
        and public.has_permission('sales.manage')
        and public.can_access_factory(s.factory_id)
    )
  );
create policy sale_lines_update on public.sale_lines
  for update to authenticated
  using (
    exists (
      select 1 from public.sales_orders s
      where s.id = sale_id
        and public.has_permission('sales.manage')
        and public.can_access_factory(s.factory_id)
    )
  )
  with check (
    exists (
      select 1 from public.sales_orders s
      where s.id = sale_id
        and public.has_permission('sales.manage')
        and public.can_access_factory(s.factory_id)
    )
  );
create policy sale_lines_delete on public.sale_lines
  for delete to authenticated using (
    exists (
      select 1 from public.sales_orders s
      where s.id = sale_id and s.status = 'draft'
        and public.has_permission('sales.manage')
        and public.can_access_factory(s.factory_id)
    )
  );

-- Fulfillments (factory-scoped)
create policy flf_select on public.sale_fulfillments
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('sales.view')
  );
create policy flf_insert on public.sale_fulfillments
  for insert to authenticated with check (
    public.has_permission('sales.manage') and public.can_access_factory(factory_id)
  );
create policy flf_update on public.sale_fulfillments
  for update to authenticated
  using (public.has_permission('sales.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('sales.manage') and public.can_access_factory(factory_id));
create policy flf_delete on public.sale_fulfillments
  for delete to authenticated using (
    public.has_permission('sales.manage')
    and public.can_access_factory(factory_id)
    and status = 'draft'
  );

create policy flfl_select on public.sale_fulfillment_lines
  for select to authenticated using (
    exists (
      select 1 from public.sale_fulfillments f
      where f.id = fulfillment_id
        and public.can_access_factory(f.factory_id)
        and public.has_permission('sales.view')
    )
  );
create policy flfl_insert on public.sale_fulfillment_lines
  for insert to authenticated with check (
    exists (
      select 1 from public.sale_fulfillments f
      where f.id = fulfillment_id
        and public.has_permission('sales.manage')
        and public.can_access_factory(f.factory_id)
    )
  );
create policy flfl_update on public.sale_fulfillment_lines
  for update to authenticated
  using (
    exists (
      select 1 from public.sale_fulfillments f
      where f.id = fulfillment_id
        and public.has_permission('sales.manage')
        and public.can_access_factory(f.factory_id)
    )
  )
  with check (
    exists (
      select 1 from public.sale_fulfillments f
      where f.id = fulfillment_id
        and public.has_permission('sales.manage')
        and public.can_access_factory(f.factory_id)
    )
  );
create policy flfl_delete on public.sale_fulfillment_lines
  for delete to authenticated using (
    exists (
      select 1 from public.sale_fulfillments f
      where f.id = fulfillment_id and f.status = 'draft'
        and public.has_permission('sales.manage')
        and public.can_access_factory(f.factory_id)
    )
  );

-- Customer payments (factory-scoped; insert via RPC preferred)
create policy pay_select on public.customer_payments
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('sales.view')
  );
create policy pay_insert on public.customer_payments
  for insert to authenticated with check (
    public.has_permission('sales.manage') and public.can_access_factory(factory_id)
  );

-- Sales returns (factory-scoped)
create policy sret_select on public.sales_returns
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('sales.view')
  );
create policy sret_insert on public.sales_returns
  for insert to authenticated with check (
    public.has_permission('sales.manage') and public.can_access_factory(factory_id)
  );
create policy sret_update on public.sales_returns
  for update to authenticated
  using (public.has_permission('sales.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('sales.manage') and public.can_access_factory(factory_id));
create policy sret_delete on public.sales_returns
  for delete to authenticated using (
    public.has_permission('sales.manage')
    and public.can_access_factory(factory_id)
    and status = 'draft'
  );

-- ---------- Indexes ----------
create index if not exists idx_customers_name on public.customers (customer_name);
create index if not exists idx_customers_type on public.customers (customer_type);
create index if not exists idx_cf_customer on public.customer_factories (customer_id);
create index if not exists idx_cf_factory on public.customer_factories (factory_id);
create index if not exists idx_sales_customer on public.sales_orders (customer_id);
create index if not exists idx_sales_factory on public.sales_orders (factory_id);
create index if not exists idx_sales_status on public.sales_orders (status);
create index if not exists idx_sale_lines_sale on public.sale_lines (sale_id);
create index if not exists idx_flf_sale on public.sale_fulfillments (sale_id);
create index if not exists idx_flf_factory on public.sale_fulfillments (factory_id);
create index if not exists idx_flf_lines_flf on public.sale_fulfillment_lines (fulfillment_id);
create index if not exists idx_cpay_customer on public.customer_payments (customer_id);
create index if not exists idx_cpay_factory on public.customer_payments (factory_id);
create index if not exists idx_sret_sale on public.sales_returns (sale_id);
create index if not exists idx_sret_factory on public.sales_returns (factory_id);
