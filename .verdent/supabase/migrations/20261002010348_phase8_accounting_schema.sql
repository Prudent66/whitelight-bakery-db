-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 8 SCHEMA (ACCOUNTING)
-- Chart of Accounts / Journal Entries / Journal Lines /
-- Accounting Mappings / Posting Engine
--
-- ADDITIVE accounting-representation layer only. References the
-- EXISTING Phase 4/5/6/7 operational tables via source_type +
-- source_id. Reuses financial_periods (Phase 7), can_access_factory,
-- has_permission, audit_logs. No operational tables are modified
-- except one ADDITIVE nullable column (expense_categories.account_id)
-- for expense-account mapping.
-- ============================================================

-- ---------- Permissions (new codes; action must be view/manage) ----------
insert into public.permissions (code, module, action)
values ('accounting.view', 'accounting', 'view'),
       ('accounting.manage', 'accounting', 'manage')
on conflict do nothing;

insert into public.role_permissions (role_id, permission_id)
select r.id, p.id
from public.roles r
join public.permissions p on p.code in ('accounting.view', 'accounting.manage')
where (r.code = 'owner' and p.code in ('accounting.view', 'accounting.manage'))
   or (r.code = 'accountant' and p.code in ('accounting.view', 'accounting.manage'))
on conflict do nothing;

