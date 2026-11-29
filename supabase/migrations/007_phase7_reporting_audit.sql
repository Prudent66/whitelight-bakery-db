-- Phase 7: read-only reporting summaries and capped audit-log inspection.
-- Requires 001-006. Every function is STABLE, SECURITY DEFINER with an empty
-- search_path, and filters through public.can_access_factory(factory_id), so
-- factory staff see only their assigned factory and the owner sees every factory
-- (including any added beyond the initial seven). No factory code/id is hardcoded.
--
-- To avoid bloat, audit and low-stock reads are limited server-side; snapshots
-- return at most one row per accessible factory and company_snapshot() is owner-only.

-- ---------------------------------------------------------------------------
-- Per-factory snapshots (one row per accessible factory)
-- ---------------------------------------------------------------------------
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
                pg_catalog.greatest(coalesce(rb.total, 0) - coalesce(pb.total, 0), 0)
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
                pg_catalog.greatest(coalesce(db.total, 0) - coalesce(pb.total, 0), 0)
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
      and (p_factory_id is null or f.id = p_factory_id)
    order by f.code
$$;

-- ---------------------------------------------------------------------------
-- Company-wide totals: owner only, derived from the same scoped snapshots
-- ---------------------------------------------------------------------------
create or replace function public.company_snapshot()
returns table (
    factory_count integer,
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
language plpgsql
stable
security definer
set search_path = ''
as $$
begin
    if not public.is_owner() then
        raise exception 'company-wide reports require owner access';
    end if;

    return query
    select pg_catalog.count(*)::integer,
        coalesce(pg_catalog.sum(s.stock_value), 0),
        coalesce(pg_catalog.sum(s.low_stock_items), 0)::bigint,
        coalesce(pg_catalog.sum(s.purchasing_spend), 0),
        coalesce(pg_catalog.sum(s.supplier_payables), 0),
        coalesce(pg_catalog.sum(s.sales_revenue), 0),
        coalesce(pg_catalog.sum(s.customer_receivables), 0),
        coalesce(pg_catalog.sum(s.production_output), 0),
        coalesce(pg_catalog.sum(s.production_waste), 0),
        coalesce(pg_catalog.sum(s.payroll_net), 0),
        coalesce(pg_catalog.sum(s.attendance_today), 0)::bigint,
        coalesce(pg_catalog.sum(s.active_staff), 0)::bigint
    from public.factory_snapshots(null) s;
end
$$;

-- ---------------------------------------------------------------------------
-- Low-stock alerts: capped at 100 rows per call
-- ---------------------------------------------------------------------------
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
      and (p_factory_id is null or b.factory_id = p_factory_id)
    order by (i.reorder_threshold - b.quantity) desc, f.code, i.code
    limit pg_catalog.least(pg_catalog.greatest(coalesce(p_limit, 20), 1), 100)
$$;

-- ---------------------------------------------------------------------------
-- Recent audit entries: capped at 200 rows, actor label from profiles only
-- ---------------------------------------------------------------------------
create or replace function public.recent_audit_logs(
    p_limit integer default 50,
    p_factory_id uuid default null
)
returns table (
    id bigint,
    actor_label text,
    action text,
    entity_type text,
    entity_id text,
    factory_id uuid,
    factory_code text,
    details text,
    created_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
    select a.id,
        coalesce(p.full_name, a.actor_id::text, 'system'),
        a.action, a.entity_type, a.entity_id,
        a.factory_id, f.code,
        a.details::text,
        a.created_at
    from public.audit_logs a
    left join public.profiles p on p.id = a.actor_id
    left join public.factories f on f.id = a.factory_id
    where (
        public.is_owner()
        or (a.factory_id is not null and public.can_access_factory(a.factory_id))
    )
      and (p_factory_id is null or a.factory_id = p_factory_id)
    order by a.created_at desc, a.id desc
    limit pg_catalog.least(pg_catalog.greatest(coalesce(p_limit, 50), 1), 200)
$$;

-- ---------------------------------------------------------------------------
-- Grants: read-only, anon gets nothing
-- ---------------------------------------------------------------------------
grant execute on function public.factory_snapshots(uuid) to authenticated;
grant execute on function public.company_snapshot() to authenticated;
grant execute on function public.low_stock_alerts(uuid, integer) to authenticated;
grant execute on function public.recent_audit_logs(integer, uuid) to authenticated;

revoke all on function public.factory_snapshots(uuid),
    public.company_snapshot(), public.low_stock_alerts(uuid, integer),
    public.recent_audit_logs(integer, uuid) from anon;

-- No tables, no writes and no seed data are introduced by Phase 7.
