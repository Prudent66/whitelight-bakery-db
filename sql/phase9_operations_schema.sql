-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 9 SCHEMA
-- Deliveries / Leave Records / Payroll / Distributor Awards
-- Drivers reuse the EXISTING employees table (no second employee
-- system). Award computation reads the EXISTING sales/payments.
-- Payroll accounting posts through the EXISTING post_journal.
-- Reuses financial_periods, can_access_factory, has_permission,
-- audit_logs. Additive only.
-- ============================================================

-- ---------- Permissions ----------
insert into public.permissions (code, module, action)
values ('deliveries.view', 'deliveries', 'view'),
       ('deliveries.manage', 'deliveries', 'manage'),
       ('payroll.view', 'payroll', 'view'),
       ('payroll.manage', 'payroll', 'manage'),
       ('awards.view', 'awards', 'view'),
       ('awards.manage', 'awards', 'manage'),
       ('notifications.view', 'notifications', 'view')
on conflict do nothing;

insert into public.role_permissions (role_id, permission_id)
select r.id, p.id
from public.roles r
join public.permissions p on p.code in
  ('deliveries.view', 'deliveries.manage', 'payroll.view', 'payroll.manage', 'awards.view', 'awards.manage', 'notifications.view')
where (r.code = 'owner')
   or (r.code = 'accountant' and p.code in ('payroll.view', 'payroll.manage', 'notifications.view', 'awards.view'))
   or (r.code = 'factory_manager' and p.code in ('deliveries.view', 'deliveries.manage', 'notifications.view', 'awards.view'))
on conflict do nothing;

-- Salary expense account for payroll accounting
insert into public.chart_of_accounts (account_code, account_name, account_type, normal_balance, description, is_system_account)
values ('6900', 'Expense — Staff Salaries', 'expense', 'debit', 'Payroll salary expense', true)
on conflict do nothing;

-- ============================================================
-- DELIVERIES (references existing sales + employees; no inventory)
-- ============================================================
create sequence if not exists public.dlv_number_seq start 1;

