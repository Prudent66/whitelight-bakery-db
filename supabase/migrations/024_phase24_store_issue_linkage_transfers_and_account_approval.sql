-- ---------------------------------------------------------------------------
-- Migration 024: link store Issue / stock out movements to production issue
-- approval, restrict inter-factory Transfers to the owner/store keeper (with
-- an explicit per-user module-grant override), and make approved staff able to
-- sign in immediately.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Requires 023. Run this file after 023 in the
-- Supabase SQL editor ("Run without RLS").
-- ---------------------------------------------------------------------------
-- Key rules enforced here:
--   * A raw-material `issue` posted through post_stock_movement deducts the
--     store balance immediately and creates the same pending_approval receipt
--     that the Production -> Raw Materials form creates.
--   * `stock_deducted` records whether store stock was already reduced, so
--     approval never double-deducts. Rejecting an already-deducted issue
--     restores that exact whole quantity to the store warehouse.
--   * Production approval credits the exact whole-unit issue quantity to
--     production_material_balances, which remains separate from store stock.
--   * Transfers creation is limited to the owner/store keeper unless the
--     owner explicitly granted the stock module to that user.
--   * Approving an account updates its profile flags and GoTrue's confirmed
--     email/ban state in one transaction, and profile approval triggers keep
--     email confirmation in sync for any other approval path too.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- 1. Production material issue: remember whether store stock is already out.
-- ---------------------------------------------------------------------------
alter table public.production_material_issues
    add column if not exists stock_deducted boolean not null default false;
alter table public.production_material_issues
    add column if not exists unit_cost numeric(14,4) not null default 0 check (unit_cost >= 0);

comment on column public.production_material_issues.stock_deducted is
    'True when the store warehouse balance has already been reduced for this issue. Stock movement issues start true; approval then only credits production.';
comment on column public.production_material_issues.unit_cost is
    'Base-unit cost captured when the issue is created or when approval deducts store stock.';

-- Existing approved issues already had store stock deducted at approval time.
update public.production_material_issues mi
set stock_deducted = true,
    unit_cost = coalesce(
        (
            select pl.unit_cost
            from public.production_material_ledger pl
            where pl.reference_type = 'production_material_issue'
              and pl.reference_id = mi.id
              and pl.movement_type = 'issued'
            order by pl.created_at desc
            limit 1
        ),
        mi.unit_cost
    )
where mi.status = 'approved';

-- ---------------------------------------------------------------------------
-- 2. Approval / rejection now respect stock_deducted.
-- ---------------------------------------------------------------------------
create or replace function public.approve_raw_material_issue(p_issue_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_issue public.production_material_issues%rowtype;
    v_item public.items%rowtype;
    v_available numeric(14,3);
    v_unit_cost numeric(14,4);
    v_existing numeric(14,3);
    v_new_balance numeric(14,3);
begin
    select * into v_issue
    from public.production_material_issues
    where id = p_issue_id
    for update;
    if not found then
        raise exception 'Production material issue not found';
    end if;
    if not public.can_approve_production_materials(v_issue.factory_id) then
        raise exception 'Only the production supervisor or owner can approve this issue';
    end if;
    if v_issue.status <> 'pending_approval' then
        raise exception 'Only pending issues can be approved';
    end if;

    select * into v_item from public.items where id = v_issue.item_id;
    if not found then
        raise exception 'Issue item not found';
    end if;

    if v_issue.stock_deducted then
        -- A Stock/Ledger Issue / stock out already reduced the store balance.
        -- Only credit the production raw-material balance here.
        v_unit_cost := coalesce(v_issue.unit_cost, 0);
    else
        -- Production -> Raw Materials form pending issues still move the stock
        -- out of the store at approval time.
        select coalesce(b.quantity, 0), coalesce(b.weighted_avg_cost, 0)
        into v_available, v_unit_cost
        from public.inventory_balances b
        where b.warehouse_id = v_issue.warehouse_id
          and b.item_id = v_issue.item_id
        for update;

        if coalesce(v_available, 0) < v_issue.quantity then
            raise exception 'Insufficient store stock to approve this issue';
        end if;
        v_unit_cost := coalesce(v_unit_cost, 0);

        perform public.apply_stock_movement(
            v_issue.factory_id, v_issue.warehouse_id, v_issue.item_id,
            'issue', -v_issue.quantity, v_unit_cost,
            'production_material_issue', v_issue.id,
            'Approved production material issue ' || v_issue.issue_number
        );
    end if;

    select coalesce(b.quantity, 0) into v_existing
    from public.production_material_balances b
    where b.factory_id = v_issue.factory_id
      and b.item_id = v_issue.item_id
    for update;

    v_new_balance := coalesce(v_existing, 0) + v_issue.quantity;

    insert into public.production_material_balances as b
        (factory_id, item_id, quantity, weighted_avg_cost)
    values
        (v_issue.factory_id, v_issue.item_id, v_issue.quantity, coalesce(v_unit_cost, 0))
    on conflict (factory_id, item_id) do update
    set quantity = b.quantity + excluded.quantity,
        weighted_avg_cost = case
            when b.quantity + excluded.quantity > 0
            then (b.quantity * b.weighted_avg_cost + excluded.quantity * excluded.weighted_avg_cost)
                / (b.quantity + excluded.quantity)
            else 0
        end,
        updated_at = now();

    insert into public.production_material_ledger
        (factory_id, item_id, movement_type, quantity_change, unit_cost,
         balance_after, reference_type, reference_id, notes, created_by)
    values
        (v_issue.factory_id, v_issue.item_id, 'issued', v_issue.quantity,
         coalesce(v_unit_cost, 0), v_new_balance, 'production_material_issue',
         v_issue.id, 'Approved production material issue ' || v_issue.issue_number,
         auth.uid());

    update public.production_material_issues
    set status = 'approved',
        approved_by = auth.uid(),
        approved_at = now(),
        stock_deducted = true,
        unit_cost = coalesce(v_unit_cost, 0),
        updated_at = now()
    where id = v_issue.id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'approve_raw_material_issue', 'production_material_issue',
        v_issue.id::text, v_issue.factory_id,
        jsonb_build_object(
            'issue_number', v_issue.issue_number,
            'quantity', v_issue.quantity,
            'stock_already_deducted', v_issue.stock_deducted
        )
    );

    return v_issue.issue_number;
