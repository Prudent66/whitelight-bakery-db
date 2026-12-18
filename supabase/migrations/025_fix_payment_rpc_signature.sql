-- ---------------------------------------------------------------------------
-- Migration 025: fix payment RPC signatures for PostgREST named calls.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Requires 024 (or 023). Run after 024 in the
-- Supabase SQL editor ("Run without RLS").
--
-- The clients omit default/null optional arguments, so PostgREST resolves:
--   record_supplier_payment(p_amount, p_method, p_notes, p_payment_date, p_supplier_id)
--   record_sales_payment(p_amount, p_method, p_notes, p_payment_date, p_customer_id)
-- Previously p_reference had no default, so the 5-argument named call could not
-- be found in the schema cache. Recreating both functions with defaults on the
-- trailing optional parameters keeps the database-generated
-- REF-YYYYMM-000001 reference (p_reference is ignored) and lets PostgREST
-- resolve calls with or without p_reference / p_notes.
--
-- Note: the app has no record_customer_payment RPC (sales payments use
-- record_sales_payment) and neither payment RPC accepts p_purchase_order_id.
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
begin
    select s.* into v_supplier from public.suppliers s where s.id = p_supplier_id;
    if not found then
        raise exception 'supplier not found';
    end if;
    if not public.can_manage_supplier_payments(v_supplier.factory_id) then
        raise exception 'only the owner or accounts/payroll officer can record payments';
    end if;
    if coalesce(p_amount, 0) <= 0 then
        raise exception 'payment amount must be positive';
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
begin
    select c.* into v_customer from public.customers c where c.id = p_customer_id;
    if not found then
        raise exception 'customer not found';
    end if;
    if not public.can_record_sales_payment(v_customer.factory_id) then
        raise exception 'not allowed to record payments in this factory';
    end if;
    if coalesce(p_amount, 0) <= 0 then
        raise exception 'payment amount must be positive';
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

comment on function public.record_supplier_payment(uuid, date, numeric, text, text, text) is
    'Records a supplier payment; p_reference is ignored and reference_code is auto-generated (REF-YYYYMM-000001).';
comment on function public.record_sales_payment(uuid, date, numeric, text, text, text) is
    'Records a customer payment; p_reference is ignored and reference_code is auto-generated (REF-YYYYMM-000001).';

revoke all on function public.record_supplier_payment(uuid, date, numeric, text, text, text)
    from public, anon;
revoke all on function public.record_sales_payment(uuid, date, numeric, text, text, text)
    from public, anon;
grant execute on function public.record_supplier_payment(uuid, date, numeric, text, text, text)
    to authenticated;
grant execute on function public.record_sales_payment(uuid, date, numeric, text, text, text)
    to authenticated;

notify pgrst, 'reload schema';
