-- Phase 9: owner-controlled data-entry deadline penalties and granular module
-- restrictions, including complete app removal. Requires 001-008.
-- All factory references come from public.factories; no factory code/id is hardcoded.
-- Only public.is_owner() may change rules, amounts, restrictions, penalties or remove users.

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------------
-- Profile removal flag and hardened scope checks
-- ---------------------------------------------------------------------------
alter table public.profiles add column if not exists is_removed boolean not null default false;

create or replace function public.is_owner()
returns boolean language sql stable security definer set search_path = '' as $$
    select exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.role = 'owner' and p.is_active
          and p.is_approved and not p.is_removed
    )
$$;

create or replace function public.current_factory_id()
returns uuid language sql stable security definer set search_path = '' as $$
    select p.factory_id from public.profiles p
    where p.id = auth.uid() and p.is_active and p.is_approved and not p.is_removed
$$;

create or replace function public.can_access_factory(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or (
        p_factory_id is not null and exists (
            select 1 from public.profiles p
            where p.id = auth.uid() and p.is_active and p.is_approved
              and not p.is_removed and p.factory_id = p_factory_id
        )
    )
$$;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------
create table if not exists public.compliance_penalty_rules (
    id               uuid primary key default gen_random_uuid(),
    factory_id       uuid references public.factories (id) on delete restrict,
    role             public.user_role not null,
    module           text not null check (module in ('attendance','stock','purchasing','sales','production')),
    deadline_hours   numeric(8,2) not null check (deadline_hours > 0),
    deduction_amount numeric(12,2) not null default 0 check (deduction_amount >= 0),
    is_active        boolean not null default true,
    created_by       uuid references auth.users (id) on delete set null default auth.uid(),
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);

-- NULL factory_id means "all factories"; coalesce keeps the key unique either way.
create unique index if not exists compliance_penalty_rule_key_idx
    on public.compliance_penalty_rules (
        (coalesce(factory_id, '00000000-0000-0000-0000-000000000000'::uuid)), role, module
    );

create table if not exists public.compliance_penalties (
    id               uuid primary key default gen_random_uuid(),
    factory_id       uuid not null references public.factories (id) on delete restrict,
    rule_id          uuid not null references public.compliance_penalty_rules (id) on delete restrict,
    employee_id      uuid not null references public.employees (id) on delete restrict,
    user_id          uuid references auth.users (id) on delete set null,
    role             public.user_role not null,
    module           text not null check (module in ('attendance','stock','purchasing','sales','production')),
    period_start     timestamptz not null,
    due_at           timestamptz not null,
    status           text not null default 'pending' check (status in ('pending','applied','waived')),
    deduction_amount numeric(12,2) not null default 0 check (deduction_amount >= 0),
    payroll_item_id  uuid references public.payroll_items (id) on delete set null,
    applied_at       timestamptz,
    waived_at        timestamptz,
    waived_by        uuid references auth.users (id) on delete set null,
    notes            text,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);

create index if not exists penalties_factory_status_idx on public.compliance_penalties (factory_id, status, due_at desc);
create index if not exists penalties_employee_idx on public.compliance_penalties (employee_id);

create table if not exists public.user_module_restrictions (
    id          uuid primary key default gen_random_uuid(),
    user_id     uuid not null references auth.users (id) on delete cascade,
    module      text not null check (module in ('payroll','stock','purchasing','sales','production','reports','all')),
    is_blocked  boolean not null default true,
    reason      text,
    created_by  uuid references auth.users (id) on delete set null default auth.uid(),
    created_at  timestamptz not null default now(),
    unique (user_id, module)
);

create index if not exists user_module_restrictions_user_idx on public.user_module_restrictions (user_id);

-- ---------------------------------------------------------------------------
-- Module permission helpers (enforced in RLS and RPCs)
-- ---------------------------------------------------------------------------
create or replace function public.module_allowed(p_module text)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or not exists (
        select 1 from public.user_module_restrictions r
        where r.user_id = auth.uid()
          and r.is_blocked
          and (r.module = 'all' or r.module = p_module)
    )
$$;

/** Modules the signed-in user may use; owner always receives all true. */
create or replace function public.my_module_permissions()
returns table (module text, allowed boolean)
language sql stable security definer set search_path = '' as $$
    select m.module, public.module_allowed(m.module)
    from (values ('payroll'), ('stock'), ('purchasing'), ('sales'), ('production'), ('reports')) as m(module)
$$;

create or replace function public.set_updated_at_generic()
returns trigger language plpgsql set search_path = '' as $$
begin
    new.updated_at := now();
    return new;
end
$$;

drop trigger if exists compliance_rules_set_updated_at on public.compliance_penalty_rules;
create trigger compliance_rules_set_updated_at
before update on public.compliance_penalty_rules
for each row execute function public.set_updated_at_generic();

drop trigger if exists compliance_penalties_set_updated_at on public.compliance_penalties;
create trigger compliance_penalties_set_updated_at
before update on public.compliance_penalties
for each row execute function public.set_updated_at_generic();

-- ---------------------------------------------------------------------------
-- Owner-only rule configuration
-- ---------------------------------------------------------------------------
create or replace function public.create_penalty_rule(
    p_factory_id uuid,
    p_role text,
    p_module text,
    p_deadline_hours numeric,
    p_deduction_amount numeric,
    p_is_active boolean default true
)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
    v_role public.user_role;
    v_rule_id uuid;
begin
    if not public.is_owner() then
        raise exception 'only the owner can configure penalty rules';
    end if;
    if p_role is null or p_role <> all (array[
        'owner','factory_manager','production_supervisor','store_keeper',
        'sales_delivery_officer','accounts_payroll_officer'
    ]) then
        raise exception 'invalid role for penalty rule';
    end if;
    if p_module is null or p_module not in ('attendance','stock','purchasing','sales','production') then
        raise exception 'invalid module for penalty rule';
    end if;
    if coalesce(p_deadline_hours, 0) <= 0 or coalesce(p_deduction_amount, -1) < 0 then
        raise exception 'deadline must be positive and deduction non-negative';
    end if;
    if p_factory_id is not null and not exists (
        select 1 from public.factories f where f.id = p_factory_id and f.is_active
    ) then
        raise exception 'an active factory from public.factories is required';
    end if;
    v_role := p_role::public.user_role;

    insert into public.compliance_penalty_rules
        (factory_id, role, module, deadline_hours, deduction_amount, is_active, created_by)
    values
        (p_factory_id, v_role, p_module, p_deadline_hours, p_deduction_amount,
         coalesce(p_is_active, true), auth.uid())
    returning id into v_rule_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (auth.uid(), 'create_penalty_rule', 'compliance_penalty_rule', v_rule_id::text, p_factory_id,
        pg_catalog.jsonb_build_object('role', p_role, 'module', p_module,
            'deadline_hours', p_deadline_hours, 'deduction_amount', p_deduction_amount));

    return v_rule_id;
end
$$;

create or replace function public.update_penalty_rule(
    p_rule_id uuid,
    p_deadline_hours numeric,
    p_deduction_amount numeric,
    p_is_active boolean default true
)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_rule public.compliance_penalty_rules%rowtype;
begin
    if not public.is_owner() then
        raise exception 'only the owner can change penalty rules';
    end if;
    select r.* into v_rule from public.compliance_penalty_rules r where r.id = p_rule_id for update;
    if not found then
        raise exception 'penalty rule not found';
    end if;
    if coalesce(p_deadline_hours, 0) <= 0 or coalesce(p_deduction_amount, -1) < 0 then
        raise exception 'deadline must be positive and deduction non-negative';
    end if;

    update public.compliance_penalty_rules r
    set deadline_hours = p_deadline_hours,
        deduction_amount = p_deduction_amount,
        is_active = coalesce(p_is_active, true),
        updated_at = now()
    where r.id = p_rule_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (auth.uid(), 'update_penalty_rule', 'compliance_penalty_rule', p_rule_id::text, v_rule.factory_id,
        pg_catalog.jsonb_build_object('deadline_hours', p_deadline_hours,
            'deduction_amount', p_deduction_amount, 'is_active', coalesce(p_is_active, true)));
end
$$;

-- ---------------------------------------------------------------------------
-- Penalty evaluation, adjustment, payroll application and waiver
-- ---------------------------------------------------------------------------
create or replace function public.evaluate_compliance_penalty(
    p_employee_id uuid,
    p_role text,
    p_module text,
    p_notes text default null
)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
    v_employee public.employees%rowtype;
    v_rule public.compliance_penalty_rules%rowtype;
    v_penalty_id uuid;
begin
    if not public.is_owner() then
        raise exception 'only the owner can evaluate compliance penalties';
    end if;
    select e.* into v_employee from public.employees e where e.id = p_employee_id;
    if not found then
        raise exception 'employee not found';
    end if;
    if p_module is null or p_module not in ('attendance','stock','purchasing','sales','production') then
        raise exception 'invalid module';
    end if;

    select r.* into v_rule
    from public.compliance_penalty_rules r
    where r.role = p_role::public.user_role
      and r.module = p_module
      and r.is_active
      and (r.factory_id = v_employee.factory_id or r.factory_id is null)
    order by r.factory_id nulls last
    limit 1;
    if not found then
        raise exception 'no active penalty rule for this role and module';
    end if;

    insert into public.compliance_penalties
        (factory_id, rule_id, employee_id, user_id, role, module,
         period_start, due_at, status, deduction_amount, notes)
    values
        (v_employee.factory_id, v_rule.id, p_employee_id, null, v_rule.role, p_module,
         now() - (v_rule.deadline_hours * pg_catalog.interval '1 hour')
                - (v_rule.deadline_hours * pg_catalog.interval '1 hour'),
         now() - (v_rule.deadline_hours * pg_catalog.interval '1 hour'),
         'pending', v_rule.deduction_amount, p_notes)
    returning id into v_penalty_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (auth.uid(), 'evaluate_compliance_penalty', 'compliance_penalty', v_penalty_id::text,
        v_employee.factory_id, pg_catalog.jsonb_build_object('role', v_rule.role,
            'module', p_module, 'deduction_amount', v_rule.deduction_amount));

    return v_penalty_id;
end
$$;

create or replace function public.adjust_penalty_deduction(
    p_penalty_id uuid,
    p_amount numeric
)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_penalty public.compliance_penalties%rowtype;
    v_delta numeric(12,2);
    v_run public.payroll_runs%rowtype;
begin
    if not public.is_owner() then
        raise exception 'only the owner can adjust penalty deductions';
    end if;
    select p.* into v_penalty from public.compliance_penalties p where p.id = p_penalty_id for update;
    if not found then
        raise exception 'penalty not found';
    end if;
    if v_penalty.status = 'waived' then
        raise exception 'waived penalties cannot be adjusted';
    end if;
    if coalesce(p_amount, -1) < 0 then
        raise exception 'deduction must be non-negative';
    end if;

    if v_penalty.status = 'applied' and v_penalty.payroll_item_id is not null then
        select pr.* into v_run
        from public.payroll_items pi
        join public.payroll_runs pr on pr.id = pi.payroll_run_id
        where pi.id = v_penalty.payroll_item_id;
        if not found or v_run.status <> 'draft' then
            raise exception 'applied penalties can only be adjusted while payroll is draft';
        end if;
        v_delta := p_amount - v_penalty.deduction_amount;
        update public.payroll_items pi
        set deductions = pi.deductions + v_delta
        where pi.id = v_penalty.payroll_item_id;
    end if;

    update public.compliance_penalties p
    set deduction_amount = p_amount, updated_at = now()
    where p.id = p_penalty_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (auth.uid(), 'adjust_penalty_deduction', 'compliance_penalty', p_penalty_id::text,
        v_penalty.factory_id, pg_catalog.jsonb_build_object('deduction_amount', p_amount));
end
$$;

create or replace function public.apply_penalty_to_payroll(
    p_penalty_id uuid,
    p_payroll_run_id uuid
)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_penalty public.compliance_penalties%rowtype;
    v_run public.payroll_runs%rowtype;
    v_item public.payroll_items%rowtype;
    v_new_item_id uuid;
    v_new_deductions numeric(12,2);
begin
    if not public.is_owner() then
        raise exception 'only the owner can apply penalties to payroll';
    end if;
    select p.* into v_penalty from public.compliance_penalties p where p.id = p_penalty_id for update;
    if not found or v_penalty.status <> 'pending' then
        raise exception 'only pending penalties can be applied';
    end if;
    if v_penalty.deduction_amount <= 0 then
        raise exception 'penalty deduction must be positive';
    end if;

    select pr.* into v_run from public.payroll_runs pr where pr.id = p_payroll_run_id for update;
    if not found or v_run.status <> 'draft' then
        raise exception 'penalties may only be applied to draft payroll runs';
    end if;
    if v_run.factory_id <> v_penalty.factory_id then
        raise exception 'payroll run and penalty must belong to the same factory';
    end if;

    select pi.* into v_item
    from public.payroll_items pi
    where pi.payroll_run_id = p_payroll_run_id and pi.employee_id = v_penalty.employee_id
    for update;

    if found then
        v_new_deductions := v_item.deductions + v_penalty.deduction_amount;
        if v_item.basic_pay + v_item.allowances < v_new_deductions then
            raise exception 'payroll deduction exceeds the employee gross pay';
        end if;
        update public.payroll_items pi
        set deductions = v_new_deductions
        where pi.id = v_item.id;
    else
        -- A pure deduction is represented by equal gross pay and deductions, keeping net >= 0.
        insert into public.payroll_items
            (payroll_run_id, factory_id, employee_id, basic_pay, allowances, deductions)
        values
            (p_payroll_run_id, v_run.factory_id, v_penalty.employee_id,
             v_penalty.deduction_amount, 0, v_penalty.deduction_amount)
        returning id into v_new_item_id;
        v_item.id := v_new_item_id;
    end if;

    update public.compliance_penalties p
    set status = 'applied', payroll_item_id = v_item.id, applied_at = now(), updated_at = now()
    where p.id = p_penalty_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (auth.uid(), 'apply_penalty_to_payroll', 'compliance_penalty', p_penalty_id::text,
        v_penalty.factory_id, pg_catalog.jsonb_build_object('payroll_run_id', p_payroll_run_id,
            'deduction_amount', v_penalty.deduction_amount));
end
$$;

create or replace function public.waive_penalty(
    p_penalty_id uuid,
    p_reason text default null
)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_penalty public.compliance_penalties%rowtype;
begin
    if not public.is_owner() then
        raise exception 'only the owner can waive penalties';
    end if;
    select p.* into v_penalty from public.compliance_penalties p where p.id = p_penalty_id for update;
    if not found or v_penalty.status <> 'pending' then
        raise exception 'only pending penalties can be waived';
    end if;

    update public.compliance_penalties p
    set status = 'waived', waived_at = now(), waived_by = auth.uid(),
        notes = pg_catalog.coalesce(p_reason, p.notes), updated_at = now()
    where p.id = p_penalty_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (auth.uid(), 'waive_penalty', 'compliance_penalty', p_penalty_id::text,
        v_penalty.factory_id, pg_catalog.jsonb_build_object('reason', p_reason));
end
$$;

-- ---------------------------------------------------------------------------
-- Owner-only module restrictions and complete app removal
-- ---------------------------------------------------------------------------
create or replace function public.set_module_restriction(
    p_user_id uuid,
    p_module text,
    p_is_blocked boolean,
    p_reason text default null
)
returns void language plpgsql security definer set search_path = '' as $$
begin
    if not public.is_owner() then
        raise exception 'only the owner can restrict module access';
    end if;
    if p_module is null or p_module not in ('payroll','stock','purchasing','sales','production','reports','all') then
        raise exception 'invalid module restriction';
    end if;
    if p_user_id = auth.uid() then
        raise exception 'the owner cannot restrict their own access';
    end if;
    if not exists (select 1 from auth.users u where u.id = p_user_id) then
        raise exception 'user not found';
    end if;

    insert into public.user_module_restrictions
        (user_id, module, is_blocked, reason, created_by)
    values (p_user_id, p_module, coalesce(p_is_blocked, true), p_reason, auth.uid())
    on conflict (user_id, module) do update
    set is_blocked = excluded.is_blocked, reason = excluded.reason, created_by = excluded.created_by;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, details)
    values (auth.uid(), case when p_is_blocked then 'restrict_module' else 'allow_module' end,
        'user_module_restriction', p_user_id::text,
        pg_catalog.jsonb_build_object('module', p_module, 'reason', p_reason));
