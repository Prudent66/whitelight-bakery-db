-- Phase 3: item catalogue, per-warehouse weighted-average stock, append-only
-- movement ledger and owner-approved inter-factory transfers.
-- Requires 001 (factories, warehouses, profiles, can_access_factory, set_updated_at).
--
-- Access model:
--   * items                    -> catalogue readable by every authenticated user; owner writes
--   * inventory_balances       -> factory-scoped reads; writes only through stock RPCs
--   * stock_ledger             -> factory-scoped reads; append-only, writes only through RPCs
--   * inter_factory_transfers  -> readable by either side; created by site stock roles,
--                                 approved/dispatched/received only by the owner

create extension if not exists pgcrypto;

create sequence if not exists public.inter_factory_transfer_seq;

-- ---------------------------------------------------------------------------
-- 1. Item catalogue (raw materials + finished products; future items allowed)
-- ---------------------------------------------------------------------------
create table if not exists public.items (
    id                uuid primary key default gen_random_uuid(),
    code              text not null unique,
    name              text not null,
    kind              text not null check (kind in ('raw_material', 'finished_product')),
    unit              text not null,
    reorder_threshold numeric(12,3) not null default 0 check (reorder_threshold >= 0),
    is_optional       boolean not null default false,
    is_active         boolean not null default true,
    created_at        timestamptz not null default now()
);

-- Frozen starter catalogue. "Eggs" and "Milk" are optional ingredients.
insert into public.items (code, name, kind, unit, reorder_threshold, is_optional)
values
    ('RAW-FLOUR',    'Flour',          'raw_material',     'kg',    50, false),
    ('RAW-SUGAR',    'Sugar',          'raw_material',     'kg',    25, false),
    ('RAW-YEAST',    'Yeast',          'raw_material',     'kg',     5, false),
    ('RAW-SALT',     'Salt',           'raw_material',     'kg',    10, false),
    ('RAW-BUTTER',   'Butter',         'raw_material',     'kg',    10, false),
    ('RAW-OIL',      'Vegetable Oil',  'raw_material',     'litre', 20, false),
    ('RAW-EGGS',     'Eggs',           'raw_material',     'pcs',  100, true),
    ('RAW-MILK',     'Milk',           'raw_material',     'litre', 20, true),
    ('FG-BREAD',     'Bread',          'finished_product', 'pcs',  100, false),
    ('FG-CAKE',      'Cake',           'finished_product', 'pcs',   50, false),
    ('FG-DOUGHNUT',  'Doughnut',       'finished_product', 'pcs',   50, false)
on conflict (code) do update
set name = excluded.name,
    kind = excluded.kind,
    unit = excluded.unit,
    is_active = true;

-- ---------------------------------------------------------------------------
-- 2. Stock balances + append-only movement ledger
-- ---------------------------------------------------------------------------
create table if not exists public.inventory_balances (
    id               uuid primary key default gen_random_uuid(),
    factory_id       uuid not null references public.factories (id) on delete restrict,
    warehouse_id     uuid not null references public.warehouses (id) on delete restrict,
    item_id          uuid not null references public.items (id) on delete restrict,
    quantity         numeric(14,3) not null default 0 check (quantity >= 0),
    weighted_avg_cost numeric(14,4) not null default 0 check (weighted_avg_cost >= 0),
    updated_at       timestamptz not null default now(),
    unique (warehouse_id, item_id)
);

create table if not exists public.stock_ledger (
    id              uuid primary key default gen_random_uuid(),
    factory_id      uuid not null references public.factories (id) on delete restrict,
    warehouse_id    uuid not null references public.warehouses (id) on delete restrict,
    item_id         uuid not null references public.items (id) on delete restrict,
    movement_type   text not null check (movement_type in (
        'opening', 'receipt', 'issue', 'production_in', 'production_out',
        'waste', 'transfer_out', 'transfer_in', 'adjustment'
    )),
    quantity_change numeric(14,3) not null check (quantity_change <> 0),
    unit_cost       numeric(14,4) not null default 0 check (unit_cost >= 0),
    balance_after   numeric(14,3) not null,
    reference_type  text,
    reference_id    uuid,
    notes           text,
    created_at      timestamptz not null default now(),
    created_by      uuid references auth.users (id) on delete set null default auth.uid()
);

