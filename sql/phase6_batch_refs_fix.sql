-- ============================================================
-- PHASE 6 FIX: scalar variable for recipe-version status check in
-- validate_batch_refs (record coalesce is not implemented).
-- ============================================================

create or replace function public.validate_batch_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_recipe record;
  v_plan record;
  v_version_status text;
  v_wh_factory uuid;
  v_loc_wh uuid;
begin
  select factory_id, finished_item_id into v_recipe from public.recipes where id = new.recipe_id;
  if v_recipe.factory_id is null then
    raise exception 'Recipe not found';
  end if;
  if v_recipe.factory_id <> new.factory_id then
    raise exception 'Batch factory must match the recipe factory';
  end if;
  if not exists (
    select 1 from public.recipe_versions v
    where v.id = new.recipe_version_id and v.recipe_id = new.recipe_id
  ) then
    raise exception 'Batch must reference a version of its own recipe';
  end if;
  select status into v_version_status from public.recipe_versions where id = new.recipe_version_id;
  if coalesce(v_version_status, '') <> 'active' then
    raise exception 'Batches can only use the active recipe version';
  end if;
  if new.production_plan_id is not null then
    select factory_id, recipe_id, status into v_plan from public.production_plans where id = new.production_plan_id;
    if v_plan.factory_id is null then
      raise exception 'Production plan not found';
    end if;
    if v_plan.factory_id <> new.factory_id or v_plan.recipe_id <> new.recipe_id then
      raise exception 'Batch factory/recipe must match the production plan';
    end if;
    if v_plan.status in ('cancelled', 'completed') then
      raise exception 'Batches cannot be created from a % plan', v_plan.status;
    end if;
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