end
$$;

create or replace function public.remove_user_from_app(
    p_target_user_id uuid,
    p_reason text default null
)
returns void language plpgsql security definer set search_path = '' as $$
declare
    v_profile public.profiles%rowtype;
begin
    if not public.is_owner() then
        raise exception 'only the owner can remove users from the app';
    end if;
    if p_target_user_id = auth.uid() then
        raise exception 'the owner cannot remove their own account';
    end if;
    select pr.* into v_profile from public.profiles pr where pr.id = p_target_user_id for update;
    if not found then
        raise exception 'staff profile not found';
    end if;

    update public.profiles pr
    set is_approved = false, is_active = false, is_removed = true, updated_at = now()
    where pr.id = p_target_user_id;

    insert into public.user_module_restrictions (user_id, module, is_blocked, reason, created_by)
    values (p_target_user_id, 'all', true, p_reason, auth.uid())
    on conflict (user_id, module) do update
    set is_blocked = true, reason = excluded.reason, created_by = excluded.created_by;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (auth.uid(), 'remove_user_from_app', 'profile', p_target_user_id::text,
        v_profile.factory_id, pg_catalog.jsonb_build_object('reason', p_reason));
end
$$;

-- ---------------------------------------------------------------------------
-- RLS: owner-only configuration tables; module gates on operational tables
-- ---------------------------------------------------------------------------
alter table public.compliance_penalty_rules    enable row level security;
alter table public.compliance_penalties        enable row level security;
alter table public.user_module_restrictions    enable row level security;

