-- ============================================================
-- PHASE 3 FIX: shared referential validation trigger
-- inventory_lots has no lot_id column (it IS the lots table),
-- so the trigger reads columns from to_jsonb(NEW) safely.
-- ============================================================

create or replace function public.validate_inventory_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_row jsonb := to_jsonb(new);
  v_item_id uuid;
  v_factory_id uuid;
  v_warehouse_id uuid;
  v_location_id uuid;
  v_lot_id uuid;
  v_wh_factory uuid;
  v_loc_wh uuid;
begin
  v_item_id := v_row ->> 'item_id';
  v_factory_id := v_row ->> 'factory_id';
  v_warehouse_id := v_row ->> 'warehouse_id';
  v_location_id := v_row ->> 'location_id';
  v_lot_id := v_row ->> 'lot_id';

  select factory_id into v_wh_factory from public.warehouses where id = v_warehouse_id;
  if v_wh_factory is null or v_wh_factory <> v_factory_id then
    raise exception 'Warehouse does not belong to the specified factory';
  end if;

  select warehouse_id into v_loc_wh from public.warehouse_locations where id = v_location_id;
  if v_loc_wh is null or v_loc_wh <> v_warehouse_id then
    raise exception 'Location does not belong to the specified warehouse';
  end if;

  if v_lot_id is not null then
    if not exists (
      select 1 from public.inventory_lots l
      where l.id = v_lot_id
        and l.item_id = v_item_id
        and l.factory_id = v_factory_id
        and l.warehouse_id = v_warehouse_id
    ) then
      raise exception 'Lot does not match the item/factory/warehouse dimensions';
    end if;
  end if;
  return new;
end;
$$;