create table if not exists public.deliveries (
  id uuid primary key default gen_random_uuid(),
  delivery_number text not null unique,
  sale_id uuid not null references public.sales_orders(id),
  customer_id uuid not null references public.customers(id),
  factory_id uuid not null references public.factories(id),
  assigned_driver_id uuid references public.employees(id),
  delivery_address text not null,
  requested_date date,
  scheduled_date date,
  vehicle_info text,
  status text not null default 'draft'
    check (status in ('draft', 'scheduled', 'assigned', 'dispatched', 'out_for_delivery', 'delivered', 'failed', 'cancelled', 'returned')),
  dispatched_at timestamptz,
  delivered_at timestamptz,
  proof_reference text,
  notes text,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create or replace function public.assign_dlv_number()
returns trigger language plpgsql set search_path = ''
as $$
begin
  if new.delivery_number is null or new.delivery_number = '' then
    new.delivery_number := 'DLV-' || to_char(current_date, 'YYYYMMDD')
      || '-' || lpad(nextval('public.dlv_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;
drop trigger if exists trg_assign_dlv_number on public.deliveries;
create trigger trg_assign_dlv_number before insert on public.deliveries
  for each row execute function public.assign_dlv_number();

create or replace function public.validate_delivery_refs()
returns trigger language plpgsql set search_path = ''
as $$
declare
  v_sale record; v_emp record;
begin
  select customer_id, factory_id, status into v_sale from public.sales_orders where id = new.sale_id;
  if v_sale.customer_id is null then
    raise exception 'Sale not found';
  end if;
  if v_sale.status in ('draft', 'cancelled', 'reversed') then
    raise exception 'Deliveries can only be created for confirmed or fulfilled sales';
  end if;
  if v_sale.customer_id <> new.customer_id or v_sale.factory_id <> new.factory_id then
    raise exception 'Delivery customer/factory must match the sale';
  end if;
  if new.assigned_driver_id is not null then
    select factory_id, employment_status into v_emp from public.employees where id = new.assigned_driver_id;
    if v_emp.factory_id is null then
      raise exception 'Driver employee not found';
    end if;
    if v_emp.factory_id <> new.factory_id then
      raise exception 'Driver must belong to the delivery factory';
    end if;
    if v_emp.employment_status <> 'active' then
      raise exception 'Driver employee is not active';
    end if;
  end if;
  return new;
end;
$$;
drop trigger if exists trg_validate_delivery on public.deliveries;
create trigger trg_validate_delivery before insert or update on public.deliveries
  for each row execute function public.validate_delivery_refs();

create or replace function public.guard_delivery_update()
returns trigger language plpgsql set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if new.status is distinct from old.status
       or new.dispatched_at is distinct from old.dispatched_at
       or new.delivered_at is distinct from old.delivered_at then
      raise exception 'Delivery status can only change through the delivery functions';
    end if;
  end if;
  return new;
end;
$$;
drop trigger if exists trg_guard_delivery on public.deliveries;
create trigger trg_guard_delivery before update on public.deliveries
  for each row execute function public.guard_delivery_update();

create or replace function public.set_delivery_status(p_delivery_id uuid, p_status text)
returns text
language plpgsql security definer set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_d public.deliveries;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('deliveries.manage'), false) then
      raise exception 'You are not authorized to update deliveries';
    end if;
  end if;
  select * into v_d from public.deliveries where id = p_delivery_id for update;
  if v_d.id is null then raise exception 'Delivery not found'; end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_d.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if not (
    (v_d.status = 'draft' and p_status in ('scheduled', 'cancelled'))
    or (v_d.status = 'scheduled' and p_status in ('assigned', 'cancelled'))
    or (v_d.status = 'assigned' and p_status in ('dispatched', 'cancelled'))
    or (v_d.status = 'dispatched' and p_status in ('out_for_delivery', 'failed'))
    or (v_d.status = 'out_for_delivery' and p_status in ('delivered', 'failed', 'returned'))
    or (v_d.status = 'failed' and p_status in ('scheduled'))
  ) then
    raise exception 'Invalid delivery status change from % to %', v_d.status, p_status;
  end if;
  if p_status in ('assigned', 'dispatched', 'out_for_delivery') and v_d.assigned_driver_id is null then
    raise exception 'Assign a driver before this status';
  end if;
  update public.deliveries
  set status = p_status,
    dispatched_at = case when p_status = 'dispatched' then now() else dispatched_at end,
    delivered_at = case when p_status = 'delivered' then now() else delivered_at end,
    updated_at = now()
  where id = v_d.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    p_status, 'delivery', v_d.delivery_number, jsonb_build_object('from', v_d.status));
  return v_d.delivery_number;
end;
$$;

-- ============================================================
-- LEAVE RECORDS (HR completion; reuses employees)
-- ============================================================
create table if not exists public.leave_records (
  id uuid primary key default gen_random_uuid(),
  employee_id uuid not null references public.employees(id),
  factory_id uuid not null references public.factories(id),
  leave_type text not null check (leave_type in ('annual', 'sick', 'unpaid', 'maternity', 'other')),
  start_date date not null,
  end_date date not null,
  status text not null default 'pending' check (status in ('pending', 'approved', 'rejected', 'cancelled')),
  reason text,
  approved_by uuid references public.profiles(id),
  approved_at timestamptz,
  created_by uuid references public.profiles(id),
  created_at timestamptz not null default now(),
  check (end_date >= start_date)
);

create or replace function public.set_leave_status(p_leave_id uuid, p_status text)
returns text
language plpgsql security definer set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_l record;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('employees.manage'), false) then
      raise exception 'You are not authorized to approve leave';
    end if;
  end if;
  select * into v_l from public.leave_records where id = p_leave_id for update;
  if v_l.id is null then raise exception 'Leave record not found'; end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_l.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if not (v_l.status = 'pending' and p_status in ('approved', 'rejected', 'cancelled')) then
    raise exception 'Only pending leave records can be approved or rejected';
  end if;
  update public.leave_records
  set status = p_status,
    approved_by = case when p_status in ('approved', 'rejected') then v_uid else approved_by end,
    approved_at = case when p_status in ('approved', 'rejected') then now() else approved_at end
  where id = v_l.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    p_status, 'leave_record', v_l.id::text, jsonb_build_object('employee', v_l.employee_id));
  return v_l.id::text;
end;
$$;

-- ============================================================
-- PAYROLL (PAY-YYYYMM-NNNNN; respects financial_periods; Phase 8 accounting)
-- ============================================================
create sequence if not exists public.pay_number_seq start 1;