-- ---------- Chart of Accounts ----------
create table if not exists public.chart_of_accounts (
  id uuid primary key default gen_random_uuid(),
  account_code text not null unique,
  account_name text not null unique,
  account_type text not null
    check (account_type in ('asset', 'liability', 'equity', 'revenue', 'cogs', 'expense')),
  parent_account_id uuid references public.chart_of_accounts(id),
  normal_balance text not null check (normal_balance in ('debit', 'credit')),
  description text,
  is_system_account boolean not null default false,
  is_active boolean not null default true,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Client guard: posted history is never carried on accounts; block
-- deactivation with history? History check happens in the RPC. Client
-- edits limited to accounting.manage via RLS; no delete policy at all.
create policy coa_select on public.chart_of_accounts
  for select to authenticated using (public.has_permission('accounting.view'));
create policy coa_insert on public.chart_of_accounts
  for insert to authenticated with check (public.has_permission('accounting.manage'));
create policy coa_update on public.chart_of_accounts
  for update to authenticated
  using (public.has_permission('accounting.manage'))
  with check (public.has_permission('accounting.manage'));

-- ---------- Journal Entries ----------
create sequence if not exists public.je_number_seq start 1;

create table if not exists public.journal_entries (
  id uuid primary key default gen_random_uuid(),
  journal_number text not null unique,
  journal_date date not null default current_date,
  description text not null,
  source_type text not null,
  source_id uuid,
  factory_id uuid not null references public.factories(id),
  status text not null default 'draft'
    check (status in ('draft', 'posted', 'reversed')),
  total_debit numeric(16, 4) not null default 0 check (total_debit >= 0),
  total_credit numeric(16, 4) not null default 0 check (total_credit >= 0),
  reversal_of_id uuid references public.journal_entries(id),
  posted_at timestamptz,
  posted_by uuid references public.profiles(id),
  reversed_at timestamptz,
  reversed_by uuid references public.profiles(id),
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_je_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.journal_number is null or new.journal_number = '' then
    new.journal_number := 'JE-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.je_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_je_number on public.journal_entries;
create trigger trg_assign_je_number
  before insert on public.journal_entries
  for each row execute function public.assign_je_number();

-- One accounting posting per source transaction (reversal entries carry
-- reversal_of_id and are excluded from this index)
create unique index if not exists uq_journal_source_posting
  on public.journal_entries (source_type, source_id)
  where source_id is not null and reversal_of_id is null;

-- Posted/reversed journals are immutable for clients
create or replace function public.guard_journal_immutable()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if old.status <> 'draft' then
      raise exception 'Posted accounting history cannot be modified';
    end if;
    if new.status is distinct from old.status then
      raise exception 'Journal status can only change through the posting functions';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_journal_immutable on public.journal_entries;
create trigger trg_guard_journal_immutable
  before update on public.journal_entries
  for each row execute function public.guard_journal_immutable();

-- ---------- Journal Lines ----------
create table if not exists public.journal_entry_lines (
  id uuid primary key default gen_random_uuid(),
  journal_entry_id uuid not null references public.journal_entries(id) on delete cascade,
  account_id uuid not null references public.chart_of_accounts(id),
  debit numeric(16, 4) not null default 0 check (debit >= 0),
  credit numeric(16, 4) not null default 0 check (credit >= 0),
  description text,
  factory_id uuid not null references public.factories(id),
  created_at timestamptz not null default now(),
  check (debit = 0 or credit = 0)
);

create or replace function public.guard_journal_line_immutable()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_status text;
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    select status into v_status from public.journal_entries where id = coalesce(new.journal_entry_id, old.journal_entry_id);
    if coalesce(v_status, 'posted') <> 'draft' then
      raise exception 'Posted accounting history cannot be modified';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_je_line on public.journal_entry_lines;
create trigger trg_guard_je_line
  before update or delete on public.journal_entry_lines
  for each row execute function public.guard_journal_line_immutable();

-- ---------- Accounting Mappings ----------
create table if not exists public.accounting_mappings (
  id uuid primary key default gen_random_uuid(),
  mapping_key text not null,
  payment_method text,
  debit_account_id uuid not null references public.chart_of_accounts(id),
  credit_account_id uuid not null references public.chart_of_accounts(id),
  is_active boolean not null default true,
  notes text,
  created_at timestamptz not null default now(),
  unique (mapping_key, payment_method)
);

create policy map_select on public.accounting_mappings
  for select to authenticated using (public.has_permission('accounting.view'));
create policy map_write on public.accounting_mappings
  for all to authenticated
  using (public.has_permission('accounting.manage'))
  with check (public.has_permission('accounting.manage'));

-- ---------- Expense category → account mapping (ADDITIVE column) ----------
alter table public.expense_categories
  add column if not exists account_id uuid references public.chart_of_accounts(id);

-- ---------- Helper: payment method → cash/bank account key ----------
-- ============================================================
-- POSTING ENGINE
-- ============================================================

-- Generic posting function: creates and posts a balanced journal atomically.
create or replace function public.post_journal(
  p_factory_id uuid,
  p_journal_date date,
  p_description text,
  p_source_type text,
  p_source_id uuid,
  p_lines jsonb
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_je public.journal_entries;
  v_line jsonb;
  v_debit numeric(16, 4) := 0;
  v_credit numeric(16, 4) := 0;
  v_line_count int := 0;
  v_acct record;
  v_je_number text;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('accounting.manage'), false) then
      raise exception 'You are not authorized to post accounting journals';
    end if;
  end if;

  if p_source_id is not null then
    if exists (
      select 1 from public.journal_entries
      where source_type = p_source_type and source_id = p_source_id
        and status in ('posted', 'reversed') and reversal_of_id is null
    ) then
      raise exception 'Source transaction has already been posted';
    end if;
  end if;

  if not public.period_is_open(coalesce(p_journal_date, current_date)) then
    raise exception 'Accounting period is finalized';
  end if;

  if p_lines is null or jsonb_array_length(p_lines) < 2 then
    raise exception 'A journal needs at least two lines';
  end if;

  insert into public.journal_entries (factory_id, journal_date, description, source_type, source_id, status, created_by)
  values (p_factory_id, coalesce(p_journal_date, current_date), p_description, p_source_type, p_source_id, 'draft', v_uid)
  returning * into v_je;

  for v_line in select * from jsonb_array_elements(p_lines)
  loop
    select is_active, normal_balance into v_acct
    from public.chart_of_accounts where id = (v_line->>'account_id')::uuid;
    if v_acct.is_active is null then
      raise exception 'Journal line references an unknown account';
    end if;
    if not v_acct.is_active then
      raise exception 'Account is inactive';
    end if;
    if coalesce((v_line->>'debit')::numeric, 0) < 0 or coalesce((v_line->>'credit')::numeric, 0) < 0 then
      raise exception 'Journal amounts cannot be negative';
    end if;
    if coalesce((v_line->>'debit')::numeric, 0) > 0 and coalesce((v_line->>'credit')::numeric, 0) > 0 then
      raise exception 'A line cannot have both debit and credit';
    end if;

    insert into public.journal_entry_lines (journal_entry_id, account_id, debit, credit, description, factory_id)
    values (v_je.id, (v_line->>'account_id')::uuid,
      coalesce((v_line->>'debit')::numeric, 0), coalesce((v_line->>'credit')::numeric, 0),
      v_line->>'description', p_factory_id);

    v_debit := v_debit + coalesce((v_line->>'debit')::numeric, 0);
    v_credit := v_credit + coalesce((v_line->>'credit')::numeric, 0);
    v_line_count := v_line_count + 1;
  end loop;

  if v_debit <> v_credit then
    raise exception 'Journal is not balanced (debits %.4f, credits %.4f)', v_debit, v_credit;
  end if;
  if v_debit = 0 then
    raise exception 'Journal total cannot be zero';
  end if;

  update public.journal_entries
  set status = 'posted', total_debit = v_debit, total_credit = v_credit,
    posted_at = now(), posted_by = v_uid, updated_at = now()
  where id = v_je.id
  returning journal_number into v_je_number;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'post', 'journal_entry', v_je_number,
    jsonb_build_object('source_type', p_source_type, 'source_id', p_source_id,
      'factory', p_factory_id, 'total', v_debit));

  return v_je_number;
end;
$$;

-- Reverse a posted journal (mirror entry; double reversal rejected)
create or replace function public.reverse_journal_entry(p_journal_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_je public.journal_entries;
  v_line record;
  v_lines jsonb := '[]'::jsonb;
  v_rev_number text;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('accounting.manage'), false) then
      raise exception 'You are not authorized to reverse accounting journals';
    end if;
  end if;

  select * into v_je from public.journal_entries where id = p_journal_id for update;
  if v_je.id is null then
    raise exception 'Journal not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_je.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_je.status <> 'posted' then
    raise exception 'Cannot reverse an already reversed or unposted journal';
  end if;
  if exists (select 1 from public.journal_entries where reversal_of_id = v_je.id) then
    raise exception 'Cannot reverse an already reversed journal';
  end if;
  if not public.period_is_open(v_je.journal_date) then
    raise exception 'Accounting period is finalized';
  end if;

  for v_line in
    select account_id, debit, credit, description
    from public.journal_entry_lines where journal_entry_id = v_je.id
  loop
    v_lines := v_lines || jsonb_build_object(
      'account_id', v_line.account_id,
      'debit', v_line.credit,
      'credit', v_line.debit,
      'description', coalesce(v_line.description, 'Reversal')
    );
  end loop;

  update public.journal_entries
  set status = 'reversed', reversed_at = now(), reversed_by = v_uid, updated_at = now()
  where id = v_je.id;

  v_rev_number := public.post_journal(
    v_je.factory_id, current_date,
    'Reversal of ' || v_je.journal_number || ': ' || v_je.description,
    v_je.source_type || '_reversal',
    v_je.source_id,
    v_lines
  );

  update public.journal_entries set reversal_of_id = v_je.id
  where journal_number = v_rev_number;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'reverse', 'journal_entry', v_rev_number,
    jsonb_build_object('original', v_je.journal_number));

  return v_rev_number;
