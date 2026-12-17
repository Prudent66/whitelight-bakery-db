-- ---------------------------------------------------------------------------
-- Migration 026: block payment overpayments and force-hide Stock/Ledger/
-- Transfers from Production Supervisor.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Requires 025 (or 024/023). Run after 025 in the
-- Supabase SQL editor ("Run without RLS").
--
-- Payment rules (004/005/022/023/025 semantics preserved):
--   * record_supplier_payment / record_sales_payment reject any payment where
--     total_paid + amount > total_balance, raising:
--       'The Total Paid must not be greater than the Total Balance.'
--   * owner_update_sales_payment / owner_update_supplier_payment enforce the
--     same total-paid rule after replacing the existing payment amount.
--   * p_reference remains ignored and reference_code stays auto-generated as
--     REF-YYYYMM-000001.
--
-- Production Supervisor rule:
--   * my_module_permissions() never marks stock as granted for a Production
--     Supervisor, even when an allowed ('stock' or 'all') override row exists.
--   * can_manage_transfers() and transfers RLS exclude Production Supervisors
--     even when an override row exists. Stock/Ledger RLS already excludes them
--     from 023.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- 1. Record supplier payment with overpayment guard.
-- ---------------------------------------------------------------------------
create or replace function public.record_supplier_payment(
    p_supplier_id uuid,
    p_payment_date date,
    p_amount numeric,
    p_method text,
    p_reference text default null,
    p_notes text default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_supplier public.suppliers%rowtype;
    v_payment_id uuid;
    v_total_balance numeric;
    v_total_paid numeric;
begin
    select s.* into v_supplier
    from public.suppliers s
    where s.id = p_supplier_id
    for update;
    if not found then
        raise exception 'supplier not found';
    end if;
    if not public.can_manage_supplier_payments(v_supplier.factory_id) then
        raise exception 'only the owner or accounts/payroll officer can record payments';
    end if;
    if coalesce(p_amount, 0) <= 0 then
        raise exception 'payment amount must be positive';
    end if;

    select
        greatest(
            coalesce((
                select pg_catalog.sum(poi.quantity_ordered * poi.unit_cost)
                from public.purchase_orders po
                join public.purchase_order_items poi on poi.purchase_order_id = po.id
                where po.supplier_id = p_supplier_id
                  and po.status <> 'cancelled'
            ), 0),
            coalesce((
                select pg_catalog.sum(gr.quantity * gr.unit_cost)
                from public.goods_receipts gr
                where gr.supplier_id = p_supplier_id
            ), 0)
        ),
        coalesce((
            select pg_catalog.sum(sp.amount)
            from public.supplier_payments sp
            where sp.supplier_id = p_supplier_id
        ), 0)
    into v_total_balance, v_total_paid;

    if v_total_paid + p_amount > v_total_balance then
        raise exception 'The Total Paid must not be greater than the Total Balance.';
    end if;

    insert into public.supplier_payments
        (factory_id, supplier_id, payment_number, payment_date, amount, method, reference, notes, created_by)
    values
        (v_supplier.factory_id, p_supplier_id,
         'PAY-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(pg_catalog.nextval('public.supplier_payment_seq')::text, 6, '0'),
         coalesce(p_payment_date, current_date), p_amount, p_method, null, p_notes, auth.uid())
    returning id into v_payment_id;

    return v_payment_id;
end
$$;

-- ---------------------------------------------------------------------------
-- 2. Record customer/sales payment with overpayment guard.
-- ---------------------------------------------------------------------------
create or replace function public.record_sales_payment(
    p_customer_id uuid,
    p_payment_date date,
    p_amount numeric,
    p_method text,
    p_reference text default null,
    p_notes text default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_customer public.customers%rowtype;
    v_payment_id uuid;
    v_total_balance numeric;
    v_total_paid numeric;
begin
    select c.* into v_customer
    from public.customers c
    where c.id = p_customer_id
    for update;
    if not found then
        raise exception 'customer not found';
    end if;
    if not public.can_record_sales_payment(v_customer.factory_id) then
        raise exception 'not allowed to record payments in this factory';
    end if;
    if coalesce(p_amount, 0) <= 0 then
        raise exception 'payment amount must be positive';
    end if;

    select
        coalesce((
            select pg_catalog.sum(d.quantity * d.unit_price)
            from public.deliveries d
            where d.customer_id = p_customer_id
              and d.status = 'delivered'
        ), 0),
        coalesce((
            select pg_catalog.sum(sp.amount)
            from public.sales_payments sp
            where sp.customer_id = p_customer_id
        ), 0)
    into v_total_balance, v_total_paid;

    if v_total_paid + p_amount > v_total_balance then
        raise exception 'The Total Paid must not be greater than the Total Balance.';
    end if;

    insert into public.sales_payments
        (factory_id, customer_id, payment_number, payment_date, amount, method, reference, notes, created_by)
    values
        (v_customer.factory_id, p_customer_id,
         'SPA-' || pg_catalog.to_char(now(), 'YYYYMM') || '-' ||
             pg_catalog.lpad(pg_catalog.nextval('public.sales_payment_seq')::text, 6, '0'),
         coalesce(p_payment_date, current_date), p_amount, p_method, null, p_notes, auth.uid())
    returning id into v_payment_id;

    return v_payment_id;
end
$$;

-- ---------------------------------------------------------------------------
-- 3. Owner payment corrections must not create/increase overpayment either.
--    Keeping reference_code generation intact (reference is ignored).
-- ---------------------------------------------------------------------------
create or replace function public.owner_update_sales_payment(
    p_payment_id uuid,
    p_payment_date date,
    p_amount numeric,
    p_method text,
    p_reference text default null,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_row public.sales_payments;
    v_method text := lower(btrim(coalesce(p_method, '')));
    v_total_balance numeric;
    v_total_paid_without numeric;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can correct sales payments';
    end if;
    if p_amount is null or p_amount <= 0 then
        raise exception 'Payment amount must be greater than zero';
    end if;
    if v_method not in ('cash', 'bank_transfer', 'cheque', 'pos', 'other') then
        raise exception 'Unsupported payment method';
    end if;

    select * into v_row from public.sales_payments where id = p_payment_id for update;
    if not found then
        raise exception 'Sales payment not found';
    end if;

    select
        coalesce((
            select pg_catalog.sum(d.quantity * d.unit_price)
            from public.deliveries d
            where d.customer_id = v_row.customer_id
              and d.status = 'delivered'
        ), 0),
        coalesce((
            select pg_catalog.sum(sp.amount)
            from public.sales_payments sp
            where sp.customer_id = v_row.customer_id
              and sp.id <> p_payment_id
        ), 0)
    into v_total_balance, v_total_paid_without;

    if v_total_paid_without + p_amount > v_total_balance then
        raise exception 'The Total Paid must not be greater than the Total Balance.';
    end if;

    update public.sales_payments
    set payment_date = coalesce(p_payment_date, payment_date),
        amount = p_amount,
        method = v_method,
        reference = null,
        notes = nullif(btrim(coalesce(p_notes, '')), '')
    where id = p_payment_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_correct_sales_payment', 'sales_payment', p_payment_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_amount', v_row.amount, 'new_amount', p_amount,
            'old_method', v_row.method, 'new_method', v_method
        )
    );
end
$$;

create or replace function public.owner_update_supplier_payment(
    p_payment_id uuid,
    p_payment_date date,
    p_amount numeric,
    p_method text,
    p_reference text default null,
    p_notes text default null
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_row public.supplier_payments;
    v_method text := lower(btrim(coalesce(p_method, '')));
    v_total_balance numeric;
    v_total_paid_without numeric;
begin
    if not public.is_owner() then
        raise exception 'Only the owner can correct supplier payments';
    end if;
    if p_amount is null or p_amount <= 0 then
        raise exception 'Payment amount must be greater than zero';
    end if;
    if v_method not in ('cash', 'bank_transfer', 'cheque', 'other') then
        raise exception 'Unsupported payment method';
    end if;

    select * into v_row from public.supplier_payments where id = p_payment_id for update;
    if not found then
        raise exception 'Supplier payment not found';
    end if;

    select
        greatest(
            coalesce((
                select pg_catalog.sum(poi.quantity_ordered * poi.unit_cost)
                from public.purchase_orders po
                join public.purchase_order_items poi on poi.purchase_order_id = po.id
                where po.supplier_id = v_row.supplier_id
                  and po.status <> 'cancelled'
            ), 0),
            coalesce((
                select pg_catalog.sum(gr.quantity * gr.unit_cost)
                from public.goods_receipts gr
                where gr.supplier_id = v_row.supplier_id
            ), 0)
        ),
        coalesce((
            select pg_catalog.sum(sp.amount)
            from public.supplier_payments sp
            where sp.supplier_id = v_row.supplier_id
              and sp.id <> p_payment_id
        ), 0)
    into v_total_balance, v_total_paid_without;

    if v_total_paid_without + p_amount > v_total_balance then
        raise exception 'The Total Paid must not be greater than the Total Balance.';
    end if;

    update public.supplier_payments
    set payment_date = coalesce(p_payment_date, payment_date),
        amount = p_amount,
        method = v_method,
        reference = null,
        notes = nullif(btrim(coalesce(p_notes, '')), '')
    where id = p_payment_id;

    insert into public.audit_logs (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(), 'owner_correct_supplier_payment', 'supplier_payment', p_payment_id::text,
        v_row.factory_id,
        jsonb_build_object(
            'old_amount', v_row.amount, 'new_amount', p_amount,
            'old_method', v_row.method, 'new_method', v_method
        )
    );
end
$$;

-- ---------------------------------------------------------------------------
-- 4. Force-hide Stock/Ledger/Transfers from Production Supervisor.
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
            and not (
                m.module = 'stock'
                and exists (
                    select 1 from public.profiles p
                    where p.id = auth.uid()
                      and p.is_active
                      and p.role = 'production_supervisor'
                )
            )
            and exists (
                select 1 from public.user_module_restrictions r
                where r.user_id = auth.uid()
                  and not r.is_blocked
                  and (r.module = 'all' or r.module = m.module)
            )
        ) as granted
    from (values ('payroll'), ('stock'), ('purchasing'), ('sales'), ('production'), ('reports'))
        as m(module)
$$;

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
              and p.role <> 'production_supervisor'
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

drop policy if exists "transfers_select_scoped" on public.inter_factory_transfers;
create policy "transfers_select_scoped" on public.inter_factory_transfers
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
);