create table if not exists public.payroll_runs (
  id uuid primary key default gen_random_uuid(),
  run_number text not null unique,
  factory_id uuid not null references public.factories(id),
  period_year int not null check (period_year between 2000 and 2100),
  period_month int not null check (period_month between 1 and 12),
  status text not null default 'draft'
    check (status in ('draft', 'pending_approval', 'approved', 'finalized', 'cancelled', 'reversed')),
  total_gross numeric(16, 4) not null default 0 check (total_gross >= 0),
  total_net numeric(16, 4) not null default 0 check (total_net >= 0),
  notes text,
  created_by uuid references public.profiles(id),
  approved_by uuid references public.profiles(id),
  approved_at timestamptz,
  finalized_by uuid references public.profiles(id),
  finalized_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (factory_id, period_year, period_month)
);

create or replace function public.assign_pay_number()
returns trigger language plpgsql set search_path = ''
as $$
begin
  if new.run_number is null or new.run_number = '' then
    new.run_number := 'PAY-' || to_char(current_date, 'YYYYMM')
      || '-' || lpad(nextval('public.pay_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;
drop trigger if exists trg_assign_pay_number on public.payroll_runs;
create trigger trg_assign_pay_number before insert on public.payroll_runs
  for each row execute function public.assign_pay_number();

create table if not exists public.payroll_records (
  id uuid primary key default gen_random_uuid(),
  run_id uuid not null references public.payroll_runs(id) on delete cascade,
  employee_id uuid not null references public.employees(id),
  basic_salary numeric(16, 4) not null check (basic_salary >= 0),
  allowances numeric(16, 4) not null default 0 check (allowances >= 0),
  deductions numeric(16, 4) not null default 0 check (deductions >= 0),
  gross_pay numeric(16, 4) generated always as (basic_salary + allowances) stored,
  net_pay numeric(16, 4) generated always as (basic_salary + allowances - deductions) stored,
  payment_status text not null default 'unpaid' check (payment_status in ('unpaid', 'paid')),
  paid_at timestamptz,
  notes text,
  unique (run_id, employee_id)
);

create or replace function public.guard_payroll_run()
returns trigger language plpgsql set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if new.status is distinct from old.status
       or new.approved_by is distinct from old.approved_by
       or new.finalized_by is distinct from old.finalized_by then
      raise exception 'Payroll status can only change through the payroll functions';
    end if;
    if old.status <> 'draft' then
      raise exception 'Payroll runs cannot be modified after leaving draft; reverse instead';
    end if;
  end if;
  return new;
end;
$$;
drop trigger if exists trg_guard_payroll on public.payroll_runs;
create trigger trg_guard_payroll before update on public.payroll_runs
  for each row execute function public.guard_payroll_run();

-- Submit/approve/finalize/reverse payroll
create or replace function public.set_payroll_status(p_run_id uuid, p_status text)
returns text
language plpgsql security definer set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_r public.payroll_runs;
  v_open int;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('payroll.manage'), false) then
      raise exception 'You are not authorized to manage payroll';
    end if;
  end if;
  select * into v_r from public.payroll_runs where id = p_run_id for update;
  if v_r.id is null then raise exception 'Payroll run not found'; end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_r.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if not (
    (v_r.status = 'draft' and p_status in ('pending_approval', 'cancelled'))
    or (v_r.status = 'pending_approval' and p_status in ('approved', 'cancelled'))
    or (v_r.status = 'approved' and p_status in ('finalized', 'cancelled'))
    or (v_r.status = 'finalized' and p_status = 'reversed')
  ) then
    raise exception 'Invalid payroll status change from % to %', v_r.status, p_status;
  end if;

  if p_status = 'finalized' then
    select count(*) into v_open from public.payroll_records where run_id = v_r.id;
    if v_open = 0 then
      raise exception 'Payroll run has no records';
    end if;
    select coalesce(sum(gross_pay), 0), coalesce(sum(net_pay), 0) into v_r.total_gross, v_r.total_net
    from public.payroll_records where run_id = v_r.id;
    if not public.period_is_open(make_date(v_r.period_year, v_r.period_month, 1)) then
      raise exception 'This financial period is finalized and cannot be modified';
    end if;
  end if;

  update public.payroll_runs
  set status = p_status,
    total_gross = case when p_status = 'finalized' then v_r.total_gross else total_gross end,
    total_net = case when p_status = 'finalized' then v_r.total_net else total_net end,
    approved_by = case when p_status = 'approved' then v_uid else approved_by end,
    approved_at = case when p_status = 'approved' then now() else approved_at end,
    finalized_by = case when p_status = 'finalized' then v_uid else finalized_by end,
    finalized_at = case when p_status = 'finalized' then now() else finalized_at end,
    updated_at = now()
  where id = v_r.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    p_status, 'payroll_run', v_r.run_number, jsonb_build_object('from', v_r.status));
  return v_r.run_number;
