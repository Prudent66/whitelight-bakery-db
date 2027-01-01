-- ---------------------------------------------------------------------------
-- Migration 030: scoped factory-manager full operational access + true actor
-- attribution for Store Keeper / Production Supervisor / Sales Manager flows.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Requires 029. Run after 029 in the Supabase SQL
-- editor ("Run without RLS").
--
-- Rules enforced here:
--   * A factory_manager may operate across Store Keeper, Production Supervisor
--     and Sales Manager workflows, but ONLY for the factory assigned on their
--     active, approved, non-removed profile (`profiles.factory_id` is required;
--     NULL never means all factories for a factory_manager).
--   * Owner-only and cross-factory controls (factory administration, user
--     management, transfer approvals, owner corrections) remain owner-only.
--   * Receipt actor names and roles are stored on the receipt rows from the
--     real auth.uid() profile, so a Factory Manager or Owner acting on another
--     role's dashboard is never mislabelled as that role.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- 1. Actor attribution columns + backfill
-- ---------------------------------------------------------------------------
alter table public.production_material_issues
    add column if not exists issued_by_name text;
alter table public.production_material_issues
    add column if not exists issued_by_role text;
alter table public.production_material_issues
    add column if not exists approved_by_name text;
alter table public.production_material_issues
    add column if not exists approved_by_role text;
alter table public.production_material_issues
    add column if not exists rejected_by_name text;
alter table public.production_material_issues
    add column if not exists rejected_by_role text;

alter table public.production_to_sales_issues
    add column if not exists issued_by_role text;
alter table public.production_to_sales_issues
    add column if not exists approved_by_role text;

alter table public.stock_ledger
    add column if not exists created_by_name text;
alter table public.stock_ledger
    add column if not exists created_by_role text;

comment on column public.production_material_issues.issued_by_role is
    'Actual profile role (public.profiles.role) of the authenticated issuer, e.g. factory_manager or store_keeper.';
comment on column public.production_material_issues.approved_by_role is
    'Actual profile role (public.profiles.role) of the authenticated approver.';
comment on column public.production_material_issues.rejected_by_role is
    'Actual profile role (public.profiles.role) of the authenticated rejecter.';
comment on column public.production_to_sales_issues.issued_by_role is
    'Actual profile role (public.profiles.role) of the authenticated issuer.';
comment on column public.production_to_sales_issues.approved_by_role is
    'Actual profile role (public.profiles.role) of the authenticated approver.';

-- Backfill actor attribution for existing receipts from the real profiles.
update public.production_material_issues mi
set issued_by_name = coalesce(nullif(btrim(p.full_name), ''), mi.issued_by_name),
    issued_by_role = coalesce(mi.issued_by_role, p.role::text)
from public.profiles p
where p.id = mi.issued_by;

update public.production_material_issues mi
set approved_by_name = coalesce(nullif(btrim(p.full_name), ''), mi.approved_by_name),
    approved_by_role = coalesce(mi.approved_by_role, p.role::text)
from public.profiles p
where p.id = mi.approved_by;

update public.production_material_issues mi
set rejected_by_name = coalesce(nullif(btrim(p.full_name), ''), mi.rejected_by_name),
    rejected_by_role = coalesce(mi.rejected_by_role, p.role::text)
from public.profiles p
where p.id = mi.rejected_by;

update public.production_to_sales_issues si
set issued_by_name = coalesce(nullif(btrim(p.full_name), ''), si.issued_by_name),
    issued_by_role = coalesce(si.issued_by_role, p.role::text)
from public.profiles p
where p.id = si.issued_by;

update public.production_to_sales_issues si
set approved_by_name = coalesce(nullif(btrim(p.full_name), ''), si.approved_by_name),
    approved_by_role = coalesce(si.approved_by_role, p.role::text)
from public.profiles p
where p.id = si.approved_by;

-- stock_ledger is append-only via stock_ledger_immutable; temporarily disable
-- that guard only for this one-time actor backfill and always restore it.
do $$
begin
    alter table public.stock_ledger disable trigger stock_ledger_immutable;
    update public.stock_ledger sl
    set created_by_name = coalesce(nullif(btrim(p.full_name), ''), sl.created_by_name),
        created_by_role = coalesce(sl.created_by_role, p.role::text)
    from public.profiles p
    where p.id = sl.created_by;
    alter table public.stock_ledger enable trigger stock_ledger_immutable;
