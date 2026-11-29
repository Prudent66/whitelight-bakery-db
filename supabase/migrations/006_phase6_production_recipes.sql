-- Phase 6: recipes, production batches, material consumption, finished output and waste.
-- Requires 001 (factories, profiles, can_access_factory, set_updated_at),
-- 003 (items, warehouses, inventory_balances, public.apply_stock_movement) and
-- uses no hardcoded factory ids: every row carries factory_id from the factories table,
-- so any number of factories beyond the initial seven is supported.
--
-- Access model:
--   * owner                 -> all factories, full production control
--   * factory_manager       -> own factory, full production control
--   * production_supervisor -> own factory, full production control
--   * store_keeper          -> own factory, read-only production visibility
--   * anon                  -> no access
--
-- Stock is never posted outside a definer RPC. Starting a batch issues raw materials
-- ('production_out'); completing it receives finished goods ('production_in') and
-- issues waste ('waste') in one transaction. Unique ledger indexes block double-posting.

create extension if not exists pgcrypto;

create sequence if not exists public.production_batch_seq;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------
create table if not exists public.recipes (
    id              uuid primary key default gen_random_uuid(),
    factory_id      uuid not null references public.factories (id) on delete restrict,
    code            text not null,
    name            text not null,
    description     text,
    output_item_id  uuid not null references public.items (id) on delete restrict,
    output_quantity numeric(14,3) not null check (output_quantity > 0),
    is_active       boolean not null default true,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    unique (factory_id, code)
);

create table if not exists public.recipe_ingredients (
    id            uuid primary key default gen_random_uuid(),
    recipe_id     uuid not null references public.recipes (id) on delete cascade,
    factory_id    uuid not null references public.factories (id) on delete restrict,
    item_id       uuid not null references public.items (id) on delete restrict,
    quantity      numeric(14,3) not null check (quantity > 0),
    is_optional   boolean not null default false,
    sort_order    integer not null default 0,
    unique (recipe_id, item_id)
);

create table if not exists public.production_batches (
    id                    uuid primary key default gen_random_uuid(),
    factory_id            uuid not null references public.factories (id) on delete restrict,
    recipe_id             uuid not null references public.recipes (id) on delete restrict,
    batch_number          text not null unique,
    planned_date          date not null default current_date,
    status                text not null default 'planned'
        check (status in ('planned', 'in_progress', 'completed', 'cancelled')),
    multiplier            numeric(12,3) not null default 1 check (multiplier > 0),
    planned_output_quantity numeric(14,3) not null check (planned_output_quantity > 0),
    produced_quantity     numeric(14,3) not null default 0 check (produced_quantity >= 0),
    input_warehouse_id    uuid not null references public.warehouses (id) on delete restrict,
    output_warehouse_id   uuid not null references public.warehouses (id) on delete restrict,
    notes                 text,
    created_by            uuid references auth.users (id) on delete set null default auth.uid(),
    started_at            timestamptz,
    completed_at          timestamptz,
    created_at            timestamptz not null default now(),
    updated_at            timestamptz not null default now()
);

create table if not exists public.production_consumptions (
    id                  uuid primary key default gen_random_uuid(),
    batch_id            uuid not null references public.production_batches (id) on delete cascade,
    factory_id          uuid not null references public.factories (id) on delete restrict,
    recipe_ingredient_id uuid not null references public.recipe_ingredients (id) on delete restrict,
    item_id             uuid not null references public.items (id) on delete restrict,
    planned_quantity    numeric(14,3) not null check (planned_quantity > 0),
    consumed_quantity   numeric(14,3) not null default 0 check (consumed_quantity >= 0),
    unit_cost           numeric(14,4) not null default 0 check (unit_cost >= 0),
    is_optional         boolean not null default false,
    status              text not null default 'pending' check (status in ('pending', 'posted', 'skipped')),
    unique (batch_id, item_id)
);

