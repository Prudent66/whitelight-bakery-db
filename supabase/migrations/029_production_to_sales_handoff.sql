-- ---------------------------------------------------------------------------
-- Migration 029: Production Supervisor -> Sales Manager finished-output
-- handoff (issue + approval receipts), Sales Manager production output
-- balance, and strict Sales Manager data isolation.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Requires 028. Run this file after 028 in the
-- Supabase SQL editor ("Run without RLS").
-- ---------------------------------------------------------------------------
-- Key rules enforced here:
--   * The Production Supervisor (assigned factory only) or the owner may issue
--     finished production output to Sales as a pending receipt. Every receipt
--     gets a shared sequential number SL-ISS-YYYYMM-000001 registered in the
--     unique receipt registry.
--   * The sales role (stored as `sales_delivery_officer` in public.profiles,
--     the only sales role in the schema) or the owner may approve a pending
--     receipt for the same factory. Approval credits the Sales Manager's
--     production output balance; approval is idempotent (only pending rows).
--   * The sales role is restricted by RLS (and read RPCs) to its own factory's
--     sales data, the production -> sales receipts and its approved production
--     output balance. Raw-material stock, ledgers, purchasing, payroll, staff,
--     production batches/recipes and factory management stay hidden even when
--     a module flag would otherwise allow them.
--   * No existing stock math, ledger posting or production batch formula is
--     changed.
-- ---------------------------------------------------------------------------

create extension if not exists pgcrypto;

create sequence if not exists public.production_to_sales_seq;

-- ---------------------------------------------------------------------------
-- 1. Production -> Sales issue / approval workflow tables
-- ---------------------------------------------------------------------------
create table if not exists public.production_to_sales_issues (
    id                    uuid primary key default gen_random_uuid(),
    factory_id            uuid not null references public.factories (id) on delete restrict,
    issue_number          text not null unique,
    item_id               uuid not null references public.items (id) on delete restrict,
    quantity              numeric(14,3) not null check (quantity > 0),
    unit                  text not null default 'pcs',
    sending_destination   text not null,
    receiving_destination text not null,
    issue_date            date not null default current_date,
    notes                 text,
    status                text not null default 'pending'
        check (status in ('pending', 'approved')),
    issued_by             uuid references auth.users (id) on delete set null default auth.uid(),
    issued_by_name        text,
    issued_at             timestamptz not null default now(),
    approved_by           uuid references auth.users (id) on delete set null,
    approved_by_name      text,
    approved_at           timestamptz,
    created_at            timestamptz not null default now(),
    updated_at            timestamptz not null default now()
);

create index if not exists production_to_sales_issues_factory_idx
    on public.production_to_sales_issues (factory_id, created_at desc);
create index if not exists production_to_sales_issues_status_idx
    on public.production_to_sales_issues (factory_id, status);

-- Sales Manager's available production output balance. It only grows when a
-- pending production -> sales receipt is approved and stays separate from the
-- store warehouse balance and the production raw-material balance.
create table if not exists public.production_to_sales_balances (
    id         uuid primary key default gen_random_uuid(),
    factory_id uuid not null references public.factories (id) on delete restrict,
    item_id    uuid not null references public.items (id) on delete restrict,
    quantity   numeric(14,3) not null default 0 check (quantity >= 0),
    updated_at timestamptz not null default now(),
    unique (factory_id, item_id)
);

create index if not exists production_to_sales_balances_factory_idx
    on public.production_to_sales_balances (factory_id);

-- ---------------------------------------------------------------------------
-- 2. Role helpers
-- ---------------------------------------------------------------------------
-- The only sales role in public.user_role is `sales_delivery_officer`; it is
-- the Sales Manager role used by the handoff workflow.
create or replace function public.is_sales_manager()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1 from public.profiles p
        where p.id = auth.uid()
          and p.is_active
          and p.is_approved
          and not p.is_removed
          and p.role = 'sales_delivery_officer'
    )
$$;

