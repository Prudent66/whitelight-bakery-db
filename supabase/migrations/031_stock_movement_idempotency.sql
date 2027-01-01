-- ---------------------------------------------------------------------------
-- Migration 031: idempotent stock movements for retried client requests.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Requires 030 (and 029). Run this file after 030 in
-- the Supabase SQL editor ("Run without RLS").
-- ---------------------------------------------------------------------------
-- Problem: when a slow `post_stock_movement` call commits on Supabase but the
-- client times out before receiving the response, the UI shows "The server took
-- too long to respond." Retrying the form used to insert a second stock_ledger
-- row and deduct stock again (and, for raw-material issues, create a second
-- production_material_issues receipt).
--
-- Fix: the client generates a fresh `client_request_id` (UUID) per submission
-- and re-sends the same UUID on retry. Both `stock_ledger` and
-- `production_material_issues` store it (unique where not null), and
-- `post_stock_movement` returns the existing result when the UUID was already
-- posted instead of applying the movement twice.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- 1. Idempotency keys on the ledger and production issue receipts.
-- ---------------------------------------------------------------------------
alter table public.stock_ledger
    add column if not exists client_request_id uuid;
alter table public.production_material_issues
    add column if not exists client_request_id uuid;

comment on column public.stock_ledger.client_request_id is
    'Client-generated idempotency key; a retried post_stock_movement with the same key returns the existing ledger row.';
comment on column public.production_material_issues.client_request_id is
    'Client-generated idempotency key copied from the stock movement that created this receipt.';

create unique index if not exists stock_ledger_client_request_idx
    on public.stock_ledger (client_request_id)
    where client_request_id is not null;

create unique index if not exists production_material_issues_client_request_idx
    on public.production_material_issues (client_request_id)
    where client_request_id is not null;

-- ---------------------------------------------------------------------------
-- 2. apply_stock_movement records the optional idempotency key on the ledger.
--    Drop the old 9-argument signature first so the new optional 10th argument
--    is the only overload (avoids "function is not unique" for existing callers).
--    The created_by_name / created_by_role actor columns added in 030 are filled
--    by the stock_ledger_set_actor trigger on insert.
-- ---------------------------------------------------------------------------
drop function if exists public.apply_stock_movement(
    uuid, uuid, uuid, text, numeric, numeric, text, uuid, text
);

create or replace function public.apply_stock_movement(
    p_factory_id uuid,
    p_warehouse_id uuid,
    p_item_id uuid,
    p_movement_type text,
    p_quantity_change numeric,
    p_unit_cost numeric default 0,
    p_reference_type text default null,
    p_reference_id uuid default null,
    p_notes text default null,
    p_client_request_id uuid default null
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
         unit_cost, balance_after, reference_type, reference_id, notes, created_by,
         client_request_id)
    values
        (p_factory_id, p_warehouse_id, p_item_id, p_movement_type, p_quantity_change,
         coalesce(p_unit_cost, 0), v_new_quantity, p_reference_type, p_reference_id,
         p_notes, auth.uid(), p_client_request_id)
    returning id into v_ledger_id;

    return v_ledger_id;
end
$$;

-- Internal helper only: never callable directly by clients.
revoke all on function public.apply_stock_movement(
    uuid, uuid, uuid, text, numeric, numeric, text, uuid, text, uuid
) from public, anon, authenticated;

-- ---------------------------------------------------------------------------
-- 3. post_stock_movement accepts p_client_request_id and is idempotent.
--    Based on the 030 definition (factory-manager dispatch message and
--    issued_by_name / issued_by_role actor attribution preserved).
--    Drop the old 9-argument signature first so PostgREST resolves the single
--    new overload (existing 9-argument calls use the default null).
-- ---------------------------------------------------------------------------
drop function if exists public.post_stock_movement(
    uuid, uuid, uuid, text, numeric, numeric, text, uuid, text
);

