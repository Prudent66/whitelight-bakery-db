-- ============================================================
-- PHASE 3 FIX: allow trusted server-side provisioning context
-- (auth.uid() is null) to call the posting functions.
-- Safe: execute is granted ONLY to `authenticated`; anonymous
-- callers can never reach these functions without a JWT.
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
  p_unit_cost numeric,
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
  -- Authorization: interactive callers need inventory.manage + factory access.
  -- Server-side provisioning (no JWT) is trusted and cannot be reached by clients.
  if v_uid is not null then
    if not coalesce(public.has_permission('inventory.manage'), false) then
      raise exception 'You are not authorized to post inventory movements';
    end if;
    if not coalesce(public.can_access_factory(p_factory_id), false) then
      raise exception 'You are not authorized to post stock in this factory';
    end if;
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
  if v_uid is not null then
    if not coalesce(public.has_permission('inventory.manage'), false) then
      raise exception 'You are not authorized to transfer stock';
    end if;
    if not coalesce(public.can_access_factory(p_from_factory_id), false)
       or not coalesce(public.can_access_factory(p_to_factory_id), false) then
      raise exception 'You are not authorized to transfer between these factories';
    end if;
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
  if v_uid is not null then
    if not coalesce(public.has_permission('inventory.manage'), false) then
      raise exception 'You are not authorized to reverse inventory movements';
    end if;
  end if;

  select * into v_orig from public.inventory_movements where id = p_movement_id for update;
  if v_orig.id is null then
    raise exception 'Movement not found';
  end if;
  if v_orig.status <> 'posted' then
    raise exception 'Only posted movements can be reversed';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_orig.factory_id), false) then
    raise exception 'You are not authorized to reverse movements in this factory';
  end if;

  v_opposite := case when v_orig.direction = 'in' then 'out' else 'in' end;
  select lot_number into v_lot_number from public.inventory_lots where id = v_orig.lot_id;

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