drop policy if exists "penalty_rules_owner_scoped" on public.compliance_penalty_rules;
create policy "penalty_rules_owner_scoped" on public.compliance_penalty_rules
for all to authenticated using (public.is_owner()) with check (public.is_owner());

drop policy if exists "penalties_owner_scoped" on public.compliance_penalties;
create policy "penalties_owner_scoped" on public.compliance_penalties
for all to authenticated using (public.is_owner()) with check (public.is_owner());

drop policy if exists "module_restrictions_owner_scoped" on public.user_module_restrictions;
create policy "module_restrictions_owner_scoped" on public.user_module_restrictions
for all to authenticated using (public.is_owner()) with check (public.is_owner());

-- Replace existing SELECT policies so restricted modules are genuinely hidden from reads.
drop policy if exists "employees_select_scoped" on public.employees;
create policy "employees_select_scoped" on public.employees for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('payroll'));

drop policy if exists "attendance_select_scoped" on public.attendance_records;
create policy "attendance_select_scoped" on public.attendance_records for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('payroll'));

drop policy if exists "payroll_runs_select_scoped" on public.payroll_runs;
create policy "payroll_runs_select_scoped" on public.payroll_runs for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('payroll'));

drop policy if exists "payroll_items_select_scoped" on public.payroll_items;
create policy "payroll_items_select_scoped" on public.payroll_items for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('payroll'));