end
$$;

create or replace function public.reject_raw_material_issue(
    p_issue_id uuid,
    p_reason text default null
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_issue public.production_material_issues%rowtype;
    v_restored boolean := false;
begin
    select * into v_issue
    from public.production_material_issues
    where id = p_issue_id
    for update;
    if not found then
        raise exception 'Production material issue not found';
    end if;
    if not public.can_approve_production_materials(v_issue.factory_id) then
        raise exception 'Only the production supervisor or owner can reject this issue';
    end if;
    if v_issue.status <> 'pending_approval' then
        raise exception 'Only pending issues can be rejected';
    end if;

    if v_issue.stock_deducted then
        -- The Store/Ledger Issue / stock out reduced the store balance before
        -- approval. Rejection returns that exact whole quantity to the store.
        perform public.apply_stock_movement(
            v_issue.factory_id, v_issue.warehouse_id, v_issue.item_id,
            'adjustment', v_issue.quantity, coalesce(v_issue.unit_cost, 0),
            'production_material_issue_reversal', v_issue.id,
            'Rejected production material issue ' || v_issue.issue_number
        );
        v_restored := true;
    end if;

    update public.production_material_issues
    set status = 'rejected',
        rejected_by = auth.uid(),
        rejected_at = now(),
        rejection_reason = nullif(btrim(coalesce(p_reason, '')), ''),
        stock_deducted = false,
        updated_at = now()
    where id = v_issue.id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'reject_raw_material_issue', 'production_material_issue',
        v_issue.id::text, v_issue.factory_id,
        jsonb_build_object(
            'issue_number', v_issue.issue_number,
            'reason', p_reason,
            'store_stock_restored', v_restored,
            'quantity', v_issue.quantity
        )
    );

    return v_issue.issue_number;
end
$$;

-- ---------------------------------------------------------------------------
-- 3. Stock/Ledger Issue / stock out creates the pending production issue.
-- ---------------------------------------------------------------------------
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
declare
    v_item public.items%rowtype;
    v_store_cost numeric(14,4) := 0;
    v_issue_cost numeric(14,4) := 0;
    v_issue_id uuid;
    v_issue_number text;
    v_quantity numeric(14,3);
    v_ledger_id uuid;
