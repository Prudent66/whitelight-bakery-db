-- ============================================================
-- PHASE 3 FIX: lot-level weighted-average costing.
-- Receiving into an existing lot at a different cost now
-- recalculates the lot's unit cost as a weighted average
-- (lot_qty*lot_cost + in_qty*in_cost) / (lot_qty + in_qty),
-- and the balance average follows the lot cost.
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
  v_lot_qty numeric(14,4);
  v_lot_cost numeric(14,4);
  v_balance record;
  v_new_qty numeric(14,4);
  v_new_avg numeric(14,4);
  v_ledger_unit_cost numeric(14,4);
  v_movement_id uuid;
begin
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

  -- Resolve or create the lot (locked to prevent concurrent cost races)
  if p_lot_number is not null and p_lot_number <> '' then
    select id, quantity, unit_cost into v_lot_id, v_lot_qty, v_lot_cost
    from public.inventory_lots
    where item_id = p_item_id and factory_id = p_factory_id
      and warehouse_id = p_warehouse_id and lot_number = p_lot_number
    for update;

    if v_lot_id is null then
      if p_direction = 'out' then
        raise exception 'Lot % not found in this warehouse', p_lot_number;
      end if;
      insert into public.inventory_lots (lot_number, item_id, factory_id, warehouse_id, location_id,
        quantity, unit_cost, received_date, expiry_date, status)
      values (p_lot_number, p_item_id, p_factory_id, p_warehouse_id, p_location_id,
        0, coalesce(p_unit_cost, 0), coalesce(p_movement_date, current_date), p_expiry_date, 'active')
      returning id, quantity, unit_cost into v_lot_id, v_lot_qty, v_lot_cost;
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
    if v_lot_id is not null then
      -- Lot-level weighted-average: new lot cost blends old lot stock with this receipt
      v_lot_cost := round(((v_lot_qty * v_lot_cost) + (p_quantity * v_ledger_unit_cost))
        / (v_lot_qty + p_quantity), 4);
      update public.inventory_lots
      set quantity = v_lot_qty + p_quantity, unit_cost = v_lot_cost, status = 'active', updated_at = now()
      where id = v_lot_id;
      v_new_qty := p_quantity;
      v_new_avg := v_lot_cost;
    elsif v_balance.id is null then
      v_new_qty := p_quantity;
      v_new_avg := v_ledger_unit_cost;
    else
      v_new_qty := v_balance.quantity + p_quantity;
      v_new_avg := round(((v_balance.avg_unit_cost * v_balance.quantity) + (v_ledger_unit_cost * p_quantity))
        / v_new_qty, 4);
    end if;

    if v_balance.id is null then
      insert into public.inventory_balances (item_id, factory_id, warehouse_id, location_id, lot_id,
        quantity, avg_unit_cost)
      values (p_item_id, p_factory_id, p_warehouse_id, p_location_id, v_lot_id,
        v_new_qty, v_new_avg);
    else
      update public.inventory_balances
      set quantity = v_balance.quantity + p_quantity, avg_unit_cost = v_new_avg, updated_at = now()
      where id = v_balance.id;
    end if;
  else
    -- Out: value at the current weighted-average cost of the balance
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

    if v_lot_id is not null then
      update public.inventory_lots
      set quantity = quantity - p_quantity,
        status = case when quantity - p_quantity <= 0 then 'depleted' else status end,
        updated_at = now()
      where id = v_lot_id;
    end if;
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