end;
$$;

-- ---------- Source posting functions (build lines from operational data) ----------

create or replace function public.post_sale_journal(p_sale_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_sale record;
  v_ar uuid; v_rev uuid;
  v_factory uuid;
begin
  select s.*, c.customer_name into v_sale
  from public.sales_orders s join public.customers c on c.id = s.customer_id
  where s.id = p_sale_id;
  if v_sale.sale_number is null then
    raise exception 'Sale not found';
  end if;
  if v_sale.status in ('draft', 'cancelled', 'reversed') then
    raise exception 'Only confirmed or fulfilled sales can be posted to accounting';
  end if;
  v_factory := v_sale.factory_id;
  select id into v_ar from public.chart_of_accounts where account_code = '1300';
  select id into v_rev from public.chart_of_accounts where account_code = '4000';
  return public.post_journal(v_factory, v_sale.sale_date,
    'Sale ' || v_sale.sale_number || ' — ' || v_sale.customer_name,
    'sale', p_sale_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_ar, 'debit', v_sale.total_amount, 'description', 'Accounts Receivable'),
      jsonb_build_object('account_id', v_rev, 'credit', v_sale.total_amount, 'description', 'Sales Revenue')
    ));
end;
$$;

create or replace function public.post_sale_cogs_journal(p_sale_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_sale record;
  v_cogs numeric(16, 4);
  v_fg uuid; v_cogs_acct uuid;
  v_factory uuid;
begin
  select * into v_sale from public.sales_orders where id = p_sale_id;
  if v_sale.sale_number is null then
    raise exception 'Sale not found';
  end if;
  v_factory := v_sale.factory_id;

  -- COGS from the AUTHORITATIVE inventory ledger (WAC cost basis)
  select coalesce(sum(m.quantity * m.unit_cost), 0) into v_cogs
  from public.inventory_movements m
  where m.reference_type = 'sale_fulfillment'
    and m.reference_number in (
      select f.fulfillment_number from public.sale_fulfillments f
      where f.sale_id = p_sale_id and f.status = 'posted'
    )
    and m.status = 'posted';
  if v_cogs = 0 then
    raise exception 'No posted fulfillment inventory cost found for this sale';
  end if;

  select id into v_cogs_acct from public.chart_of_accounts where account_code = '5000';
  select id into v_fg from public.chart_of_accounts where account_code = '1402';
  return public.post_journal(v_factory, v_sale.sale_date,
    'COGS for sale ' || v_sale.sale_number,
    'sale_cogs', p_sale_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_cogs_acct, 'debit', v_cogs, 'description', 'Cost of Goods Sold'),
      jsonb_build_object('account_id', v_fg, 'credit', v_cogs, 'description', 'Finished Goods Inventory')
    ));
