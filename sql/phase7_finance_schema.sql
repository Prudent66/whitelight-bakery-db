-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 7 SCHEMA
-- Expense Categories / Operational Expenses / Expense Payments
-- / Financial Periods (monthly open/finalized)
-- Reuses existing permissions 'expenses.view/manage' (Phase 1) and
-- adds ONE new code 'expenses.approve' for approval/reversal/
-- finalization. Follows the Phase 4-6 patterns: numbering triggers,
-- status guards, security-definer RPCs, factory-scoped RLS, and the
-- existing audit_logs. No duplicates of any prior system.
-- ============================================================

-- ---------- Permission (new code; owner auto-granted by seed pattern) ----------
insert into public.permissions (code, module, action)
values ('expenses.approve', 'expenses', 'manage')
on conflict do nothing;

insert into public.role_permissions (role_id, permission_id)
select r.id, p.id
from public.roles r
join public.permissions p on p.code in ('expenses.approve', 'expenses.manage')
where (p.code = 'expenses.approve' and r.code in ('accountant', 'owner'))
   or (p.code = 'expenses.manage' and r.code = 'factory_manager')
on conflict do nothing;

-- ---------- Expense Categories (global master) ----------
create table if not exists public.expense_categories (
  id uuid primary key default gen_random_uuid(),
  category_code text not null unique,
  category_name text not null unique,
  description text,
  is_active boolean not null default true,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ---------- Financial Periods ----------
create table if not exists public.financial_periods (
  id uuid primary key default gen_random_uuid(),
  period_year int not null check (period_year between 2000 and 2100),
  period_month int not null check (period_month between 1 and 12),
  start_date date not null,
  end_date date not null,
  status text not null default 'open' check (status in ('open', 'finalized')),
  finalized_by uuid references public.profiles(id),
  finalized_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (period_year, period_month),
  check (end_date >= start_date)
);

-- Period status can only change through the finalization RPC
create or replace function public.guard_period_status()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin')
     and new.status is distinct from old.status then
    raise exception 'Financial period status can only change through the finalization function';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_period_status on public.financial_periods;
create trigger trg_guard_period_status
  before update on public.financial_periods
  for each row execute function public.guard_period_status();

-- Helper: is the period containing this date open for business?
create or replace function public.period_is_open(p_date date)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select not exists (
    select 1 from public.financial_periods
    where period_year = extract(year from p_date)::int
      and period_month = extract(month from p_date)::int
      and status = 'finalized'
  );
$$;

revoke execute on function public.period_is_open(date) from public, anon;
grant execute on function public.period_is_open(date) to authenticated;

-- ---------- Expenses ----------
create sequence if not exists public.exp_number_seq start 1;

create table if not exists public.expenses (
  id uuid primary key default gen_random_uuid(),
  expense_number text not null unique,
  factory_id uuid not null references public.factories(id),
  category_id uuid not null references public.expense_categories(id),
  expense_date date not null default current_date,
  description text not null,
  amount numeric(16, 4) not null check (amount > 0),
  status text not null default 'draft'
    check (status in ('draft', 'pending_approval', 'approved', 'rejected', 'paid', 'cancelled', 'reversed')),
  payment_status text not null default 'unpaid'
    check (payment_status in ('unpaid', 'partially_paid', 'paid')),
  paid_amount numeric(16, 4) not null default 0 check (paid_amount >= 0),
  payment_method text
    check (payment_method in ('cash', 'bank_transfer', 'pos', 'other')),
  payee text,
  reference text,
  notes text,
  created_by uuid references public.profiles(id),
  approved_by uuid references public.profiles(id),
  approved_at timestamptz,
  paid_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_exp_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.expense_number is null or new.expense_number = '' then
    new.expense_number := 'EXP-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.exp_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_exp_number on public.expenses;
create trigger trg_assign_exp_number
  before insert on public.expenses
  for each row execute function public.assign_exp_number();

-- Expenses cannot be created into a finalized period
create or replace function public.guard_expense_period_insert()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if not public.period_is_open(new.expense_date) then
    raise exception 'This financial period is finalized and cannot accept new expenses';
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_expense_period on public.expenses;
create trigger trg_guard_expense_period
  before insert on public.expenses
  for each row execute function public.guard_expense_period_insert();

-- Client-side guard: statuses/payment state via RPC only; commercial
-- fields frozen from submission onward; finalized periods block edits
create or replace function public.guard_expense_edit()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if not public.period_is_open(old.expense_date) then
      raise exception 'This financial period is finalized and cannot be modified';
    end if;
    if new.status is distinct from old.status
       or new.payment_status is distinct from old.payment_status
       or new.paid_amount is distinct from old.paid_amount
       or new.approved_by is distinct from old.approved_by
       or new.approved_at is distinct from old.approved_at
       or new.paid_at is distinct from old.paid_at then
      raise exception 'Expense status and payment state can only change through the expense functions';
    end if;
    if old.status <> 'draft' then
      if new.category_id is distinct from old.category_id
         or new.amount is distinct from old.amount
         or new.factory_id is distinct from old.factory_id
         or new.expense_date is distinct from old.expense_date
         or new.description is distinct from old.description
         or new.payee is distinct from old.payee
         or new.payment_method is distinct from old.payment_method then
        raise exception 'Submitted and later expenses cannot change amount, category, factory, date or payee; cancel and create a new expense instead';
      end if;
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists trg_guard_expense_edit on public.expenses;
create trigger trg_guard_expense_edit
  before update on public.expenses
  for each row execute function public.guard_expense_edit();

-- ---------- Expense Payments (RPC-managed; no client insert/update) ----------
create sequence if not exists public.expp_number_seq start 1;

create table if not exists public.expense_payments (
  id uuid primary key default gen_random_uuid(),
  payment_number text not null unique,
  expense_id uuid not null references public.expenses(id),
  factory_id uuid not null references public.factories(id),
  payment_date date not null default current_date,
  amount numeric(16, 4) not null check (amount > 0),
  payment_method text not null default 'cash'
    check (payment_method in ('cash', 'bank_transfer', 'pos', 'other')),
  reference text,
  notes text,
  created_by uuid references public.profiles(id),
  status text not null default 'posted' check (status in ('posted', 'reversed')),
  created_at timestamptz not null default now()
);

create or replace function public.assign_expp_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.payment_number is null or new.payment_number = '' then
    new.payment_number := 'EXPP-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.expp_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_expp_number on public.expense_payments;
create trigger trg_assign_expp_number
  before insert on public.expense_payments
  for each row execute function public.assign_expp_number();

-- ============================================================
-- WORKFLOW RPCs (security definer)
-- ============================================================

-- Submit: draft -> pending_approval
create or replace function public.submit_expense(p_expense_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_exp public.expenses;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.manage'), false) then
      raise exception 'You are not authorized to submit expenses';
    end if;
  end if;
  select * into v_exp from public.expenses where id = p_expense_id for update;
  if v_exp.id is null then
    raise exception 'Expense not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_exp.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_exp.status <> 'draft' then
    raise exception 'Only draft expenses can be submitted for approval';
  end if;
  if not public.period_is_open(v_exp.expense_date) then
    raise exception 'This financial period is finalized and cannot be modified';
  end if;
  update public.expenses set status = 'pending_approval', updated_at = now() where id = v_exp.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'submit', 'expense', v_exp.expense_number,
    jsonb_build_object('amount', v_exp.amount, 'factory', v_exp.factory_id));
  return v_exp.expense_number;
end;
$$;

-- Approve: pending_approval -> approved
create or replace function public.approve_expense(p_expense_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_exp public.expenses;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.approve'), false) then
      raise exception 'You do not have permission to approve this expense';
    end if;
  end if;
  select * into v_exp from public.expenses where id = p_expense_id for update;
  if v_exp.id is null then
    raise exception 'Expense not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_exp.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_exp.status <> 'pending_approval' then
    raise exception 'Only expenses pending approval can be approved';
  end if;
  if not public.period_is_open(v_exp.expense_date) then
    raise exception 'This financial period is finalized and cannot be modified';
  end if;
  update public.expenses
  set status = 'approved', approved_by = v_uid, approved_at = now(), updated_at = now()
  where id = v_exp.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'approve', 'expense', v_exp.expense_number,
    jsonb_build_object('amount', v_exp.amount));
  return v_exp.expense_number;
end;
$$;

-- Reject: pending_approval -> rejected
create or replace function public.reject_expense(p_expense_id uuid, p_reason text)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_exp public.expenses;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.approve'), false) then
      raise exception 'You do not have permission to reject this expense';
    end if;
  end if;
  select * into v_exp from public.expenses where id = p_expense_id for update;
  if v_exp.id is null then
    raise exception 'Expense not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_exp.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_exp.status <> 'pending_approval' then
    raise exception 'Only expenses pending approval can be rejected';
  end if;
  if not public.period_is_open(v_exp.expense_date) then
    raise exception 'This financial period is finalized and cannot be modified';
  end if;
  update public.expenses set status = 'rejected', updated_at = now() where id = v_exp.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'reject', 'expense', v_exp.expense_number,
    jsonb_build_object('reason', p_reason));
  return v_exp.expense_number;
end;
$$;

-- Cancel: draft/pending_approval/approved-unpaid -> cancelled
create or replace function public.cancel_expense(p_expense_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_exp public.expenses;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.manage'), false) then
      raise exception 'You are not authorized to cancel expenses';
    end if;
  end if;
  select * into v_exp from public.expenses where id = p_expense_id for update;
  if v_exp.id is null then
    raise exception 'Expense not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_exp.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_exp.status not in ('draft', 'pending_approval', 'approved') then
    raise exception 'Only draft, pending or approved-unpaid expenses can be cancelled';
  end if;
  if exists (select 1 from public.expense_payments where expense_id = v_exp.id and status = 'posted') then
    raise exception 'Expenses with posted payments cannot be cancelled; reverse the payments first';
  end if;
  if not public.period_is_open(v_exp.expense_date) then
    raise exception 'This financial period is finalized and cannot be modified';
  end if;
  update public.expenses set status = 'cancelled', updated_at = now() where id = v_exp.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'cancel', 'expense', v_exp.expense_number, null);
  return v_exp.expense_number;
end;
$$;

-- Post a payment (atomic; validates outstanding, period, status)
create or replace function public.post_expense_payment(
  p_expense_id uuid,
  p_amount numeric,
  p_payment_date date,
  p_payment_method text,
  p_reference text,
  p_notes text
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_exp public.expenses;
  v_pay_number text;
  v_outstanding numeric(16, 4);
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.manage'), false) then
      raise exception 'You are not authorized to record expense payments';
    end if;
  end if;

  select * into v_exp from public.expenses where id = p_expense_id for update;
  if v_exp.id is null then
    raise exception 'Expense not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_exp.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_exp.status not in ('approved', 'paid') then
    raise exception 'Payments can only be recorded against an approved expense';
  end if;
  if p_amount is null or p_amount <= 0 then
    raise exception 'Payment amount must be greater than zero';
  end if;
  if not public.period_is_open(coalesce(p_payment_date, current_date))
     or not public.period_is_open(v_exp.expense_date) then
    raise exception 'This financial period is finalized and cannot accept payments';
  end if;
  v_outstanding := v_exp.amount - v_exp.paid_amount;
  if p_amount > v_outstanding + 0.0001 then
    raise exception 'Payment exceeds outstanding expense balance of %.4f', v_outstanding;
  end if;

  insert into public.expense_payments (expense_id, factory_id, payment_date, amount,
    payment_method, reference, notes, created_by)
  values (v_exp.id, v_exp.factory_id, coalesce(p_payment_date, current_date), p_amount,
    coalesce(p_payment_method, 'cash'), p_reference, p_notes, v_uid)
  returning payment_number into v_pay_number;

  update public.expenses
  set paid_amount = paid_amount + p_amount,
    payment_status = case
      when paid_amount + p_amount >= amount - 0.0001 then 'paid'
      else 'partially_paid'
    end,
    status = 'paid',
    paid_at = case when paid_amount + p_amount >= amount - 0.0001 then now() else paid_at end,
    updated_at = now()
  where id = v_exp.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'payment', 'expense_payment', v_pay_number,
    jsonb_build_object('expense', v_exp.expense_number, 'amount', p_amount,
      'factory', v_exp.factory_id));

  return v_pay_number;
end;
$$;

-- Reverse a posted payment (posted -> reversed; recompute expense state)
create or replace function public.reverse_expense_payment(p_payment_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_pay public.expense_payments;
  v_exp public.expenses;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.approve'), false) then
      raise exception 'You do not have permission to reverse expense payments';
    end if;
  end if;
  select * into v_pay from public.expense_payments where id = p_payment_id for update;
  if v_pay.id is null then
    raise exception 'Payment not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_pay.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_pay.status <> 'posted' then
    raise exception 'Only posted payments can be reversed';
  end if;

  select * into v_exp from public.expenses where id = v_pay.expense_id for update;
  if not public.period_is_open(v_exp.expense_date) then
    raise exception 'This financial period is finalized and cannot be modified';
  end if;

  update public.expense_payments set status = 'reversed' where id = v_pay.id;

  update public.expenses
  set paid_amount = greatest(paid_amount - v_pay.amount, 0),
    payment_status = case
      when greatest(paid_amount - v_pay.amount, 0) <= 0.0001 then 'unpaid'
      else 'partially_paid'
    end,
    status = case when status = 'paid' then 'approved' else status end,
    paid_at = case when greatest(paid_amount - v_pay.amount, 0) <= 0.0001 then null else paid_at end,
    updated_at = now()
  where id = v_exp.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'reverse', 'expense_payment', v_pay.payment_number,
    jsonb_build_object('expense', v_exp.expense_number, 'amount', v_pay.amount));

  return jsonb_build_object('payment_number', v_pay.payment_number, 'amount', v_pay.amount);
end;
$$;

-- Reverse a fully paid expense (reverses all its posted payments)
create or replace function public.reverse_expense(p_expense_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_exp public.expenses;
  v_pay record;
  v_reversed int := 0;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.approve'), false) then
      raise exception 'You do not have permission to reverse expenses';
    end if;
  end if;
  select * into v_exp from public.expenses where id = p_expense_id for update;
  if v_exp.id is null then
    raise exception 'Expense not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_exp.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_exp.status not in ('paid', 'approved') then
    raise exception 'Only paid or approved expenses can be reversed';
  end if;
  if not public.period_is_open(v_exp.expense_date) then
    raise exception 'This financial period is finalized and cannot be modified';
  end if;

  for v_pay in
    select id, amount from public.expense_payments
    where expense_id = v_exp.id and status = 'posted'
    for update
  loop
    update public.expense_payments set status = 'reversed' where id = v_pay.id;
    v_reversed := v_reversed + 1;
  end loop;

  update public.expenses
  set paid_amount = 0, payment_status = 'unpaid', status = 'reversed',
    paid_at = null, updated_at = now()
  where id = v_exp.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'reverse', 'expense', v_exp.expense_number,
    jsonb_build_object('reversed_payments', v_reversed, 'amount', v_exp.amount));

  return jsonb_build_object('reversed_payments', v_reversed);
end;
$$;

-- Finalize a monthly period (validates no open workflow items)
create or replace function public.finalize_period(p_year int, p_month int)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_open int;
  v_period public.financial_periods;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.approve'), false) then
      raise exception 'You do not have permission to finalize financial periods';
    end if;
  end if;

  select * into v_period from public.financial_periods
  where period_year = p_year and period_month = p_month
  for update;
  if v_period.id is null then
    raise exception 'Financial period not found for %-%', p_year, p_month;
  end if;
  if v_period.status = 'finalized' then
    raise exception 'This financial period is already finalized';
  end if;

  select count(*) into v_open
  from public.expenses
  where extract(year from expense_date)::int = p_year
    and extract(month from expense_date)::int = p_month
    and status in ('draft', 'pending_approval');
  if v_open > 0 then
    raise exception 'Cannot finalize: % expense(s) in this period are still draft or pending approval', v_open;
  end if;

  update public.financial_periods
  set status = 'finalized', finalized_by = v_uid, finalized_at = now(), updated_at = now()
  where id = v_period.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'finalize', 'financial_period', v_period.period_year || '-' || lpad(v_period.period_month::text, 2, '0'),
    null);

  return v_period.period_year || '-' || lpad(v_period.period_month::text, 2, '0');