begin
    if not public.can_manage_stock(p_factory_id) then
        raise exception 'not allowed to post stock in this factory';
    end if;
    if p_movement_type in ('transfer_out', 'transfer_in')
       and p_reference_type = 'inter_factory_transfer' then
        raise exception 'inter-factory transfers must be posted through their own RPCs';
    end if;

    select * into v_item from public.items where id = p_item_id;
    if not found then
        raise exception 'item not found';
    end if;

    if p_movement_type = 'issue' and v_item.kind = 'raw_material' then
        if not public.can_issue_production_materials(p_factory_id) then
            raise exception 'Only the owner or store keeper can issue raw materials to production';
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

        v_issue_number := 'PR-ISS-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
            pg_catalog.lpad(pg_catalog.nextval('public.production_issue_seq')::text, 6, '0');

        -- Create the shared pending receipt before the stock movement so the
        -- stock ledger can reference this exact issue.
        insert into public.production_material_issues
            (factory_id, issue_number, item_id, warehouse_id, quantity, issue_date,
             status, notes, issued_by, stock_deducted, unit_cost)
        values
            (p_factory_id, v_issue_number, p_item_id, p_warehouse_id,
             v_quantity, current_date, 'pending_approval', p_notes, auth.uid(),
             true, v_issue_cost)
        returning id into v_issue_id;

        v_ledger_id := public.apply_stock_movement(
            p_factory_id, p_warehouse_id, p_item_id,
            'issue', -v_quantity, v_issue_cost,
            'production_material_issue', v_issue_id, p_notes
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
        p_quantity_change, p_unit_cost, p_reference_type, p_reference_id, p_notes
    );
end
$$;

