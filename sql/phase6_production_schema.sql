-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 6 SCHEMA
-- Recipes / Recipe Versions / Production Plans / Production
-- Batches / Material Consumption / Waste / Quality Control
-- Integrates with the EXISTING Phase 3 inventory ledger
-- ('production_consumption', 'production_receipt' and 'waste'
-- movement types already exist in the Phase 3 constraint).
-- Permissions 'production.view/manage' and 'recipes.view/manage'
-- exist since Phase 1 and are REUSED. Follows the Phase 4/5
-- patterns for numbering, guards, RLS and posting RPCs.
-- ============================================================

-- ---------- Recipes ----------
create sequence if not exists public.recipe_number_seq start 1;

create table if not exists public.recipes (
  id uuid primary key default gen_random_uuid(),
  recipe_number text not null unique,
  recipe_name text not null,
  finished_item_id uuid not null references public.items(id),
  factory_id uuid not null references public.factories(id),
  description text,
  status text not null default 'active' check (status in ('active', 'inactive')),
  notes text,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_recipe_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.recipe_number is null or new.recipe_number = '' then
    new.recipe_number := 'REC-' || lpad(nextval('public.recipe_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_recipe_number on public.recipes;
create trigger trg_assign_recipe_number
  before insert on public.recipes
  for each row execute function public.assign_recipe_number();

-- ---------- Recipe Versions ----------
create table if not exists public.recipe_versions (
  id uuid primary key default gen_random_uuid(),
  recipe_id uuid not null references public.recipes(id) on delete cascade,
  version_number int not null check (version_number > 0),
  status text not null default 'draft'
    check (status in ('draft', 'active', 'superseded', 'archived')),
  yield_quantity numeric(14, 4) not null check (yield_quantity > 0),
  yield_unit_id uuid not null references public.units_of_measure(id),
  effective_from date not null default current_date,
  notes text,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (recipe_id, version_number)
);

-- Only one active version per recipe
create unique index if not exists uq_recipe_version_active
  on public.recipe_versions (recipe_id)
  where status = 'active';

-- Client sessions cannot flip version status (activation is an RPC);
-- draft content is frozen once a version leaves draft
create or replace function public.guard_recipe_version()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if new.status is distinct from old.status then
      raise exception 'Recipe version status can only change through the activation function';
    end if;
    if old.status <> 'draft' then
      if new.yield_quantity is distinct from old.yield_quantity
         or new.yield_unit_id is distinct from old.yield_unit_id
         or new.effective_from is distinct from old.effective_from then
        raise exception 'Only draft recipe versions can be edited; create a new version instead';
      end if;
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_recipe_version on public.recipe_versions;
create trigger trg_guard_recipe_version
  before update on public.recipe_versions
  for each row execute function public.guard_recipe_version();

-- ---------- Recipe Ingredients ----------
create table if not exists public.recipe_ingredients (
  id uuid primary key default gen_random_uuid(),
  recipe_version_id uuid not null references public.recipe_versions(id) on delete cascade,
  item_id uuid not null references public.items(id),
  quantity numeric(14, 4) not null check (quantity > 0),
  unit_id uuid not null references public.units_of_measure(id),
  sequence int not null default 1,
  is_optional boolean not null default false,
  notes text,
  created_at timestamptz not null default now(),
  unique (recipe_version_id, item_id)
);

-- Ingredients only on draft versions
create or replace function public.guard_recipe_ingredient()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_status text;
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    select status into v_status from public.recipe_versions where id = coalesce(new.recipe_version_id, old.recipe_version_id);
    if v_status is null then
      raise exception 'Recipe version not found';
    end if;
    if v_status <> 'draft' then
      raise exception 'Ingredients can only be changed on draft recipe versions';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_recipe_ingredient on public.recipe_ingredients;
create trigger trg_guard_recipe_ingredient
  before insert or update or delete on public.recipe_ingredients
  for each row execute function public.guard_recipe_ingredient();

-- ---------- Production Plans ----------
create sequence if not exists public.pp_number_seq start 1;

create table if not exists public.production_plans (
  id uuid primary key default gen_random_uuid(),
  plan_number text not null unique,
  factory_id uuid not null references public.factories(id),
  planned_date date not null default current_date,
  recipe_id uuid not null references public.recipes(id),
  recipe_version_id uuid not null references public.recipe_versions(id),
  target_quantity numeric(14, 4) not null check (target_quantity > 0),
  unit_id uuid not null references public.units_of_measure(id),
  status text not null default 'draft'
    check (status in ('draft', 'planned', 'approved', 'completed', 'cancelled')),
  notes text,
  created_by uuid references public.profiles(id),
  approved_by uuid references public.profiles(id),
  approved_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_pp_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.plan_number is null or new.plan_number = '' then
    new.plan_number := 'PP-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.pp_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_pp_number on public.production_plans;
create trigger trg_assign_pp_number
  before insert on public.production_plans
  for each row execute function public.assign_pp_number();

-- Plan references must be consistent
create or replace function public.validate_plan_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_recipe record;
begin
  select factory_id, finished_item_id into v_recipe from public.recipes where id = new.recipe_id;
  if v_recipe.factory_id is null then
    raise exception 'Recipe not found';
  end if;
  if v_recipe.factory_id <> new.factory_id then
    raise exception 'Plan factory must match the recipe factory';
  end if;
  if not exists (
    select 1 from public.recipe_versions v
    where v.id = new.recipe_version_id and v.recipe_id = new.recipe_id
  ) then
    raise exception 'Plan must reference a version of its own recipe';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_validate_plan on public.production_plans;
create trigger trg_validate_plan
  before insert or update on public.production_plans
  for each row execute function public.validate_plan_refs();

-- Client sessions cannot change plan status (via RPC only)
create or replace function public.guard_plan_status()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin')
     and new.status is distinct from old.status then
    raise exception 'Plan status can only change through the plan status function';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_plan_status on public.production_plans;
create trigger trg_guard_plan_status
  before update on public.production_plans
  for each row execute function public.guard_plan_status();

-- ---------- Production Batches ----------
create sequence if not exists public.pb_number_seq start 1;

create table if not exists public.production_batches (
  id uuid primary key default gen_random_uuid(),
  batch_number text not null unique,
  production_plan_id uuid references public.production_plans(id),
  factory_id uuid not null references public.factories(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  recipe_id uuid not null references public.recipes(id),
  recipe_version_id uuid not null references public.recipe_versions(id),
  planned_quantity numeric(14, 4) not null check (planned_quantity > 0),
  actual_quantity numeric(14, 4) not null default 0 check (actual_quantity >= 0),
  unit_id uuid not null references public.units_of_measure(id),
  batch_date date not null default current_date,
  output_lot_number text,
  output_movement_id uuid,
  status text not null default 'draft'
    check (status in ('draft', 'scheduled', 'in_progress', 'pending_qc', 'completed', 'cancelled', 'reversed')),
  notes text,
  created_by uuid references public.profiles(id),
  started_by uuid references public.profiles(id),
  started_at timestamptz,
  completed_by uuid references public.profiles(id),
  completed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_pb_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.batch_number is null or new.batch_number = '' then
    new.batch_number := 'PB-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.pb_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_pb_number on public.production_batches;
create trigger trg_assign_pb_number
  before insert on public.production_batches
  for each row execute function public.assign_pb_number();

-- Batch references must be consistent (factory/recipe/plan/warehouse/location)
create or replace function public.validate_batch_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_recipe record;
  v_plan record;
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
  select status into v_plan from public.recipe_versions where id = new.recipe_version_id;
  if coalesce(v_plan, '') <> 'active' then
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

drop trigger if exists trg_validate_batch on public.production_batches;
create trigger trg_validate_batch
  before insert or update on public.production_batches
  for each row execute function public.validate_batch_refs();

-- Client sessions cannot change batch status or posted output (RPCs only)
create or replace function public.guard_batch_status()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if new.status is distinct from old.status
       or new.actual_quantity is distinct from old.actual_quantity
       or new.output_movement_id is distinct from old.output_movement_id then
      raise exception 'Batch status and output can only change through the production functions';
    end if;
    if old.status <> 'draft' then
      if new.production_plan_id is distinct from old.production_plan_id
         or new.recipe_id is distinct from old.recipe_id
         or new.recipe_version_id is distinct from old.recipe_version_id
         or new.planned_quantity is distinct from old.planned_quantity
         or new.warehouse_id is distinct from old.warehouse_id
         or new.location_id is distinct from old.location_id then
        raise exception 'Scheduled and later batches cannot be re-assigned; cancel and create a new batch instead';
      end if;
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_batch_status on public.production_batches;
create trigger trg_guard_batch_status
  before update on public.production_batches
  for each row execute function public.guard_batch_status();

-- ---------- Batch Material Consumption ----------
create table if not exists public.batch_consumptions (
  id uuid primary key default gen_random_uuid(),
  batch_id uuid not null references public.production_batches(id) on delete cascade,
  item_id uuid not null references public.items(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  lot_number text,
  quantity numeric(14, 4) not null check (quantity > 0),
  unit_cost numeric(14, 4) not null default 0 check (unit_cost >= 0),
  movement_id uuid not null references public.inventory_movements(id),
  consumed_by uuid references public.profiles(id),
  consumed_at timestamptz not null default now(),
  notes text,
  created_at timestamptz not null default now()
);

-- ---------- Production Waste ----------
create sequence if not exists public.wst_number_seq start 1;

create table if not exists public.production_waste (
  id uuid primary key default gen_random_uuid(),
  waste_number text not null unique,
  batch_id uuid not null references public.production_batches(id) on delete cascade,
  item_id uuid not null references public.items(id),
  warehouse_id uuid not null references public.warehouses(id),
  location_id uuid not null references public.warehouse_locations(id),
  lot_number text,
  quantity numeric(14, 4) not null check (quantity > 0),
  unit_cost numeric(14, 4) not null default 0 check (unit_cost >= 0),
  reason text not null,
  movement_id uuid,
  status text not null default 'draft' check (status in ('draft', 'posted', 'cancelled')),
  notes text,
  created_by uuid references public.profiles(id),
  posted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_wst_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.waste_number is null or new.waste_number = '' then
    new.waste_number := 'WST-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.wst_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_wst_number on public.production_waste;
create trigger trg_assign_wst_number
  before insert on public.production_waste
  for each row execute function public.assign_wst_number();

create or replace function public.validate_waste_refs()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_batch record;
  v_wh_factory uuid;
  v_loc_wh uuid;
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
  select requires_lot into v_wh_factory from public.items where id = new.item_id;
  if v_wh_factory and coalesce(new.lot_number, '') = '' then
    raise exception 'Item % requires a lot number', new.item_id;
  end if;
  if new.status = 'posted' and v_batch.status in ('draft', 'scheduled', 'cancelled') then
    raise exception 'Waste can only be posted for an active or completed batch';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_validate_waste on public.production_waste;
create trigger trg_validate_waste
  before insert or update on public.production_waste
  for each row execute function public.validate_waste_refs();

-- Client sessions cannot post waste directly (movement linkage via RPC)
create or replace function public.guard_waste_status()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin')
     and (new.status is distinct from old.status
          or new.movement_id is distinct from old.movement_id
          or new.unit_cost is distinct from old.unit_cost) then
    raise exception 'Waste posting can only happen through the waste posting function';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_waste_status on public.production_waste;
create trigger trg_guard_waste_status
  before update on public.production_waste
  for each row execute function public.guard_waste_status();

-- ---------- Production Quality Checks ----------
create table if not exists public.production_quality_checks (
  id uuid primary key default gen_random_uuid(),
  batch_id uuid not null references public.production_batches(id) on delete cascade,
  check_type text not null
    check (check_type in ('appearance', 'weight', 'packaging', 'general_quality')),
  result text not null default 'pending'
    check (result in ('pending', 'passed', 'failed', 'conditional')),
  quantity_checked numeric(14, 4) not null default 0 check (quantity_checked >= 0),
  failed_quantity numeric(14, 4) not null default 0 check (failed_quantity >= 0),
  remarks text,
  checked_by uuid references public.profiles(id),
  checked_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ============================================================
-- POSTING / WORKFLOW FUNCTIONS (security definer)
-- ============================================================

-- Activate a draft recipe version (validates content; supersedes the
-- currently active version)
create or replace function public.activate_recipe_version(p_version_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_version public.recipe_versions;
  v_recipe public.recipes;
  v_ingredient_count int;
  v_bad_ingredients int;
  v_previous uuid;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('recipes.manage'), false) then
      raise exception 'You are not authorized to activate recipe versions';
    end if;
  end if;

  select * into v_version from public.recipe_versions where id = p_version_id for update;
  if v_version.id is null then
    raise exception 'Recipe version not found';
  end if;
  if v_version.status <> 'draft' then
    raise exception 'Only draft recipe versions can be activated';
  end if;

  select * into v_recipe from public.recipes where id = v_version.recipe_id for update;
  if v_uid is not null and not coalesce(public.can_access_factory(v_recipe.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if not exists (select 1 from public.items where id = v_recipe.finished_item_id and status = 'active') then
    raise exception 'The finished product does not exist or is inactive';
  end if;

  select count(*) into v_ingredient_count from public.recipe_ingredients where recipe_version_id = v_version.id;
  if v_ingredient_count = 0 then
    raise exception 'A recipe version needs at least one ingredient before activation';
  end if;
  select count(*) into v_bad_ingredients
  from public.recipe_ingredients ri
  join public.items i on i.id = ri.item_id
  where ri.recipe_version_id = v_version.id
    and (ri.quantity <= 0 or i.status <> 'active');
  if v_bad_ingredients > 0 then
    raise exception 'All ingredients must have positive quantities and active items';
  end if;

  -- Supersede the currently active version (partial unique index guarantees one)
  select id into v_previous from public.recipe_versions
  where recipe_id = v_version.recipe_id and status = 'active' and id <> v_version.id
  for update;
  if v_previous is not null then
    update public.recipe_versions set status = 'superseded', updated_at = now() where id = v_previous;
  end if;

  update public.recipe_versions
  set status = 'active', updated_at = now()
  where id = v_version.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    'activate', 'recipe_version', v_recipe.recipe_number,
    jsonb_build_object('version', v_version.version_number,
      'superseded_version_id', v_previous));

  return v_recipe.recipe_number || ' v' || v_version.version_number;
end;
$$;

-- Production plan status transitions (validated map)
create or replace function public.set_plan_status(p_plan_id uuid, p_status text)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_plan public.production_plans;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to change production plans';
    end if;
  end if;

  select * into v_plan from public.production_plans where id = p_plan_id for update;
  if v_plan.id is null then
    raise exception 'Plan not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_plan.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;

  if not (
    (v_plan.status = 'draft' and p_status in ('planned', 'cancelled'))
    or (v_plan.status = 'planned' and p_status in ('approved', 'cancelled'))
    or (v_plan.status = 'approved' and p_status in ('completed', 'cancelled'))
  ) then
    raise exception 'Invalid plan status change from % to %', v_plan.status, p_status;
  end if;

  if p_status = 'completed' then
    if not exists (
      select 1 from public.production_batches b
      where b.production_plan_id = v_plan.id and b.status = 'completed'
    ) then
      raise exception 'A plan can only be completed once it has a completed batch';
    end if;
  end if;

  update public.production_plans
  set status = p_status,
    approved_by = case when p_status = 'approved' then v_uid else approved_by end,
    approved_at = case when p_status = 'approved' then now() else approved_at end,
    updated_at = now()
  where id = v_plan.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid,
    (select email from public.profiles where id = v_uid),
    p_status, 'production_plan', v_plan.plan_number,
    jsonb_build_object('from', v_plan.status, 'to', p_status));

  return v_plan.plan_number;
end;
$$;

-- Schedule a batch (draft -> scheduled)
create or replace function public.schedule_batch(p_batch_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to schedule production batches';
    end if;
  end if;
  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status <> 'draft' then
    raise exception 'Only draft batches can be scheduled';
  end if;
  update public.production_batches set status = 'scheduled', updated_at = now() where id = v_batch.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'schedule', 'production_batch', v_batch.batch_number, null);
  return v_batch.batch_number;
end;
$$;

-- Start a batch (scheduled -> in_progress)
create or replace function public.start_batch(p_batch_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to start production batches';
    end if;
  end if;
  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status <> 'scheduled' then
    raise exception 'Only scheduled batches can be started';
  end if;
  update public.production_batches
  set status = 'in_progress', started_by = v_uid, started_at = now(), updated_at = now()
  where id = v_batch.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'start', 'production_batch', v_batch.batch_number, null);
  return v_batch.batch_number;
end;
$$;

-- Post material consumption for a batch (atomic; uses the EXISTING
-- post_stock_movement with movement_type 'production_consumption' /
-- direction out; WAC is untouched — outbound stock is valued at the
-- balance's current average cost)
create or replace function public.post_batch_consumption(p_batch_id uuid, p_lines jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
  v_line jsonb;
  v_item record;
  v_location_ok uuid;
  v_movement_id uuid;
  v_unit_cost numeric(14, 4);
  v_posted int := 0;
  v_total_cost numeric(16, 4) := 0;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to post production consumption';
    end if;
  end if;

  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status <> 'in_progress' then
    raise exception 'Materials can only be consumed while the batch is in progress';
  end if;
  if p_lines is null or jsonb_array_length(p_lines) = 0 then
    raise exception 'Provide at least one consumption line';
  end if;

  for v_line in select * from jsonb_array_elements(p_lines)
  loop
    select requires_lot, status into v_item
    from public.items where id = (v_line->>'item_id')::uuid;
    if v_item.status is null then
      raise exception 'Consumption item not found';
    end if;
    if v_item.status <> 'active' then
      raise exception 'Consumption item is inactive';
    end if;
    if coalesce((v_line->>'quantity')::numeric, 0) <= 0 then
      raise exception 'Consumption quantities must be greater than zero';
    end if;
    if v_item.requires_lot and coalesce(v_line->>'lot_number', '') = '' then
      raise exception 'Item % requires a lot number', v_item.requires_lot;
    end if;

    -- Warehouse/location must belong to the batch factory
    select factory_id into v_location_ok from public.warehouses
    where id = (v_line->>'warehouse_id')::uuid;
    if v_location_ok is null or v_location_ok <> v_batch.factory_id then
      raise exception 'Consumption warehouse does not belong to the batch factory';
    end if;
    select warehouse_id into v_location_ok from public.warehouse_locations
    where id = (v_line->>'location_id')::uuid;
    if v_location_ok is null or v_location_ok <> (v_line->>'warehouse_id')::uuid then
      raise exception 'Consumption location does not belong to the specified warehouse';
    end if;

    v_movement_id := public.post_stock_movement(
      (v_line->>'item_id')::uuid, v_batch.factory_id,
      (v_line->>'warehouse_id')::uuid, (v_line->>'location_id')::uuid,
      v_line->>'lot_number', null,
      'production_consumption', 'out', (v_line->>'quantity')::numeric, null,
      'production_batch', v_batch.batch_number,
      v_batch.batch_date,
      'Material consumption for batch ' || v_batch.batch_number
    );

    select unit_cost into v_unit_cost from public.inventory_movements where id = v_movement_id;
    v_posted := v_posted + 1;
    v_total_cost := v_total_cost + (v_line->>'quantity')::numeric * v_unit_cost;

    insert into public.batch_consumptions (batch_id, item_id, warehouse_id, location_id,
      lot_number, quantity, unit_cost, movement_id, consumed_by, notes)
    values (v_batch.id, (v_line->>'item_id')::uuid,
      (v_line->>'warehouse_id')::uuid, (v_line->>'location_id')::uuid,
      v_line->>'lot_number', (v_line->>'quantity')::numeric, v_unit_cost, v_movement_id, v_uid,
      v_line->>'notes');
  end loop;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'consume', 'production_batch', v_batch.batch_number,
    jsonb_build_object('lines', v_posted, 'material_cost', v_total_cost));

  return jsonb_build_object('lines', v_posted, 'material_cost', v_total_cost);
end;
$$;

-- Post finished-goods output (atomic; uses the EXISTING post_stock_movement
-- with movement_type 'production_receipt' / direction in; the output is
-- valued at the actual material consumption cost, feeding the existing WAC)
create or replace function public.post_batch_output(p_batch_id uuid, p_quantity numeric, p_lot_number text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
  v_material_cost numeric(16, 4);
  v_material_qty numeric(14, 4);
  v_unit_cost numeric(14, 4);
  v_movement_id uuid;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to post production output';
    end if;
  end if;

  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status <> 'in_progress' then
    raise exception 'Output can only be posted while the batch is in progress';
  end if;
  if v_batch.output_movement_id is not null then
    raise exception 'Output has already been posted for this batch; reverse it first to re-post';
  end if;
  if p_quantity is null or p_quantity <= 0 then
    raise exception 'Output quantity must be greater than zero';
  end if;

  select coalesce(sum(quantity * unit_cost), 0), coalesce(sum(quantity), 0)
  into v_material_cost, v_material_qty
  from public.batch_consumptions where batch_id = v_batch.id;
  if v_material_qty = 0 then
    raise exception 'Post material consumption before posting output';
  end if;

  v_unit_cost := round(v_material_cost / p_quantity, 4);

  v_movement_id := public.post_stock_movement(
    (select finished_item_id from public.recipes where id = v_batch.recipe_id),
    v_batch.factory_id, v_batch.warehouse_id, v_batch.location_id,
    coalesce(p_lot_number, v_batch.output_lot_number), null,
    'production_receipt', 'in', p_quantity, v_unit_cost,
    'production_batch', v_batch.batch_number,
    v_batch.batch_date,
    'Production output for batch ' || v_batch.batch_number ||
      ' (material cost basis: ' || v_material_cost || ')'
  );

  update public.production_batches
  set actual_quantity = p_quantity,
    output_movement_id = v_movement_id,
    output_lot_number = coalesce(p_lot_number, output_lot_number),
    updated_at = now()
  where id = v_batch.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'output', 'production_batch', v_batch.batch_number,
    jsonb_build_object('quantity', p_quantity, 'unit_cost', v_unit_cost,
      'material_cost', v_material_cost));

  return jsonb_build_object('quantity', p_quantity, 'unit_cost', v_unit_cost,
    'material_cost', v_material_cost);
end;
$$;

-- Submit a batch for QC (in_progress -> pending_qc; requires output)
create or replace function public.submit_batch_qc(p_batch_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to submit batches for QC';
    end if;
  end if;
  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status <> 'in_progress' then
    raise exception 'Only in-progress batches can be submitted for QC';
  end if;
  if v_batch.output_movement_id is null then
    raise exception 'Post the production output before submitting for QC';
  end if;
  update public.production_batches set status = 'pending_qc', updated_at = now() where id = v_batch.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'submit_qc', 'production_batch', v_batch.batch_number, null);
  return v_batch.batch_number;
end;
$$;

-- Complete a batch (pending_qc -> completed; full validation, atomic)
create or replace function public.complete_batch(p_batch_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
  v_consumption int;
  v_failed_qc int;
  v_valid_qc int;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to complete production batches';
    end if;
  end if;
  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status <> 'pending_qc' then
    raise exception 'Only batches pending QC can be completed';
  end if;

  select count(*) into v_consumption from public.batch_consumptions where batch_id = v_batch.id;
  if v_consumption = 0 then
    raise exception 'A batch cannot complete without posted material consumption';
  end if;
  if v_batch.output_movement_id is null or v_batch.actual_quantity <= 0 then
    raise exception 'A batch cannot complete without posted output';
  end if;

  -- QC rules: the latest check of each used check_type must not be failed,
  -- and at least one concluded check must exist
  select count(*) into v_failed_qc
  from public.production_quality_checks q
  where q.batch_id = v_batch.id
    and q.result = 'failed'
    and not exists (
      select 1 from public.production_quality_checks q2
      where q2.batch_id = q.batch_id and q2.check_type = q.check_type
        and q2.updated_at > q.updated_at
    );
  if v_failed_qc > 0 then
    raise exception 'Batch has a failed quality check; resolve QC before completing';
  end if;
  select count(*) into v_valid_qc
  from public.production_quality_checks q
  where q.batch_id = v_batch.id and q.result in ('passed', 'conditional');
  if v_valid_qc = 0 then
    raise exception 'A batch cannot complete without a passed quality check';
  end if;

  update public.production_batches
  set status = 'completed', completed_by = v_uid, completed_at = now(), updated_at = now()
  where id = v_batch.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'complete', 'production_batch', v_batch.batch_number,
    jsonb_build_object('output', v_batch.actual_quantity));

  return v_batch.batch_number;
end;
$$;

-- Cancel a batch (draft/scheduled only)
create or replace function public.cancel_batch(p_batch_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to cancel production batches';
    end if;
  end if;
  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status not in ('draft', 'scheduled') then
    raise exception 'Only draft or scheduled batches can be cancelled';
  end if;
  update public.production_batches set status = 'cancelled', updated_at = now() where id = v_batch.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'cancel', 'production_batch', v_batch.batch_number, null);
  return v_batch.batch_number;
end;
$$;

-- Post production waste (uses the EXISTING ledger, 'waste' / out)
create or replace function public.post_production_waste(p_waste_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_waste public.production_waste;
  v_batch public.production_batches;
  v_movement_id uuid;
  v_unit_cost numeric(14, 4);
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to post production waste';
    end if;
  end if;

  select * into v_waste from public.production_waste where id = p_waste_id for update;
  if v_waste.id is null then
    raise exception 'Waste record not found';
  end if;
  select * into v_batch from public.production_batches where id = v_waste.batch_id;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_waste.status <> 'draft' then
    raise exception 'Only draft waste records can be posted';
  end if;
  if v_batch.status in ('draft', 'scheduled', 'cancelled') then
    raise exception 'Waste can only be posted for an active or completed batch';
  end if;

  v_movement_id := public.post_stock_movement(
    v_waste.item_id, v_batch.factory_id, v_waste.warehouse_id, v_waste.location_id,
    v_waste.lot_number, null,
    'waste', 'out', v_waste.quantity, null,
    'production_waste', v_waste.waste_number,
    current_date,
    'Production waste for batch ' || v_batch.batch_number || ': ' || v_waste.reason
  );
  select unit_cost into v_unit_cost from public.inventory_movements where id = v_movement_id;

  update public.production_waste
  set status = 'posted', movement_id = v_movement_id, unit_cost = v_unit_cost,
    posted_at = now(), updated_at = now()
  where id = v_waste.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'post', 'production_waste', v_waste.waste_number,
    jsonb_build_object('batch', v_batch.batch_number, 'item', v_waste.item_id,
      'quantity', v_waste.quantity, 'reason', v_waste.reason));

  return v_waste.waste_number;
end;
$$;

-- Reverse a completed batch through the EXISTING Phase 3 reversal mechanism
create or replace function public.reverse_batch(p_batch_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
  v_rev record;
  v_reversed int := 0;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to reverse production batches';
    end if;
  end if;

  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status <> 'completed' then
    raise exception 'Only completed batches can be reversed';
  end if;

  -- Reverse consumption, output and posted waste movements
  for v_rev in
    select m.id
    from public.inventory_movements m
    where m.status = 'posted'
      and (
        m.id in (select movement_id from public.batch_consumptions where batch_id = v_batch.id)
        or m.id = v_batch.output_movement_id
        or m.id in (select movement_id from public.production_waste where batch_id = v_batch.id and movement_id is not null)
      )
  loop
    perform public.reverse_stock_movement(v_rev.id);
    v_reversed := v_reversed + 1;
  end loop;

  update public.production_batches
  set status = 'reversed', updated_at = now()
  where id = v_batch.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'reverse', 'production_batch', v_batch.batch_number,
    jsonb_build_object('reversed_movements', v_reversed));

  return jsonb_build_object('reversed_movements', v_reversed);
end;
$$;

-- ---------- Function grants ----------
revoke execute on function public.activate_recipe_version(uuid) from public, anon;
revoke execute on function public.set_plan_status(uuid, text) from public, anon;
revoke execute on function public.schedule_batch(uuid) from public, anon;
revoke execute on function public.start_batch(uuid) from public, anon;
revoke execute on function public.post_batch_consumption(uuid, jsonb) from public, anon;
revoke execute on function public.post_batch_output(uuid, numeric, text) from public, anon;
revoke execute on function public.submit_batch_qc(uuid) from public, anon;
revoke execute on function public.complete_batch(uuid) from public, anon;
revoke execute on function public.cancel_batch(uuid) from public, anon;
revoke execute on function public.post_production_waste(uuid) from public, anon;
revoke execute on function public.reverse_batch(uuid) from public, anon;
grant execute on function public.activate_recipe_version(uuid) to authenticated;
grant execute on function public.set_plan_status(uuid, text) to authenticated;
grant execute on function public.schedule_batch(uuid) to authenticated;
grant execute on function public.start_batch(uuid) to authenticated;
grant execute on function public.post_batch_consumption(uuid, jsonb) to authenticated;
grant execute on function public.post_batch_output(uuid, numeric, text) to authenticated;
grant execute on function public.submit_batch_qc(uuid) to authenticated;
grant execute on function public.complete_batch(uuid) to authenticated;
grant execute on function public.cancel_batch(uuid) to authenticated;
grant execute on function public.post_production_waste(uuid) to authenticated;
grant execute on function public.reverse_batch(uuid) to authenticated;

-- Additive role grants using the EXISTING permission codes:
-- production execution/QC roles need production.manage; stock-affecting
-- posting also requires the existing inventory.manage (same as Phase 4/5).
insert into public.role_permissions (role_id, permission_id)
select r.id, p.id
from (values ('production.manage'), ('inventory.manage')) as v(code)
join public.permissions p on p.code = v.code
join public.roles r on true
where (v.code = 'production.manage'
       and r.code in ('production_manager', 'production_supervisor', 'factory_manager', 'store_keeper', 'qa_officer'))
   or (v.code = 'inventory.manage'
       and r.code in ('production_manager', 'production_supervisor', 'factory_manager', 'store_keeper'))
on conflict do nothing;

-- ============================================================
-- ROW LEVEL SECURITY
-- ============================================================

alter table public.recipes enable row level security;
alter table public.recipe_versions enable row level security;
alter table public.recipe_ingredients enable row level security;
alter table public.production_plans enable row level security;
alter table public.production_batches enable row level security;
alter table public.batch_consumptions enable row level security;
alter table public.production_waste enable row level security;
alter table public.production_quality_checks enable row level security;

create policy recipes_select on public.recipes
  for select to authenticated using (
    public.can_access_factory(factory_id)
    and (public.has_permission('recipes.view') or public.has_permission('production.view'))
  );
create policy recipes_insert on public.recipes
  for insert to authenticated with check (
    public.has_permission('recipes.manage') and public.can_access_factory(factory_id)
  );
create policy recipes_update on public.recipes
  for update to authenticated
  using (public.has_permission('recipes.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('recipes.manage') and public.can_access_factory(factory_id));

create policy rv_select on public.recipe_versions
  for select to authenticated using (
    exists (
      select 1 from public.recipes r
      where r.id = recipe_id
        and public.can_access_factory(r.factory_id)
        and (public.has_permission('recipes.view') or public.has_permission('production.view'))
    )
  );
create policy rv_insert on public.recipe_versions
  for insert to authenticated with check (
    exists (
      select 1 from public.recipes r
      where r.id = recipe_id
        and public.has_permission('recipes.manage')
        and public.can_access_factory(r.factory_id)
    )
  );
create policy rv_update on public.recipe_versions
  for update to authenticated
  using (
    exists (
      select 1 from public.recipes r
      where r.id = recipe_id
        and public.has_permission('recipes.manage')
        and public.can_access_factory(r.factory_id)
    )
  )
  with check (
    exists (
      select 1 from public.recipes r
      where r.id = recipe_id
        and public.has_permission('recipes.manage')
        and public.can_access_factory(r.factory_id)
    )
  );

create policy ri_select on public.recipe_ingredients
  for select to authenticated using (
    exists (
      select 1 from public.recipe_versions v
      join public.recipes r on r.id = v.recipe_id
      where v.id = recipe_version_id
        and public.can_access_factory(r.factory_id)
        and (public.has_permission('recipes.view') or public.has_permission('production.view'))
    )
  );
create policy ri_insert on public.recipe_ingredients
  for insert to authenticated with check (
    exists (
      select 1 from public.recipe_versions v
      join public.recipes r on r.id = v.recipe_id
      where v.id = recipe_version_id
        and public.has_permission('recipes.manage')
        and public.can_access_factory(r.factory_id)
    )
  );
create policy ri_update on public.recipe_ingredients
  for update to authenticated
  using (
    exists (
      select 1 from public.recipe_versions v
      join public.recipes r on r.id = v.recipe_id
      where v.id = recipe_version_id
        and public.has_permission('recipes.manage')
        and public.can_access_factory(r.factory_id)
    )
  )
  with check (
    exists (
      select 1 from public.recipe_versions v
      join public.recipes r on r.id = v.recipe_id
      where v.id = recipe_version_id
        and public.has_permission('recipes.manage')
        and public.can_access_factory(r.factory_id)
    )
  );
create policy ri_delete on public.recipe_ingredients
  for delete to authenticated using (
    exists (
      select 1 from public.recipe_versions v
      join public.recipes r on r.id = v.recipe_id
      where v.id = recipe_version_id and v.status = 'draft'
        and public.has_permission('recipes.manage')
        and public.can_access_factory(r.factory_id)
    )
  );

create policy pp_select on public.production_plans
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('production.view')
  );
create policy pp_insert on public.production_plans
  for insert to authenticated with check (
    public.has_permission('production.manage') and public.can_access_factory(factory_id)
  );
create policy pp_update on public.production_plans
  for update to authenticated
  using (public.has_permission('production.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('production.manage') and public.can_access_factory(factory_id));
create policy pp_delete on public.production_plans
  for delete to authenticated using (
    public.has_permission('production.manage')
    and public.can_access_factory(factory_id)
    and status = 'draft'
  );

create policy pb_select on public.production_batches
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('production.view')
  );
create policy pb_insert on public.production_batches
  for insert to authenticated with check (
    public.has_permission('production.manage') and public.can_access_factory(factory_id)
  );
create policy pb_update on public.production_batches
  for update to authenticated
  using (public.has_permission('production.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('production.manage') and public.can_access_factory(factory_id));
create policy pb_delete on public.production_batches
  for delete to authenticated using (
    public.has_permission('production.manage')
    and public.can_access_factory(factory_id)
    and status = 'draft'
  );

create policy bc_select on public.batch_consumptions
  for select to authenticated using (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.can_access_factory(b.factory_id)
        and public.has_permission('production.view')
    )
  );
-- No client insert/update: consumption is posted only through the RPC.

create policy pw_select on public.production_waste
  for select to authenticated using (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.can_access_factory(b.factory_id)
        and public.has_permission('production.view')
    )
  );
create policy pw_insert on public.production_waste
  for insert to authenticated with check (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.has_permission('production.manage')
        and public.can_access_factory(b.factory_id)
    )
  );
create policy pw_update on public.production_waste
  for update to authenticated
  using (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.has_permission('production.manage')
        and public.can_access_factory(b.factory_id)
    )
  )
  with check (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.has_permission('production.manage')
        and public.can_access_factory(b.factory_id)
    )
  );

create policy pqc_select on public.production_quality_checks
  for select to authenticated using (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.can_access_factory(b.factory_id)
        and public.has_permission('production.view')
    )
  );
create policy pqc_insert on public.production_quality_checks
  for insert to authenticated with check (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.has_permission('production.manage')
        and public.can_access_factory(b.factory_id)
    )
  );
create policy pqc_update on public.production_quality_checks
  for update to authenticated
  using (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.has_permission('production.manage')
        and public.can_access_factory(b.factory_id)
    )
  )
  with check (
    exists (
      select 1 from public.production_batches b
      where b.id = batch_id
        and public.has_permission('production.manage')
        and public.can_access_factory(b.factory_id)
    )
  );

-- ---------- Indexes ----------
create index if not exists idx_recipes_factory on public.recipes (factory_id);
create index if not exists idx_recipes_item on public.recipes (finished_item_id);
create index if not exists idx_rv_recipe on public.recipe_versions (recipe_id);
create index if not exists idx_ri_version on public.recipe_ingredients (recipe_version_id);
create index if not exists idx_pp_factory on public.production_plans (factory_id);
create index if not exists idx_pp_status on public.production_plans (status);
create index if not exists idx_pp_recipe on public.production_plans (recipe_id);
create index if not exists idx_pb_factory on public.production_batches (factory_id);
create index if not exists idx_pb_status on public.production_batches (status);
create index if not exists idx_pb_plan on public.production_batches (production_plan_id);
create index if not exists idx_pb_recipe on public.production_batches (recipe_id);
create index if not exists idx_bc_batch on public.batch_consumptions (batch_id);
create index if not exists idx_pw_batch on public.production_waste (batch_id);
create index if not exists idx_pqc_batch on public.production_quality_checks (batch_id);
