-- ---------------------------------------------------------------------------
-- Migration 021: Editable raw-material quantity / unit price on purchase orders
-- and goods receipts with downstream recalculation, plus strict 5-60 minute
-- temporary edit grants and instant revocation support.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Migrations 001-020 are not recreated. All existing
-- owner corrections, stock ledger rules and append-only guards are preserved.
-- Run this file after 020 in the Supabase SQL editor.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- 1. Allow append-only value-only adjustment rows.
--    Quantity movements still have to be non-zero. A zero-quantity
--    'adjustment' row records a unit-cost correction on the stock ledger.
-- ---------------------------------------------------------------------------
alter table public.stock_ledger
    drop constraint if exists stock_ledger_quantity_change_check;
alter table public.stock_ledger
    add constraint stock_ledger_quantity_change_check
    check (quantity_change <> 0 or movement_type = 'adjustment');

-- ---------------------------------------------------------------------------
-- 2. Keep the receipt double-posting guard, but let one receipt have several
--    append-only adjustment rows over its lifetime.
-- ---------------------------------------------------------------------------
drop index if exists public.stock_ledger_goods_receipt_posting_idx;
create unique index stock_ledger_goods_receipt_posting_idx
    on public.stock_ledger (reference_type, reference_id, movement_type)
    where reference_type = 'goods_receipt' and movement_type = 'receipt';

-- ---------------------------------------------------------------------------
-- 3. Goods receipt guard: identity fields stay locked. Quantity and unit cost
--    may only change when the secure reconciliation RPC sets the transaction
--    flag. Date and notes remain editable for owners / active grants.
-- ---------------------------------------------------------------------------
create or replace function public.reject_goods_receipt_mutation()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if TG_OP = 'UPDATE'
       and new.id = old.id
       and new.factory_id = old.factory_id
       and new.supplier_id = old.supplier_id
       and new.purchase_order_id = old.purchase_order_id
       and new.purchase_order_item_id = old.purchase_order_item_id
       and new.receipt_number = old.receipt_number
       and new.warehouse_id = old.warehouse_id
       and new.created_by is not distinct from old.created_by
       and new.created_at = old.created_at
       and (
           (new.quantity = old.quantity and new.unit_cost = old.unit_cost)
           or current_setting('app.allow_receipt_value_edit', true) = 'on'
       )
    then
        return new;
    end if;
    raise exception 'goods receipts are immutable; post a new receipt or stock adjustment instead';
end
$$;

drop trigger if exists goods_receipts_immutable on public.goods_receipts;
create trigger goods_receipts_immutable
before update or delete on public.goods_receipts
for each row execute function public.reject_goods_receipt_mutation();

-- ---------------------------------------------------------------------------
-- 4. Purchase order status guard: final received orders may have their status
--    recomputed by the secure reconciliation RPC (for example when a quantity
--    correction turns a fully received order into a partial one). Cancelled
--    orders stay final. Identity fields stay locked.
-- ---------------------------------------------------------------------------
create or replace function public.purchase_order_status_guard()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if old.status in ('received', 'cancelled') then
        if new.status = old.status
           and new.supplier_id = old.supplier_id
           and new.factory_id = old.factory_id
           and new.po_number = old.po_number
           and new.created_by is not distinct from old.created_by
           and new.approved_by is not distinct from old.approved_by
           and new.approved_at is not distinct from old.approved_at
           and new.created_at = old.created_at
           and (
               public.is_owner()
               or public.has_record_edit_permission(new.factory_id, 'purchasing')
           ) then
            new.updated_at := now();
            return new;
        end if;

        if old.status = 'received'
           and new.status in ('approved', 'partially_received', 'received')
           and current_setting('app.allow_receipt_value_edit', true) = 'on'
           and new.supplier_id = old.supplier_id
           and new.factory_id = old.factory_id
           and new.po_number = old.po_number
           and new.created_by is not distinct from old.created_by
           and new.approved_by is not distinct from old.approved_by
           and new.approved_at is not distinct from old.approved_at
           and new.created_at = old.created_at
           and (
               public.is_owner()
               or public.has_record_edit_permission(new.factory_id, 'purchasing')
           ) then
            new.updated_at := now();
            return new;
        end if;

        raise exception 'received or cancelled purchase orders are final';
    end if;

    if new.status = 'approved' and old.status <> 'draft' then
        raise exception 'only draft purchase orders can be approved';
    end if;
    if new.status in ('partially_received', 'received')
       and old.status not in ('approved', 'partially_received') then
        raise exception 'only approved purchase orders can be received';
    end if;
    if new.status = 'cancelled' and old.status not in ('draft', 'approved') then
        raise exception 'only draft or approved purchase orders can be cancelled';
    end if;
    new.updated_at := now();
    return new;