-- ---------------------------------------------------------------------------
-- 4. Transfers creation is restricted to Owner and Store Keeper, unless the
--    owner explicitly grants the stock module to the user (022 semantics).
-- ---------------------------------------------------------------------------
create or replace function public.can_manage_transfers(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or (
        public.module_allowed('stock')
        and exists (
            select 1
            from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and (p.factory_id is null or p.factory_id = p_factory_id)
              and (
                  p.role = 'store_keeper'
                  or exists (
                      select 1
                      from public.user_module_restrictions r
                      where r.user_id = auth.uid()
                        and not r.is_blocked
                        and (r.module = 'all' or r.module = 'stock')
                  )
              )
        )
    )
$$;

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
    if not public.can_manage_transfers(v_source_factory) then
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

drop policy if exists "transfers_create_source_scoped" on public.inter_factory_transfers;
create policy "transfers_create_source_scoped" on public.inter_factory_transfers
for insert to authenticated
with check (
    public.can_manage_transfers(source_factory_id)
    and status = 'pending'
    and created_by = auth.uid()
);

-- ---------------------------------------------------------------------------
-- 5. Approval must make the account able to sign in immediately.
-- ---------------------------------------------------------------------------

-- Keep the registration trigger confirming the GoTrue email while the profile
-- itself still waits for owner approval.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.profiles
        (id, full_name, role, factory_id, is_approved, is_active)
    values (
        new.id,
        nullif(new.raw_user_meta_data ->> 'full_name', ''),
        'store_keeper',
        null,
        false,
        false
    )
    on conflict (id) do nothing;

    update auth.users
    set email_confirmed_at = coalesce(email_confirmed_at, now())
    where id = new.id
      and email_confirmed_at is null;

    return new;
end
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
after insert on auth.users
for each row execute function public.handle_new_user();

-- Repair already-existing pending accounts stuck behind an unconfirmed email.
update auth.users u
set email_confirmed_at = coalesce(u.email_confirmed_at, now())
where u.email_confirmed_at is null
  and exists (select 1 from public.profiles p where p.id = u.id);

-- An approved/active profile is the only gate. Clear any GoTrue ban that would
-- otherwise block sign-in for an approved staff account.
update auth.users u
set banned_until = null
where u.banned_until is not null
  and exists (
      select 1 from public.profiles p
      where p.id = u.id
        and p.is_approved
        and p.is_active
        and not p.is_removed
  );

-- Defense in depth: any path that approves/activates a profile (this RPC, a
-- restore, or a manual table edit) confirms the email and clears a ban.
create or replace function public.confirm_email_on_profile_approval()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    if new.is_approved and new.is_active and not coalesce(new.is_removed, false) then
        update auth.users u
        set email_confirmed_at = coalesce(u.email_confirmed_at, now()),
            banned_until = null,
            updated_at = now()
        where u.id = new.id
          and (u.email_confirmed_at is null or u.banned_until is not null);
    end if;
    return new;
end
$$;

drop trigger if exists profiles_confirm_email_on_approval on public.profiles;
create trigger profiles_confirm_email_on_approval
after insert or update of is_approved, is_active, is_removed on public.profiles
for each row execute function public.confirm_email_on_profile_approval();

create or replace function public.approve_user_account(
    p_user_id uuid,
    p_role text,
    p_factory_id uuid default null,
    p_full_name text default null
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_role public.user_role;
    v_factory_id uuid;
    v_profile public.profiles%rowtype;
    v_full_name text;
begin
    if not public.is_owner() then
        raise exception 'only the owner can approve accounts or assign roles';
    end if;

    if p_user_id is null or p_role is null then
        raise exception 'a user and role are required';
    end if;
    if p_role <> all (array[
        'owner', 'factory_manager', 'production_supervisor',
        'store_keeper', 'sales_delivery_officer', 'accounts_payroll_officer'
    ]) then
        raise exception 'invalid role %', p_role;
    end if;
    v_role := p_role::public.user_role;

    if not exists (select 1 from auth.users u where u.id = p_user_id) then
        raise exception 'user account not found';
    end if;

    select pr.* into v_profile
    from public.profiles pr
    where pr.id = p_user_id
    for update;
    if not found then
        -- Repair an auth user whose registration profile trigger never ran.
        insert into public.profiles
            (id, full_name, role, factory_id, is_approved, is_active, is_removed)
        values
            (p_user_id, nullif(btrim(p_full_name), ''), 'store_keeper', null, false, false, false)
        on conflict (id) do nothing;
        select pr.* into v_profile
        from public.profiles pr
        where pr.id = p_user_id
        for update;
        if not found then
            raise exception 'staff profile not found';
        end if;
    end if;

    -- Owner sees every factory and must not be pinned to one.
    if v_role = 'owner' then
        if p_factory_id is not null then
            raise exception 'owner accounts must not be assigned a factory';
        end if;
        v_factory_id := null;
    elsif p_factory_id is null then
        -- Explicit "All factories" assignment for an approved staff account.
        v_factory_id := null;
    else
        -- Factory rules come from public.factories, so newly added factories work.
        if not exists (
            select 1 from public.factories f
            where f.id = p_factory_id and f.is_active
        ) then
            raise exception 'an active factory from public.factories is required for this role';
        end if;
        v_factory_id := p_factory_id;
    end if;

    v_full_name := coalesce(nullif(btrim(p_full_name), ''), v_profile.full_name);

    update public.profiles pr
    set role = v_role,
        factory_id = v_factory_id,
        full_name = v_full_name,
        is_approved = true,
        is_active = true,
        is_removed = false,
        approved_at = now(),
        approved_by = auth.uid(),
        updated_at = now()
    where pr.id = p_user_id;

    -- Approval is the only gate: confirm the GoTrue email and clear any ban in
    -- the same transaction so the staff member can sign in immediately.
    update auth.users u
    set email_confirmed_at = coalesce(u.email_confirmed_at, now()),
        banned_until = null,
        updated_at = now()
    where u.id = p_user_id;

    -- remove_user_from_app() blocks the synthetic 'all' module. Restoring or
    -- re-approving must lift that block or module_allowed() stays false.
    delete from public.user_module_restrictions
    where user_id = p_user_id and module = 'all';

    insert into public.audit_logs
        (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(),
        'approve_user_account',
        'profile',
        p_user_id::text,
        v_factory_id,
        pg_catalog.jsonb_build_object(
            'role', p_role,
            'factory_id', v_factory_id,
            'all_factories', v_role <> 'owner' and v_factory_id is null,
            'full_name', v_full_name,
            'restored', v_profile.is_removed,
            'email_confirmed', true
        )
    );
end
$$;

-- ---------------------------------------------------------------------------
-- 6. Strict grants and PostgREST schema reload.
-- ---------------------------------------------------------------------------
grant execute on function public.can_manage_transfers(uuid) to authenticated;
grant execute on function public.create_inter_factory_transfer(uuid, numeric, uuid, uuid, text) to authenticated;
grant execute on function public.post_stock_movement(uuid, uuid, uuid, text, numeric, numeric, text, uuid, text) to authenticated;
grant execute on function public.approve_raw_material_issue(uuid) to authenticated;
grant execute on function public.reject_raw_material_issue(uuid, text) to authenticated;
grant execute on function public.approve_user_account(uuid, text, uuid, text) to authenticated;

revoke all on function public.can_manage_transfers(uuid) from public, anon;
revoke all on function public.create_inter_factory_transfer(uuid, numeric, uuid, uuid, text) from public, anon;
revoke all on function public.post_stock_movement(uuid, uuid, uuid, text, numeric, numeric, text, uuid, text) from public, anon;
revoke all on function public.approve_raw_material_issue(uuid) from public, anon;
revoke all on function public.reject_raw_material_issue(uuid, text) from public, anon;
revoke all on function public.approve_user_account(uuid, text, uuid, text) from public, anon;
revoke all on function public.confirm_email_on_profile_approval() from public, anon, authenticated;
revoke all on function public.handle_new_user() from public, anon, authenticated;

notify pgrst, 'reload schema';
