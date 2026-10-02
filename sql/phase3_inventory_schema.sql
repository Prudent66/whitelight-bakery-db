-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 3 SCHEMA
-- Units / Categories / Item Master / Lots / Balances / Ledger
-- Weighted-average costing. Extends Phase 1 (factories,
-- warehouses, warehouse_locations) — nothing is recreated.
-- Stock writes happen ONLY through security-definer posting
-- functions; base tables have no write policies.
-- ============================================================

-- ---------- Units of measure ----------
create table if not exists public.units_of_measure (
  id uuid primary key default gen_random_uuid(),
  code text not null unique,
  name text not null,
  description text,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ---------- Inventory categories ----------
create table if not exists public.product_categories (
  id uuid primary key default gen_random_uuid(),
  code text not null unique,
  name text not null,
  description text,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ---------- Item master (products AND raw materials: one table) ----------
create sequence if not exists public.item_number_seq start 1;

create table if not exists public.items (
  id uuid primary key default gen_random_uuid(),
  item_code text not null unique,
  name text not null,
  category_id uuid references public.product_categories(id),
  item_type text not null
    check (item_type in ('finished_product', 'raw_material', 'packaging', 'maintenance', 'other')),
  unit_id uuid not null references public.units_of_measure(id),
  description text,
  barcode text,
  min_stock numeric(14, 4) not null default 0 check (min_stock >= 0),
  reorder_level numeric(14, 4) not null default 0 check (reorder_level >= 0),
  requires_lot boolean not null default false,
  shelf_life_days integer check (shelf_life_days is null or shelf_life_days > 0),
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_item_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.item_code is null or new.item_code = '' then
    new.item_code := 'ITM-' || lpad(nextval('public.item_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_item_number on public.items;
create trigger trg_assign_item_number
  before insert on public.items
  for each row execute function public.assign_item_number();

-- ---------- Inventory lots ----------
create table if not exists public.inventory_lots (
  id uuid primary key default gen_random_uuid(),
  lot_number text not null,
  item_id uuid not null references public.items(id),
  factory_id uuid not null references public.factories(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid references public.warehouse_locations(id),
  quantity numeric(14, 4) not null default 0 check (quantity >= 0),
  unit_cost numeric(14, 4) not null default 0 check (unit_cost >= 0),
  received_date date not null default current_date,
  expiry_date date,
  status text not null default 'active'
    check (status in ('active', 'depleted', 'expired', 'quarantined')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (item_id, factory_id, warehouse_id, lot_number)
);

-- ---------- Inventory balances (current stock by lot where applicable) ----------
create table if not exists public.inventory_balances (
  id uuid primary key default gen_random_uuid(),
  item_id uuid not null references public.items(id),
  factory_id uuid not null references public.factories(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  lot_id uuid references public.inventory_lots(id),
  quantity numeric(14, 4) not null default 0 check (quantity >= 0),
  avg_unit_cost numeric(14, 4) not null default 0 check (avg_unit_cost >= 0),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- lot_id is nullable; make uniqueness deterministic with coalesce
create unique index if not exists uq_inventory_balances_dims
  on public.inventory_balances (item_id, factory_id, warehouse_id, location_id, coalesce(lot_id, '00000000-0000-0000-0000-000000000000'::uuid));

-- ---------- Inventory ledger (authoritative movement history) ----------
create table if not exists public.inventory_movements (
  id uuid primary key default gen_random_uuid(),
  movement_type text not null
    check (movement_type in (
      'opening_stock', 'purchase_receipt', 'production_receipt', 'production_consumption',
      'transfer_in', 'transfer_out', 'sale', 'sales_return', 'adjustment', 'waste', 'other'
    )),
  direction text not null check (direction in ('in', 'out')),
  item_id uuid not null references public.items(id),
  factory_id uuid not null references public.factories(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  lot_id uuid references public.inventory_lots(id),
  quantity numeric(14, 4) not null check (quantity > 0),
  unit_cost numeric(14, 4) not null default 0 check (unit_cost >= 0),
  total_cost numeric(16, 4) generated always as (quantity * unit_cost) stored,
  reference_type text,
  reference_number text,
  movement_date date not null default current_date,
  status text not null default 'posted' check (status in ('draft', 'posted', 'cancelled', 'reversed')),
  reversed_by_movement_id uuid references public.inventory_movements(id),
  notes text,
  created_by uuid references public.profiles(id),
  posted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ---------- Indexes ----------
create index if not exists idx_items_category on public.items (category_id);
create index if not exists idx_items_type on public.items (item_type);
create index if not exists idx_items_name on public.items (name);
create index if not exists idx_lots_item on public.inventory_lots (item_id);
create index if not exists idx_lots_factory on public.inventory_lots (factory_id);
create index if not exists idx_lots_expiry on public.inventory_lots (expiry_date);
create index if not exists idx_balances_item on public.inventory_balances (item_id);
create index if not exists idx_balances_factory on public.inventory_balances (factory_id);
create index if not exists idx_balances_wh on public.inventory_balances (warehouse_id);
create index if not exists idx_movements_item on public.inventory_movements (item_id);
create index if not exists idx_movements_factory_date on public.inventory_movements (factory_id, movement_date);
create index if not exists idx_movements_reference on public.inventory_movements (reference_number);

-- ---------- Referential validation trigger ----------
create or replace function public.validate_inventory_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_wh_factory uuid;
  v_loc_wh uuid;
begin
  select factory_id into v_wh_factory from public.warehouses where id = new.warehouse_id;
  if v_wh_factory is null or v_wh_factory <> new.factory_id then
    raise exception 'Warehouse does not belong to the specified factory';
  end if;
  select warehouse_id into v_loc_wh from public.warehouse_locations where id = new.location_id;
  if v_loc_wh is null or v_loc_wh <> new.warehouse_id then
    raise exception 'Location does not belong to the specified warehouse';
  end if;
  if new.lot_id is not null then
    if not exists (
      select 1 from public.inventory_lots l
      where l.id = new.lot_id
        and l.item_id = new.item_id
        and l.factory_id = new.factory_id
        and l.warehouse_id = new.warehouse_id
    ) then
      raise exception 'Lot does not match the item/factory/warehouse dimensions';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_validate_balances on public.inventory_balances;
create trigger trg_validate_balances before insert or update on public.inventory_balances
  for each row execute function public.validate_inventory_refs();

drop trigger if exists trg_validate_movements on public.inventory_movements;
create trigger trg_validate_movements before insert or update on public.inventory_movements
  for each row execute function public.validate_inventory_refs();

drop trigger if exists trg_validate_lots on public.inventory_lots;
create trigger trg_validate_lots before insert or update on public.inventory_lots
  for each row execute function public.validate_inventory_refs();

-- ============================================================
-- POSTING FUNCTIONS (weighted-average costing)
-- All stock writes go through these. Authorization:
--   has_permission('inventory.manage') AND can_access_factory(factory)
-- ============================================================

create or replace function public.post_stock_movement(
  p_item_id uuid,
  p_factory_id uuid,
  p_warehouse_id uuid,
  p_location_id uuid,
  p_lot_number text,
  p_expiry_date date,
  p_movement_type text,
  p_direction text,
  p_quantity numeric,
  p_unit_cost numeric,      -- for 'in': the receipt cost; for 'out': ignored, avg cost is used
  p_reference_type text,
  p_reference_number text,
  p_movement_date date,
  p_notes text
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_lot_id uuid;
  v_lot_cost numeric(14,4);
  v_balance record;
  v_new_qty numeric(14,4);
  v_new_avg numeric(14,4);
  v_ledger_unit_cost numeric(14,4);
  v_movement_id uuid;
begin
  if not coalesce(public.has_permission('inventory.manage'), false) then
    raise exception 'You are not authorized to post inventory movements';
  end if;
  if not coalesce(public.can_access_factory(p_factory_id), false) then
    raise exception 'You are not authorized to post stock in this factory';
  end if;
  if p_quantity is null or p_quantity <= 0 then
    raise exception 'Quantity must be greater than zero';
  end if;
  if p_direction not in ('in', 'out') then
    raise exception 'Invalid movement direction';
  end if;

  if not exists (select 1 from public.items where id = p_item_id and status = 'active') then
    raise exception 'Item not found or inactive';
  end if;

  -- Resolve or create the lot
  if p_lot_number is not null and p_lot_number <> '' then
    select id, unit_cost into v_lot_id, v_lot_cost
    from public.inventory_lots
    where item_id = p_item_id and factory_id = p_factory_id
      and warehouse_id = p_warehouse_id and lot_number = p_lot_number;

    if v_lot_id is null then
      if p_direction = 'out' then
        raise exception 'Lot % not found in this warehouse', p_lot_number;
      end if;
      insert into public.inventory_lots (lot_number, item_id, factory_id, warehouse_id, location_id,
        quantity, unit_cost, received_date, expiry_date, status)
      values (p_lot_number, p_item_id, p_factory_id, p_warehouse_id, p_location_id,
        0, coalesce(p_unit_cost, 0), coalesce(p_movement_date, current_date), p_expiry_date, 'active')
      returning id, unit_cost into v_lot_id, v_lot_cost;
    end if;
  end if;

  -- Locate the balance row
  select id, quantity, avg_unit_cost, lot_id into v_balance
  from public.inventory_balances
  where item_id = p_item_id and factory_id = p_factory_id
    and warehouse_id = p_warehouse_id and location_id = p_location_id
    and coalesce(lot_id, '00000000-0000-0000-0000-000000000000'::uuid)
      = coalesce(v_lot_id, '00000000-0000-0000-0000-000000000000'::uuid)
  for update;

  if p_direction = 'in' then
    v_ledger_unit_cost := coalesce(p_unit_cost, 0);
    if v_balance.id is null then
      v_new_qty := p_quantity;
      v_new_avg := case when v_lot_id is not null then coalesce(v_lot_cost, v_ledger_unit_cost) else v_ledger_unit_cost end;
      insert into public.inventory_balances (item_id, factory_id, warehouse_id, location_id, lot_id,
        quantity, avg_unit_cost)
      values (p_item_id, p_factory_id, p_warehouse_id, p_location_id, v_lot_id,
        v_new_qty, v_new_avg);
    else
      v_new_qty := v_balance.quantity + p_quantity;
      -- Weighted-average cost: existing qty * existing avg + new qty * new cost
      v_new_avg := case
        when v_lot_id is not null then coalesce(v_lot_cost, v_ledger_unit_cost)
        else round(((v_balance.avg_unit_cost * v_balance.quantity) + (v_ledger_unit_cost * p_quantity))
          / v_new_qty, 4)
      end;
      update public.inventory_balances
      set quantity = v_new_qty, avg_unit_cost = v_new_avg, updated_at = now()
      where id = v_balance.id;
    end if;
  else
    -- Out: value at the current weighted-average cost
    if v_balance.id is null then
      raise exception 'No stock balance found at the selected location';
    end if;
    if v_balance.quantity < p_quantity then
      raise exception 'Insufficient stock: %.4f available, %.4f requested',
        v_balance.quantity, p_quantity;
    end if;
    v_ledger_unit_cost := v_balance.avg_unit_cost;
    v_new_qty := v_balance.quantity - p_quantity;
    update public.inventory_balances
    set quantity = v_new_qty, updated_at = now()
    where id = v_balance.id;
  end if;

  -- Maintain the lot quantity
  if v_lot_id is not null then
    update public.inventory_lots
    set quantity = case when p_direction = 'in' then quantity + p_quantity else quantity - p_quantity end,
      status = case
        when p_direction = 'in' then 'active'
        when quantity - p_quantity <= 0 then 'depleted'
        else status
      end,
      updated_at = now()
    where id = v_lot_id;
  end if;

  insert into public.inventory_movements (movement_type, direction, item_id, factory_id, warehouse_id,
    location_id, lot_id, quantity, unit_cost, reference_type, reference_number,
    movement_date, status, notes, created_by, posted_at)
  values (p_movement_type, p_direction, p_item_id, p_factory_id, p_warehouse_id,
    p_location_id, v_lot_id, p_quantity, v_ledger_unit_cost, p_reference_type, p_reference_number,
    coalesce(p_movement_date, current_date), 'posted', p_notes, v_uid, now())
  returning id into v_movement_id;

  return v_movement_id;
end;
$$;

-- ---------- Stock transfers (out + paired in, value preserved) ----------
create or replace function public.post_stock_transfer(
  p_item_id uuid,
  p_from_factory_id uuid,
  p_from_warehouse_id uuid,
  p_from_location_id uuid,
  p_to_factory_id uuid,
  p_to_warehouse_id uuid,
  p_to_location_id uuid,
  p_lot_number text,
  p_quantity numeric,
  p_reference_number text,
  p_notes text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_src_avg numeric(14,4);
  v_out_id uuid;
  v_in_id uuid;
begin
  if not coalesce(public.has_permission('inventory.manage'), false) then
    raise exception 'You are not authorized to transfer stock';
  end if;
  if not coalesce(public.can_access_factory(p_from_factory_id), false)
     or not coalesce(public.can_access_factory(p_to_factory_id), false) then
    raise exception 'You are not authorized to transfer between these factories';
  end if;
  if p_from_factory_id = p_to_factory_id and p_from_warehouse_id = p_to_warehouse_id
     and p_from_location_id = p_to_location_id then
    raise exception 'Source and destination locations must differ';
  end if;
  if p_quantity is null or p_quantity <= 0 then
    raise exception 'Quantity must be greater than zero';
  end if;

  -- Capture the source average cost so value is preserved
  select avg_unit_cost into v_src_avg
  from public.inventory_balances
  where item_id = p_item_id and factory_id = p_from_factory_id
    and warehouse_id = p_from_warehouse_id and location_id = p_from_location_id
    and coalesce(lot_id, '00000000-0000-0000-0000-000000000000'::uuid)
      = coalesce(
          (select id from public.inventory_lots
           where item_id = p_item_id and factory_id = p_from_factory_id
             and warehouse_id = p_from_warehouse_id and lot_number = p_lot_number),
          '00000000-0000-0000-0000-000000000000'::uuid);

  v_out_id := public.post_stock_movement(
    p_item_id, p_from_factory_id, p_from_warehouse_id, p_from_location_id,
    p_lot_number, null,
    'transfer_out', 'out', p_quantity, null,
    'stock_transfer', p_reference_number, current_date, p_notes);

  v_in_id := public.post_stock_movement(
    p_item_id, p_to_factory_id, p_to_warehouse_id, p_to_location_id,
    p_lot_number, null,
    'transfer_in', 'in', p_quantity, v_src_avg,
    'stock_transfer', p_reference_number, current_date, p_notes);

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'create', 'inventory_transfer', p_reference_number,
    jsonb_build_object('item', p_item_id, 'quantity', p_quantity,
      'from_factory', p_from_factory_id, 'to_factory', p_to_factory_id));

  return jsonb_build_object('out_id', v_out_id, 'in_id', v_in_id);
end;
$$;

-- ---------- Controlled reversal ----------
create or replace function public.reverse_stock_movement(p_movement_id uuid)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_orig public.inventory_movements;
  v_new_id uuid;
  v_opposite text;
  v_lot_number text;
begin
  if not coalesce(public.has_permission('inventory.manage'), false) then
    raise exception 'You are not authorized to reverse inventory movements';
  end if;

  select * into v_orig from public.inventory_movements where id = p_movement_id for update;
  if v_orig.id is null then
    raise exception 'Movement not found';
  end if;
  if v_orig.status <> 'posted' then
    raise exception 'Only posted movements can be reversed';
  end if;
  if not coalesce(public.can_access_factory(v_orig.factory_id), false) then
    raise exception 'You are not authorized to reverse movements in this factory';
  end if;

  v_opposite := case when v_orig.direction = 'in' then 'out' else 'in' end;
  select lot_number into v_lot_number from public.inventory_lots where id = v_orig.lot_id;

  -- Reversal re-applies the opposite direction with the SAME unit cost
  v_new_id := public.post_stock_movement(
    v_orig.item_id, v_orig.factory_id, v_orig.warehouse_id, v_orig.location_id,
    v_lot_number, null,
    v_orig.movement_type, v_opposite, v_orig.quantity, v_orig.unit_cost,
    'reversal', coalesce(v_orig.reference_number, '') || '-REV',
    current_date,
    'Reversal of movement ' || v_orig.id);

  update public.inventory_movements
  set status = 'reversed', reversed_by_movement_id = v_new_id, updated_at = now()
  where id = v_orig.id;

  return v_new_id;
end;
$$;

-- ---------- Function grants ----------
revoke execute on function public.post_stock_movement(uuid, uuid, uuid, uuid, text, date, text, text, numeric, numeric, text, text, date, text) from public, anon;
revoke execute on function public.post_stock_transfer(uuid, uuid, uuid, uuid, uuid, uuid, uuid, text, numeric, text, text) from public, anon;
revoke execute on function public.reverse_stock_movement(uuid) from public, anon;
grant execute on function public.post_stock_movement(uuid, uuid, uuid, uuid, text, date, text, text, numeric, numeric, text, text, date, text) to authenticated;
grant execute on function public.post_stock_transfer(uuid, uuid, uuid, uuid, uuid, uuid, uuid, text, numeric, text, text) to authenticated;
grant execute on function public.reverse_stock_movement(uuid) to authenticated;

-- ============================================================
-- ROW LEVEL SECURITY
-- ============================================================

alter table public.units_of_measure enable row level security;
alter table public.product_categories enable row level security;
alter table public.items enable row level security;
alter table public.inventory_lots enable row level security;
alter table public.inventory_balances enable row level security;
alter table public.inventory_movements enable row level security;

-- Reference data: readable by users with product/inventory visibility
create policy units_select on public.units_of_measure
  for select to authenticated using (
    public.has_permission('products.view') or public.has_permission('raw_materials.view')
    or public.has_permission('inventory.view')
  );
create policy units_manage on public.units_of_measure
  for all to authenticated
  using (public.has_permission('products.manage'))
  with check (public.has_permission('products.manage'));

create policy categories_select on public.product_categories
  for select to authenticated using (
    public.has_permission('products.view') or public.has_permission('raw_materials.view')
    or public.has_permission('inventory.view')
  );
create policy categories_manage on public.product_categories
  for all to authenticated
  using (public.has_permission('products.manage'))
  with check (public.has_permission('products.manage'));

-- Item master
create policy items_select on public.items
  for select to authenticated using (
    public.has_permission('products.view') or public.has_permission('raw_materials.view')
    or public.has_permission('inventory.view')
  );
create policy items_insert on public.items
  for insert to authenticated with check (public.has_permission('products.manage'));
create policy items_update on public.items
  for update to authenticated
  using (public.has_permission('products.manage'))
  with check (public.has_permission('products.manage'));
-- No delete: items with history are deactivated, never removed.

-- Inventory data: factory-scoped reads; writes ONLY via posting functions
create policy lots_select on public.inventory_lots
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('inventory.view')
  );
create policy balances_select on public.inventory_balances
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('inventory.view')
  );
create policy movements_select on public.inventory_movements
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('inventory.view')
  );