end;
$$;

create or replace function public.post_customer_payment_journal(p_payment_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_pay record;
  v_cash uuid; v_bank uuid; v_pos uuid; v_ar uuid;
  v_debit_acct uuid;
  v_method text;
begin
  select * into v_pay from public.customer_payments where id = p_payment_id;
  if v_pay.payment_number is null then
    raise exception 'Customer payment not found';
  end if;
  v_method := v_pay.payment_method;
  select id into v_cash from public.chart_of_accounts where account_code = '1100';
  select id into v_bank from public.chart_of_accounts where account_code = '1200';
  select id into v_pos from public.chart_of_accounts where account_code = '1150';
  select id into v_ar from public.chart_of_accounts where account_code = '1300';
  v_debit_acct := case v_method when 'bank_transfer' then v_bank when 'pos' then v_pos else v_cash end;
  return public.post_journal(v_pay.factory_id, v_pay.payment_date,
    'Customer payment ' || v_pay.payment_number,
    'customer_payment', p_payment_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_debit_acct, 'debit', v_pay.amount, 'description', 'Cash/Bank'),
      jsonb_build_object('account_id', v_ar, 'credit', v_pay.amount, 'description', 'Accounts Receivable')
    ));
end;
$$;

create or replace function public.post_sales_return_journal(p_return_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_ret record;
  v_rev_value numeric(16, 4);
  v_cost_value numeric(16, 4);
  v_ar uuid; v_rev uuid; v_fg uuid; v_cogs_acct uuid;
begin
  select * into v_ret from public.sales_returns where id = p_return_id;
  if v_ret.return_number is null then
    raise exception 'Sales return not found';
  end if;
  if v_ret.status <> 'posted' then
    raise exception 'Only posted sales returns can be posted to accounting';
  end if;
  v_rev_value := v_ret.quantity * v_ret.unit_price;

  -- Cost basis from the authoritative ledger
  select coalesce(sum(m.quantity * m.unit_cost), 0) into v_cost_value
  from public.inventory_movements m
  where m.reference_type = 'sales_return'
    and m.reference_number = v_ret.return_number
    and m.status = 'posted';

  select id into v_ar from public.chart_of_accounts where account_code = '1300';
  select id into v_rev from public.chart_of_accounts where account_code = '4000';
  select id into v_fg from public.chart_of_accounts where account_code = '1402';
  select id into v_cogs_acct from public.chart_of_accounts where account_code = '5000';

  return public.post_journal(v_ret.factory_id, v_ret.created_at::date,
    'Sales return ' || v_ret.return_number,
    'sales_return', p_return_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_rev, 'debit', v_rev_value, 'description', 'Sales Returns'),
      jsonb_build_object('account_id', v_ar, 'credit', v_rev_value, 'description', 'Accounts Receivable'),
      jsonb_build_object('account_id', v_fg, 'debit', v_cost_value, 'description', 'Finished Goods Inventory'),
      jsonb_build_object('account_id', v_cogs_acct, 'credit', v_cost_value, 'description', 'COGS reversal')
    ));