create or replace function public.is_finished_product(p_item_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1 from public.items i
        where i.id = p_item_id
          and (
              i.kind = 'finished_product'
              or pg_catalog.upper(i.code) like 'FG-%'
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
    select public.is_owner()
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
    select public.is_owner()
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

-- ---------------------------------------------------------------------------
-- 3. Read RPCs used by the clients
-- ---------------------------------------------------------------------------
drop function if exists public.production_to_sales_balances(uuid);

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
      and (public.is_owner() or public.is_sales_manager())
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
    issued_at timestamptz,
    approved_by uuid,
    approved_by_name text,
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
        coalesce(si.issued_by_name, issuer.full_name),
        si.issued_at,
        si.approved_by,
        coalesce(si.approved_by_name, approver.full_name),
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
-- 4. Issue / approve RPCs
-- ---------------------------------------------------------------------------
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
    v_number text;
    v_issue_id uuid;
begin
    if not public.can_issue_production_to_sales(p_factory_id) then
        raise exception 'Only the production supervisor or owner can send production output to sales';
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

    select coalesce(nullif(btrim(p.full_name), ''), 'Production Supervisor')
    into v_sender_name
    from public.profiles p
    where p.id = auth.uid();
    v_sender_name := coalesce(v_sender_name, 'Production Supervisor');

    v_number := 'SL-ISS-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
        pg_catalog.lpad(pg_catalog.nextval('public.production_to_sales_seq')::text, 6, '0');

    insert into public.production_to_sales_issues
        (factory_id, issue_number, item_id, quantity, unit, sending_destination,
         receiving_destination, issue_date, notes, status, issued_by, issued_by_name)
    values
        (p_factory_id, v_number, p_item_id, p_quantity,
         coalesce(nullif(btrim(v_item.unit), ''), 'pcs'),
         'Production ' || v_factory.code,
         'Sales ' || v_factory.code,
         coalesce(p_issue_date, current_date),
         nullif(btrim(coalesce(p_notes, '')), ''),
         'pending', auth.uid(), v_sender_name)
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
        raise exception 'Only the sales manager or owner can approve this issue';
    end if;
    if v_issue.status <> 'pending' then
        raise exception 'Only pending issues can be approved';
    end if;

    select coalesce(nullif(btrim(p.full_name), ''), 'Sales Manager')
    into v_approver_name
    from public.profiles p
    where p.id = auth.uid();
    v_approver_name := coalesce(v_approver_name, 'Sales Manager');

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
-- 5. Receipt registry trigger (shared sequential SL-ISS-YYYYMM-000001 numbers)
-- ---------------------------------------------------------------------------
create or replace function public.register_production_to_sales_issue_number()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    perform public.register_receipt(
        new.issue_number, 'production_to_sales_issue', new.factory_id, new.id
    );
    return new;
end
$$;

drop trigger if exists production_to_sales_issues_register_number
    on public.production_to_sales_issues;
create trigger production_to_sales_issues_register_number
after insert on public.production_to_sales_issues
for each row execute function public.register_production_to_sales_issue_number();

-- ---------------------------------------------------------------------------
-- 6. RLS for the new tables
-- ---------------------------------------------------------------------------
alter table public.production_to_sales_issues enable row level security;
alter table public.production_to_sales_balances enable row level security;

grant select on public.production_to_sales_issues to authenticated;
grant select on public.production_to_sales_balances to authenticated;
revoke all on public.production_to_sales_issues from anon;
revoke all on public.production_to_sales_balances from anon;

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
    and (public.is_owner() or public.is_sales_manager())
);

-- ---------------------------------------------------------------------------
-- 7. Strict Sales Manager isolation on existing tables.
--    The sales role keeps only its own factory's sales data (customers, sales
--    orders, payments, deliveries), the production -> sales receipts and its
--    production output balance. Raw-material stock, ledgers, purchasing,
--    payroll/staff, production batches and factory management stay hidden.
-- ---------------------------------------------------------------------------
drop policy if exists "employees_select_scoped" on public.employees;
create policy "employees_select_scoped" on public.employees for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('payroll')
    and not public.is_sales_manager()
);

drop policy if exists "attendance_select_scoped" on public.attendance_records;
create policy "attendance_select_scoped" on public.attendance_records for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('payroll')
    and not public.is_sales_manager()
);

drop policy if exists "payroll_runs_select_scoped" on public.payroll_runs;
create policy "payroll_runs_select_scoped" on public.payroll_runs for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('payroll')
    and not public.is_sales_manager()
);

drop policy if exists "payroll_items_select_scoped" on public.payroll_items;
create policy "payroll_items_select_scoped" on public.payroll_items for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('payroll')
    and not public.is_sales_manager()
);

