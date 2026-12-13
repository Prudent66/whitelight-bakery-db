-- ---------------------------------------------------------------------------
-- Migration 020: Allow owner corrections of dates/notes on final purchase orders,
-- expose grant-based edit paths for purchasing records, and let staff discover
-- their own active temporary edit permissions.
-- ---------------------------------------------------------------------------
-- Idempotent: creates or replaces functions/triggers. Does not recreate
-- migrations 001-019 or any existing objects unless explicitly intended.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- 1. Purchase order status guard: allow owner or purchasing-grant holders to
--    correct order_date / expected_date / notes on final POs without changing
--    status or identity fields. Non-owner edits without a grant remain blocked.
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
-- 2. Goods receipt immutability: permit only receipt_date / notes changes.
--    Quantity, cost, IDs and timestamps stay immutable. Writes still need the
--    security-definer RPC below or the owner.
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
       and new.quantity = old.quantity
       and new.unit_cost = old.unit_cost
       and new.created_by is not distinct from old.created_by
       and new.created_at = old.created_at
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
-- 3. Consume purchasing grants after real detail edits.
--    The WHEN clause avoids consuming a grant when only status changes via
--    approve/cancel/receive RPCs.
-- ---------------------------------------------------------------------------
drop trigger if exists purchase_orders_consume_edit_grant on public.purchase_orders;
create trigger purchase_orders_consume_edit_grant
after update on public.purchase_orders
for each row
when (
    old.status = new.status
    and (
        old.order_date is distinct from new.order_date
        or old.expected_date is distinct from new.expected_date
        or old.notes is distinct from new.notes
    )
)
execute function public.consume_record_edit_grant('purchasing');

drop trigger if exists goods_receipts_consume_edit_grant on public.goods_receipts;
create trigger goods_receipts_consume_edit_grant
after update on public.goods_receipts
for each row
when (
    old.receipt_date is distinct from new.receipt_date
    or old.notes is distinct from new.notes
)
execute function public.consume_record_edit_grant('purchasing');

-- ---------------------------------------------------------------------------
-- 4. Compute the signed-in user's active edit permissions for all types.
--    Owners always see true; staff see the grant-derived booleans.
-- ---------------------------------------------------------------------------
create or replace function public.my_record_edit_permissions(p_factory_id uuid default null)
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
    select coalesce(
        jsonb_object_agg(
            t,
            public.is_owner() or public.has_record_edit_permission(p_factory_id, t)
        ),
        '{}'::jsonb
    )
    from unnest(array['recipe', 'customer', 'supplier', 'stock', 'purchasing', 'sales', 'production']) as u(t)
$$;

grant execute on function public.my_record_edit_permissions(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- 5. Purchasing edit RPCs (owner or active purchasing grant).
-- ---------------------------------------------------------------------------
create or replace function public.update_purchase_order_details(
    p_purchase_order_id uuid,
    p_order_date date,
    p_expected_date date default null,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.purchase_orders;
    v_notes text := nullif(btrim(coalesce(p_notes, '')), '');
begin
    select * into v_row from public.purchase_orders where id = p_purchase_order_id for update;
    if not found then
        raise exception 'Purchase order not found';
    end if;

    if not (
        public.is_owner()
        or public.has_record_edit_permission(v_row.factory_id, 'purchasing')
    ) then
        raise exception 'You do not have permission to edit this purchase order';
    end if;

    update public.purchase_orders
    set order_date = coalesce(p_order_date, order_date),
        expected_date = p_expected_date,
        notes = v_notes,
        updated_at = now()
    where id = p_purchase_order_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'update_purchase_order_details', 'purchase_order', p_purchase_order_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_order_date', v_row.order_date, 'new_order_date', p_order_date,
            'old_expected_date', v_row.expected_date, 'new_expected_date', p_expected_date,
            'old_notes', v_row.notes, 'new_notes', v_notes
        )
    );
end
$$;

grant execute on function public.update_purchase_order_details(uuid, date, date, text) to authenticated;

create or replace function public.update_goods_receipt_details(
    p_goods_receipt_id uuid,
    p_receipt_date date,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.goods_receipts;
    v_notes text := nullif(btrim(coalesce(p_notes, '')), '');
begin
    select * into v_row from public.goods_receipts where id = p_goods_receipt_id for update;
    if not found then
        raise exception 'Goods receipt not found';
    end if;

    if not (
        public.is_owner()
        or public.has_record_edit_permission(v_row.factory_id, 'purchasing')
    ) then
        raise exception 'You do not have permission to edit this receipt';
    end if;

    update public.goods_receipts
    set receipt_date = coalesce(p_receipt_date, receipt_date),
        notes = v_notes
    where id = p_goods_receipt_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'update_goods_receipt_details', 'goods_receipt', p_goods_receipt_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_receipt_date', v_row.receipt_date, 'new_receipt_date', p_receipt_date,
            'old_notes', v_row.notes, 'new_notes', v_notes
        )
    );
end
$$;

grant execute on function public.update_goods_receipt_details(uuid, date, text) to authenticated;

-- ---------------------------------------------------------------------------
-- 6. Improve the owner PO correction audit to include notes.
-- ---------------------------------------------------------------------------
create or replace function public.owner_update_purchase_order(
    p_purchase_order_id uuid,
    p_order_date date,
    p_expected_date date default null,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_row public.purchase_orders;
    v_notes text := nullif(btrim(coalesce(p_notes, '')), '');
begin
    if not public.is_owner() then
        raise exception 'Only the owner can correct purchase orders';
    end if;

    select * into v_row from public.purchase_orders where id = p_purchase_order_id for update;
    if not found then
        raise exception 'Purchase order not found';
    end if;

    update public.purchase_orders
    set order_date = coalesce(p_order_date, order_date),
        expected_date = p_expected_date,
        notes = v_notes,
        updated_at = now()
    where id = p_purchase_order_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_correct_purchase_order', 'purchase_order', p_purchase_order_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_order_date', v_row.order_date, 'new_order_date', p_order_date,
            'old_expected_date', v_row.expected_date, 'new_expected_date', p_expected_date,
            'old_notes', v_row.notes, 'new_notes', v_notes
        )
    );