end
$$;

drop trigger if exists purchase_orders_status_guard on public.purchase_orders;
create trigger purchase_orders_status_guard
before update on public.purchase_orders
for each row execute function public.purchase_order_status_guard();

-- ---------------------------------------------------------------------------
-- 5. Internal stock reconciliation helper.
--    Adjusts the stock quantity by the receipt delta and revalues the old
--    recorded quantity when the unit price changes. Every correction is appended
--    to the stock ledger as an 'adjustment' movement.
-- ---------------------------------------------------------------------------
create or replace function public.reconcile_goods_receipt_stock(
    p_goods_receipt_id uuid,
    p_new_quantity numeric,
    p_new_unit_cost numeric,
    p_reason text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_receipt public.goods_receipts;
    v_item_id uuid;
    v_balance public.inventory_balances;
    v_old_qty numeric(14,3);
    v_old_cost numeric(14,4);
    v_quantity_delta numeric(14,3);
    v_value_delta numeric;
    v_new_avg numeric;
    v_balance_qty numeric(14,3);
    v_notes text := nullif(btrim(coalesce(p_reason, '')), '');
begin
    select * into v_receipt
    from public.goods_receipts
    where id = p_goods_receipt_id
    for update;
    if not found then
        raise exception 'Goods receipt not found';
    end if;

    p_new_quantity := round(p_new_quantity, 3);
    p_new_unit_cost := round(p_new_unit_cost, 4);

    if p_new_quantity is null or p_new_quantity <= 0 then
        raise exception 'Received quantity must be greater than zero';
    end if;
    if p_new_unit_cost is null or p_new_unit_cost < 0 then
        raise exception 'Unit price cannot be negative';
    end if;

    select poi.item_id into v_item_id
    from public.purchase_order_items poi
    where poi.id = v_receipt.purchase_order_item_id;
    if v_item_id is null then
        raise exception 'Purchase order line not found for this receipt';
    end if;

    v_old_qty := v_receipt.quantity;
    v_old_cost := v_receipt.unit_cost;
    v_quantity_delta := p_new_quantity - v_old_qty;
    v_value_delta := v_old_qty * (p_new_unit_cost - v_old_cost);

    -- Never reduce a receipt below the stock that has already left the store.
    if v_quantity_delta < 0 then
        select coalesce(b.quantity, 0) into v_balance_qty
        from public.inventory_balances b
        where b.warehouse_id = v_receipt.warehouse_id
          and b.item_id = v_item_id;
        if coalesce(v_balance_qty, 0) + v_quantity_delta < 0 then
            raise exception 'Cannot reduce this receipt because the stock has already been used. Adjust stock first.';
        end if;
    end if;

    perform set_config('app.allow_receipt_value_edit', 'on', true);

    update public.goods_receipts
    set quantity = p_new_quantity,
        unit_cost = p_new_unit_cost
    where id = v_receipt.id;

    -- Quantity delta is posted at the corrected unit price so a simultaneous
    -- quantity and price correction lands in the weighted average correctly.
    if v_quantity_delta <> 0 then
        perform public.apply_stock_movement(
            v_receipt.factory_id,
            v_receipt.warehouse_id,
            v_item_id,
            'adjustment',
            v_quantity_delta,
            p_new_unit_cost,
            'goods_receipt',
            v_receipt.id,
            coalesce(v_notes, 'Corrected goods receipt ' || v_receipt.receipt_number)
        );
    end if;

    -- Revalue the quantity that was already recorded when the price changed.
    if v_value_delta <> 0 then
        select * into v_balance
        from public.inventory_balances
        where warehouse_id = v_receipt.warehouse_id
          and item_id = v_item_id
        for update;

        if found and v_balance.quantity > 0 then
            v_new_avg := greatest(
                0,
                (v_balance.quantity * v_balance.weighted_avg_cost + v_value_delta)
                    / v_balance.quantity
            );
            update public.inventory_balances
            set weighted_avg_cost = v_new_avg,
                updated_at = now()
            where id = v_balance.id;

            insert into public.stock_ledger (
                factory_id, warehouse_id, item_id, movement_type,
                quantity_change, unit_cost, balance_after,
                reference_type, reference_id, notes, created_by
            ) values (
                v_receipt.factory_id, v_receipt.warehouse_id, v_item_id,
                'adjustment', 0, p_new_unit_cost, v_balance.quantity,
                'goods_receipt', v_receipt.id,
                coalesce(v_notes, 'Revalued goods receipt ' || v_receipt.receipt_number),
                auth.uid()
            );
        end if;
    end if;
end
$$;

-- Internal helper only: the public RPCs below are the callable surface.
revoke all on function public.reconcile_goods_receipt_stock(uuid, numeric, numeric, text)
    from public, anon, authenticated;

-- ---------------------------------------------------------------------------
-- 6. Edit one purchase order line. Receipt quantities are reconciled from the
--    order change, the order unit price is applied to every receipt on the
--    line, stock is adjusted, and the order status is recomputed.
-- ---------------------------------------------------------------------------
create or replace function public.edit_purchase_order_line(
    p_purchase_order_item_id uuid,
    p_quantity_ordered numeric,
    p_unit_cost numeric,
    p_reason text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_line public.purchase_order_items;
    v_po public.purchase_orders;
    v_receipt public.goods_receipts;
    v_received numeric(14,3);
    v_target_received numeric(14,3);
    v_delta numeric(14,3);
    v_remaining numeric(14,3);
    v_new_qty numeric(14,3);
    v_all_received boolean;
    v_any_received boolean;
    v_status text;
    v_notes text := nullif(btrim(coalesce(p_reason, '')), '');
begin
    p_quantity_ordered := round(p_quantity_ordered, 3);
    p_unit_cost := round(p_unit_cost, 4);

    if p_quantity_ordered is null or p_quantity_ordered <= 0 then
        raise exception 'Ordered quantity must be greater than zero';
    end if;
    if p_unit_cost is null or p_unit_cost < 0 then
        raise exception 'Unit price cannot be negative';
    end if;

    select * into v_line
    from public.purchase_order_items
    where id = p_purchase_order_item_id
    for update;
    if not found then
        raise exception 'Purchase order line not found';
    end if;

    select * into v_po
    from public.purchase_orders
    where id = v_line.purchase_order_id
    for update;
    if not found then
        raise exception 'Purchase order not found';
    end if;

    if not (
        public.is_owner()
        or public.has_record_edit_permission(v_po.factory_id, 'purchasing')
    ) then
        raise exception 'You do not have permission to edit this purchase order';
    end if;

    select coalesce(sum(gr.quantity), 0) into v_received
    from public.goods_receipts gr
    where gr.purchase_order_item_id = v_line.id;

    -- Fully received orders stay fully received at the corrected quantity.
    -- Partially received orders keep the received quantity, capped by the new
    -- ordered quantity, so undelivered goods are never invented.
    if v_received >= v_line.quantity_ordered then
        v_target_received := p_quantity_ordered;
    else
        v_target_received := least(v_received, p_quantity_ordered);
    end if;

    v_delta := v_target_received - v_received;

    if v_delta > 0 then
        select * into v_receipt
        from public.goods_receipts
        where purchase_order_item_id = v_line.id
        order by created_at desc, id desc
        limit 1
        for update;
        if not found then
            raise exception 'Cannot reconcile receipt quantities for this order';
        end if;

        perform public.reconcile_goods_receipt_stock(
            v_receipt.id,
            v_receipt.quantity + v_delta,
            p_unit_cost,
            coalesce(v_notes, 'Purchase order quantity corrected')
        );
    elsif v_delta < 0 then
        v_remaining := -v_delta;
        for v_receipt in
            select *
            from public.goods_receipts
            where purchase_order_item_id = v_line.id
            order by created_at desc, id desc
            for update
        loop
            exit when v_remaining <= 0;
            -- Keep at least one whole unit on every historical receipt row.
            v_new_qty := greatest(1, v_receipt.quantity - v_remaining);
            if v_new_qty < v_receipt.quantity then
                v_remaining := v_remaining - (v_receipt.quantity - v_new_qty);
                perform public.reconcile_goods_receipt_stock(
                    v_receipt.id,
                    v_new_qty,
                    p_unit_cost,
                    coalesce(v_notes, 'Purchase order quantity corrected')
                );
            end if;
        end loop;
        if v_remaining > 0 then
            raise exception 'Cannot reduce this order below the quantity already received. Adjust the receipt first.';
        end if;
    end if;

    -- The order price is authoritative for every receipt on this line.
    for v_receipt in
        select *
        from public.goods_receipts
        where purchase_order_item_id = v_line.id
          and unit_cost <> p_unit_cost
        order by created_at desc, id desc
        for update
    loop
        perform public.reconcile_goods_receipt_stock(
            v_receipt.id,
            v_receipt.quantity,
            p_unit_cost,
            coalesce(v_notes, 'Purchase order unit price corrected')
        );
    end loop;

    select coalesce(sum(gr.quantity), 0) into v_received
    from public.goods_receipts gr
    where gr.purchase_order_item_id = v_line.id;

    update public.purchase_order_items
    set quantity_ordered = p_quantity_ordered,
        quantity_received = v_received,
        unit_cost = p_unit_cost
    where id = v_line.id;

    if v_po.status not in ('draft', 'cancelled') then
        select
            coalesce(bool_and(poi.quantity_received >= poi.quantity_ordered), false),
            coalesce(bool_or(poi.quantity_received > 0), false)
        into v_all_received, v_any_received
        from public.purchase_order_items poi
        where poi.purchase_order_id = v_po.id;

        v_status := case
            when v_all_received then 'received'
            when v_any_received then 'partially_received'
            else 'approved'
        end;

        if v_status <> v_po.status then
            perform set_config('app.allow_receipt_value_edit', 'on', true);
            update public.purchase_orders
            set status = v_status
            where id = v_po.id;
        end if;
    end if;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'edit_purchase_order_line', 'purchase_order_item', v_line.id::text,
        v_po.factory_id,
        jsonb_build_object(
            'purchase_order_id', v_po.id,
            'old_quantity_ordered', v_line.quantity_ordered,
            'new_quantity_ordered', p_quantity_ordered,
            'old_unit_cost', v_line.unit_cost,
            'new_unit_cost', p_unit_cost,
            'old_quantity_received', v_line.quantity_received,
            'new_quantity_received', v_received,
            'reason', v_notes
        )
    );

    perform public.consume_record_edit_permission(v_po.factory_id, 'purchasing');
end
$$;

grant execute on function public.edit_purchase_order_line(uuid, numeric, numeric, text) to authenticated;

-- ---------------------------------------------------------------------------
-- 7. Replace receipt date/notes correction with a full receipt line correction.
--    Quantity and unit price changes reconcile the order line, stock balance,
--    weighted-average unit cost, stock ledger and therefore supplier balances
--    (supplier_balances() derives received value from goods_receipts).
-- ---------------------------------------------------------------------------
drop function if exists public.update_goods_receipt_details(uuid, date, text);

create or replace function public.update_goods_receipt_details(
    p_goods_receipt_id uuid,
    p_receipt_date date,
    p_quantity numeric default null,
    p_unit_cost numeric default null,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.goods_receipts;
    v_line public.purchase_order_items;
    v_po public.purchase_orders;
    v_notes text := nullif(btrim(coalesce(p_notes, '')), '');
    v_new_qty numeric(14,3);
    v_new_cost numeric(14,4);
    v_received numeric(14,3);
    v_details_changed boolean;
    v_all_received boolean;
    v_any_received boolean;
    v_status text;
begin
    select * into v_row
    from public.goods_receipts
    where id = p_goods_receipt_id
    for update;
    if not found then
        raise exception 'Goods receipt not found';
    end if;

    if not (
        public.is_owner()
        or public.has_record_edit_permission(v_row.factory_id, 'purchasing')
    ) then
        raise exception 'You do not have permission to edit this receipt';
    end if;

    select * into v_line
    from public.purchase_order_items
    where id = v_row.purchase_order_item_id
    for update;
    if not found then
        raise exception 'Purchase order line not found';
    end if;

    select * into v_po
    from public.purchase_orders
    where id = v_row.purchase_order_id
    for update;
    if not found then
        raise exception 'Purchase order not found';
    end if;

    v_new_qty := coalesce(round(p_quantity, 3), v_row.quantity);
    v_new_cost := coalesce(round(p_unit_cost, 4), v_row.unit_cost);
    v_details_changed :=
        p_receipt_date is distinct from v_row.receipt_date
        or v_notes is distinct from v_row.notes;

    if v_new_qty is distinct from v_row.quantity
       or v_new_cost is distinct from v_row.unit_cost then
        perform public.reconcile_goods_receipt_stock(
            v_row.id,
            v_new_qty,
            v_new_cost,
            'Corrected goods receipt ' || v_row.receipt_number
        );
    end if;

    update public.goods_receipts
    set receipt_date = coalesce(p_receipt_date, receipt_date),
        notes = v_notes
    where id = v_row.id;

    select coalesce(sum(gr.quantity), 0) into v_received
    from public.goods_receipts gr
    where gr.purchase_order_item_id = v_line.id;

    update public.purchase_order_items
    set quantity_received = v_received,
        quantity_ordered = greatest(quantity_ordered, v_received),
        unit_cost = v_new_cost
    where id = v_line.id;

    if v_po.status not in ('draft', 'cancelled') then
        select
            coalesce(bool_and(poi.quantity_received >= poi.quantity_ordered), false),
            coalesce(bool_or(poi.quantity_received > 0), false)
        into v_all_received, v_any_received
        from public.purchase_order_items poi
        where poi.purchase_order_id = v_po.id;

        v_status := case
            when v_all_received then 'received'
            when v_any_received then 'partially_received'
            else 'approved'
        end;

        if v_status <> v_po.status then
            perform set_config('app.allow_receipt_value_edit', 'on', true);
            update public.purchase_orders
            set status = v_status
            where id = v_po.id;
        end if;
    end if;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'update_goods_receipt_details', 'goods_receipt', v_row.id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_receipt_date', v_row.receipt_date,
            'new_receipt_date', coalesce(p_receipt_date, v_row.receipt_date),
            'old_quantity', v_row.quantity,
            'new_quantity', v_new_qty,
            'old_unit_cost', v_row.unit_cost,
            'new_unit_cost', v_new_cost,
            'old_notes', v_row.notes,
            'new_notes', v_notes
        )
    );

    -- The date/notes trigger below consumes a grant for those fields. When only
    -- quantity/price changed, consume here so one save still spends one grant.
    if not v_details_changed then
        perform public.consume_record_edit_permission(v_row.factory_id, 'purchasing');
    end if;