-- Sales may read finished-goods store balances (for sales orders / deliveries)
-- but never raw-material stock rows.
drop policy if exists "inventory_balances_select_scoped" on public.inventory_balances;
create policy "inventory_balances_select_scoped"
    on public.inventory_balances
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('stock')
    and not exists (
        select 1 from public.profiles p
        where p.id = auth.uid()
          and p.is_active
          and p.role = 'production_supervisor'
    )
    and (
        not public.is_sales_manager()
        or public.is_finished_product(item_id)
    )
);

drop policy if exists "stock_ledger_select_scoped" on public.stock_ledger;
create policy "stock_ledger_select_scoped"
    on public.stock_ledger
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('stock')
    and not exists (
        select 1 from public.profiles p
        where p.id = auth.uid()
          and p.is_active
          and p.role = 'production_supervisor'
    )
    and not public.is_sales_manager()
);

drop policy if exists "transfers_select_scoped" on public.inter_factory_transfers;
create policy "transfers_select_scoped"
    on public.inter_factory_transfers
for select to authenticated
using (
    public.module_allowed('stock')
    and (
        public.can_access_factory(source_factory_id)
        or public.can_access_factory(destination_factory_id)
    )
    and not exists (
        select 1 from public.profiles p
        where p.id = auth.uid()
          and p.is_active
          and p.role = 'production_supervisor'
    )
    and not public.is_sales_manager()
);

drop policy if exists "suppliers_select_scoped" on public.suppliers;
create policy "suppliers_select_scoped" on public.suppliers
for select to authenticated
using (
    public.can_access_factory(factory_id)
    and not public.is_sales_manager()
);

drop policy if exists "purchase_orders_select_scoped" on public.purchase_orders;
create policy "purchase_orders_select_scoped" on public.purchase_orders for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('purchasing')
    and not public.is_sales_manager()
);

drop policy if exists "purchase_order_items_select_scoped" on public.purchase_order_items;
create policy "purchase_order_items_select_scoped" on public.purchase_order_items for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('purchasing')
    and not public.is_sales_manager()
);

drop policy if exists "goods_receipts_select_scoped" on public.goods_receipts;
create policy "goods_receipts_select_scoped" on public.goods_receipts for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('purchasing')
    and not public.is_sales_manager()
);

drop policy if exists "supplier_payments_select_scoped" on public.supplier_payments;
create policy "supplier_payments_select_scoped" on public.supplier_payments for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('purchasing')
    and not public.is_sales_manager()
);

drop policy if exists "recipes_select_scoped" on public.recipes;
create policy "recipes_select_scoped" on public.recipes for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and not public.is_sales_manager()
);

drop policy if exists "recipe_ingredients_select_scoped" on public.recipe_ingredients;
create policy "recipe_ingredients_select_scoped" on public.recipe_ingredients for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and not public.is_sales_manager()
);

drop policy if exists "production_batches_select_scoped" on public.production_batches;
create policy "production_batches_select_scoped" on public.production_batches for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and not public.is_sales_manager()
);

drop policy if exists "production_consumptions_select_scoped" on public.production_consumptions;
create policy "production_consumptions_select_scoped" on public.production_consumptions for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and not public.is_sales_manager()
);

drop policy if exists "production_outputs_select_scoped" on public.production_outputs;
create policy "production_outputs_select_scoped" on public.production_outputs for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and not public.is_sales_manager()
);

drop policy if exists "production_waste_select_scoped" on public.production_waste;
create policy "production_waste_select_scoped" on public.production_waste for select to authenticated
using (
    public.can_access_factory(factory_id)
    and public.module_allowed('production')
    and not public.is_sales_manager()
);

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

drop policy if exists "receipt_registry_select_scoped" on public.receipt_registry;
create policy "receipt_registry_select_scoped"
    on public.receipt_registry
for select to authenticated
using (
    (factory_id is null or public.can_access_factory(factory_id))
    and (
        not public.is_sales_manager()
        or receipt_type in ('production_to_sales_issue', 'delivery')
    )
);

-- ---------------------------------------------------------------------------
-- 8. Security-definer read RPCs must hide raw stock / production / reports
--    from the sales role too (they bypass RLS).
-- ---------------------------------------------------------------------------
create or replace function public.available_stock(p_factory_id uuid, p_item_id uuid)
returns numeric
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(pg_catalog.sum(b.quantity), 0)
    from public.inventory_balances b
    where b.factory_id = p_factory_id
      and b.item_id = p_item_id
      and not exists (
          select 1 from public.profiles p
          where p.id = auth.uid()
            and p.is_active
            and p.role = 'production_supervisor'
      )
      and (
          not public.is_sales_manager()
          or public.is_finished_product(p_item_id)
      )