exception
    when others then
        begin
            alter table public.stock_ledger enable trigger stock_ledger_immutable;
        exception
            when others then null;
        end;
        raise;
end
$$;

-- Triggers guarantee actor columns always follow the profile row, including
-- when an Owner or Factory Manager performs another role's action.
create or replace function public.set_production_material_issue_actors()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_name text;
    v_role text;
    v_old_issued_by uuid;
    v_old_approved_by uuid;
    v_old_rejected_by uuid;
begin
    if tg_op = 'UPDATE' then
        v_old_issued_by := old.issued_by;
        v_old_approved_by := old.approved_by;
        v_old_rejected_by := old.rejected_by;
    end if;

    if new.issued_by is not null and (
        tg_op = 'INSERT'
        or new.issued_by is distinct from v_old_issued_by
        or new.issued_by_name is null
        or new.issued_by_role is null
    ) then
        select nullif(btrim(p.full_name), ''), p.role::text
        into v_name, v_role
        from public.profiles p
        where p.id = new.issued_by;
        if found then
            new.issued_by_name := coalesce(v_name, new.issued_by_name);
            new.issued_by_role := v_role;
        end if;
    end if;

    if new.approved_by is not null and (
        tg_op = 'INSERT'
        or new.approved_by is distinct from v_old_approved_by
        or new.approved_by_name is null
        or new.approved_by_role is null
    ) then
        select nullif(btrim(p.full_name), ''), p.role::text
        into v_name, v_role
        from public.profiles p
        where p.id = new.approved_by;
        if found then
            new.approved_by_name := coalesce(v_name, new.approved_by_name);
            new.approved_by_role := v_role;
        end if;
    end if;

    if new.rejected_by is not null and (
        tg_op = 'INSERT'
        or new.rejected_by is distinct from v_old_rejected_by
        or new.rejected_by_name is null
        or new.rejected_by_role is null
    ) then
        select nullif(btrim(p.full_name), ''), p.role::text
        into v_name, v_role
        from public.profiles p
        where p.id = new.rejected_by;
        if found then
            new.rejected_by_name := coalesce(v_name, new.rejected_by_name);
            new.rejected_by_role := v_role;
        end if;
    end if;

    return new;
end
$$;

drop trigger if exists production_material_issues_set_actors
    on public.production_material_issues;
create trigger production_material_issues_set_actors
before insert or update on public.production_material_issues
for each row execute function public.set_production_material_issue_actors();

create or replace function public.set_production_to_sales_issue_actors()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_name text;
    v_role text;
    v_old_issued_by uuid;
    v_old_approved_by uuid;
begin
    if tg_op = 'UPDATE' then
        v_old_issued_by := old.issued_by;
        v_old_approved_by := old.approved_by;
    end if;

    if new.issued_by is not null and (
        tg_op = 'INSERT'
        or new.issued_by is distinct from v_old_issued_by
        or new.issued_by_name is null
        or new.issued_by_role is null
    ) then
        select nullif(btrim(p.full_name), ''), p.role::text
        into v_name, v_role
        from public.profiles p
        where p.id = new.issued_by;
        if found then
            new.issued_by_name := coalesce(v_name, new.issued_by_name);
            new.issued_by_role := v_role;
        end if;
    end if;

    if new.approved_by is not null and (
        tg_op = 'INSERT'
        or new.approved_by is distinct from v_old_approved_by
        or new.approved_by_name is null
        or new.approved_by_role is null
    ) then
        select nullif(btrim(p.full_name), ''), p.role::text
        into v_name, v_role
        from public.profiles p
        where p.id = new.approved_by;
        if found then
            new.approved_by_name := coalesce(v_name, new.approved_by_name);
            new.approved_by_role := v_role;
        end if;
    end if;

    return new;
end
$$;

drop trigger if exists production_to_sales_issues_set_actors
    on public.production_to_sales_issues;
create trigger production_to_sales_issues_set_actors
before insert or update on public.production_to_sales_issues
for each row execute function public.set_production_to_sales_issue_actors();

create or replace function public.set_stock_ledger_actor()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_name text;
    v_role text;
begin
    if new.created_by is not null then
        select nullif(btrim(p.full_name), ''), p.role::text
        into v_name, v_role
        from public.profiles p
        where p.id = new.created_by;
        if found then
            new.created_by_name := coalesce(v_name, new.created_by_name);
            new.created_by_role := v_role;
        end if;
    end if;
    return new;