-- ---------------------------------------------------------------------------
-- 5. Comments, strict grants and PostgREST schema reload.
-- ---------------------------------------------------------------------------
comment on function public.record_supplier_payment(uuid, date, numeric, text, text, text) is
    'Records a supplier payment; blocks overpayment above Total Balance; p_reference is ignored and reference_code is auto-generated (REF-YYYYMM-000001).';
comment on function public.record_sales_payment(uuid, date, numeric, text, text, text) is
    'Records a customer payment; blocks overpayment above Total Balance; p_reference is ignored and reference_code is auto-generated (REF-YYYYMM-000001).';
comment on function public.owner_update_sales_payment(uuid, date, numeric, text, text, text) is
    'Owner correction for a sales payment; blocks total paid above Total Balance.';
comment on function public.owner_update_supplier_payment(uuid, date, numeric, text, text, text) is
    'Owner correction for a supplier payment; blocks total paid above Total Balance.';

revoke all on function public.record_supplier_payment(uuid, date, numeric, text, text, text)
    from public, anon;
revoke all on function public.record_sales_payment(uuid, date, numeric, text, text, text)
    from public, anon;
revoke all on function public.owner_update_sales_payment(uuid, date, numeric, text, text, text)
    from public, anon;
revoke all on function public.owner_update_supplier_payment(uuid, date, numeric, text, text, text)
    from public, anon;
revoke all on function public.my_module_permissions() from public, anon;
revoke all on function public.can_manage_transfers(uuid) from public, anon;

grant execute on function public.record_supplier_payment(uuid, date, numeric, text, text, text)
    to authenticated;
grant execute on function public.record_sales_payment(uuid, date, numeric, text, text, text)
    to authenticated;
grant execute on function public.owner_update_sales_payment(uuid, date, numeric, text, text, text)
    to authenticated;
grant execute on function public.owner_update_supplier_payment(uuid, date, numeric, text, text, text)
    to authenticated;
grant execute on function public.my_module_permissions() to authenticated;
grant execute on function public.can_manage_transfers(uuid) to authenticated;

notify pgrst, 'reload schema';