end;
$$;

-- Payroll accounting: expense accrual journal at finalization (Phase 8 engine)
create or replace function public.post_payroll_journal(p_run_id uuid)
returns text
language plpgsql security definer set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_r public.payroll_runs;
  v_salary_acct uuid; v_ap uuid;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('accounting.manage'), false) then
      raise exception 'You are not authorized to post accounting journals';
    end if;
  end if;
  select * into v_r from public.payroll_runs where id = p_run_id;
  if v_r.run_number is null then raise exception 'Payroll run not found'; end if;
  if v_r.status <> 'finalized' then
    raise exception 'Only finalized payroll runs can be posted to accounting';
  end if;
  if v_r.total_net <= 0 then
    raise exception 'Payroll run total is zero';
  end if;
  select id into v_salary_acct from public.chart_of_accounts where account_code = '6900';
  select id into v_ap from public.chart_of_accounts where account_code = '2100';
  return public.post_journal(v_r.factory_id, make_date(v_r.period_year, v_r.period_month, 1),
    'Payroll ' || v_r.run_number,
    'payroll_run', p_run_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_salary_acct, 'debit', v_r.total_net, 'description', 'Staff salaries'),
      jsonb_build_object('account_id', v_ap, 'credit', v_r.total_net, 'description', 'Salaries Payable')
    ));
end;
$$;

-- ============================================================
-- DISTRIBUTOR MONTHLY AWARDS (reads existing sales; unique per factory+month)
-- ============================================================
create table if not exists public.distributor_awards (
  id uuid primary key default gen_random_uuid(),
  factory_id uuid not null references public.factories(id),
  period_year int not null check (period_year between 2000 and 2100),
  period_month int not null check (period_month between 1 and 12),
  customer_id uuid references public.customers(id),
  qualifying_sales numeric(16, 4) not null default 0 check (qualifying_sales >= 0),
  returns_amount numeric(16, 4) not null default 0 check (returns_amount >= 0),
  final_amount numeric(16, 4) not null default 0 check (final_amount >= 0),
  gift_description text,
  status text not null default 'draft' check (status in ('draft', 'finalized', 'reversed')),
  created_by uuid references public.profiles(id),
  finalized_by uuid references public.profiles(id),
  finalized_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (factory_id, period_year, period_month)
);

create or replace function public.guard_award_update()
returns trigger language plpgsql set search_path = ''
as $$
begin
  if current_user not in ('postgres', 'postgre_admin', 'supabase_admin') then
    if old.status <> 'draft' then
      raise exception 'Finalized awards cannot be edited; reverse instead';
    end if;
  end if;
  return new;
end;
$$;
drop trigger if exists trg_guard_award on public.distributor_awards;
create trigger trg_guard_award before update on public.distributor_awards
  for each row execute function public.guard_award_update();

-- Compute the top distributor for a factory/month from authoritative sales
create or replace function public.compute_distributor_award(p_factory_id uuid, p_year int, p_month int)
returns jsonb
language plpgsql security definer set search_path = ''
as $$
declare
  v_top record;
  v_sales numeric(16, 4);
  v_returns numeric(16, 4);
  v_month_start date := make_date(p_year, p_month, 1);
  v_month_end date := (make_date(p_year, p_month, 1) + interval '1 month - 1 day')::date;