create table if not exists public.production_outputs (
    id               uuid primary key default gen_random_uuid(),
    batch_id         uuid not null references public.production_batches (id) on delete cascade,
    factory_id       uuid not null references public.factories (id) on delete restrict,
    item_id          uuid not null references public.items (id) on delete restrict,
    planned_quantity numeric(14,3) not null check (planned_quantity > 0),
    produced_quantity numeric(14,3) not null default 0 check (produced_quantity >= 0),
    unit_cost        numeric(14,4) not null default 0 check (unit_cost >= 0),
    status           text not null default 'pending' check (status in ('pending', 'posted', 'skipped')),
    unique (batch_id, item_id)
);

create table if not exists public.production_waste (
    id          uuid primary key default gen_random_uuid(),
    batch_id    uuid not null references public.production_batches (id) on delete cascade,
    factory_id  uuid not null references public.factories (id) on delete restrict,
    item_id     uuid not null references public.items (id) on delete restrict,
    warehouse_id uuid not null references public.warehouses (id) on delete restrict,
    quantity    numeric(14,3) not null check (quantity > 0),
    reason      text,
    unit_cost   numeric(14,4) not null default 0 check (unit_cost >= 0),
    status      text not null default 'pending' check (status in ('pending', 'posted')),
    created_at  timestamptz not null default now()
);

create index if not exists recipes_factory_idx on public.recipes (factory_id, code);
create index if not exists recipe_ingredients_recipe_idx on public.recipe_ingredients (recipe_id, sort_order);
create index if not exists production_batches_factory_idx on public.production_batches (factory_id, planned_date desc);
create index if not exists production_consumptions_batch_idx on public.production_consumptions (batch_id);
create index if not exists production_outputs_batch_idx on public.production_outputs (batch_id);
create index if not exists production_waste_batch_idx on public.production_waste (batch_id);

-- One ledger posting per production sub-ledger row; blocks retries/double-posting.
create unique index if not exists stock_ledger_production_consumption_idx
    on public.stock_ledger (reference_type, reference_id, movement_type)
    where reference_type = 'production_consumption';
create unique index if not exists stock_ledger_production_output_idx
    on public.stock_ledger (reference_type, reference_id, movement_type)
    where reference_type = 'production_output';
create unique index if not exists stock_ledger_production_waste_idx
    on public.stock_ledger (reference_type, reference_id, movement_type)
    where reference_type = 'production_waste';