create or replace function public.post_stock_movement(
    p_factory_id uuid,
    p_warehouse_id uuid,
    p_item_id uuid,
    p_movement_type text,
    p_quantity_change numeric,
    p_unit_cost numeric default 0,
    p_reference_type text default null,
    p_reference_id uuid default null,
    p_notes text default null,
    p_client_request_id uuid default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_item public.items%rowtype;
    v_store_cost numeric(14,4) := 0;
    v_issue_cost numeric(14,4) := 0;
    v_issue_id uuid;
    v_issue_number text;
    v_quantity numeric(14,3);
    v_ledger_id uuid;
    v_actor_name text;
    v_actor_role text;
    v_existing_id uuid;
    v_existing_factory uuid;
begin
    if not public.can_manage_stock(p_factory_id) then
        raise exception 'not allowed to post stock in this factory';
    end if;
    if p_movement_type in ('transfer_out', 'transfer_in')
       and p_reference_type = 'inter_factory_transfer' then
        raise exception 'inter-factory transfers must be posted through their own RPCs';
    end if;

    -- Idempotency: a retry of an already committed request returns the
    -- original ledger row without touching balances or creating a receipt.
    if p_client_request_id is not null then
        select l.id, l.factory_id into v_existing_id, v_existing_factory
        from public.stock_ledger l
        where l.client_request_id = p_client_request_id
        limit 1;
        if v_existing_id is not null then
            if v_existing_factory = p_factory_id then
                return v_existing_id;
            end if;
            raise exception 'client_request_id was already used for another factory';
        end if;
    end if;

    select * into v_item from public.items where id = p_item_id;
    if not found then
        raise exception 'item not found';
    end if;

    begin
        if p_movement_type = 'issue' and v_item.kind = 'raw_material' then
            if not public.can_issue_production_materials(p_factory_id) then
                raise exception 'Only the owner, store keeper, or assigned factory manager can issue raw materials to production';
            end if;
            if p_quantity_change is null or p_quantity_change >= 0 then
                raise exception 'Raw material issues must have a negative quantity';
            end if;
            if abs(p_quantity_change) <> pg_catalog.trunc(abs(p_quantity_change)) then
                raise exception 'Raw material issues to production must be whole physical units';
            end if;
            if not exists (
                select 1 from public.warehouses w
                where w.id = p_warehouse_id and w.factory_id = p_factory_id
            ) then
                raise exception 'warehouse does not belong to the given factory';
            end if;

            v_quantity := abs(p_quantity_change);

            select coalesce(max(b.weighted_avg_cost), 0) into v_store_cost
            from public.inventory_balances b
            where b.warehouse_id = p_warehouse_id
              and b.item_id = p_item_id;

            v_issue_cost := coalesce(nullif(p_unit_cost, 0), v_store_cost, 0);

            select nullif(btrim(p.full_name), ''), p.role::text
            into v_actor_name, v_actor_role
            from public.profiles p
            where p.id = auth.uid();

            v_issue_number := 'PR-ISS-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
                pg_catalog.lpad(pg_catalog.nextval('public.production_issue_seq')::text, 6, '0');

            -- Create the shared pending receipt before the stock movement so the
            -- stock ledger can reference this exact issue.
            insert into public.production_material_issues
                (factory_id, issue_number, item_id, warehouse_id, quantity, issue_date,
                 status, notes, issued_by, issued_by_name, issued_by_role,
                 stock_deducted, unit_cost, client_request_id)
            values
                (p_factory_id, v_issue_number, p_item_id, p_warehouse_id,
                 v_quantity, current_date, 'pending_approval', p_notes,
                 auth.uid(), v_actor_name, v_actor_role, true, v_issue_cost,
                 p_client_request_id)
            returning id into v_issue_id;

            v_ledger_id := public.apply_stock_movement(
                p_factory_id, p_warehouse_id, p_item_id,
                'issue', -v_quantity, v_issue_cost,
                'production_material_issue', v_issue_id, p_notes, p_client_request_id
            );

            insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
            values (
                auth.uid(), 'issue_raw_material_to_production', 'production_material_issue',
                v_issue_id::text, p_factory_id,
                jsonb_build_object(
                    'issue_number', v_issue_number,
                    'quantity', v_quantity,
                    'warehouse_id', p_warehouse_id,
                    'source', 'stock_movement'
                )
            );

            return v_ledger_id;
        end if;

        return public.apply_stock_movement(
            p_factory_id, p_warehouse_id, p_item_id, p_movement_type,
            p_quantity_change, p_unit_cost, p_reference_type, p_reference_id, p_notes,
            p_client_request_id
        );
    exception when unique_violation then
        -- Concurrent retry won the race on the unique client_request_id index.
        -- Roll back this attempt and return the committed ledger row instead.
        if p_client_request_id is null then
            raise;
        end if;
        select l.id into v_ledger_id
        from public.stock_ledger l
        where l.client_request_id = p_client_request_id
        limit 1;
        if v_ledger_id is null then
            raise;
        end if;
        return v_ledger_id;
    end;
end
$$;

-- ---------------------------------------------------------------------------
-- 4. Strict grants and PostgREST schema reload.
-- ---------------------------------------------------------------------------
grant execute on function public.post_stock_movement(
    uuid, uuid, uuid, text, numeric, numeric, text, uuid, text, uuid
) to authenticated;

revoke all on function public.post_stock_movement(
    uuid, uuid, uuid, text, numeric, numeric, text, uuid, text, uuid
) from public, anon;

notify pgrst, 'reload schema';