end;
$$;

create or replace function public.post_purchase_receipt_journal(p_receipt_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_rec record;
  v_value numeric(16, 4);
  v_rm uuid; v_ap uuid;
begin
  select * into v_rec from public.goods_receipts where id = p_receipt_id;
  if v_rec.receipt_number is null then
    raise exception 'Goods receipt not found';
  end if;
  if v_rec.status <> 'posted' then
    raise exception 'Only posted goods receipts can be posted to accounting';
  end if;

  select coalesce(sum(m.quantity * m.unit_cost), 0) into v_value
  from public.inventory_movements m
  where m.reference_type = 'goods_receipt'
    and m.reference_number = v_rec.receipt_number
    and m.status = 'posted';
  if v_value = 0 then
    raise exception 'No posted inventory value found for this receipt';
  end if;

  select id into v_rm from public.chart_of_accounts where account_code = '1401';
  select id into v_ap from public.chart_of_accounts where account_code = '2100';
  return public.post_journal(v_rec.factory_id, v_rec.receipt_date,
    'Goods receipt ' || v_rec.receipt_number,
    'purchase_receipt', p_receipt_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_rm, 'debit', v_value, 'description', 'Raw Materials Inventory'),
      jsonb_build_object('account_id', v_ap, 'credit', v_value, 'description', 'Accounts Payable')
    ));
end;
$$;

create or replace function public.post_supplier_payment_journal(p_payment_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_pay record;
  v_cash uuid; v_bank uuid; v_pos uuid; v_ap uuid;
  v_debit_acct uuid;
begin
  select * into v_pay from public.supplier_payments where id = p_payment_id;
  if v_pay.payment_number is null then
    raise exception 'Supplier payment not found';
  end if;
  select id into v_cash from public.chart_of_accounts where account_code = '1100';
  select id into v_bank from public.chart_of_accounts where account_code = '1200';
  select id into v_pos from public.chart_of_accounts where account_code = '1150';
  select id into v_ap from public.chart_of_accounts where account_code = '2100';
  v_debit_acct := case v_pay.payment_method when 'bank_transfer' then v_bank when 'pos' then v_pos else v_cash end;
  return public.post_journal(v_pay.factory_id, v_pay.payment_date,
    'Supplier payment ' || v_pay.payment_number,
    'supplier_payment', p_payment_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_ap, 'debit', v_pay.amount, 'description', 'Accounts Payable'),
      jsonb_build_object('account_id', v_debit_acct, 'credit', v_pay.amount, 'description', 'Cash/Bank')
    ));
end;
$$;

create or replace function public.post_purchase_return_journal(p_return_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_ret record;
  v_value numeric(16, 4);
  v_rm uuid; v_ap uuid;
begin
  select * into v_ret from public.purchase_returns where id = p_return_id;
  if v_ret.return_number is null then
    raise exception 'Purchase return not found';
  end if;
  if v_ret.status <> 'posted' then
    raise exception 'Only posted purchase returns can be posted to accounting';
  end if;

  select coalesce(sum(m.quantity * m.unit_cost), 0) into v_value
  from public.inventory_movements m
  where m.reference_type = 'purchase_return'
    and m.reference_number = v_ret.return_number
    and m.status = 'posted';

  select id into v_ap from public.chart_of_accounts where account_code = '2100';
  select id into v_rm from public.chart_of_accounts where account_code = '1401';
  return public.post_journal(v_ret.factory_id, v_ret.created_at::date,
    'Purchase return ' || v_ret.return_number,
    'purchase_return', p_return_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_ap, 'debit', v_value, 'description', 'Accounts Payable'),
      jsonb_build_object('account_id', v_rm, 'credit', v_value, 'description', 'Inventory')
    ));