-- ---------------------------------------------------------------------------
-- Helpers
-- ---------------------------------------------------------------------------
create or replace function public.can_manage_production(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or (
            p_factory_id is not null
            and exists (
                select 1 from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.role in ('factory_manager', 'production_supervisor')
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.warehouse_belongs_to_factory(
    p_factory_id uuid,
    p_warehouse_id uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1 from public.warehouses w
        where w.id = p_warehouse_id and w.factory_id = p_factory_id
    )
$$;

/** Stock on hand in one specific warehouse, read from Phase 3 balances. */
create or replace function public.warehouse_stock(p_warehouse_id uuid, p_item_id uuid)
returns numeric
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(pg_catalog.sum(b.quantity), 0)
    from public.inventory_balances b
    where b.warehouse_id = p_warehouse_id and b.item_id = p_item_id
$$;

-- ---------------------------------------------------------------------------
-- Integrity guards
-- ---------------------------------------------------------------------------
create or replace function public.set_recipe_ingredient_factory()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    select r.factory_id into new.factory_id
    from public.recipes r where r.id = new.recipe_id;
    return new;
end
$$;

drop trigger if exists recipe_ingredients_set_factory on public.recipe_ingredients;
create trigger recipe_ingredients_set_factory
before insert or update of recipe_id on public.recipe_ingredients
for each row execute function public.set_recipe_ingredient_factory();

create or replace function public.set_production_child_factory()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    select b.factory_id into new.factory_id
    from public.production_batches b where b.id = new.batch_id;
    return new;
end
$$;

drop trigger if exists production_consumptions_set_factory on public.production_consumptions;
create trigger production_consumptions_set_factory
before insert or update of batch_id on public.production_consumptions
for each row execute function public.set_production_child_factory();

drop trigger if exists production_outputs_set_factory on public.production_outputs;
create trigger production_outputs_set_factory
before insert or update of batch_id on public.production_outputs
for each row execute function public.set_production_child_factory();

drop trigger if exists production_waste_set_factory on public.production_waste;
create trigger production_waste_set_factory
before insert or update of batch_id on public.production_waste
for each row execute function public.set_production_child_factory();

create or replace function public.production_batch_status_guard()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if old.status in ('completed', 'cancelled') then
        raise exception 'completed or cancelled production batches are final';
    end if;
    if new.status = 'in_progress' and old.status <> 'planned' then
        raise exception 'only planned batches can be started';
    end if;
    if new.status = 'completed' and old.status <> 'in_progress' then
        raise exception 'only in-progress batches can be completed';
    end if;
    if new.status = 'cancelled' and old.status <> 'planned' then
        raise exception 'only planned batches can be cancelled';
    end if;
    new.updated_at := now();
    return new;
end
$$;

drop trigger if exists production_batches_status_guard on public.production_batches;
create trigger production_batches_status_guard
before update on public.production_batches
for each row execute function public.production_batch_status_guard();

drop trigger if exists recipes_set_updated_at on public.recipes;
create trigger recipes_set_updated_at
before update on public.recipes
for each row execute function public.set_updated_at();

-- ---------------------------------------------------------------------------
-- Atomic RPCs
-- ---------------------------------------------------------------------------
/** Required/optional ingredients are explicit; raw materials only. */
create or replace function public.create_recipe(
    p_factory_id uuid,
    p_code text,
    p_name text,
    p_description text,
    p_output_item_id uuid,
    p_output_quantity numeric,
    p_ingredients jsonb
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_recipe_id uuid;
    v_kind text;
    v_line record;
    v_sort integer := 0;
begin
    if p_factory_id is null or not public.can_manage_production(p_factory_id) then
        raise exception 'not allowed to create recipes in this factory';
    end if;
    if p_code is null or pg_catalog.trim(p_code) = '' or p_name is null or pg_catalog.trim(p_name) = '' then
        raise exception 'recipe code and name are required';
    end if;
    if coalesce(p_output_quantity, 0) <= 0 then
        raise exception 'standard output quantity must be positive';
    end if;

    select i.kind into v_kind from public.items i where i.id = p_output_item_id and i.is_active;
    if coalesce(v_kind, '') <> 'finished_product' then
        raise exception 'recipe output must be an active finished product';
    end if;
    if p_ingredients is null or pg_catalog.jsonb_array_length(p_ingredients) = 0 then
        raise exception 'a recipe needs at least one ingredient';
    end if;

    insert into public.recipes
        (factory_id, code, name, description, output_item_id, output_quantity)
    values
        (p_factory_id, pg_catalog.trim(p_code), pg_catalog.trim(p_name),
         p_description, p_output_item_id, p_output_quantity)
    returning id into v_recipe_id;

    for v_line in
        select x.item_id, x.quantity, coalesce(x.is_optional, false) as is_optional
        from pg_catalog.jsonb_to_recordset(p_ingredients)
            as x(item_id uuid, quantity numeric, is_optional boolean)
    loop
        select i.kind into v_kind from public.items i where i.id = v_line.item_id and i.is_active;
        if coalesce(v_kind, '') <> 'raw_material' then
            raise exception 'ingredients must be active raw materials';
        end if;
        if coalesce(v_line.quantity, 0) <= 0 then
            raise exception 'ingredient quantity must be positive';
        end if;

        v_sort := v_sort + 1;
        insert into public.recipe_ingredients
            (recipe_id, factory_id, item_id, quantity, is_optional, sort_order)
        values
            (v_recipe_id, p_factory_id, v_line.item_id, v_line.quantity,
             v_line.is_optional, v_sort);
    end loop;

    return v_recipe_id;
end
$$;

create or replace function public.set_recipe_active(
    p_recipe_id uuid,
    p_is_active boolean
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_factory_id uuid;
begin
    select r.factory_id into v_factory_id
    from public.recipes r where r.id = p_recipe_id;
    if not found then
        raise exception 'recipe not found';
    end if;
    if not public.can_manage_production(v_factory_id) then
        raise exception 'not allowed to change recipes in this factory';
    end if;

    update public.recipes r
    set is_active = coalesce(p_is_active, true)
    where r.id = p_recipe_id;
end
$$;

/** Optional ingredients with insufficient stock are skipped; required ones block creation. */
create or replace function public.create_production_batch(
    p_recipe_id uuid,
    p_input_warehouse_id uuid,
    p_output_warehouse_id uuid,
    p_planned_date date,
    p_multiplier numeric,
    p_notes text default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_recipe public.recipes%rowtype;
    v_batch_id uuid;
    v_ingredient public.recipe_ingredients%rowtype;
    v_planned numeric(14,3);
    v_available numeric(14,3);
begin
    select r.* into v_recipe from public.recipes r where r.id = p_recipe_id;
    if not found or not v_recipe.is_active then
        raise exception 'recipe not found or inactive';
    end if;
    if not public.can_manage_production(v_recipe.factory_id) then
        raise exception 'not allowed to produce in this factory';
    end if;
    if coalesce(p_multiplier, 0) <= 0 then
        raise exception 'batch multiplier must be positive';
    end if;
    if not public.warehouse_belongs_to_factory(v_recipe.factory_id, p_input_warehouse_id)
       or not public.warehouse_belongs_to_factory(v_recipe.factory_id, p_output_warehouse_id) then
        raise exception 'both warehouses must belong to the recipe factory';
    end if;

    insert into public.production_batches
        (factory_id, recipe_id, batch_number, planned_date, status, multiplier,
         planned_output_quantity, input_warehouse_id, output_warehouse_id, notes, created_by)
    values
        (v_recipe.factory_id, p_recipe_id,
         'BATCH-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(pg_catalog.nextval('public.production_batch_seq')::text, 6, '0'),
         coalesce(p_planned_date, current_date), 'planned', p_multiplier,
         v_recipe.output_quantity * p_multiplier,
         p_input_warehouse_id, p_output_warehouse_id, p_notes, auth.uid())
    returning id into v_batch_id;

    insert into public.production_outputs
        (batch_id, factory_id, item_id, planned_quantity, status)
    values
        (v_batch_id, v_recipe.factory_id, v_recipe.output_item_id,
         v_recipe.output_quantity * p_multiplier, 'pending');

    for v_ingredient in
        select ri.* from public.recipe_ingredients ri
        where ri.recipe_id = p_recipe_id order by ri.sort_order, ri.item_id
    loop
        v_planned := v_ingredient.quantity * p_multiplier;
        v_available := public.warehouse_stock(p_input_warehouse_id, v_ingredient.item_id);

        insert into public.production_consumptions
            (batch_id, factory_id, recipe_ingredient_id, item_id, planned_quantity,
             is_optional, status)
        values
            (v_batch_id, v_recipe.factory_id, v_ingredient.id, v_ingredient.item_id,
             v_planned, v_ingredient.is_optional,
             case when v_ingredient.is_optional and v_available < v_planned
                  then 'skipped' else 'pending' end);

        if not v_ingredient.is_optional and v_available < v_planned then
            raise exception 'insufficient stock for required ingredient %', v_ingredient.item_id;
        end if;
    end loop;

    return v_batch_id;
end
$$;

/** Issues raw materials via Phase 3; optional lines may be skipped. Never finishes the batch. */
create or replace function public.start_production_batch(p_batch_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_batch public.production_batches%rowtype;
    v_line public.production_consumptions%rowtype;
    v_available numeric(14,3);
    v_unit_cost numeric(14,4);
begin
    select b.* into v_batch
    from public.production_batches b where b.id = p_batch_id for update;
    if not found then
        raise exception 'production batch not found';
    end if;
    if not public.can_manage_production(v_batch.factory_id) then
        raise exception 'not allowed to produce in this factory';
    end if;
    if v_batch.status <> 'planned' then
        raise exception 'only planned batches can be started';
    end if;

    for v_line in
        select pc.* from public.production_consumptions pc
        where pc.batch_id = p_batch_id and pc.status = 'pending'
        for update
    loop
        v_available := public.warehouse_stock(v_batch.input_warehouse_id, v_line.item_id);
        if v_available < v_line.planned_quantity then
            if v_line.is_optional then
                update public.production_consumptions pc
                set status = 'skipped' where pc.id = v_line.id;
                continue;
            end if;
            raise exception 'insufficient stock to start this batch';
        end if;

        select coalesce(b.weighted_avg_cost, 0) into v_unit_cost
        from public.inventory_balances b
        where b.warehouse_id = v_batch.input_warehouse_id and b.item_id = v_line.item_id;

        perform public.apply_stock_movement(
            v_batch.factory_id, v_batch.input_warehouse_id, v_line.item_id,
            'production_out', -v_line.planned_quantity, v_unit_cost,
            'production_consumption', v_line.id,
            'Production batch ' || v_batch.batch_number
        );

        update public.production_consumptions pc
        set consumed_quantity = v_line.planned_quantity,
            unit_cost = v_unit_cost,
            status = 'posted'
        where pc.id = v_line.id;
    end loop;

    update public.production_batches b
    set status = 'in_progress', started_at = now()
    where b.id = p_batch_id;
end
$$;

/** Receives finished goods and posts waste atomically; cost is absorbed by good output. */
create or replace function public.complete_production_batch(
    p_batch_id uuid,
    p_produced_quantity numeric,
    p_waste_lines jsonb default '[]'::jsonb
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_batch public.production_batches%rowtype;
    v_output public.production_outputs%rowtype;
    v_waste record;
    v_material_cost numeric(14,4);
    v_unit_cost numeric(14,4);
    v_waste_id uuid;
begin
    select b.* into v_batch
    from public.production_batches b where b.id = p_batch_id for update;
    if not found then
        raise exception 'production batch not found';
    end if;
    if not public.can_manage_production(v_batch.factory_id) then
        raise exception 'not allowed to produce in this factory';
    end if;
    if v_batch.status <> 'in_progress' then
        raise exception 'only in-progress batches can be completed';
    end if;
    if coalesce(p_produced_quantity, 0) <= 0 then
        raise exception 'produced quantity must be positive';
    end if;

    select coalesce(pg_catalog.sum(pc.consumed_quantity * pc.unit_cost), 0)
    into v_material_cost
    from public.production_consumptions pc
    where pc.batch_id = p_batch_id and pc.status = 'posted';
    v_unit_cost := v_material_cost / p_produced_quantity;

    select po.* into v_output
    from public.production_outputs po
    where po.batch_id = p_batch_id and po.status = 'pending';
    if not found then
        raise exception 'batch output has already been posted';
    end if;

    perform public.apply_stock_movement(
        v_batch.factory_id, v_batch.output_warehouse_id, v_output.item_id,
        'production_in', p_produced_quantity, v_unit_cost,
        'production_output', v_output.id,
        'Production batch ' || v_batch.batch_number
    );

    update public.production_outputs po
    set produced_quantity = p_produced_quantity, unit_cost = v_unit_cost, status = 'posted'
    where po.id = v_output.id;

    if p_waste_lines is not null and pg_catalog.jsonb_array_length(p_waste_lines) > 0 then
        for v_waste in
            select x.item_id, x.quantity, x.reason
            from pg_catalog.jsonb_to_recordset(p_waste_lines)
                as x(item_id uuid, quantity numeric, reason text)
        loop
            if coalesce(v_waste.quantity, 0) <= 0 then
                raise exception 'waste quantity must be positive';
            end if;
            if v_waste.item_id <> v_output.item_id then
                raise exception 'waste must reference the recipe output item';
            end if;

            insert into public.production_waste
                (batch_id, factory_id, item_id, warehouse_id, quantity, reason, status)
            values
                (p_batch_id, v_batch.factory_id, v_waste.item_id,
                 v_batch.output_warehouse_id, v_waste.quantity, v_waste.reason, 'pending')
            returning id into v_waste_id;

            perform public.apply_stock_movement(
                v_batch.factory_id, v_batch.output_warehouse_id, v_waste.item_id,
                'waste', -v_waste.quantity, v_unit_cost,
                'production_waste', v_waste_id,
                coalesce(v_waste.reason, 'Production waste') || ' (' || v_batch.batch_number || ')'
            );

            update public.production_waste pw
            set unit_cost = v_unit_cost, status = 'posted'
            where pw.id = v_waste_id;
        end loop;
    end if;

    update public.production_batches b
    set produced_quantity = p_produced_quantity, status = 'completed', completed_at = now()
    where b.id = p_batch_id;
end
$$;

/** Only planned batches cancel; in-progress material consumption cannot be silently reversed. */
create or replace function public.cancel_production_batch(p_batch_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_batch public.production_batches%rowtype;
begin
    select b.* into v_batch
    from public.production_batches b where b.id = p_batch_id for update;
    if not found then
        raise exception 'production batch not found';
    end if;
    if not public.can_manage_production(v_batch.factory_id) then
        raise exception 'not allowed to produce in this factory';
    end if;

    update public.production_batches b
    set status = 'cancelled' where b.id = p_batch_id and b.status = 'planned';
    if not found then
        raise exception 'only planned batches can be cancelled';
    end if;

    update public.production_consumptions pc
    set status = 'skipped' where pc.batch_id = p_batch_id and pc.status = 'pending';
    update public.production_outputs po
    set status = 'skipped' where po.batch_id = p_batch_id and po.status = 'pending';
end
$$;

/** Derived costs and yields; every figure comes from posted sub-ledger rows. */
create or replace function public.production_batch_summaries(p_factory_id uuid default null)
returns table (
    batch_id uuid,
    batch_number text,
    factory_id uuid,
    planned_output numeric,
    produced_quantity numeric,
    consumed_cost numeric,
    waste_quantity numeric,
    yield_pct numeric,
    cost_per_unit numeric
)
language sql
stable
security definer
set search_path = ''
as $$
    with consumed as (
        select pc.batch_id, pg_catalog.sum(pc.consumed_quantity * pc.unit_cost) as total
        from public.production_consumptions pc
        where pc.status = 'posted' group by pc.batch_id
    ),
    produced as (
        select po.batch_id, pg_catalog.sum(po.produced_quantity) as total
        from public.production_outputs po
        where po.status = 'posted' group by po.batch_id
    ),
    wasted as (
        select pw.batch_id, pg_catalog.sum(pw.quantity) as total
        from public.production_waste pw
        where pw.status = 'posted' group by pw.batch_id
    )
    select b.id, b.batch_number, b.factory_id, b.planned_output_quantity,
        coalesce(produced.total, b.produced_quantity),
        coalesce(consumed.total, 0),
        coalesce(wasted.total, 0),
        case when b.planned_output_quantity > 0
             then pg_catalog.round(
                 coalesce(produced.total, b.produced_quantity) / b.planned_output_quantity * 100, 2)
             else 0 end,
        case when coalesce(produced.total, b.produced_quantity) > 0
             then pg_catalog.round(
                 coalesce(consumed.total, 0) / coalesce(produced.total, b.produced_quantity), 4)
             else 0 end
    from public.production_batches b
    left join consumed on consumed.batch_id = b.id
    left join produced on produced.batch_id = b.id
    left join wasted on wasted.batch_id = b.id
    where public.can_access_factory(b.factory_id)
      and (p_factory_id is null or b.factory_id = p_factory_id)
    order by b.planned_date desc, b.batch_number desc
$$;

-- ---------------------------------------------------------------------------
-- Row Level Security
-- ---------------------------------------------------------------------------
alter table public.recipes                 enable row level security;
alter table public.recipe_ingredients      enable row level security;
alter table public.production_batches      enable row level security;
alter table public.production_consumptions enable row level security;
alter table public.production_outputs      enable row level security;
alter table public.production_waste        enable row level security;

drop policy if exists "recipes_select_scoped" on public.recipes;
create policy "recipes_select_scoped" on public.recipes
for select to authenticated using (public.can_access_factory(factory_id));

drop policy if exists "recipes_write_scoped" on public.recipes;
create policy "recipes_write_scoped" on public.recipes
for all to authenticated
using (public.can_manage_production(factory_id))
with check (public.can_manage_production(factory_id));

drop policy if exists "recipe_ingredients_select_scoped" on public.recipe_ingredients;
create policy "recipe_ingredients_select_scoped" on public.recipe_ingredients
for select to authenticated using (public.can_access_factory(factory_id));

drop policy if exists "production_batches_select_scoped" on public.production_batches;
create policy "production_batches_select_scoped" on public.production_batches
for select to authenticated using (public.can_access_factory(factory_id));

drop policy if exists "production_consumptions_select_scoped" on public.production_consumptions;
create policy "production_consumptions_select_scoped" on public.production_consumptions
for select to authenticated using (public.can_access_factory(factory_id));

drop policy if exists "production_outputs_select_scoped" on public.production_outputs;
create policy "production_outputs_select_scoped" on public.production_outputs
for select to authenticated using (public.can_access_factory(factory_id));

drop policy if exists "production_waste_select_scoped" on public.production_waste;
create policy "production_waste_select_scoped" on public.production_waste
for select to authenticated using (public.can_access_factory(factory_id));

-- All batch/sub-ledger writes go through RPCs; no direct write policies or grants.

-- ---------------------------------------------------------------------------
-- Grants: anon gets nothing; clients get reads plus explicit RPCs.
-- ---------------------------------------------------------------------------
grant usage on schema public to authenticated;
grant select, insert, update, delete on public.recipes to authenticated;
grant select on public.recipe_ingredients, public.production_batches,
    public.production_consumptions, public.production_outputs,
    public.production_waste to authenticated;
grant usage, select on all sequences in schema public to authenticated;

grant execute on function public.can_manage_production(uuid) to authenticated;
grant execute on function public.warehouse_belongs_to_factory(uuid, uuid) to authenticated;
grant execute on function public.warehouse_stock(uuid, uuid) to authenticated;
grant execute on function public.create_recipe(uuid, text, text, text, uuid, numeric, jsonb) to authenticated;
grant execute on function public.set_recipe_active(uuid, boolean) to authenticated;
grant execute on function public.create_production_batch(uuid, uuid, uuid, date, numeric, text) to authenticated;
grant execute on function public.start_production_batch(uuid) to authenticated;
grant execute on function public.complete_production_batch(uuid, numeric, jsonb) to authenticated;
grant execute on function public.cancel_production_batch(uuid) to authenticated;
grant execute on function public.production_batch_summaries(uuid) to authenticated;

revoke all on public.recipes, public.recipe_ingredients, public.production_batches,
    public.production_consumptions, public.production_outputs,
    public.production_waste from anon;

-- No factory codes/ids are seeded here: factories come from the factories table,
-- so adding factories beyond the initial seven requires no Phase 6 changes.