end
$$;

grant execute on function public.owner_update_purchase_order(uuid, date, date, text) to authenticated;

-- ---------------------------------------------------------------------------
-- 7. Recipe detail updates for owners and active recipe-grant holders.
--    Replaces ingredients atomically because recipe_ingredients is read-only
--    through PostgREST RLS; the security-definer RPC owns the fan-out.
-- ---------------------------------------------------------------------------
create or replace function public.update_recipe_details(
    p_recipe_id uuid,
    p_description text,
    p_output_item_id uuid,
    p_output_quantity numeric,
    p_ingredients jsonb
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_recipe public.recipes;
    v_kind text;
    v_line record;
    v_sort integer := 0;
    v_item_ids uuid[] := array[]::uuid[];
    v_removed record;
begin
    select * into v_recipe from public.recipes where id = p_recipe_id for update;
    if not found then
        raise exception 'Recipe not found';
    end if;

    if not (
        public.is_owner()
        or public.has_record_edit_permission(v_recipe.factory_id, 'recipe')
    ) then
        raise exception 'You do not have permission to edit this recipe';
    end if;

    if p_output_item_id is null or coalesce(p_output_quantity, 0) <= 0 then
        raise exception 'Choose an output product and a positive standard output quantity';
    end if;

    select i.kind into v_kind from public.items i where i.id = p_output_item_id and i.is_active;
    if coalesce(v_kind, '') <> 'finished_product' then
        raise exception 'recipe output must be an active finished product';
    end if;

    if p_ingredients is null or pg_catalog.jsonb_array_length(p_ingredients) = 0 then
        raise exception 'a recipe needs at least one ingredient';
    end if;

    -- Validate every submitted line before writing anything, and collect the
    -- item ids so we can safely reconcile rows that were removed.
    for v_line in
        select x.item_id, x.quantity
        from pg_catalog.jsonb_to_recordset(p_ingredients)
            as x(item_id uuid, quantity numeric, is_optional boolean)
    loop
        if v_line.item_id is null then
            raise exception 'each ingredient needs an item';
        end if;
        if v_line.item_id = any(v_item_ids) then
            raise exception 'each ingredient can only appear once';
        end if;
        select i.kind into v_kind from public.items i where i.id = v_line.item_id and i.is_active;
        if coalesce(v_kind, '') <> 'raw_material' then
            raise exception 'recipe ingredients must be active raw materials';
        end if;
        if coalesce(v_line.quantity, 0) <= 0 then
            raise exception 'ingredient quantity must be positive';
        end if;
        v_item_ids := array_append(v_item_ids, v_line.item_id);
    end loop;

    -- Refuse to drop an ingredient that is referenced by an existing production
    -- batch (the FK is on delete restrict), with a clear message instead of a
    -- raw constraint error.
    for v_removed in
        select ri.id
        from public.recipe_ingredients ri
        where ri.recipe_id = p_recipe_id
          and not (ri.item_id = any(v_item_ids))
    loop
        if exists (
            select 1
            from public.production_consumptions pc
            where pc.recipe_ingredient_id = v_removed.id
        ) then
            raise exception 'cannot remove an ingredient already used by a production batch; deactivate this recipe and create a new version instead';
        end if;
    end loop;

    update public.recipes
    set description = nullif(btrim(coalesce(p_description, '')), ''),
        output_item_id = p_output_item_id,
        output_quantity = p_output_quantity
    where id = p_recipe_id;

    -- Upsert rather than delete-and-reinsert so existing ingredient rows (and
    -- their production history references) survive when the item stays.
    for v_line in
        select x.item_id, x.quantity, coalesce(x.is_optional, false) as is_optional
        from pg_catalog.jsonb_to_recordset(p_ingredients)
            as x(item_id uuid, quantity numeric, is_optional boolean)
    loop
        v_sort := v_sort + 1;
        insert into public.recipe_ingredients
            (recipe_id, factory_id, item_id, quantity, is_optional, sort_order)
        values
            (p_recipe_id, v_recipe.factory_id, v_line.item_id, v_line.quantity,
             v_line.is_optional, v_sort)
        on conflict (recipe_id, item_id) do update
        set quantity = excluded.quantity,
            is_optional = excluded.is_optional,
            sort_order = excluded.sort_order;
    end loop;

    delete from public.recipe_ingredients ri
    where ri.recipe_id = p_recipe_id
      and not (ri.item_id = any(v_item_ids));

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'update_recipe_details', 'recipe', p_recipe_id::text,
        v_recipe.factory_id,
        jsonb_build_object(
            'old_description', v_recipe.description,
            'new_description', nullif(btrim(coalesce(p_description, '')), ''),
            'old_output_item_id', v_recipe.output_item_id,
            'new_output_item_id', p_output_item_id,
            'old_output_quantity', v_recipe.output_quantity,
            'new_output_quantity', p_output_quantity,
            'ingredient_count', pg_catalog.jsonb_array_length(p_ingredients)
        )
    );
end
$$;

grant execute on function public.update_recipe_details(uuid, text, uuid, numeric, jsonb) to authenticated;

notify pgrst, 'reload schema';
