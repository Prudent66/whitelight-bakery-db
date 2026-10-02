-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 4 SCHEMA
-- Suppliers / Purchase Orders / Goods Receipts / Supplier
-- Invoices / Supplier Payments / Purchase Returns
-- Integrates with the EXISTING Phase 3 inventory ledger,
-- weighted-average costing and audit system.
-- ============================================================

-- Allow purchase returns as a movement type (extends Phase 3 enum)
alter table public.inventory_movements
  drop constraint inventory_movements_movement_type_check;
alter table public.inventory_movements
  add constraint inventory_movements_movement_type_check
  check (movement_type in (
    'opening_stock', 'purchase_receipt', 'production_receipt', 'production_consumption',
    'transfer_in', 'transfer_out', 'sale', 'sales_return', 'adjustment', 'waste', 'other',
    'purchase_return'
  ));

-- ---------- Suppliers ----------
create sequence if not exists public.supplier_code_seq start 1;

create table if not exists public.suppliers (
  id uuid primary key default gen_random_uuid(),
  supplier_code text not null unique,
  supplier_name text not null,
  contact_person text,
  phone text,
  email text,
  address text,
  city text,
  state text,
  payment_terms text,
  notes text,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_supplier_code()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.supplier_code is null or new.supplier_code = '' then
    new.supplier_code := 'SUP-' || lpad(nextval('public.supplier_code_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_supplier_code on public.suppliers;
create trigger trg_assign_supplier_code
  before insert on public.suppliers
  for each row execute function public.assign_supplier_code();

-- ---------- Purchase Orders ----------
create sequence if not exists public.po_number_seq start 1;

create table if not exists public.purchase_orders (
  id uuid primary key default gen_random_uuid(),
  po_number text not null unique,
  supplier_id uuid not null references public.suppliers(id),
  factory_id uuid not null references public.factories(id),
  order_date date not null default current_date,
  expected_date date,
  status text not null default 'draft'
    check (status in ('draft', 'submitted', 'approved', 'partially_received', 'fully_received', 'cancelled')),
  notes text,
  created_by uuid references public.profiles(id),
  approved_by uuid references public.profiles(id),
  approved_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_po_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.po_number is null or new.po_number = '' then
    new.po_number := 'PO-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.po_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_po_number on public.purchase_orders;
create trigger trg_assign_po_number
  before insert on public.purchase_orders
  for each row execute function public.assign_po_number();

create table if not exists public.purchase_order_items (
  id uuid primary key default gen_random_uuid(),
  po_id uuid not null references public.purchase_orders(id) on delete cascade,
  item_id uuid not null references public.items(id),
  quantity numeric(14, 4) not null check (quantity > 0),
  unit_id uuid not null references public.units_of_measure(id),
  unit_price numeric(14, 4) not null default 0 check (unit_price >= 0),
  quantity_received numeric(14, 4) not null default 0 check (quantity_received >= 0),
  notes text,
  created_at timestamptz not null default now()
);

-- Guard: PO header immutability after approval (commercial fields)
create or replace function public.guard_po_header()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if old.status in ('approved', 'partially_received', 'fully_received') then
    if new.supplier_id is distinct from old.supplier_id
       or new.factory_id is distinct from old.factory_id
       or new.order_date is distinct from old.order_date then
      raise exception 'Approved purchase orders cannot be re-assigned to a different supplier or factory';
    end if;
    if new.status in ('draft', 'submitted') then
      raise exception 'Approved purchase orders cannot go back to draft or submitted';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_po_header on public.purchase_orders;
create trigger trg_guard_po_header
  before update on public.purchase_orders
  for each row execute function public.guard_po_header();

-- Guard: PO lines frozen once the PO is approved (use cancellation instead)
create or replace function public.guard_po_items()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_status text;
begin
  if tg_op = 'UPDATE' then
    select status into v_status from public.purchase_orders where id = new.po_id;
    if v_status in ('approved', 'partially_received', 'fully_received') then
      if new.item_id is distinct from old.item_id
         or new.quantity is distinct from old.quantity
         or new.unit_price is distinct from old.unit_price then
        raise exception 'Approved purchase order lines cannot be changed; cancel and create a new PO instead';
      end if;
      -- quantity_received changes only through posting/reversal functions (owner)
      if new.quantity_received is distinct from old.quantity_received
         and current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
        raise exception 'Received quantities change only through goods receipt posting';
      end if;
    end if;
    if v_status = 'cancelled' then
      raise exception 'Cancelled purchase orders cannot be modified';
    end if;
  elsif tg_op = 'INSERT' then
    select status into v_status from public.purchase_orders where id = new.po_id;
    if v_status in ('approved', 'partially_received', 'fully_received', 'cancelled') then
      raise exception 'Lines cannot be added to a purchase order after it leaves draft/submitted';
    end if;
  elsif tg_op = 'DELETE' then
    select status into v_status from public.purchase_orders where id = old.po_id;
    if v_status in ('approved', 'partially_received', 'fully_received', 'cancelled') then
      raise exception 'Lines cannot be removed from a purchase order after it leaves draft/submitted';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_po_items on public.purchase_order_items;
create trigger trg_guard_po_items
  before insert or update or delete on public.purchase_order_items
  for each row execute function public.guard_po_items();

-- ---------- Goods Receipts ----------
create sequence if not exists public.grn_number_seq start 1;

create table if not exists public.goods_receipts (
  id uuid primary key default gen_random_uuid(),
  grn_number text not null unique,
  po_id uuid not null references public.purchase_orders(id),
  supplier_id uuid not null references public.suppliers(id),
  factory_id uuid not null references public.factories(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  receipt_date date not null default current_date,
  status text not null default 'draft' check (status in ('draft', 'posted', 'cancelled', 'reversed')),
  notes text,
  received_by uuid references public.profiles(id),
  posted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_grn_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.grn_number is null or new.grn_number = '' then
    new.grn_number := 'GRN-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.grn_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_grn_number on public.goods_receipts;
create trigger trg_assign_grn_number
  before insert on public.goods_receipts
  for each row execute function public.assign_grn_number();

-- Receipt header must match its PO
create or replace function public.validate_grn_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_po record;
  v_wh_factory uuid;
  v_loc_wh uuid;
begin
  select supplier_id, factory_id, status into v_po from public.purchase_orders where id = new.po_id;
  if v_po.supplier_id is null then
    raise exception 'Purchase order not found';
  end if;
  if v_po.supplier_id <> new.supplier_id or v_po.factory_id <> new.factory_id then
    raise exception 'Receipt supplier/factory must match the purchase order';
  end if;
  if new.status = 'posted' and v_po.status not in ('approved', 'partially_received') then
    raise exception 'Goods can only be received against an approved purchase order';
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

drop trigger if exists trg_validate_grn on public.goods_receipts;
create trigger trg_validate_grn
  before insert or update on public.goods_receipts
  for each row execute function public.validate_grn_refs();

create table if not exists public.goods_receipt_lines (
  id uuid primary key default gen_random_uuid(),
  receipt_id uuid not null references public.goods_receipts(id) on delete cascade,
  po_item_id uuid not null references public.purchase_order_items(id),
  item_id uuid not null references public.items(id),
  quantity_received numeric(14, 4) not null check (quantity_received > 0),
  quantity_rejected numeric(14, 4) not null default 0 check (quantity_rejected >= 0),
  accepted_quantity numeric(14, 4) generated always as (quantity_received - quantity_rejected) stored,
  unit_cost numeric(14, 4) not null default 0 check (unit_cost >= 0),
  lot_number text,
  expiry_date date,
  notes text,
  created_at timestamptz not null default now()
);

-- Line integrity: item matches PO line, accepted > 0, lot rules respected
create or replace function public.validate_grn_line()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_po_item record;
  v_item record;
begin
  select po_id, item_id, quantity, quantity_received into v_po_item
  from public.purchase_order_items where id = new.po_item_id;
  if v_po_item.po_id is null then
    raise exception 'Purchase order line not found';
  end if;

  -- The line's PO must own the receipt being created/updated
  if tg_op in ('INSERT', 'UPDATE') then
    if not exists (
      select 1 from public.goods_receipts g
      where g.id = new.receipt_id and g.po_id = v_po_item.po_id
    ) then
      raise exception 'Receipt line does not belong to the receipt''s purchase order';
    end if;
  end if;

  if new.item_id <> v_po_item.item_id then
    raise exception 'Receipt item does not match the purchase order line';
  end if;

  if new.quantity_received - new.quantity_rejected <= 0 then
    raise exception 'Accepted quantity must be greater than zero';
  end if;

  select requires_lot, status into v_item from public.items where id = new.item_id;
  if v_item.requires_lot and coalesce(new.lot_number, '') = '' then
    raise exception 'Item % requires a lot number', new.item_id;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_validate_grn_line on public.goods_receipt_lines;
create trigger trg_validate_grn_line
  before insert or update on public.goods_receipt_lines
  for each row execute function public.validate_grn_line();

-- ---------- Supplier Invoices ----------
create table if not exists public.supplier_invoices (
  id uuid primary key default gen_random_uuid(),
  supplier_id uuid not null references public.suppliers(id),
  factory_id uuid not null references public.factories(id),
  po_id uuid references public.purchase_orders(id),
  grn_id uuid references public.goods_receipts(id),
  invoice_number text not null,
  invoice_date date not null default current_date,
  due_date date,
  subtotal numeric(16, 4) not null default 0 check (subtotal >= 0),
  other_charges numeric(16, 4) not null default 0 check (other_charges >= 0),
  total_amount numeric(16, 4) generated always as (subtotal + other_charges) stored,
  paid_amount numeric(16, 4) not null default 0 check (paid_amount >= 0),
  status text not null default 'unpaid'
    check (status in ('unpaid', 'partially_paid', 'paid', 'cancelled')),
  notes text,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (supplier_id, invoice_number)
);

create or replace function public.guard_invoice_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_po_factory uuid;
begin
  if new.po_id is not null then
    select factory_id into v_po_factory from public.purchase_orders where id = new.po_id;
    if v_po_factory is null or v_po_factory <> new.factory_id then
      raise exception 'Invoice factory must match the referenced purchase order';
    end if;
  end if;
  if new.status = 'cancelled' and new.paid_amount > 0 then
    raise exception 'Cancelled invoices cannot carry payments';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_invoice on public.supplier_invoices;
create trigger trg_guard_invoice
  before insert or update on public.supplier_invoices
  for each row execute function public.guard_invoice_refs();

-- ---------- Supplier Payments ----------
create sequence if not exists public.pay_number_seq start 1;

create table if not exists public.supplier_payments (
  id uuid primary key default gen_random_uuid(),
  payment_number text not null unique,
  supplier_id uuid not null references public.suppliers(id),
  factory_id uuid not null references public.factories(id),
  invoice_id uuid not null references public.supplier_invoices(id),
  payment_date date not null default current_date,
  amount numeric(16, 4) not null check (amount > 0),
  payment_method text not null default 'cash'
    check (payment_method in ('cash', 'bank_transfer', 'cheque', 'pos', 'other')),
  notes text,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now()
);

create or replace function public.assign_pay_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.payment_number is null or new.payment_number = '' then
    new.payment_number := 'PAY-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.pay_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_pay_number on public.supplier_payments;
create trigger trg_assign_pay_number
  before insert on public.supplier_payments
  for each row execute function public.assign_pay_number();

-- ---------- Purchase Returns ----------
create sequence if not exists public.ret_number_seq start 1;

create table if not exists public.purchase_returns (
  id uuid primary key default gen_random_uuid(),
  return_number text not null unique,
  supplier_id uuid not null references public.suppliers(id),
  grn_id uuid references public.goods_receipts(id),
  factory_id uuid not null references public.factories(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  item_id uuid not null references public.items(id),
  quantity numeric(14, 4) not null check (quantity > 0),
  unit_cost numeric(14, 4) not null default 0 check (unit_cost >= 0),
  lot_number text,
  reason text not null,
  status text not null default 'draft' check (status in ('draft', 'posted', 'cancelled')),
  notes text,
  created_by uuid references public.profiles(id),
  posted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_ret_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.return_number is null or new.return_number = '' then
    new.return_number := 'RET-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.ret_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_ret_number on public.purchase_returns;
create trigger trg_assign_ret_number
  before insert on public.purchase_returns
  for each row execute function public.assign_ret_number();

-- ---------- Indexes ----------
create index if not exists idx_pos_supplier on public.purchase_orders (supplier_id);
create index if not exists idx_pos_factory on public.purchase_orders (factory_id);
create index if not exists idx_pos_status on public.purchase_orders (status);
create index if not exists idx_po_items_po on public.purchase_order_items (po_id);
create index if not exists idx_grn_po on public.goods_receipts (po_id);
create index if not exists idx_grn_factory on public.goods_receipts (factory_id);
create index if not exists idx_grn_lines_receipt on public.goods_receipt_lines (receipt_id);
create index if not exists idx_inv_supplier on public.supplier_invoices (supplier_id);
create index if not exists idx_inv_factory on public.supplier_invoices (factory_id);
create index if not exists idx_inv_status on public.supplier_invoices (status);
create index if not exists idx_pay_supplier on public.supplier_payments (supplier_id);
create index if not exists idx_ret_supplier on public.purchase_returns (supplier_id);
create index if not exists idx_ret_factory on public.purchase_returns (factory_id);

-- ============================================================
-- POSTING FUNCTIONS (security definer; server context allowed)
-- ============================================================

-- Goods receipt posting: creates REAL inventory movements via the
-- EXISTING Phase 3 post_stock_movement (weighted-average costing).
create or replace function public.post_goods_receipt(p_receipt_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_receipt public.goods_receipts;
  v_po public.purchase_orders;
  v_line record;
  v_ordered numeric(14,4);
  v_already_received numeric(14,4);
  v_movement_id uuid;
  v_movements int := 0;
  v_total_value numeric(16,4) := 0;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('purchases.manage'), false) then
      raise exception 'You are not authorized to post goods receipts';
    end if;
  end if;

  select * into v_receipt from public.goods_receipts where id = p_receipt_id for update;
  if v_receipt.id is null then
    raise exception 'Goods receipt not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_receipt.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_receipt.status <> 'draft' then
    raise exception 'Only draft receipts can be posted';
  end if;

  select * into v_po from public.purchase_orders where id = v_receipt.po_id for update;
  if v_po.status not in ('approved', 'partially_received') then
    raise exception 'Goods can only be received against an approved purchase order';
  end if;

  for v_line in
    select l.*, i.requires_lot
    from public.goods_receipt_lines l
    join public.items i on i.id = l.item_id
    where l.receipt_id = v_receipt.id
    for update of l
  loop
    -- Over-receipt guard: PO line's received total (other receipts) plus this
    -- receipt's quantity must not exceed the ordered quantity
    select quantity, quantity_received into v_ordered, v_already_received
    from public.purchase_order_items
    where id = v_line.po_item_id
    for update;

    if v_already_received + v_line.quantity_received > v_ordered + 0.0001 then
      raise exception 'Receipt would exceed the ordered quantity for one of the items';
    end if;

    -- Post into the EXISTING inventory ledger with weighted-average costing
    v_movement_id := public.post_stock_movement(
      v_line.item_id, v_receipt.factory_id, v_receipt.warehouse_id, v_receipt.location_id,
      v_line.lot_number, v_line.expiry_date,
      'purchase_receipt', 'in', v_line.quantity_received - v_line.quantity_rejected,
      v_line.unit_cost,
      'goods_receipt', v_receipt.grn_number,
      v_receipt.receipt_date,
      'Goods receipt ' || v_receipt.grn_number || ' (rejected: ' || v_line.quantity_rejected || ')'
    );
    v_movements := v_movements + 1;
    v_total_value := v_total_value + (v_line.quantity_received - v_line.quantity_rejected) * v_line.unit_cost;

    update public.purchase_order_items
    set quantity_received = quantity_received + v_line.quantity_received
    where id = v_line.po_item_id;
  end loop;

  if v_movements = 0 then
    raise exception 'Add at least one receipt line before posting';
  end if;

  update public.goods_receipts
  set status = 'posted', posted_at = now(), updated_at = now()
  where id = v_receipt.id;

  -- Update PO status
  update public.purchase_orders po
  set status = case
    when not exists (
      select 1 from public.purchase_order_items pi
      where pi.po_id = po.id and pi.quantity_received < pi.quantity
    ) then 'fully_received'
    else 'partially_received'
  end,
  updated_at = now()
  where po.id = v_po.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'post', 'goods_receipt', v_receipt.grn_number,
    jsonb_build_object('po', v_po.po_number, 'movements', v_movements,
      'total_value', v_total_value, 'factory', v_receipt.factory_id));

  return jsonb_build_object('receipt_id', v_receipt.id, 'movements', v_movements,
    'total_value', v_total_value);
end;
$$;

-- Goods receipt reversal: reverses each linked inventory movement via
-- the EXISTING Phase 3 reversal mechanism; rolls back PO quantities.
create or replace function public.reverse_goods_receipt(p_receipt_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_receipt public.goods_receipts;
  v_line record;
  v_rev record;
  v_reversed int := 0;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('purchases.manage'), false) then
      raise exception 'You are not authorized to reverse goods receipts';
    end if;
  end if;

  select * into v_receipt from public.goods_receipts where id = p_receipt_id for update;
  if v_receipt.id is null then
    raise exception 'Goods receipt not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_receipt.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_receipt.status <> 'posted' then
    raise exception 'Only posted receipts can be reversed';
  end if;

  for v_line in
    select l.po_item_id, l.quantity_received, l.item_id, l.lot_number
    from public.goods_receipt_lines l
    where l.receipt_id = v_receipt.id
  loop
    -- Find the inventory movement created by this receipt for this item/lot
    for v_rev in
      select m.id
      from public.inventory_movements m
      where m.reference_type = 'goods_receipt'
        and m.reference_number = v_receipt.grn_number
        and m.item_id = v_line.item_id
        and m.status = 'posted'
        and coalesce((select lot_number from public.inventory_lots where id = m.lot_id), '') =
            coalesce(v_line.lot_number, '')
    loop
      perform public.reverse_stock_movement(v_rev.id);
      v_reversed := v_reversed + 1;
    end loop;

    update public.purchase_order_items
    set quantity_received = greatest(quantity_received - v_line.quantity_received, 0)
    where id = v_line.po_item_id;
  end loop;

  update public.goods_receipts
  set status = 'reversed', updated_at = now()
  where id = v_receipt.id;

  update public.purchase_orders po
  set status = case
    when not exists (
      select 1 from public.purchase_order_items pi
      where pi.po_id = po.id and pi.quantity_received > 0
    ) then 'approved'
    else 'partially_received'
  end,
  updated_at = now()
  where po.id = v_receipt.po_id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'reverse', 'goods_receipt', v_receipt.grn_number,
    jsonb_build_object('reversed_movements', v_reversed));

  return jsonb_build_object('reversed_movements', v_reversed);
end;
$$;

-- Supplier payment posting (validates outstanding balance)
create or replace function public.post_supplier_payment(
  p_invoice_id uuid,
  p_amount numeric,
  p_payment_date date,
  p_payment_method text,
  p_notes text
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_inv record;
  v_pay_number text;
  v_outstanding numeric(16,4);
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('purchases.manage'), false) then
      raise exception 'You are not authorized to record supplier payments';
    end if;
  end if;

  select * into v_inv from public.supplier_invoices where id = p_invoice_id for update;
  if v_inv.id is null then
    raise exception 'Invoice not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_inv.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_inv.status in ('cancelled', 'paid') then
    raise exception 'Invoice is % and cannot receive payments', v_inv.status;
  end if;
  if p_amount is null or p_amount <= 0 then
    raise exception 'Payment amount must be greater than zero';
  end if;
  v_outstanding := v_inv.total_amount - v_inv.paid_amount;
  if p_amount > v_outstanding + 0.0001 then
    raise exception 'Payment exceeds the outstanding balance of %.4f', v_outstanding;
  end if;

  insert into public.supplier_payments (supplier_id, factory_id, invoice_id, payment_date,
    amount, payment_method, notes, created_by)
  values (v_inv.supplier_id, v_inv.factory_id, v_inv.id, coalesce(p_payment_date, current_date),
    p_amount, coalesce(p_payment_method, 'cash'), p_notes, v_uid)
  returning payment_number into v_pay_number;

  update public.supplier_invoices
  set paid_amount = paid_amount + p_amount,
    status = case
      when paid_amount + p_amount >= total_amount - 0.0001 then 'paid'
      else 'partially_paid'
    end,
    updated_at = now()
  where id = v_inv.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'payment', 'supplier_payment', v_pay_number,
    jsonb_build_object('invoice', v_inv.invoice_number, 'amount', p_amount,
      'supplier', v_inv.supplier_id));

  return v_pay_number;
end;
$$;

-- Purchase return posting (reduces stock via the existing ledger)
create or replace function public.post_purchase_return(p_return_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_ret public.purchase_returns;
  v_movement_id uuid;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('purchases.manage'), false) then
      raise exception 'You are not authorized to post purchase returns';
    end if;
  end if;

  select * into v_ret from public.purchase_returns where id = p_return_id for update;
  if v_ret.id is null then
    raise exception 'Return not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_ret.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_ret.status <> 'draft' then
    raise exception 'Only draft returns can be posted';
  end if;

  v_movement_id := public.post_stock_movement(
    v_ret.item_id, v_ret.factory_id, v_ret.warehouse_id, v_ret.location_id,
    v_ret.lot_number, null,
    'purchase_return', 'out', v_ret.quantity, null,
    'purchase_return', v_ret.return_number,
    current_date,
    'Purchase return: ' || v_ret.reason
  );

  update public.purchase_returns
  set status = 'posted', posted_at = now(), updated_at = now()
  where id = v_ret.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'post', 'purchase_return', v_ret.return_number,
    jsonb_build_object('item', v_ret.item_id, 'quantity', v_ret.quantity, 'reason', v_ret.reason));

  return v_ret.return_number;
end;
$$;

-- ---------- Function grants ----------
revoke execute on function public.post_goods_receipt(uuid) from public, anon;
revoke execute on function public.reverse_goods_receipt(uuid) from public, anon;
revoke execute on function public.post_supplier_payment(uuid, numeric, date, text, text) from public, anon;
revoke execute on function public.post_purchase_return(uuid) from public, anon;
grant execute on function public.post_goods_receipt(uuid) to authenticated;
grant execute on function public.reverse_goods_receipt(uuid) to authenticated;
grant execute on function public.post_supplier_payment(uuid, numeric, date, text, text) to authenticated;
grant execute on function public.post_purchase_return(uuid) to authenticated;

-- ============================================================
-- ROW LEVEL SECURITY
-- ============================================================

alter table public.suppliers enable row level security;
alter table public.purchase_orders enable row level security;
alter table public.purchase_order_items enable row level security;
alter table public.goods_receipts enable row level security;
alter table public.goods_receipt_lines enable row level security;
alter table public.supplier_invoices enable row level security;
alter table public.supplier_payments enable row level security;
alter table public.purchase_returns enable row level security;

-- Suppliers
create policy suppliers_select on public.suppliers
  for select to authenticated using (
    public.has_permission('suppliers.view') or public.has_permission('purchases.view')
  );
create policy suppliers_insert on public.suppliers
  for insert to authenticated with check (public.has_permission('suppliers.manage'));
create policy suppliers_update on public.suppliers
  for update to authenticated
  using (public.has_permission('suppliers.manage'))
  with check (public.has_permission('suppliers.manage'));
-- No delete: suppliers with history are deactivated instead.

-- Purchase orders (factory-scoped)
create policy po_select on public.purchase_orders
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('purchases.view')
  );
create policy po_insert on public.purchase_orders
  for insert to authenticated with check (
    public.has_permission('purchases.manage') and public.can_access_factory(factory_id)
  );
create policy po_update on public.purchase_orders
  for update to authenticated
  using (public.has_permission('purchases.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('purchases.manage') and public.can_access_factory(factory_id));

create policy poi_select on public.purchase_order_items
  for select to authenticated using (
    exists (
      select 1 from public.purchase_orders po
      where po.id = po_id
        and public.can_access_factory(po.factory_id)
        and public.has_permission('purchases.view')
    )
  );
create policy poi_insert on public.purchase_order_items
  for insert to authenticated with check (
    exists (
      select 1 from public.purchase_orders po
      where po.id = po_id
        and public.has_permission('purchases.manage')
        and public.can_access_factory(po.factory_id)
    )
  );
create policy poi_update on public.purchase_order_items
  for update to authenticated
  using (
    exists (
      select 1 from public.purchase_orders po
      where po.id = po_id
        and public.has_permission('purchases.manage')
        and public.can_access_factory(po.factory_id)
    )
  )
  with check (
    exists (
      select 1 from public.purchase_orders po
      where po.id = po_id
        and public.has_permission('purchases.manage')
        and public.can_access_factory(po.factory_id)
    )
  );

-- Goods receipts (factory-scoped)
create policy grn_select on public.goods_receipts
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('purchases.view')
  );
create policy grn_insert on public.goods_receipts
  for insert to authenticated with check (
    public.has_permission('purchases.manage') and public.can_access_factory(factory_id)
  );
create policy grn_update on public.goods_receipts
  for update to authenticated
  using (public.has_permission('purchases.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('purchases.manage') and public.can_access_factory(factory_id));

create policy grnl_select on public.goods_receipt_lines
  for select to authenticated using (
    exists (
      select 1 from public.goods_receipts g
      where g.id = receipt_id
        and public.can_access_factory(g.factory_id)
        and public.has_permission('purchases.view')
    )
  );
create policy grnl_insert on public.goods_receipt_lines
  for insert to authenticated with check (
    exists (
      select 1 from public.goods_receipts g
      where g.id = receipt_id
        and public.has_permission('purchases.manage')
        and public.can_access_factory(g.factory_id)
    )
  );
create policy grnl_update on public.goods_receipt_lines
  for update to authenticated
  using (
    exists (
      select 1 from public.goods_receipts g
      where g.id = receipt_id
        and public.has_permission('purchases.manage')
        and public.can_access_factory(g.factory_id)
    )
  )
  with check (
    exists (
      select 1 from public.goods_receipts g
      where g.id = receipt_id
        and public.has_permission('purchases.manage')
        and public.can_access_factory(g.factory_id)
    )
  );

-- Supplier invoices (factory-scoped)
create policy inv_select on public.supplier_invoices
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('purchases.view')
  );
create policy inv_insert on public.supplier_invoices
  for insert to authenticated with check (
    public.has_permission('purchases.manage') and public.can_access_factory(factory_id)
  );
create policy inv_update on public.supplier_invoices
  for update to authenticated
  using (public.has_permission('purchases.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('purchases.manage') and public.can_access_factory(factory_id));

-- Supplier payments (factory-scoped; insert via RPC preferred)
create policy pay_select on public.supplier_payments
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('purchases.view')
  );
create policy pay_insert on public.supplier_payments
  for insert to authenticated with check (
    public.has_permission('purchases.manage') and public.can_access_factory(factory_id)
  );

-- Purchase returns (factory-scoped)
create policy ret_select on public.purchase_returns
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('purchases.view')
  );
create policy ret_insert on public.purchase_returns
  for insert to authenticated with check (
    public.has_permission('purchases.manage') and public.can_access_factory(factory_id)
  );
create policy ret_update on public.purchase_returns
  for update to authenticated
  using (public.has_permission('purchases.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('purchases.manage') and public.can_access_factory(factory_id));