end
$$;

grant execute on function public.update_goods_receipt_details(uuid, date, numeric, numeric, text)
    to authenticated;

-- ---------------------------------------------------------------------------
-- 8. Owner PO correction now accepts optional line corrections atomically with
--    the order date / expected date / notes correction.
-- ---------------------------------------------------------------------------
drop function if exists public.owner_update_purchase_order(uuid, date, date, text);

create or replace function public.owner_update_purchase_order(
    p_purchase_order_id uuid,
    p_order_date date,
    p_expected_date date default null,
    p_notes text default null,
    p_lines jsonb default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.purchase_orders;
    v_notes text := nullif(btrim(coalesce(p_notes, '')), '');
    v_line record;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can correct purchase orders';
    end if;

    select * into v_row
    from public.purchase_orders
    where id = p_purchase_order_id
    for update;
    if not found then
        raise exception 'Purchase order not found';
    end if;

    update public.purchase_orders
    set order_date = coalesce(p_order_date, order_date),
        expected_date = p_expected_date,
        notes = v_notes,
        updated_at = now()
    where id = p_purchase_order_id;

    if p_lines is not null and pg_catalog.jsonb_array_length(p_lines) > 0 then
        for v_line in
            select x.purchase_order_item_id, x.quantity_ordered, x.unit_cost
            from pg_catalog.jsonb_to_recordset(p_lines)
                as x(purchase_order_item_id uuid, quantity_ordered numeric, unit_cost numeric)
        loop
            if not exists (
                select 1
                from public.purchase_order_items poi
                where poi.id = v_line.purchase_order_item_id
                  and poi.purchase_order_id = p_purchase_order_id
            ) then
                raise exception 'line does not belong to this purchase order';
            end if;

            perform public.edit_purchase_order_line(
                v_line.purchase_order_item_id,
                v_line.quantity_ordered,
                v_line.unit_cost,
                'Owner purchase order correction'
            );
        end loop;
    end if;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_correct_purchase_order', 'purchase_order', p_purchase_order_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_order_date', v_row.order_date, 'new_order_date', p_order_date,
            'old_expected_date', v_row.expected_date, 'new_expected_date', p_expected_date,
            'old_notes', v_row.notes, 'new_notes', v_notes,
            'line_corrections', coalesce(pg_catalog.jsonb_array_length(p_lines), 0)
        )
    );