drop policy if exists "items_select_authenticated" on public.items;
create policy "items_select_authenticated" on public.items for select to authenticated
using (public.module_allowed('stock'));

drop policy if exists "inventory_balances_select_scoped" on public.inventory_balances;
create policy "inventory_balances_select_scoped" on public.inventory_balances for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('stock'));

drop policy if exists "stock_ledger_select_scoped" on public.stock_ledger;
create policy "stock_ledger_select_scoped" on public.stock_ledger for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('stock'));

drop policy if exists "transfers_select_scoped" on public.inter_factory_transfers;
create policy "transfers_select_scoped" on public.inter_factory_transfers for select to authenticated
using (
    (public.can_access_factory(source_factory_id) or public.can_access_factory(destination_factory_id))
    and public.module_allowed('stock')
);

drop policy if exists "suppliers_select_scoped" on public.suppliers;
create policy "suppliers_select_scoped" on public.suppliers for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('purchasing'));

drop policy if exists "purchase_orders_select_scoped" on public.purchase_orders;
create policy "purchase_orders_select_scoped" on public.purchase_orders for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('purchasing'));

drop policy if exists "purchase_order_items_select_scoped" on public.purchase_order_items;
create policy "purchase_order_items_select_scoped" on public.purchase_order_items for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('purchasing'));