end;
$$;

-- Production: one journal per COMPLETED batch (consumption + output + waste).
-- WIP nets to zero because Phase 6 values output at actual material cost.
create or replace function public.post_production_batch_journal(p_batch_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_batch record;
  v_consumption numeric(16, 4);
  v_output numeric(16, 4);
  v_waste numeric(16, 4);
  v_rm uuid; v_fg uuid; v_wip uuid; v_waste_acct uuid;
  v_lines jsonb := '[]'::jsonb;
begin
  select * into v_batch from public.production_batches where id = p_batch_id;
  if v_batch.batch_number is null then
    raise exception 'Production batch not found';
  end if;
  if v_batch.status <> 'completed' then
    raise exception 'Only completed production batches can be posted to accounting';
  end if;

  select coalesce(sum(quantity * unit_cost), 0) into v_consumption from public.batch_consumptions where batch_id = p_batch_id;
  select coalesce(sum(m.quantity * m.unit_cost), 0) into v_output
  from public.inventory_movements m
  where m.id = v_batch.output_movement_id and m.status = 'posted';
  select coalesce(sum(w.quantity * w.unit_cost), 0) into v_waste
  from public.production_waste w
  where w.batch_id = p_batch_id and w.status = 'posted' and w.movement_id is not null;

  if v_consumption = 0 then
    raise exception 'Batch has no posted material consumption';
  end if;

  select id into v_rm from public.chart_of_accounts where account_code = '1401';
  select id into v_fg from public.chart_of_accounts where account_code = '1402';
  select id into v_wip from public.chart_of_accounts where account_code = '5100';
  select id into v_waste_acct from public.chart_of_accounts where account_code = '5200';

  v_lines := v_lines || jsonb_build_array(
    jsonb_build_object('account_id', v_wip, 'debit', v_consumption, 'description', 'Production WIP'),
    jsonb_build_object('account_id', v_rm, 'credit', v_consumption, 'description', 'Raw Materials consumed')
  );
  if v_output > 0 then
    v_lines := v_lines || jsonb_build_array(
      jsonb_build_object('account_id', v_fg, 'debit', v_output, 'description', 'Finished Goods produced'),
      jsonb_build_object('account_id', v_wip, 'credit', v_output, 'description', 'WIP transferred out')
    );
  end if;
  if v_waste > 0 then
    v_lines := v_lines || jsonb_build_array(
      jsonb_build_object('account_id', v_waste_acct, 'debit', v_waste, 'description', 'Production Waste'),
      jsonb_build_object('account_id', v_rm, 'credit', v_waste, 'description', 'Raw Materials wasted')
    );
  end if;

  return public.post_journal(v_batch.factory_id, v_batch.batch_date,
    'Production batch ' || v_batch.batch_number,
    'production_batch', p_batch_id,
    v_lines);
end;
$$;

create or replace function public.post_expense_journal(p_expense_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_exp record;
  v_acct uuid; v_ap uuid;
begin
  select e.*, c.category_name, c.account_id as mapped_account
  into v_exp
  from public.expenses e join public.expense_categories c on c.id = e.category_id
  where e.id = p_expense_id;
  if v_exp.expense_number is null then
    raise exception 'Expense not found';
  end if;
  if v_exp.status not in ('approved', 'paid') then
    raise exception 'Only approved or paid expenses can be posted to accounting';
  end if;
  if v_exp.mapped_account is null then
    raise exception 'Expense category % has no accounting account mapped', v_exp.category_name;
  end if;
  v_acct := v_exp.mapped_account;
  select id into v_ap from public.chart_of_accounts where account_code = '2100';
  return public.post_journal(v_exp.factory_id, v_exp.expense_date,
    'Expense ' || v_exp.expense_number || ' — ' || v_exp.category_name,
    'expense', p_expense_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_acct, 'debit', v_exp.amount, 'description', v_exp.category_name),
      jsonb_build_object('account_id', v_ap, 'credit', v_exp.amount, 'description', 'Expense Payable')
    ));
end;
$$;

