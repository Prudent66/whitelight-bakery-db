-- ============================================================
-- PHASE 4 FIX: block direct status changes on stock-affecting
-- purchasing documents. Receipt posting, return posting and
-- invoice payment MUST go through the controlled functions
-- (which run as the table owner). Client sessions cannot flip
-- statuses via direct UPDATE.
-- ============================================================

create or replace function public.guard_purchasing_status()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.status is distinct from old.status
     and current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    raise exception '% status can only be changed through posting functions', tg_table_name;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_grn_status on public.goods_receipts;
create trigger trg_guard_grn_status before update on public.goods_receipts
  for each row execute function public.guard_purchasing_status();

drop trigger if exists trg_guard_ret_status on public.purchase_returns;
create trigger trg_guard_ret_status before update on public.purchase_returns
  for each row execute function public.guard_purchasing_status();

-- Invoices: paid_amount and status also protected (payments via RPC)
create or replace function public.guard_invoice_status()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin')
     and (new.status is distinct from old.status
          or new.paid_amount is distinct from old.paid_amount) then
    raise exception 'Invoice payment status can only change through the payment function';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_inv_status on public.supplier_invoices;
create trigger trg_guard_inv_status before update on public.supplier_invoices
  for each row execute function public.guard_invoice_status();