drop policy if exists "goods_receipts_select_scoped" on public.goods_receipts;
create policy "goods_receipts_select_scoped" on public.goods_receipts for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('purchasing'));

drop policy if exists "supplier_payments_select_scoped" on public.supplier_payments;
create policy "supplier_payments_select_scoped" on public.supplier_payments for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('purchasing'));

drop policy if exists "customers_select_scoped" on public.customers;
create policy "customers_select_scoped" on public.customers for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('sales'));

drop policy if exists "sales_orders_select_scoped" on public.sales_orders;
create policy "sales_orders_select_scoped" on public.sales_orders for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('sales'));

drop policy if exists "sales_order_items_select_scoped" on public.sales_order_items;
create policy "sales_order_items_select_scoped" on public.sales_order_items for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('sales'));

drop policy if exists "sales_payments_select_scoped" on public.sales_payments;
create policy "sales_payments_select_scoped" on public.sales_payments for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('sales'));

drop policy if exists "deliveries_select_scoped" on public.deliveries;
create policy "deliveries_select_scoped" on public.deliveries for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('sales'));

drop policy if exists "recipes_select_scoped" on public.recipes;
create policy "recipes_select_scoped" on public.recipes for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('production'));

drop policy if exists "recipe_ingredients_select_scoped" on public.recipe_ingredients;
create policy "recipe_ingredients_select_scoped" on public.recipe_ingredients for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('production'));