create or replace function public.post_expense_payment_journal(p_payment_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_pay record;
  v_cash uuid; v_bank uuid; v_pos uuid; v_ap uuid;
  v_debit_acct uuid;
begin
  select * into v_pay from public.expense_payments where id = p_payment_id;
  if v_pay.payment_number is null then
    raise exception 'Expense payment not found';
  end if;
  if v_pay.status <> 'posted' then
    raise exception 'Only posted expense payments can be posted to accounting';
  end if;
  select id into v_cash from public.chart_of_accounts where account_code = '1100';
  select id into v_bank from public.chart_of_accounts where account_code = '1200';
  select id into v_pos from public.chart_of_accounts where account_code = '1150';
  select id into v_ap from public.chart_of_accounts where account_code = '2100';
  v_debit_acct := case v_pay.payment_method when 'bank_transfer' then v_bank when 'pos' then v_pos else v_cash end;
  return public.post_journal(v_pay.factory_id, v_pay.payment_date,
    'Expense payment ' || v_pay.payment_number,
    'expense_payment', p_payment_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_ap, 'debit', v_pay.amount, 'description', 'Expense Payable'),
      jsonb_build_object('account_id', v_debit_acct, 'credit', v_pay.amount, 'description', 'Cash/Bank')
    ));
end;
$$;

-- Controlled opening-balance journal (never invents data; posts what is given)
create or replace function public.post_opening_balance(
  p_factory_id uuid,
  p_journal_date date,
  p_lines jsonb,
  p_description text
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
begin
  return public.post_journal(p_factory_id, p_journal_date,
    coalesce(p_description, 'Opening balances'),
    'opening_balance', null,
    p_lines);
end;
$$;

-- ---------- Function grants ----------
revoke execute on function public.post_journal(uuid, date, text, text, uuid, jsonb) from public, anon;
revoke execute on function public.reverse_journal_entry(uuid) from public, anon;
revoke execute on function public.post_sale_journal(uuid) from public, anon;
revoke execute on function public.post_sale_cogs_journal(uuid) from public, anon;
revoke execute on function public.post_customer_payment_journal(uuid) from public, anon;
revoke execute on function public.post_sales_return_journal(uuid) from public, anon;
revoke execute on function public.post_purchase_receipt_journal(uuid) from public, anon;
revoke execute on function public.post_supplier_payment_journal(uuid) from public, anon;
revoke execute on function public.post_purchase_return_journal(uuid) from public, anon;
revoke execute on function public.post_production_batch_journal(uuid) from public, anon;
revoke execute on function public.post_expense_journal(uuid) from public, anon;
revoke execute on function public.post_expense_payment_journal(uuid) from public, anon;
revoke execute on function public.post_opening_balance(uuid, date, jsonb, text) from public, anon;
grant execute on function public.post_journal(uuid, date, text, text, uuid, jsonb) to authenticated;
grant execute on function public.reverse_journal_entry(uuid) to authenticated;
grant execute on function public.post_sale_journal(uuid) to authenticated;
grant execute on function public.post_sale_cogs_journal(uuid) to authenticated;
grant execute on function public.post_customer_payment_journal(uuid) to authenticated;
grant execute on function public.post_sales_return_journal(uuid) to authenticated;
grant execute on function public.post_purchase_receipt_journal(uuid) to authenticated;
grant execute on function public.post_supplier_payment_journal(uuid) to authenticated;
grant execute on function public.post_purchase_return_journal(uuid) to authenticated;
grant execute on function public.post_production_batch_journal(uuid) to authenticated;
grant execute on function public.post_expense_journal(uuid) to authenticated;
grant execute on function public.post_expense_payment_journal(uuid) to authenticated;
grant execute on function public.post_opening_balance(uuid, date, jsonb, text) to authenticated;

-- ---------- RLS: journals (factory-scoped) ----------
alter table public.journal_entries enable row level security;
alter table public.journal_entry_lines enable row level security;

create policy je_select on public.journal_entries
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('accounting.view')
  );
create policy je_insert on public.journal_entries
  for insert to authenticated with check (
    public.has_permission('accounting.manage') and public.can_access_factory(factory_id)
  );
-- No client update/delete policies: posted history immutable; drafts deleted only via cascade of nothing (drafts created via RPC flow straight to posted).