end
$$;

grant execute on function public.owner_update_purchase_order(uuid, date, date, text, jsonb)
    to authenticated;

-- ---------------------------------------------------------------------------
-- 9. Strict 5-60 minute grant window. A missing expiry becomes the 30-minute
--    default; supplied expiries are clamped into the allowed window. The
--    backend permission helper already rejects expired, consumed or revoked
--    grants, so revocation is immediate.
-- ---------------------------------------------------------------------------
create or replace function public.owner_grant_edit_permission(
    p_factory_id uuid,
    p_role text default null,
    p_user_id uuid default null,
    p_record_type text default 'recipe',
    p_allow_once boolean default true,
    p_expires_at timestamptz default null,
    p_notes text default null
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_role public.user_role;
    v_record_type text := lower(btrim(coalesce(p_record_type, '')));
    v_id uuid;
    v_profile public.profiles;
    v_expires_at timestamptz := p_expires_at;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can grant edit permissions';
    end if;

    if p_factory_id is not null
       and not exists (select 1 from public.factories f where f.id = p_factory_id) then
        raise exception 'Factory not found';
    end if;

    if v_record_type not in ('recipe', 'customer', 'supplier', 'stock', 'purchasing', 'sales', 'production') then
        raise exception 'Unsupported record type: %', v_record_type;
    end if;

    if p_role is not null and btrim(p_role) <> '' then
        v_role := lower(btrim(p_role))::public.user_role;
        if v_role = 'owner' then
            raise exception 'Owner already has full edit access';
        end if;
    end if;

    if p_user_id is not null then
        select * into v_profile from public.profiles where id = p_user_id;
        if not found then
            raise exception 'User profile not found';
        end if;
        if v_role is null then
            v_role := v_profile.role;
        end if;
        if p_factory_id is null then
            p_factory_id := v_profile.factory_id;
        end if;
    end if;

    if v_role is null then
        raise exception 'Choose a role or a specific user';
    end if;

    -- Grant windows are always 5..60 minutes. Default to 30 minutes.
    if v_expires_at is null then
        v_expires_at := now() + interval '30 minutes';
    else
        v_expires_at := greatest(v_expires_at, now() + interval '5 minutes');
        v_expires_at := least(v_expires_at, now() + interval '60 minutes');
    end if;

    insert into public.record_edit_grants (
        factory_id, role, user_id, record_type, allow_once, expires_at, notes
    ) values (
        p_factory_id, v_role, p_user_id, v_record_type, p_allow_once,
        v_expires_at, nullif(btrim(coalesce(p_notes, '')), '')
    ) returning id into v_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'grant_edit_permission', 'record_edit_grant', v_id::text, p_factory_id,
        jsonb_build_object(
            'record_type', v_record_type,
            'role', v_role,
            'user_id', p_user_id,
            'allow_once', p_allow_once,
            'expires_at', v_expires_at
        )
    );

    return v_id;