drop policy if exists "production_batches_select_scoped" on public.production_batches;
create policy "production_batches_select_scoped" on public.production_batches for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('production'));

drop policy if exists "production_consumptions_select_scoped" on public.production_consumptions;
create policy "production_consumptions_select_scoped" on public.production_consumptions for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('production'));

drop policy if exists "production_outputs_select_scoped" on public.production_outputs;
create policy "production_outputs_select_scoped" on public.production_outputs for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('production'));

drop policy if exists "production_waste_select_scoped" on public.production_waste;
create policy "production_waste_select_scoped" on public.production_waste for select to authenticated
using (public.can_access_factory(factory_id) and public.module_allowed('production'));

-- ---------------------------------------------------------------------------
-- Grants
-- ---------------------------------------------------------------------------
grant execute on function public.module_allowed(text) to authenticated;
grant execute on function public.my_module_permissions() to authenticated;
grant execute on function public.create_penalty_rule(uuid, text, text, numeric, numeric, boolean) to authenticated;
grant execute on function public.update_penalty_rule(uuid, numeric, numeric, boolean) to authenticated;
grant execute on function public.evaluate_compliance_penalty(uuid, text, text, text) to authenticated;
grant execute on function public.adjust_penalty_deduction(uuid, numeric) to authenticated;
grant execute on function public.apply_penalty_to_payroll(uuid, uuid) to authenticated;
grant execute on function public.waive_penalty(uuid, text) to authenticated;
grant execute on function public.set_module_restriction(uuid, text, boolean, text) to authenticated;
grant execute on function public.remove_user_from_app(uuid, text) to authenticated;

revoke all on function public.module_allowed(text), public.my_module_permissions(),
    public.create_penalty_rule(uuid, text, text, numeric, numeric, boolean),
    public.update_penalty_rule(uuid, numeric, numeric, boolean),
    public.evaluate_compliance_penalty(uuid, text, text, text),
    public.adjust_penalty_deduction(uuid, numeric),
    public.apply_penalty_to_payroll(uuid, uuid), public.waive_penalty(uuid, text),
    public.set_module_restriction(uuid, text, boolean, text),
    public.remove_user_from_app(uuid, text) from anon;

revoke all on public.compliance_penalty_rules, public.compliance_penalties,
    public.user_module_restrictions from anon;

-- No factory codes/ids are seeded here; every factory comes from public.factories.