$$;

create or replace function public.warehouse_stock(p_warehouse_id uuid, p_item_id uuid)
returns numeric
language sql
stable
security definer
set search_path = ''
as $$
    select coalesce(pg_catalog.sum(b.quantity), 0)
    from public.inventory_balances b
    where b.warehouse_id = p_warehouse_id
      and b.item_id = p_item_id
      and not exists (
          select 1 from public.profiles p
          where p.id = auth.uid()
            and p.is_active
            and p.role = 'production_supervisor'
      )
      and (
          not public.is_sales_manager()
          or public.is_finished_product(p_item_id)
      )
$$;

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
    issued_at timestamptz,
    approved_by uuid,
    approved_by_name text,
    approved_at timestamptz,
    rejected_by uuid,
    rejected_by_name text,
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
        issuer.full_name,
        mi.issued_at,
        mi.approved_by,
        approver.full_name,
        mi.approved_at,
        mi.rejected_by,
        rejecter.full_name,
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
      and not public.is_sales_manager()
      and (p_factory_id is null or mi.factory_id = p_factory_id)
    order by mi.created_at desc
$$;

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
      and not public.is_sales_manager()
      and (p_factory_id is null or b.factory_id = p_factory_id)
    order by b.planned_date desc, b.batch_number desc
$$;

create or replace function public.low_stock_alerts(
    p_factory_id uuid default null,
    p_limit integer default 20
)
returns table (
    factory_id uuid,
    factory_code text,
    item_id uuid,
    item_code text,
    item_name text,
    warehouse_id uuid,
    warehouse_code text,
    quantity numeric,
    reorder_threshold numeric
)
language sql
stable
security definer
set search_path = ''
as $$
    select f.id, f.code, i.id, i.code, i.name, w.id, w.code,
        b.quantity, i.reorder_threshold
    from public.inventory_balances b
    join public.items i on i.id = b.item_id
    join public.warehouses w on w.id = b.warehouse_id
    join public.factories f on f.id = b.factory_id
    where i.reorder_threshold > 0
      and b.quantity <= i.reorder_threshold
      and public.can_access_factory(b.factory_id)
      and not exists (
          select 1 from public.profiles p
          where p.id = auth.uid()
            and p.is_active
            and p.role = 'production_supervisor'
      )
      and not public.is_sales_manager()
      and (p_factory_id is null or b.factory_id = p_factory_id)
    order by (i.reorder_threshold - b.quantity) desc, f.code, i.code
    limit least(greatest(coalesce(p_limit, 20), 1), 100)
$$;