end
$$;

grant execute on function public.owner_grant_edit_permission(uuid, text, uuid, text, boolean, timestamptz, text)
    to authenticated;

-- ---------------------------------------------------------------------------
-- 10. Return rich permission metadata to clients so Edit controls disappear as
--     soon as the expiry passes, without waiting for another full data load.
--     `expires_at_ms` is null for owners and for legacy grants with no expiry.
-- ---------------------------------------------------------------------------
create or replace function public.my_record_edit_permissions(p_factory_id uuid default null)
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
    with types(t) as (
        select unnest(array[
            'recipe', 'customer', 'supplier', 'stock',
            'purchasing', 'sales', 'production'
        ]) as t
    ),
    grants as (
        select
            btrim(g.record_type) as record_type,
            case
                when count(*) filter (where g.expires_at is null) > 0 then null
                else min(g.expires_at)
            end as expires_at
        from public.record_edit_grants g
        join public.profiles p on p.id = auth.uid() and p.is_active
        where g.is_active
          and g.consumed_at is null
          and (g.expires_at is null or g.expires_at > now())
          and (g.factory_id is null or g.factory_id = p_factory_id)
          and (
              g.user_id = auth.uid()
              or (g.user_id is null and g.role = p.role)
          )
        group by btrim(g.record_type)
    )
    select coalesce(
        jsonb_object_agg(
            t.t,
            case
                when public.is_owner() then
                    jsonb_build_object('allowed', true, 'expires_at_ms', null)
                when gr.record_type is null then
                    jsonb_build_object('allowed', false, 'expires_at_ms', null)
                else
                    jsonb_build_object(
                        'allowed', true,
                        'expires_at_ms',
                        case
                            when gr.expires_at is null then null
                            else (extract(epoch from gr.expires_at) * 1000)::bigint
                        end
                    )
            end
        ),
        '{}'::jsonb
    )
    from types t
    left join grants gr on gr.record_type = t.t
$$;

grant execute on function public.my_record_edit_permissions(uuid) to authenticated;

notify pgrst, 'reload schema';