end
$$;

drop trigger if exists stock_ledger_set_actor on public.stock_ledger;
create trigger stock_ledger_set_actor
before insert on public.stock_ledger
for each row execute function public.set_stock_ledger_actor();

-- ---------------------------------------------------------------------------
-- 2. Strict factory-manager scope + refreshed permission helpers
-- ---------------------------------------------------------------------------
create or replace function public.is_active_factory_manager(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        p_factory_id is not null
        and exists (
            select 1
            from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'factory_manager'
              and p.factory_id is not null
              and p.factory_id = p_factory_id
        )
$$;

create or replace function public.can_access_factory(p_factory_id uuid)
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
                  and p.is_approved
                  and not p.is_removed
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.can_manage_staff(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or public.is_active_factory_manager(p_factory_id)
$$;

create or replace function public.can_manage_payroll(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid()
          and p.is_active
          and p.is_approved
          and not p.is_removed
          and p.role = 'accounts_payroll_officer'
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_stock(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'store_keeper'
              and (p.factory_id is null or p.factory_id = p_factory_id)
        )
$$;

create or replace function public.can_create_purchase_order(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'store_keeper'
              and (p.factory_id is null or p.factory_id = p_factory_id)
        )
$$;

create or replace function public.can_manage_purchasing(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or public.is_active_factory_manager(p_factory_id)
$$;

create or replace function public.can_post_goods_receipt(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'store_keeper'
              and (p.factory_id is null or p.factory_id = p_factory_id)
        )
$$;

create or replace function public.can_manage_supplier_payments(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid()
          and p.is_active
          and p.is_approved
          and not p.is_removed
          and p.role = 'accounts_payroll_officer'
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_sales(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or public.is_active_factory_manager(p_factory_id)
$$;

create or replace function public.can_create_sales_order(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'sales_delivery_officer'
              and (p.factory_id is null or p.factory_id = p_factory_id)
        )
$$;

create or replace function public.can_record_sales_payment(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role in ('accounts_payroll_officer', 'sales_delivery_officer')
              and (p.factory_id is null or p.factory_id = p_factory_id)
        )
$$;

create or replace function public.can_manage_production(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'production_supervisor'
              and (p.factory_id is null or p.factory_id = p_factory_id)
        )
$$;

create or replace function public.can_manage_customers(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'sales_delivery_officer'
              and (p.factory_id is null or p.factory_id = p_factory_id)
        )
$$;

create or replace function public.can_maintain_suppliers(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'store_keeper'
              and (p.factory_id is null or p.factory_id = p_factory_id)
        )
$$;

create or replace function public.can_issue_production_materials(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or (
            p_factory_id is not null
            and exists (
                select 1 from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.is_approved
                  and not p.is_removed
                  and p.role = 'store_keeper'
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.can_approve_production_materials(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.module_allowed('production')
        and (
            public.is_owner()
            or public.is_active_factory_manager(p_factory_id)
            or (
                p_factory_id is not null
                and exists (
                    select 1 from public.profiles p
                    where p.id = auth.uid()
                      and p.is_active
                      and p.is_approved
                      and not p.is_removed
                      and p.role = 'production_supervisor'
                      and p.factory_id = p_factory_id
                )
            )
        )
$$;

create or replace function public.can_issue_production_to_sales(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or (
            p_factory_id is not null
            and exists (
                select 1 from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.is_approved
                  and not p.is_removed
                  and p.role = 'production_supervisor'
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.can_approve_production_to_sales(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or public.is_active_factory_manager(p_factory_id)
        or (
            p_factory_id is not null
            and exists (
                select 1 from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.is_approved
                  and not p.is_removed
                  and p.role = 'sales_delivery_officer'
                  and p.factory_id = p_factory_id
            )
        )
$$;

-- Factory Managers must always be pinned to one active factory. They must
-- never be approved with factory_id = null ("All factories"), because every
-- Factory Manager access helper treats null as no access rather than wildcard.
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
        if v_role = 'factory_manager' then
            raise exception 'factory_manager accounts must be assigned to one active factory';
        end if;
        -- Explicit "All factories" assignment for approved non-FM staff.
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
-- 3. Read RPCs: include factory_manager and return real actor roles
-- ---------------------------------------------------------------------------
create or replace function public.production_material_balances(p_factory_id uuid default null)
returns table (
    item_id uuid,
    item_code text,
    item_name text,
    item_kind text,
    item_unit text,
    quantity numeric,
    weighted_avg_cost numeric,
    updated_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        i.id,
        i.code,
        i.name,
        i.kind,
        i.unit,
        b.quantity,
        b.weighted_avg_cost,
        b.updated_at
    from public.production_material_balances b
    join public.items i on i.id = b.item_id
    where public.can_access_factory(b.factory_id)
      and public.module_allowed('production')
      and (p_factory_id is null or b.factory_id = p_factory_id)
      and b.quantity > 0
      and (
          public.is_owner()
          or public.is_active_factory_manager(b.factory_id)
          or exists (
              select 1 from public.profiles p
              where p.id = auth.uid()
                and p.is_active
                and p.role = 'production_supervisor'
          )
      )
    order by i.code
$$;

drop function if exists public.production_material_issue_receipts(uuid);

create or replace function public.production_material_issue_receipts(p_factory_id uuid default null)
returns table (
    issue_id uuid,
    factory_id uuid,
    issue_number text,
    item_id uuid,
    item_code text,
    item_name text,
    item_unit text,
    warehouse_id uuid,
    quantity numeric,
    issue_date date,
    status text,
    notes text,
    issued_by uuid,
    issued_by_name text,
    issued_by_role text,
    issued_at timestamptz,
    approved_by uuid,
    approved_by_name text,
    approved_by_role text,
    approved_at timestamptz,
    rejected_by uuid,
    rejected_by_name text,
    rejected_by_role text,
    rejected_at timestamptz,
    rejection_reason text,
    created_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        mi.id,
        mi.factory_id,
        mi.issue_number,
        mi.item_id,
        i.code,
        i.name,
        i.unit,
        mi.warehouse_id,
        mi.quantity,
        mi.issue_date,
        mi.status,
        mi.notes,
        mi.issued_by,
        coalesce(nullif(btrim(mi.issued_by_name), ''), nullif(btrim(issuer.full_name), '')),
        coalesce(nullif(btrim(mi.issued_by_role), ''), issuer.role::text),
        mi.issued_at,
        mi.approved_by,
        coalesce(nullif(btrim(mi.approved_by_name), ''), nullif(btrim(approver.full_name), '')),
        coalesce(nullif(btrim(mi.approved_by_role), ''), approver.role::text),
        mi.approved_at,
        mi.rejected_by,
        coalesce(nullif(btrim(mi.rejected_by_name), ''), nullif(btrim(rejecter.full_name), '')),
        coalesce(nullif(btrim(mi.rejected_by_role), ''), rejecter.role::text),
        mi.rejected_at,
        mi.rejection_reason,
        mi.created_at
    from public.production_material_issues mi
    join public.items i on i.id = mi.item_id
    left join public.profiles issuer on issuer.id = mi.issued_by
    left join public.profiles approver on approver.id = mi.approved_by
    left join public.profiles rejecter on rejecter.id = mi.rejected_by
    where public.can_access_factory(mi.factory_id)
      and public.module_allowed('production')
      and (p_factory_id is null or mi.factory_id = p_factory_id)
    order by mi.created_at desc
$$;

create or replace function public.production_to_sales_balances(p_factory_id uuid default null)
returns table (
    item_id uuid,
    item_code text,
    item_name text,
    item_kind text,
    item_unit text,
    quantity numeric,
    updated_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        i.id,
        i.code,
        i.name,
        i.kind,
        i.unit,
        b.quantity,
        b.updated_at
    from public.production_to_sales_balances b
    join public.items i on i.id = b.item_id
    where public.can_access_factory(b.factory_id)
      and (p_factory_id is null or b.factory_id = p_factory_id)
      and b.quantity > 0
      and (
          public.is_owner()
          or public.is_sales_manager()
          or public.is_active_factory_manager(b.factory_id)
      )
    order by i.code
$$;

drop function if exists public.production_to_sales_issue_receipts(uuid);

create or replace function public.production_to_sales_issue_receipts(p_factory_id uuid default null)
returns table (
    issue_id uuid,
    factory_id uuid,
    issue_number text,
    item_id uuid,
    item_code text,
    item_name text,
    item_unit text,
    quantity numeric,
    unit text,
    issue_date date,
    sending_destination text,
    receiving_destination text,
    status text,
    notes text,
    issued_by uuid,
    issued_by_name text,
    issued_by_role text,
    issued_at timestamptz,
    approved_by uuid,
    approved_by_name text,
    approved_by_role text,
    approved_at timestamptz,
    created_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        si.id,
        si.factory_id,
        si.issue_number,
        si.item_id,
        i.code,
        i.name,
        coalesce(nullif(btrim(si.unit), ''), i.unit),
        si.quantity,
        coalesce(nullif(btrim(si.unit), ''), i.unit),
        si.issue_date,
        si.sending_destination,
        si.receiving_destination,
        si.status,
        si.notes,
        si.issued_by,
        coalesce(nullif(btrim(si.issued_by_name), ''), nullif(btrim(issuer.full_name), '')),
        coalesce(nullif(btrim(si.issued_by_role), ''), issuer.role::text),
        si.issued_at,
        si.approved_by,
        coalesce(nullif(btrim(si.approved_by_name), ''), nullif(btrim(approver.full_name), '')),
        coalesce(nullif(btrim(si.approved_by_role), ''), approver.role::text),
        si.approved_at,
        si.created_at
    from public.production_to_sales_issues si
    join public.items i on i.id = si.item_id
    left join public.profiles issuer on issuer.id = si.issued_by
    left join public.profiles approver on approver.id = si.approved_by
    where public.can_access_factory(si.factory_id)
      and (p_factory_id is null or si.factory_id = p_factory_id)
      and (
          public.is_owner()
          or public.is_sales_manager()
          or public.is_active_factory_manager(si.factory_id)
          or exists (
              select 1 from public.profiles p
              where p.id = auth.uid()
                and p.is_active
                and p.is_approved
                and not p.is_removed
                and p.role = 'production_supervisor'
                and p.factory_id = si.factory_id
          )
      )
    order by si.created_at desc
$$;

-- ---------------------------------------------------------------------------
-- 4. Transaction RPCs: helper updates + explicit actor attribution
-- ---------------------------------------------------------------------------
create or replace function public.issue_raw_material_to_production(
    p_factory_id uuid,
    p_warehouse_id uuid,
    p_item_id uuid,
    p_quantity numeric,
    p_issue_date date default current_date,
    p_notes text default null
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_item public.items%rowtype;
    v_available numeric(14,3);
    v_issue_id uuid;
    v_number text;
    v_actor_name text;
    v_actor_role text;
begin
    if not public.can_issue_production_materials(p_factory_id) then
        raise exception 'Only the owner, store keeper, or assigned factory manager can issue raw materials to production';
    end if;

    select * into v_item from public.items where id = p_item_id;
    if not found or v_item.kind <> 'raw_material' then
        raise exception 'Only raw materials can be issued to production';
    end if;

    if coalesce(p_quantity, 0) <= 0
       or p_quantity <> pg_catalog.trunc(p_quantity) then
        raise exception 'Issue quantity must be a whole positive number of physical units';
    end if;

    if not exists (
        select 1 from public.warehouses w
        where w.id = p_warehouse_id and w.factory_id = p_factory_id
    ) then
        raise exception 'Store warehouse must belong to this factory';
    end if;

    select coalesce(b.quantity, 0) into v_available
    from public.inventory_balances b
    where b.warehouse_id = p_warehouse_id and b.item_id = p_item_id
    for update;

    if coalesce(v_available, 0) < p_quantity then
        raise exception 'Insufficient store stock for this issue';
    end if;

    select nullif(btrim(p.full_name), ''), p.role::text
    into v_actor_name, v_actor_role
    from public.profiles p
    where p.id = auth.uid();

    v_number := 'PR-ISS-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
        pg_catalog.lpad(pg_catalog.nextval('public.production_issue_seq')::text, 6, '0');

    insert into public.production_material_issues
        (factory_id, issue_number, item_id, warehouse_id, quantity, issue_date,
         status, notes, issued_by, issued_by_name, issued_by_role)
    values
        (p_factory_id, v_number, p_item_id, p_warehouse_id, p_quantity,
         coalesce(p_issue_date, current_date), 'pending_approval', p_notes,
         auth.uid(), v_actor_name, v_actor_role)
    returning id into v_issue_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'issue_raw_material_to_production', 'production_material_issue',
        v_issue_id::text, p_factory_id,
        jsonb_build_object('issue_number', v_number, 'quantity', p_quantity)
    );

    return v_number;
end
$$;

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
    v_actor_name text;
    v_actor_role text;
begin
    select * into v_issue
    from public.production_material_issues
    where id = p_issue_id
    for update;
    if not found then
        raise exception 'Production material issue not found';
    end if;
    if not public.can_approve_production_materials(v_issue.factory_id) then
        raise exception 'Only the production supervisor, assigned factory manager, or owner can approve this issue';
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

    select nullif(btrim(p.full_name), ''), p.role::text
    into v_actor_name, v_actor_role
    from public.profiles p
    where p.id = auth.uid();

    update public.production_material_issues
    set status = 'approved',
        approved_by = auth.uid(),
        approved_by_name = v_actor_name,
        approved_by_role = v_actor_role,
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
    v_actor_name text;
    v_actor_role text;
begin
    select * into v_issue
    from public.production_material_issues
    where id = p_issue_id
    for update;
    if not found then
        raise exception 'Production material issue not found';
    end if;
    if not public.can_approve_production_materials(v_issue.factory_id) then
        raise exception 'Only the production supervisor, assigned factory manager, or owner can reject this issue';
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

    select nullif(btrim(p.full_name), ''), p.role::text
    into v_actor_name, v_actor_role
    from public.profiles p
    where p.id = auth.uid();

    update public.production_material_issues
    set status = 'rejected',
        rejected_by = auth.uid(),
        rejected_by_name = v_actor_name,
        rejected_by_role = v_actor_role,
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
    v_actor_name text;
    v_actor_role text;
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
             stock_deducted, unit_cost)
        values
            (p_factory_id, v_issue_number, p_item_id, p_warehouse_id,
             v_quantity, current_date, 'pending_approval', p_notes,
             auth.uid(), v_actor_name, v_actor_role, true, v_issue_cost)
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

create or replace function public.issue_production_output_to_sales(
    p_factory_id uuid,
    p_item_id uuid,
    p_quantity numeric,
    p_issue_date date default current_date,
    p_notes text default null
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_item public.items%rowtype;
    v_factory public.factories%rowtype;
    v_sender_name text;
    v_sender_role text;
    v_number text;
    v_issue_id uuid;
begin
    if not public.can_issue_production_to_sales(p_factory_id) then
        raise exception 'Only the production supervisor, assigned factory manager, or owner can send production output to sales';
    end if;

    select * into v_item from public.items where id = p_item_id;
    if not found then
        raise exception 'Output item not found';
    end if;
    if v_item.kind <> 'finished_product' then
        raise exception 'Only finished production output can be sent to sales';
    end if;

    if coalesce(p_quantity, 0) <= 0 then
        raise exception 'Output quantity must be positive';
    end if;

    select * into v_factory from public.factories where id = p_factory_id;
    if not found then
        raise exception 'Factory not found';
    end if;

    select nullif(btrim(p.full_name), ''), p.role::text
    into v_sender_name, v_sender_role
    from public.profiles p
    where p.id = auth.uid();

    v_number := 'SL-ISS-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
        pg_catalog.lpad(pg_catalog.nextval('public.production_to_sales_seq')::text, 6, '0');

    insert into public.production_to_sales_issues
        (factory_id, issue_number, item_id, quantity, unit, sending_destination,
         receiving_destination, issue_date, notes, status, issued_by,
         issued_by_name, issued_by_role)
    values
        (p_factory_id, v_number, p_item_id, p_quantity,
         coalesce(nullif(btrim(v_item.unit), ''), 'pcs'),
         'Production ' || v_factory.code,
         'Sales ' || v_factory.code,
         coalesce(p_issue_date, current_date),
         nullif(btrim(coalesce(p_notes, '')), ''),
         'pending', auth.uid(), v_sender_name, v_sender_role)
    returning id into v_issue_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'issue_production_output_to_sales', 'production_to_sales_issue',
        v_issue_id::text, p_factory_id,
        jsonb_build_object(
            'issue_number', v_number, 'item_id', p_item_id, 'quantity', p_quantity
        )
    );

    return v_number;
end
$$;

create or replace function public.approve_production_to_sales_issue(p_issue_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_issue public.production_to_sales_issues%rowtype;
    v_approver_name text;
    v_approver_role text;
    v_new_balance numeric(14,3);
begin
    select * into v_issue
    from public.production_to_sales_issues
    where id = p_issue_id
    for update;
    if not found then
        raise exception 'Production to sales issue not found';
    end if;
    if not public.can_approve_production_to_sales(v_issue.factory_id) then
        raise exception 'Only the sales manager, assigned factory manager, or owner can approve this issue';
    end if;
    if v_issue.status <> 'pending' then
        raise exception 'Only pending issues can be approved';
    end if;

    select nullif(btrim(p.full_name), ''), p.role::text
    into v_approver_name, v_approver_role
    from public.profiles p
    where p.id = auth.uid();

    insert into public.production_to_sales_balances as b
        (factory_id, item_id, quantity)
    values
        (v_issue.factory_id, v_issue.item_id, v_issue.quantity)
    on conflict (factory_id, item_id) do update
    set quantity = b.quantity + excluded.quantity,
        updated_at = now();

    select b.quantity into v_new_balance
    from public.production_to_sales_balances b
    where b.factory_id = v_issue.factory_id
      and b.item_id = v_issue.item_id;

    update public.production_to_sales_issues
    set status = 'approved',
        approved_by = auth.uid(),
        approved_by_name = v_approver_name,
        approved_by_role = v_approver_role,
        approved_at = now(),
        updated_at = now()
    where id = v_issue.id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'approve_production_to_sales_issue', 'production_to_sales_issue',
        v_issue.id::text, v_issue.factory_id,
        jsonb_build_object(
            'issue_number', v_issue.issue_number,
            'quantity', v_issue.quantity,
            'balance_after', v_new_balance
        )
    );

    return v_issue.issue_number;
end
$$;

-- ---------------------------------------------------------------------------
-- 5. RLS updates
-- ---------------------------------------------------------------------------
drop policy if exists "production_material_issues_select_scoped"
    on public.production_material_issues;
create policy "production_material_issues_select_scoped"
    on public.production_material_issues
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and not public.is_sales_manager()
);

drop policy if exists "production_material_balances_select_scoped"
    on public.production_material_balances;
create policy "production_material_balances_select_scoped"
    on public.production_material_balances
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and (
        public.is_owner()
        or public.is_active_factory_manager(factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.role = 'production_supervisor'
        )
    )
);

drop policy if exists "production_material_ledger_select_scoped"
    on public.production_material_ledger;
create policy "production_material_ledger_select_scoped"
    on public.production_material_ledger
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and (
        public.is_owner()
        or public.is_active_factory_manager(factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.role = 'production_supervisor'
        )
    )
);

drop policy if exists "production_to_sales_issues_select_scoped"
    on public.production_to_sales_issues;
create policy "production_to_sales_issues_select_scoped"
    on public.production_to_sales_issues
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and (
        public.is_owner()
        or public.is_sales_manager()
        or public.is_active_factory_manager(factory_id)
        or exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.is_approved
              and not p.is_removed
              and p.role = 'production_supervisor'
              and p.factory_id = production_to_sales_issues.factory_id
        )
    )
);

drop policy if exists "production_to_sales_balances_select_scoped"
    on public.production_to_sales_balances;
create policy "production_to_sales_balances_select_scoped"
    on public.production_to_sales_balances
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and (
        public.is_owner()
        or public.is_sales_manager()
        or public.is_active_factory_manager(factory_id)
    )
);

do $$
begin
    if to_regclass('public.recipes') is not null then
        execute 'drop policy if exists "recipes_edit_scoped" on public.recipes';
        execute $policy$
            create policy "recipes_edit_scoped" on public.recipes
            for update to authenticated
            using (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'recipe')
            )
            with check (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'recipe')
            )
        $policy$;
        execute 'drop policy if exists "recipes_delete_scoped" on public.recipes';
        execute $policy$
            create policy "recipes_delete_scoped" on public.recipes
            for delete to authenticated
            using (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'recipe')
            )
        $policy$;
    end if;

    if to_regclass('public.customers') is not null then
        execute 'drop policy if exists "customers_edit_scoped" on public.customers';
        execute $policy$
            create policy "customers_edit_scoped" on public.customers
            for update to authenticated
            using (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'customer')
            )
            with check (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'customer')
            )
        $policy$;
        execute 'drop policy if exists "customers_delete_scoped" on public.customers';
        execute $policy$
            create policy "customers_delete_scoped" on public.customers
            for delete to authenticated
            using (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'customer')
            )
        $policy$;
    end if;

    if to_regclass('public.suppliers') is not null then
        execute 'drop policy if exists "suppliers_edit_scoped" on public.suppliers';
        execute $policy$
            create policy "suppliers_edit_scoped" on public.suppliers
            for update to authenticated
            using (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'supplier')
            )
            with check (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'supplier')
            )
        $policy$;
        execute 'drop policy if exists "suppliers_delete_scoped" on public.suppliers';
        execute $policy$
            create policy "suppliers_delete_scoped" on public.suppliers
            for delete to authenticated
            using (
                public.is_owner()
                or public.is_active_factory_manager(factory_id)
                or public.has_record_edit_permission(factory_id, 'supplier')
            )
        $policy$;
    end if;
end
$$;

-- ---------------------------------------------------------------------------
-- 6. Recipe update RPC: allow assigned factory manager directly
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
        or public.is_active_factory_manager(v_recipe.factory_id)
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

-- ---------------------------------------------------------------------------
-- 7. Grants + PostgREST schema reload
-- ---------------------------------------------------------------------------
grant execute on function public.is_active_factory_manager(uuid) to authenticated;
grant execute on function public.can_access_factory(uuid) to authenticated;
grant execute on function public.can_manage_staff(uuid) to authenticated;
grant execute on function public.can_manage_payroll(uuid) to authenticated;
grant execute on function public.can_manage_stock(uuid) to authenticated;
grant execute on function public.can_create_purchase_order(uuid) to authenticated;
grant execute on function public.can_manage_purchasing(uuid) to authenticated;
grant execute on function public.can_post_goods_receipt(uuid) to authenticated;
grant execute on function public.can_manage_supplier_payments(uuid) to authenticated;
grant execute on function public.can_manage_sales(uuid) to authenticated;
grant execute on function public.can_create_sales_order(uuid) to authenticated;
grant execute on function public.can_record_sales_payment(uuid) to authenticated;
grant execute on function public.can_manage_production(uuid) to authenticated;
grant execute on function public.can_manage_customers(uuid) to authenticated;
grant execute on function public.can_maintain_suppliers(uuid) to authenticated;
grant execute on function public.can_issue_production_materials(uuid) to authenticated;
grant execute on function public.can_approve_production_materials(uuid) to authenticated;
grant execute on function public.can_issue_production_to_sales(uuid) to authenticated;
grant execute on function public.can_approve_production_to_sales(uuid) to authenticated;
grant execute on function public.production_material_balances(uuid) to authenticated;
grant execute on function public.production_material_issue_receipts(uuid) to authenticated;
grant execute on function public.production_to_sales_balances(uuid) to authenticated;
grant execute on function public.production_to_sales_issue_receipts(uuid) to authenticated;
grant execute on function public.issue_raw_material_to_production(uuid, uuid, uuid, numeric, date, text) to authenticated;
grant execute on function public.approve_raw_material_issue(uuid) to authenticated;
grant execute on function public.reject_raw_material_issue(uuid, text) to authenticated;
grant execute on function public.post_stock_movement(uuid, uuid, uuid, text, numeric, numeric, text, uuid, text) to authenticated;
grant execute on function public.issue_production_output_to_sales(uuid, uuid, numeric, date, text) to authenticated;
grant execute on function public.approve_production_to_sales_issue(uuid) to authenticated;
grant execute on function public.update_recipe_details(uuid, text, uuid, numeric, jsonb) to authenticated;
grant execute on function public.approve_user_account(uuid, text, uuid, text) to authenticated;

revoke all on function public.set_production_material_issue_actors() from public, anon, authenticated;
revoke all on function public.set_production_to_sales_issue_actors() from public, anon, authenticated;
revoke all on function public.set_stock_ledger_actor() from public, anon, authenticated;
revoke all on function public.is_active_factory_manager(uuid) from public, anon;
revoke all on function public.production_material_issue_receipts(uuid) from public, anon;
revoke all on function public.production_to_sales_issue_receipts(uuid) from public, anon;
revoke all on function public.approve_user_account(uuid, text, uuid, text) from public, anon;

notify pgrst, 'reload schema';