create or replace function public.factory_snapshots(p_factory_id uuid default null)
returns table (
    factory_id uuid,
    factory_code text,
    factory_name text,
    stock_value numeric,
    low_stock_items bigint,
    purchasing_spend numeric,
    supplier_payables numeric,
    sales_revenue numeric,
    customer_receivables numeric,
    production_output numeric,
    production_waste numeric,
    payroll_net numeric,
    attendance_today bigint,
    active_staff bigint
)
language sql
stable
security definer
set search_path = ''
as $$
    with stock as (
        select b.factory_id,
            pg_catalog.sum(b.quantity * b.weighted_avg_cost) as value,
            pg_catalog.count(*) filter (
                where i.reorder_threshold > 0 and b.quantity <= i.reorder_threshold
            ) as low_count
        from public.inventory_balances b
        join public.items i on i.id = b.item_id
        where not exists (
            select 1 from public.profiles p
            where p.id = auth.uid()
              and p.is_active
              and p.role = 'production_supervisor'
        )
        group by b.factory_id
    ),
    received_by_supplier as (
        select gr.supplier_id, pg_catalog.sum(gr.quantity * gr.unit_cost) as total
        from public.goods_receipts gr group by gr.supplier_id
    ),
    paid_by_supplier as (
        select sp.supplier_id, pg_catalog.sum(sp.amount) as total
        from public.supplier_payments sp group by sp.supplier_id
    ),
    purchasing as (
        select s.factory_id,
            coalesce(pg_catalog.sum(rb.total), 0) as spend,
            coalesce(pg_catalog.sum(
                greatest(coalesce(rb.total, 0) - coalesce(pb.total, 0), 0)
            ), 0) as payables
        from public.suppliers s
        left join received_by_supplier rb on rb.supplier_id = s.id
        left join paid_by_supplier pb on pb.supplier_id = s.id
        group by s.factory_id
    ),
    delivered_by_customer as (
        select d.customer_id, pg_catalog.sum(d.quantity * d.unit_price) as total
        from public.deliveries d
        where d.status = 'delivered'
        group by d.customer_id
    ),
    paid_by_customer as (
        select sp.customer_id, pg_catalog.sum(sp.amount) as total
        from public.sales_payments sp group by sp.customer_id
    ),
    sales as (
        select c.factory_id,
            coalesce(pg_catalog.sum(db.total), 0) as revenue,
            coalesce(pg_catalog.sum(
                greatest(coalesce(db.total, 0) - coalesce(pb.total, 0), 0)
            ), 0) as receivables
        from public.customers c
        left join delivered_by_customer db on db.customer_id = c.id
        left join paid_by_customer pb on pb.customer_id = c.id
        group by c.factory_id
    ),
    produced as (
        select po.factory_id, pg_catalog.sum(po.produced_quantity) as qty
        from public.production_outputs po
        where po.status = 'posted'
        group by po.factory_id
    ),
    wasted as (
        select pw.factory_id, pg_catalog.sum(pw.quantity) as qty
        from public.production_waste pw
        where pw.status = 'posted'
        group by pw.factory_id
    ),
    payroll as (
        select pi.factory_id, pg_catalog.sum(pi.net_pay) as net
        from public.payroll_items pi group by pi.factory_id
    ),
    attendance as (
        select ar.factory_id,
            pg_catalog.count(*) filter (where ar.status in ('present', 'late')) as present_count
        from public.attendance_records ar
        where ar.work_date = current_date
        group by ar.factory_id
    ),
    staff as (
        select e.factory_id,
            pg_catalog.count(*) filter (where e.status = 'active') as active_count
        from public.employees e group by e.factory_id
    )
    select f.id, f.code, f.name,
        coalesce(stock.value, 0),
        coalesce(stock.low_count, 0),
        coalesce(purchasing.spend, 0),
        coalesce(purchasing.payables, 0),
        coalesce(sales.revenue, 0),
        coalesce(sales.receivables, 0),
        coalesce(produced.qty, 0),
        coalesce(wasted.qty, 0),
        coalesce(payroll.net, 0),
        coalesce(attendance.present_count, 0),
        coalesce(staff.active_count, 0)
    from public.factories f
    left join stock on stock.factory_id = f.id
    left join purchasing on purchasing.factory_id = f.id
    left join sales on sales.factory_id = f.id
    left join produced on produced.factory_id = f.id
    left join wasted on wasted.factory_id = f.id
    left join payroll on payroll.factory_id = f.id
    left join attendance on attendance.factory_id = f.id
    left join staff on staff.factory_id = f.id
    where public.can_access_factory(f.id)
      and not public.is_sales_manager()
      and (p_factory_id is null or f.id = p_factory_id)
    order by f.code
$$;

-- ---------------------------------------------------------------------------
-- 9. Grants + PostgREST schema reload
-- ---------------------------------------------------------------------------
grant execute on function public.is_sales_manager() to authenticated;
grant execute on function public.is_finished_product(uuid) to authenticated;
grant execute on function public.can_issue_production_to_sales(uuid) to authenticated;
grant execute on function public.can_approve_production_to_sales(uuid) to authenticated;
grant execute on function public.production_to_sales_balances(uuid) to authenticated;
grant execute on function public.production_to_sales_issue_receipts(uuid) to authenticated;
grant execute on function public.issue_production_output_to_sales(uuid, uuid, numeric, date, text) to authenticated;
grant execute on function public.approve_production_to_sales_issue(uuid) to authenticated;

revoke all on function public.register_production_to_sales_issue_number() from public, anon, authenticated;
revoke all on function public.is_sales_manager() from public, anon;
revoke all on function public.is_finished_product(uuid) from public, anon;
revoke all on function public.can_issue_production_to_sales(uuid) from public, anon;
revoke all on function public.can_approve_production_to_sales(uuid) from public, anon;
revoke all on function public.production_to_sales_balances(uuid) from public, anon;
revoke all on function public.production_to_sales_issue_receipts(uuid) from public, anon;
revoke all on function public.issue_production_output_to_sales(uuid, uuid, numeric, date, text) from public, anon;
revoke all on function public.approve_production_to_sales_issue(uuid) from public, anon;

notify pgrst, 'reload schema';
