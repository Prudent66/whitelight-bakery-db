-- ============================================================
-- PHASE 6 FIX: boolean scalar for the lot requirement check in
-- validate_waste_refs (uuid variable was reused as boolean).
-- ============================================================

create or replace function public.validate_waste_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_batch record;
  v_wh_factory uuid;
  v_loc_wh uuid;
  v_requires_lot boolean;
begin
  select factory_id, status into v_batch from public.production_batches where id = new.batch_id;
  if v_batch.factory_id is null then
    raise exception 'Batch not found';
  end if;
  select factory_id into v_wh_factory from public.warehouses where id = new.warehouse_id;
  if v_wh_factory is null or v_wh_factory <> v_batch.factory_id then
    raise exception 'Waste warehouse does not belong to the batch factory';
  end if;
  select warehouse_id into v_loc_wh from public.warehouse_locations where id = new.location_id;
  if v_loc_wh is null or v_loc_wh <> new.warehouse_id then
    raise exception 'Waste location does not belong to the specified warehouse';
  end if;
  select requires_lot into v_requires_lot from public.items where id = new.item_id;
  if v_requires_lot and coalesce(new.lot_number, '') = '' then
    raise exception 'Item % requires a lot number', new.item_id;
  end if;
  if new.status = 'posted' and v_batch.status in ('draft', 'scheduled', 'cancelled') then
    raise exception 'Waste can only be posted for an active or completed batch';
  end if;
  return new;
end;
$$;