end;
$$;

-- Reopen a finalized period (owner-level correction escape hatch)
create or replace function public.reopen_period(p_year int, p_month int)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_period public.financial_periods;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('expenses.approve'), false) then
      raise exception 'You do not have permission to reopen financial periods';
    end if;
  end if;
  select * into v_period from public.financial_periods
  where period_year = p_year and period_month = p_month for update;
  if v_period.id is null then
    raise exception 'Financial period not found for %-%', p_year, p_month;
  end if;
  if v_period.status <> 'finalized' then
    raise exception 'Only finalized periods can be reopened';
  end if;
  update public.financial_periods
  set status = 'open', finalized_by = null, finalized_at = null, updated_at = now()
  where id = v_period.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'reopen', 'financial_period', v_period.period_year || '-' || lpad(v_period.period_month::text, 2, '0'),
    null);
  return v_period.period_year || '-' || lpad(v_period.period_month::text, 2, '0');
end;
$$;

-- ---------- Function grants ----------
revoke execute on function public.submit_expense(uuid) from public, anon;
revoke execute on function public.approve_expense(uuid) from public, anon;
revoke execute on function public.reject_expense(uuid, text) from public, anon;
revoke execute on function public.cancel_expense(uuid) from public, anon;
revoke execute on function public.post_expense_payment(uuid, numeric, date, text, text, text) from public, anon;
revoke execute on function public.reverse_expense_payment(uuid) from public, anon;
revoke execute on function public.reverse_expense(uuid) from public, anon;
revoke execute on function public.finalize_period(int, int) from public, anon;
revoke execute on function public.reopen_period(int, int) from public, anon;
grant execute on function public.submit_expense(uuid) to authenticated;
grant execute on function public.approve_expense(uuid) to authenticated;
grant execute on function public.reject_expense(uuid, text) to authenticated;
grant execute on function public.cancel_expense(uuid) to authenticated;
grant execute on function public.post_expense_payment(uuid, numeric, date, text, text, text) to authenticated;
grant execute on function public.reverse_expense_payment(uuid) to authenticated;
grant execute on function public.reverse_expense(uuid) to authenticated;
grant execute on function public.finalize_period(int, int) to authenticated;
grant execute on function public.reopen_period(int, int) to authenticated;