begin
  select s.customer_id, c.customer_name,
    coalesce(sum(s.total_amount), 0) as sales,
    coalesce(sum(s.returned_amount), 0) as rets
  into v_top
  from public.sales_orders s
  join public.customers c on c.id = s.customer_id and c.customer_type = 'distributor' and c.status = 'active'
  where s.factory_id = p_factory_id
    and s.sale_date between v_month_start and v_month_end
    and s.status in ('confirmed', 'partially_fulfilled', 'fully_fulfilled')
  group by s.customer_id, c.customer_name
  order by sum(s.total_amount - s.returned_amount) desc
  limit 1;
  if v_top.customer_id is null then
    return jsonb_build_object('found', false);
  end if;
  return jsonb_build_object('found', true, 'customer_id', v_top.customer_id,
    'customer_name', v_top.customer_name, 'sales', v_top.sales, 'returns', v_top.rets,
    'final', v_top.sales - v_top.rets);
end;
$$;

create or replace function public.save_distributor_award(
  p_factory_id uuid, p_year int, p_month int, p_gift_description text
)
returns text
language plpgsql security definer set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_result jsonb;
  v_award_id uuid;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('awards.manage'), false) then
      raise exception 'You are not authorized to manage distributor awards';
    end if;
  end if;
  if not public.period_is_open(make_date(p_year, p_month, 1)) then
    raise exception 'This financial period is finalized and cannot be modified';
  end if;
  v_result := public.compute_distributor_award(p_factory_id, p_year, p_month);
  if not (v_result->>'found')::boolean then
    raise exception 'No qualifying distributor sales found for this factory and month';
  end if;
  insert into public.distributor_awards (factory_id, period_year, period_month, customer_id,
    qualifying_sales, returns_amount, final_amount, gift_description, created_by)
  values (p_factory_id, p_year, p_month, (v_result->>'customer_id')::uuid,
    (v_result->>'sales')::numeric, (v_result->>'returns')::numeric, (v_result->>'final')::numeric,
    p_gift_description, v_uid)
  on conflict (factory_id, period_year, period_month) do update
    set customer_id = excluded.customer_id,
      qualifying_sales = excluded.qualifying_sales,
      returns_amount = excluded.returns_amount,
      final_amount = excluded.final_amount,
      gift_description = excluded.gift_description,
      updated_at = now()
  returning id into v_award_id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'create', 'distributor_award', v_award_id::text,
    jsonb_build_object('factory', p_factory_id, 'period', p_year || '-' || p_month,
      'final', v_result->>'final'));
  return v_award_id::text;
end;
$$;

create or replace function public.set_award_status(p_award_id uuid, p_status text)
returns text
language plpgsql security definer set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_a record;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('awards.manage'), false) then
      raise exception 'You are not authorized to manage distributor awards';
    end if;
  end if;
  select * into v_a from public.distributor_awards where id = p_award_id for update;
  if v_a.id is null then raise exception 'Award not found'; end if;
  if not (
    (v_a.status = 'draft' and p_status in ('finalized', 'reversed'))
    or (v_a.status = 'finalized' and p_status = 'reversed')
  ) then
    raise exception 'Invalid award status change from % to %', v_a.status, p_status;
  end if;
  update public.distributor_awards
  set status = p_status,
    finalized_by = case when p_status = 'finalized' then v_uid else finalized_by end,
    finalized_at = case when p_status = 'finalized' then now() else finalized_at end,
    updated_at = now()
  where id = v_a.id;
  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    p_status, 'distributor_award', v_a.id::text, null);
  return v_a.id::text;
end;
$$;

-- ---------- Function grants ----------
revoke execute on function public.set_delivery_status(uuid, text) from public, anon;
revoke execute on function public.set_leave_status(uuid, text) from public, anon;
revoke execute on function public.set_payroll_status(uuid, text) from public, anon;
revoke execute on function public.post_payroll_journal(uuid) from public, anon;
revoke execute on function public.compute_distributor_award(uuid, int, int) from public, anon;
revoke execute on function public.save_distributor_award(uuid, int, int, text) from public, anon;
revoke execute on function public.set_award_status(uuid, text) from public, anon;
grant execute on function public.set_delivery_status(uuid, text) to authenticated;
grant execute on function public.set_leave_status(uuid, text) to authenticated;
grant execute on function public.set_payroll_status(uuid, text) to authenticated;
grant execute on function public.post_payroll_journal(uuid) to authenticated;
grant execute on function public.compute_distributor_award(uuid, int, int) to authenticated;
grant execute on function public.save_distributor_award(uuid, int, int, text) to authenticated;
grant execute on function public.set_award_status(uuid, text) to authenticated;

