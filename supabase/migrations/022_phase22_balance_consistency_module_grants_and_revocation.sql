-- ---------------------------------------------------------------------------
-- Migration 022: Consistent supplier balances / payment reconciliation,
-- explicit revocation timestamps and explicit per-user module grants.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Migrations 001-021 are untouched.
-- Run this file after 021 in the Supabase SQL editor.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- 1. Explicit revocation timestamp on temporary edit grants. Revocation still
--    flips is_active = false so every backend/RPC check rejects it immediately;
--    revoked_at lets the owner UI distinguish a revoked grant from a consumed
--    or expired one.
-- ---------------------------------------------------------------------------
alter table public.record_edit_grants
    add column if not exists revoked_at timestamptz;

create or replace function public.owner_revoke_edit_permission(
    p_grant_id uuid
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_grant public.record_edit_grants;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can revoke edit permissions';
    end if;

    select * into v_grant from public.record_edit_grants where id = p_grant_id;
    if not found then
        raise exception 'Edit permission not found';
    end if;

    update public.record_edit_grants
    set is_active = false,
        revoked_at = coalesce(revoked_at, now())
    where id = p_grant_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'revoke_edit_permission', 'record_edit_grant', p_grant_id::text,
        v_grant.factory_id, jsonb_build_object('record_type', v_grant.record_type)
    );
end
$$;

grant execute on function public.owner_revoke_edit_permission(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- 2. Supplier balances derive the liability from the purchase-order value
--    (non-cancelled orders) as well as received goods. Editing an order line
--    up or down therefore updates Total / Paid / Outstanding immediately even
--    if a receipt row lags, and outstanding is clamped at zero instead of
--    going negative. `overpaid` makes any excess payment explicit instead of
--    silently disappearing.
--
--    Column list grows by ordered_total and overpaid, so the function is
--    dropped and recreated (nothing else depends on it).
-- ---------------------------------------------------------------------------
drop function if exists public.supplier_balances(uuid);

create or replace function public.supplier_balances(p_factory_id uuid default null)
returns table (
    supplier_id uuid,
    supplier_code text,
    supplier_name text,
    received_total numeric,
    paid_total numeric,
    outstanding numeric,
    ordered_total numeric,
    overpaid numeric
)
language sql
stable
security definer
set search_path = ''
as $$
    with ordered as (
        select po.supplier_id, pg_catalog.sum(poi.quantity_ordered * poi.unit_cost) as total
        from public.purchase_orders po
        join public.purchase_order_items poi on poi.purchase_order_id = po.id
        where po.status <> 'cancelled'
        group by po.supplier_id
    ),
    received as (
        select gr.supplier_id, pg_catalog.sum(gr.quantity * gr.unit_cost) as total
        from public.goods_receipts gr
        group by gr.supplier_id
    ),
    paid as (
        select sp.supplier_id, pg_catalog.sum(sp.amount) as total
        from public.supplier_payments sp
        group by sp.supplier_id
    )
    select s.id, s.code, s.name,
        coalesce(received.total, 0) as received_total,
        coalesce(paid.total, 0) as paid_total,
        greatest(
            0,
            greatest(coalesce(ordered.total, 0), coalesce(received.total, 0))
                - coalesce(paid.total, 0)
        ) as outstanding,
        coalesce(ordered.total, 0) as ordered_total,
        greatest(
            0,
            coalesce(paid.total, 0)
                - greatest(coalesce(ordered.total, 0), coalesce(received.total, 0))
        ) as overpaid
    from public.suppliers s
    left join ordered on ordered.supplier_id = s.id
    left join received on received.supplier_id = s.id
    left join paid on paid.supplier_id = s.id
    where public.can_access_factory(s.factory_id)
      and (p_factory_id is null or s.factory_id = p_factory_id)
    order by s.code
$$;

grant execute on function public.supplier_balances(uuid) to authenticated;
revoke all on function public.supplier_balances(uuid) from anon;

-- ---------------------------------------------------------------------------
-- 3. Module permissions now expose both the effective blocked state
--    (`allowed`, unchanged = not blocked) and `granted` = an explicit owner
--    `allowed` (is_blocked = false) override for that user. The clients use
--    `granted` to surface a module the user's role would not normally see,
--    while a blocked module stays hidden and inaccessible everywhere.
-- ---------------------------------------------------------------------------
drop function if exists public.my_module_permissions();

create or replace function public.my_module_permissions()
returns table (module text, allowed boolean, granted boolean)
language sql
stable
security definer
set search_path = ''
as $$
    select m.module,
        public.module_allowed(m.module) as allowed,
        (
            public.module_allowed(m.module)
            and exists (
                select 1
                from public.user_module_restrictions r
                where r.user_id = auth.uid()
                  and not r.is_blocked
                  and (r.module = 'all' or r.module = m.module)
            )
        ) as granted
    from (values ('payroll'), ('stock'), ('purchasing'), ('sales'), ('production'), ('reports'))
        as m(module)
$$;

grant execute on function public.my_module_permissions() to authenticated;
revoke all on function public.my_module_permissions() from anon;

notify pgrst, 'reload schema';