create index if not exists inventory_balances_factory_idx on public.inventory_balances (factory_id);
create index if not exists stock_ledger_factory_date_idx on public.stock_ledger (factory_id, created_at desc);
create index if not exists stock_ledger_item_idx on public.stock_ledger (item_id);

-- A transfer can post exactly one transfer_out and one transfer_in movement.
create unique index if not exists stock_ledger_transfer_posting_idx
    on public.stock_ledger (reference_type, reference_id, movement_type)
    where reference_type = 'inter_factory_transfer';

-- ---------------------------------------------------------------------------
-- 3. Inter-factory transfers
-- ---------------------------------------------------------------------------
create table if not exists public.inter_factory_transfers (
    id                      uuid primary key default gen_random_uuid(),
    reference_code          text not null unique,
    item_id                 uuid not null references public.items (id) on delete restrict,
    quantity                numeric(14,3) not null check (quantity > 0),
    source_factory_id       uuid not null references public.factories (id) on delete restrict,
    source_warehouse_id     uuid not null references public.warehouses (id) on delete restrict,
    destination_factory_id  uuid not null references public.factories (id) on delete restrict,
    destination_warehouse_id uuid not null references public.warehouses (id) on delete restrict,
    status                  text not null default 'pending'
        check (status in ('pending', 'approved', 'dispatched', 'received', 'cancelled')),
    notes                   text,
    created_by              uuid references auth.users (id) on delete set null default auth.uid(),
    approved_by             uuid references auth.users (id) on delete set null,
    approved_at             timestamptz,
    dispatched_by           uuid references auth.users (id) on delete set null,
    dispatched_at           timestamptz,
    received_by             uuid references auth.users (id) on delete set null,
    received_at             timestamptz,
    created_at              timestamptz not null default now(),
    updated_at              timestamptz not null default now(),
    check (destination_factory_id <> source_factory_id)
);

create index if not exists transfers_source_factory_idx on public.inter_factory_transfers (source_factory_id, created_at desc);
create index if not exists transfers_dest_factory_idx on public.inter_factory_transfers (destination_factory_id, created_at desc);

-- ---------------------------------------------------------------------------
-- Helpers and integrity guards
-- ---------------------------------------------------------------------------
create or replace function public.can_manage_stock(p_factory_id uuid)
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
                select 1
                from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.role in ('factory_manager', 'production_supervisor', 'store_keeper')
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.set_balance_factory()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    select w.factory_id into new.factory_id
    from public.warehouses w
    where w.id = new.warehouse_id;

    if new.factory_id is null then
        raise exception 'warehouse not found for stock balance';
    end if;
    return new;
end
$$;

drop trigger if exists inventory_balances_set_factory on public.inventory_balances;
create trigger inventory_balances_set_factory
before insert or update of warehouse_id on public.inventory_balances
for each row execute function public.set_balance_factory();

create or replace function public.reject_ledger_mutation()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    raise exception 'stock ledger is append-only; post a new adjustment movement instead';
end
$$;

drop trigger if exists stock_ledger_immutable on public.stock_ledger;
create trigger stock_ledger_immutable
before update or delete on public.stock_ledger
for each row execute function public.reject_ledger_mutation();

create or replace function public.validate_inter_factory_transfer()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if new.destination_factory_id = new.source_factory_id then
        raise exception 'destination factory must differ from source factory';
    end if;
    if tg_op = 'INSERT' and new.status <> 'pending' then
        raise exception 'transfers must be created with status pending';
    end if;
    if not exists (
        select 1 from public.warehouses w
        where w.id = new.source_warehouse_id and w.factory_id = new.source_factory_id
    ) then
        raise exception 'source warehouse does not belong to source factory';
    end if;
    if not exists (
        select 1 from public.warehouses w
        where w.id = new.destination_warehouse_id and w.factory_id = new.destination_factory_id
    ) then
        raise exception 'destination warehouse does not belong to destination factory';
    end if;

    if tg_op = 'UPDATE' then
        if old.status in ('received', 'cancelled') then
            raise exception 'received or cancelled transfers are final';
        end if;
        if new.status = 'approved' and old.status <> 'pending' then
            raise exception 'only pending transfers can be approved';
        end if;
        if new.status = 'dispatched' and old.status <> 'approved' then
            raise exception 'only approved transfers can be dispatched';
        end if;
        if new.status = 'received' and old.status <> 'dispatched' then
            raise exception 'only dispatched transfers can be received';
        end if;
        if new.status = 'cancelled' and old.status not in ('pending', 'approved') then
            raise exception 'only pending or approved transfers can be cancelled';
        end if;
    end if;

    new.updated_at := now();
    return new;