-- ============================================================
-- ROW LEVEL SECURITY
-- ============================================================

alter table public.expense_categories enable row level security;
alter table public.expenses enable row level security;
alter table public.expense_payments enable row level security;
alter table public.financial_periods enable row level security;

-- Category master: global read for anyone with expenses.view;
-- manage requires expenses.approve (owner/accountant)
create policy expcat_select on public.expense_categories
  for select to authenticated using (public.has_permission('expenses.view'));
create policy expcat_insert on public.expense_categories
  for insert to authenticated with check (public.has_permission('expenses.approve'));
create policy expcat_update on public.expense_categories
  for update to authenticated
  using (public.has_permission('expenses.approve'))
  with check (public.has_permission('expenses.approve'));

-- Expenses: factory-scoped
create policy expenses_select on public.expenses
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('expenses.view')
  );
create policy expenses_insert on public.expenses
  for insert to authenticated with check (
    public.has_permission('expenses.manage') and public.can_access_factory(factory_id)
  );
create policy expenses_update on public.expenses
  for update to authenticated
  using (public.has_permission('expenses.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('expenses.manage') and public.can_access_factory(factory_id));
create policy expenses_delete on public.expenses
  for delete to authenticated using (
    public.has_permission('expenses.manage')
    and public.can_access_factory(factory_id)
    and status = 'draft'
  );

-- Payments: read-only for clients; all writes via RPC
create policy expp_select on public.expense_payments
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('expenses.view')
  );

-- Periods: readable by expenses.view; writes only via RPC
create policy period_select on public.financial_periods
  for select to authenticated using (public.has_permission('expenses.view'));

-- ---------- Indexes ----------
create index if not exists idx_expenses_factory on public.expenses (factory_id);
create index if not exists idx_expenses_status on public.expenses (status);
create index if not exists idx_expenses_date on public.expenses (expense_date);
create index if not exists idx_expenses_category on public.expenses (category_id);
create index if not exists idx_expp_expense on public.expense_payments (expense_id);
create index if not exists idx_expp_factory on public.expense_payments (factory_id);
create index if not exists idx_periods_ym on public.financial_periods (period_year, period_month);
