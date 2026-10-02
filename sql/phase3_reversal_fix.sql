-- ============================================================
-- PHASE 3 FIX: accounting-correct reversal.
-- Reversing a receipt (in) restores the prior weighted-average
-- cost; reversing an issue (out) restores the quantity at the
-- same average. Original rows stay in the ledger, marked.
-- ============================================================

create or replace function public.reverse_stock_movement(p_movement_id uuid)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_orig public.inventory_movements;
  v_balance record;
  v_new_qty numeric(14,4);
  v_new_avg numeric(14,4);
  v_new_id uuid;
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

  select id, quantity, avg_unit_cost, lot_id into v_balance
  from public.inventory_balances
  where item_id = v_orig.item_id and factory_id = v_orig.factory_id
    and warehouse_id = v_orig.warehouse_id and location_id = v_orig.location_id
    and coalesce(lot_id, '00000000-0000-0000-0000-000000000000'::uuid)
      = coalesce(v_orig.lot_id, '00000000-0000-0000-0000-000000000000'::uuid)
  for update;

  if v_balance.id is null then
    raise exception 'Balance row for this movement no longer exists';
  end if;

  if v_orig.direction = 'in' then
    -- Undo a receipt: remove the units and remove their cost influence
    if v_balance.quantity < v_orig.quantity then
      raise exception 'Cannot reverse: stock has since been issued below the received quantity';
    end if;
    v_new_qty := v_balance.quantity - v_orig.quantity;
    v_new_avg := case
      when v_orig.lot_id is not null then v_balance.avg_unit_cost
      when v_new_qty = 0 then 0
      else round(((v_balance.quantity * v_balance.avg_unit_cost) - (v_orig.quantity * v_orig.unit_cost)) / v_new_qty, 4)
    end;
  else
    -- Undo an issue: the units return at the average they were valued at
    v_new_qty := v_balance.quantity + v_orig.quantity;
    v_new_avg := v_balance.avg_unit_cost;
  end if;

  update public.inventory_balances
  set quantity = v_new_qty, avg_unit_cost = v_new_avg, updated_at = now()
  where id = v_balance.id;

  if v_orig.lot_id is not null then
    select lot_number into v_lot_number from public.inventory_lots where id = v_orig.lot_id;
    update public.inventory_lots
    set quantity = case when v_orig.direction = 'in' then quantity - v_orig.quantity else quantity + v_orig.quantity end,
      status = case when v_orig.direction = 'in' and quantity - v_orig.quantity <= 0 then 'depleted' else 'active' end,
      updated_at = now()
    where id = v_orig.lot_id;
  end if;

  insert into public.inventory_movements (movement_type, direction, item_id, factory_id, warehouse_id,
    location_id, lot_id, quantity, unit_cost, reference_type, reference_number,
    movement_date, status, notes, created_by, posted_at)
  values (v_orig.movement_type,
    case when v_orig.direction = 'in' then 'out' else 'in' end,
    v_orig.item_id, v_orig.factory_id, v_orig.warehouse_id,
    v_orig.location_id, v_orig.lot_id, v_orig.quantity, v_orig.unit_cost,
    'reversal', coalesce(v_orig.reference_number, '') || '-REV',
    current_date, 'posted',
    'Reversal of movement ' || v_orig.id, v_uid, now())
  returning id into v_new_id;

  update public.inventory_movements
  set status = 'reversed', reversed_by_movement_id = v_new_id, updated_at = now()
  where id = v_orig.id;

  return v_new_id;
end;
$$;