end
$$;

drop trigger if exists inter_factory_transfer_validate on public.inter_factory_transfers;
create trigger inter_factory_transfer_validate
before insert or update on public.inter_factory_transfers
for each row execute function public.validate_inter_factory_transfer();

-- ---------------------------------------------------------------------------
-- Internal atomic stock poster (no direct client access) + public wrapper
-- ---------------------------------------------------------------------------
create or replace function public.apply_stock_movement(
    p_factory_id uuid,
    p_warehouse_id uuid,
    p_item_id uuid,
    p_movement_type text,
    p_quantity_change numeric,
    p_unit_cost numeric,
    p_reference_type text,
    p_reference_id uuid,
    p_notes text
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_balance public.inventory_balances%rowtype;
    v_new_quantity numeric(14,3);
    v_new_avg_cost numeric(14,4);
    v_ledger_id uuid;
begin
    if p_movement_type in ('issue', 'production_out', 'waste', 'transfer_out')
       and p_quantity_change > 0 then
        raise exception 'outbound movements must have a negative quantity change';
    end if;
    if p_movement_type in ('opening', 'receipt', 'production_in', 'transfer_in')
       and p_quantity_change < 0 then
        raise exception 'inbound movements must have a positive quantity change';
    end if;
    if not exists (
        select 1 from public.warehouses w
        where w.id = p_warehouse_id and w.factory_id = p_factory_id
    ) then
        raise exception 'warehouse does not belong to the given factory';
    end if;

    insert into public.inventory_balances
        (factory_id, warehouse_id, item_id, quantity, weighted_avg_cost)
    values
        (p_factory_id, p_warehouse_id, p_item_id, 0, 0)
    on conflict (warehouse_id, item_id) do nothing;

    select b.* into v_balance
    from public.inventory_balances b
    where b.warehouse_id = p_warehouse_id and b.item_id = p_item_id
    for update;

    v_new_quantity := v_balance.quantity + p_quantity_change;
    if v_new_quantity < 0 then
        raise exception 'insufficient stock for this movement';
    end if;

    if p_quantity_change > 0 and coalesce(p_unit_cost, 0) > 0 then
        v_new_avg_cost :=
            (v_balance.quantity * v_balance.weighted_avg_cost + p_quantity_change * p_unit_cost)
            / v_new_quantity;
    else
        v_new_avg_cost := v_balance.weighted_avg_cost;
    end if;

    update public.inventory_balances b
    set quantity = v_new_quantity,
        weighted_avg_cost = v_new_avg_cost,
        updated_at = now()
    where b.id = v_balance.id;

    insert into public.stock_ledger
        (factory_id, warehouse_id, item_id, movement_type, quantity_change,
         unit_cost, balance_after, reference_type, reference_id, notes, created_by)
    values
        (p_factory_id, p_warehouse_id, p_item_id, p_movement_type, p_quantity_change,
         coalesce(p_unit_cost, 0), v_new_quantity, p_reference_type, p_reference_id,
         p_notes, auth.uid())
    returning id into v_ledger_id;

    return v_ledger_id;
end
$$;

create or replace function public.post_stock_movement(
    p_factory_id uuid,
    p_warehouse_id uuid,
    p_item_id uuid,
    p_movement_type text,
    p_quantity_change numeric,
    p_unit_cost numeric default 0,
    p_reference_type text default null,
    p_reference_id uuid default null,
    p_notes text default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
begin
    if not public.can_manage_stock(p_factory_id) then
        raise exception 'not allowed to post stock in this factory';
    end if;
    if p_movement_type in ('transfer_out', 'transfer_in')
       and p_reference_type = 'inter_factory_transfer' then
        raise exception 'inter-factory transfers must be posted through their own RPCs';
    end if;

    return public.apply_stock_movement(
        p_factory_id, p_warehouse_id, p_item_id, p_movement_type,
        p_quantity_change, p_unit_cost, p_reference_type, p_reference_id, p_notes
    );
end
$$;

-- ---------------------------------------------------------------------------
-- Atomic inter-factory transfer RPCs
-- ---------------------------------------------------------------------------
create or replace function public.create_inter_factory_transfer(
    p_item_id uuid,
    p_quantity numeric,
    p_source_warehouse_id uuid,
    p_destination_warehouse_id uuid,
    p_notes text default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_source_factory uuid;
    v_dest_factory uuid;
    v_available numeric;
    v_transfer_id uuid;
begin
    select w.factory_id into v_source_factory
    from public.warehouses w where w.id = p_source_warehouse_id;
    if v_source_factory is null then
        raise exception 'source warehouse not found';
    end if;

    select w.factory_id into v_dest_factory
    from public.warehouses w where w.id = p_destination_warehouse_id;
    if v_dest_factory is null then
        raise exception 'destination warehouse not found';
    end if;
    if v_source_factory = v_dest_factory then
        raise exception 'destination factory must differ from source factory';
    end if;
    if not public.can_manage_stock(v_source_factory) then
        raise exception 'not allowed to create transfers from this factory';
    end if;
    if coalesce(p_quantity, 0) <= 0 then
        raise exception 'transfer quantity must be positive';
    end if;

    select b.quantity into v_available
    from public.inventory_balances b
    where b.warehouse_id = p_source_warehouse_id and b.item_id = p_item_id;
    if coalesce(v_available, 0) < p_quantity then
        raise exception 'insufficient source stock for this transfer';
    end if;

    insert into public.inter_factory_transfers
        (reference_code, item_id, quantity,
         source_factory_id, source_warehouse_id,
         destination_factory_id, destination_warehouse_id,
         status, notes, created_by)
    values
        ('IFT-' || to_char(now(), 'YYYYMMDD') || '-' ||
            lpad(nextval('public.inter_factory_transfer_seq')::text, 6, '0'),
         p_item_id, p_quantity,
         v_source_factory, p_source_warehouse_id,
         v_dest_factory, p_destination_warehouse_id,
         'pending', p_notes, auth.uid())
    returning id into v_transfer_id;

    return v_transfer_id;
end
$$;

create or replace function public.approve_inter_factory_transfer(p_transfer_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if not public.is_owner() then
        raise exception 'only the owner can approve inter-factory transfers';
    end if;
    update public.inter_factory_transfers t
    set status = 'approved', approved_by = auth.uid(), approved_at = now()
    where t.id = p_transfer_id and t.status = 'pending';
    if not found then
        raise exception 'transfer not found or not pending';
    end if;
end
$$;

create or replace function public.dispatch_inter_factory_transfer(p_transfer_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_transfer public.inter_factory_transfers%rowtype;
    v_available numeric;
begin
    if not public.is_owner() then
        raise exception 'only the owner can dispatch inter-factory transfers';
    end if;
    select t.* into v_transfer
    from public.inter_factory_transfers t where t.id = p_transfer_id for update;
    if not found then
        raise exception 'transfer not found';
    end if;
    if v_transfer.status <> 'approved' then
        raise exception 'only approved transfers can be dispatched';
    end if;

    select b.quantity into v_available
    from public.inventory_balances b
    where b.warehouse_id = v_transfer.source_warehouse_id
      and b.item_id = v_transfer.item_id;
    if coalesce(v_available, 0) < v_transfer.quantity then
        raise exception 'insufficient source stock at dispatch time';
    end if;

    update public.inter_factory_transfers t
    set status = 'dispatched', dispatched_by = auth.uid(), dispatched_at = now()
    where t.id = p_transfer_id;
end
$$;

create or replace function public.receive_inter_factory_transfer(p_transfer_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_transfer public.inter_factory_transfers%rowtype;
    v_unit_cost numeric(14,4);
begin
    if not public.is_owner() then
        raise exception 'only the owner can receive inter-factory transfers';
    end if;
    select t.* into v_transfer
    from public.inter_factory_transfers t where t.id = p_transfer_id for update;
    if not found then
        raise exception 'transfer not found';
    end if;
    if v_transfer.status <> 'dispatched' then
        raise exception 'only dispatched transfers can be received';
    end if;

    select coalesce(b.weighted_avg_cost, 0) into v_unit_cost
    from public.inventory_balances b
    where b.warehouse_id = v_transfer.source_warehouse_id
      and b.item_id = v_transfer.item_id;

    -- Both legs post in one transaction; the unique ledger index blocks duplicates.
    perform public.apply_stock_movement(
        v_transfer.source_factory_id, v_transfer.source_warehouse_id, v_transfer.item_id,
        'transfer_out', -v_transfer.quantity, v_unit_cost,
        'inter_factory_transfer', v_transfer.id,
        'Transfer ' || v_transfer.reference_code || ' out'
    );
    perform public.apply_stock_movement(
        v_transfer.destination_factory_id, v_transfer.destination_warehouse_id, v_transfer.item_id,
        'transfer_in', v_transfer.quantity, v_unit_cost,
        'inter_factory_transfer', v_transfer.id,
        'Transfer ' || v_transfer.reference_code || ' in'
    );

    update public.inter_factory_transfers t
    set status = 'received', received_by = auth.uid(), received_at = now()
    where t.id = p_transfer_id;
end
$$;

create or replace function public.cancel_inter_factory_transfer(p_transfer_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_creator uuid;
begin
    select t.created_by into v_creator
    from public.inter_factory_transfers t where t.id = p_transfer_id for update;
    if not found then
        raise exception 'transfer not found';
    end if;
    if not (public.is_owner() or v_creator = auth.uid()) then
        raise exception 'only the owner or the creator can cancel a transfer';
    end if;

    update public.inter_factory_transfers t
    set status = 'cancelled'
    where t.id = p_transfer_id and t.status in ('pending', 'approved');
    if not found then
        raise exception 'only pending or approved transfers can be cancelled';
    end if;
end
$$;

-- ---------------------------------------------------------------------------
-- Row Level Security
-- ---------------------------------------------------------------------------
alter table public.items                    enable row level security;
alter table public.inventory_balances       enable row level security;
alter table public.stock_ledger             enable row level security;
alter table public.inter_factory_transfers  enable row level security;

drop policy if exists "items_select_authenticated" on public.items;
create policy "items_select_authenticated" on public.items
for select to authenticated using (true);

drop policy if exists "items_owner_write" on public.items;
create policy "items_owner_write" on public.items
for all to authenticated
using (public.is_owner()) with check (public.is_owner());

drop policy if exists "inventory_balances_select_scoped" on public.inventory_balances;
create policy "inventory_balances_select_scoped" on public.inventory_balances
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "stock_ledger_select_scoped" on public.stock_ledger;
create policy "stock_ledger_select_scoped" on public.stock_ledger
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "transfers_select_scoped" on public.inter_factory_transfers;
create policy "transfers_select_scoped" on public.inter_factory_transfers
for select to authenticated
using (
    public.can_access_factory(source_factory_id)
    or public.can_access_factory(destination_factory_id)
);

drop policy if exists "transfers_create_source_scoped" on public.inter_factory_transfers;
create policy "transfers_create_source_scoped" on public.inter_factory_transfers
for insert to authenticated
with check (
    public.can_manage_stock(source_factory_id)
    and status = 'pending'
    and created_by = auth.uid()
);

-- No update/delete policies: every transition goes through the RPCs above.

-- ---------------------------------------------------------------------------
-- Grants: anon gets nothing; clients get reads + the public RPCs only.
-- ---------------------------------------------------------------------------
grant usage on schema public to authenticated;
grant select on public.items to authenticated;
grant select on public.inventory_balances, public.stock_ledger to authenticated;
grant select, insert on public.inter_factory_transfers to authenticated;
grant usage, select on all sequences in schema public to authenticated;

grant execute on function public.can_manage_stock(uuid) to authenticated;
grant execute on function public.post_stock_movement(uuid, uuid, uuid, text, numeric, numeric, text, uuid, text) to authenticated;
grant execute on function public.create_inter_factory_transfer(uuid, numeric, uuid, uuid, text) to authenticated;
grant execute on function public.approve_inter_factory_transfer(uuid) to authenticated;
grant execute on function public.dispatch_inter_factory_transfer(uuid) to authenticated;
grant execute on function public.receive_inter_factory_transfer(uuid) to authenticated;
grant execute on function public.cancel_inter_factory_transfer(uuid) to authenticated;

revoke all on public.items, public.inventory_balances, public.stock_ledger,
    public.inter_factory_transfers from anon;
revoke all on function public.apply_stock_movement(uuid, uuid, uuid, text, numeric, numeric, text, uuid, text)
    from public, anon, authenticated;

-- Frozen factories/warehouses from 001 are untouched. No opening stock is seeded;
-- site staff post 'opening' / 'receipt' movements through post_stock_movement().