-- ---------- RLS ----------
alter table public.deliveries enable row level security;
alter table public.leave_records enable row level security;
alter table public.payroll_runs enable row level security;
alter table public.payroll_records enable row level security;
alter table public.distributor_awards enable row level security;

create policy dlv_select on public.deliveries
  for select to authenticated using (
    public.has_permission('deliveries.view')
    and (
      public.can_access_factory(factory_id)
      or exists (
        select 1 from public.employees e
        where e.user_id = auth.uid() and e.id = assigned_driver_id
      )
    )
  );
create policy dlv_insert on public.deliveries
  for insert to authenticated with check (
    public.has_permission('deliveries.manage') and public.can_access_factory(factory_id)
  );
create policy dlv_update on public.deliveries
  for update to authenticated
  using (public.has_permission('deliveries.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('deliveries.manage') and public.can_access_factory(factory_id));
create policy dlv_delete on public.deliveries
  for delete to authenticated using (
    public.has_permission('deliveries.manage')
    and public.can_access_factory(factory_id)
    and status = 'draft'
  );

create policy lr_select on public.leave_records
  for select to authenticated using (
    public.has_permission('employees.view') and public.can_access_factory(factory_id)
  );
create policy lr_insert on public.leave_records
  for insert to authenticated with check (
    public.has_permission('employees.manage') and public.can_access_factory(factory_id)
  );
create policy lr_update on public.leave_records
  for update to authenticated
  using (public.has_permission('employees.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('employees.manage') and public.can_access_factory(factory_id));

create policy pr_select on public.payroll_runs
  for select to authenticated using (
    public.has_permission('payroll.view') and public.can_access_factory(factory_id)
  );
create policy pr_insert on public.payroll_runs
  for insert to authenticated with check (
    public.has_permission('payroll.manage') and public.can_access_factory(factory_id)
  );
create policy pr_update on public.payroll_runs
  for update to authenticated
  using (public.has_permission('payroll.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('payroll.manage') and public.can_access_factory(factory_id));
create policy pr_delete on public.payroll_runs
  for delete to authenticated using (
    public.has_permission('payroll.manage')
    and public.can_access_factory(factory_id)
    and status = 'draft'
  );

create policy prr_select on public.payroll_records
  for select to authenticated using (
    exists (
      select 1 from public.payroll_runs r
      where r.id = run_id
        and public.has_permission('payroll.view')
        and public.can_access_factory(r.factory_id)
    )
  );
create policy prr_insert on public.payroll_records
  for insert to authenticated with check (
    exists (
      select 1 from public.payroll_runs r
      where r.id = run_id
        and public.has_permission('payroll.manage')
        and public.can_access_factory(r.factory_id)
        and r.status = 'draft'
    )
  );
create policy prr_update on public.payroll_records
  for update to authenticated
  using (
    exists (
      select 1 from public.payroll_runs r
      where r.id = run_id
        and public.has_permission('payroll.manage')
        and public.can_access_factory(r.factory_id)
        and r.status = 'draft'
    )
  )
  with check (
    exists (
      select 1 from public.payroll_runs r
      where r.id = run_id
        and public.has_permission('payroll.manage')
        and public.can_access_factory(r.factory_id)
        and r.status = 'draft'
    )
  );

create policy da_select on public.distributor_awards
  for select to authenticated using (
    public.has_permission('awards.view') and public.can_access_factory(factory_id)
  );
create policy da_insert on public.distributor_awards
  for insert to authenticated with check (
    public.has_permission('awards.manage') and public.can_access_factory(factory_id)
  );
create policy da_update on public.distributor_awards
  for update to authenticated
  using (public.has_permission('awards.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('awards.manage') and public.can_access_factory(factory_id));

-- ---------- Indexes ----------
create index if not exists idx_dlv_sale on public.deliveries (sale_id);
create index if not exists idx_dlv_factory on public.deliveries (factory_id);
create index if not exists idx_dlv_status on public.deliveries (status);
create index if not exists idx_dlv_driver on public.deliveries (assigned_driver_id);
create index if not exists idx_lr_employee on public.leave_records (employee_id);
create index if not exists idx_pr_factory on public.payroll_runs (factory_id);
create index if not exists idx_prr_run on public.payroll_records (run_id);
create index if not exists idx_da_factory_period on public.distributor_awards (factory_id, period_year, period_month);