create policy jel_select on public.journal_entry_lines
  for select to authenticated using (
    exists (
      select 1 from public.journal_entries j
      where j.id = journal_entry_id
        and public.can_access_factory(j.factory_id)
        and public.has_permission('accounting.view')
    )
  );

-- ---------- Indexes ----------
create index if not exists idx_je_factory on public.journal_entries (factory_id);
create index if not exists idx_je_date on public.journal_entries (journal_date);
create index if not exists idx_je_status on public.journal_entries (status);
create index if not exists idx_je_source on public.journal_entries (source_type, source_id);
create index if not exists idx_jel_entry on public.journal_entry_lines (journal_entry_id);
create index if not exists idx_jel_account on public.journal_entry_lines (account_id);

-- ============================================================
-- CHART OF ACCOUNTS SEED (company-wide)
-- ============================================================
insert into public.chart_of_accounts (account_code, account_name, account_type, normal_balance, description, is_system_account)
select v.code, v.name, v.typ, v.norm, v.descr, true
from (values
  ('1000', 'Assets', 'asset', 'debit', 'Total assets', false),
  ('1100', 'Cash', 'asset', 'debit', 'Cash on hand', true),
  ('1150', 'POS Clearing', 'asset', 'debit', 'POS settlement clearing', true),
  ('1200', 'Bank', 'asset', 'debit', 'Bank accounts', true),
  ('1300', 'Accounts Receivable', 'asset', 'debit', 'Customer receivables', true),
  ('1400', 'Inventory', 'asset', 'debit', 'Inventory control account', false),
  ('1401', 'Raw Materials Inventory', 'asset', 'debit', 'Raw materials at WAC', true),
  ('1402', 'Finished Goods Inventory', 'asset', 'debit', 'Finished goods at WAC', true),
  ('2000', 'Liabilities', 'liability', 'credit', 'Total liabilities', false),
  ('2100', 'Accounts Payable', 'liability', 'credit', 'Supplier and expense payables', true),
  ('2200', 'Other Payables', 'liability', 'credit', 'Other payables', false),
  ('3000', 'Equity', 'equity', 'credit', 'Owner equity', false),
  ('3100', 'Owner Capital', 'equity', 'credit', 'Owner capital contributions', false),
  ('3200', 'Retained Earnings', 'equity', 'credit', 'Accumulated results', false),
  ('4000', 'Sales Revenue', 'revenue', 'credit', 'Product sales revenue', true),
  ('5000', 'Cost of Goods Sold', 'cogs', 'debit', 'COGS at WAC cost basis', true),
  ('5100', 'Production WIP', 'cogs', 'debit', 'Work in process', true),
  ('5200', 'Production Waste', 'cogs', 'debit', 'Production waste cost', true),
  ('6000', 'Operating Expenses', 'expense', 'debit', 'Operating expense control', false)
) as v(code, name, typ, norm, descr)
where not exists (select 1 from public.chart_of_accounts a where a.account_code = v.code);

-- Parent links
update public.chart_of_accounts a set parent_account_id = p.id
from public.chart_of_accounts p
where (a.account_code, p.account_code) in (
  ('1100','1000'), ('1150','1000'), ('1200','1000'), ('1300','1000'),
  ('1401','1400'), ('1402','1400'), ('1400','1000'),
  ('2100','2000'), ('2200','2000'), ('3100','3000'), ('3200','3000')
);

-- Expense accounts for each Phase 7 category (6100+)
insert into public.chart_of_accounts (account_code, account_name, account_type, normal_balance, description, is_system_account)
select '61' || lpad((row_number() over (order by c.category_name))::text, 2, '0'),
  'Expense — ' || c.category_name, 'expense', 'debit',
  'Operational expense: ' || c.category_name, true
from public.expense_categories c
where not exists (
  select 1 from public.chart_of_accounts a where a.account_name = 'Expense — ' || c.category_name
);

-- Map expense categories to their accounts
update public.expense_categories c
set account_id = a.id
from public.chart_of_accounts a
where a.account_name = 'Expense — ' || c.category_name and c.account_id is null;

-- Expense control account parent links
update public.chart_of_accounts a set parent_account_id = p.id
from public.chart_of_accounts p
where a.parent_account_id is null and a.account_type = 'expense' and a.account_code like '61%' and p.account_code = '6000';