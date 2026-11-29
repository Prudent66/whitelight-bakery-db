-- Phase 2: staff, daily attendance and monthly payroll.
-- Requires 001_phase1_core_auth_rls.sql: factories, profiles, audit_logs,
-- public.can_access_factory(uuid) and public.is_owner() must already exist.
--
-- Access model (unchanged from Phase 1):
--   * owner          -> all 7 frozen factories
--   * factory staff  -> only the factory_id on their own profile
--   * anon           -> no access at all
-- Attendance is append-only and payroll runs are never marked paid implicitly.

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------
create table if not exists public.employees (
    id            uuid primary key default gen_random_uuid(),
    factory_id    uuid not null references public.factories (id) on delete restrict,
    employee_code text not null,
    full_name     text not null,
    role_title    text not null,
    phone         text,
    base_salary   numeric(12,2) not null default 0 check (base_salary >= 0),
    status        text not null default 'active' check (status in ('active', 'inactive')),
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now(),
    unique (factory_id, employee_code)
);

create table if not exists public.attendance_records (
    id          uuid primary key default gen_random_uuid(),
    employee_id uuid not null references public.employees (id) on delete restrict,
    factory_id  uuid not null references public.factories (id) on delete restrict,
    work_date   date not null,
    status      text not null check (status in ('present', 'late', 'absent', 'leave')),
    notes       text,
    created_at  timestamptz not null default now(),
    created_by  uuid references auth.users (id) on delete set null default auth.uid()
);

create table if not exists public.payroll_runs (
    id           uuid primary key default gen_random_uuid(),
    factory_id   uuid not null references public.factories (id) on delete restrict,
    period_month date not null check (extract(day from period_month) = 1),
    status       text not null default 'draft' check (status in ('draft', 'approved', 'paid')),
    created_by   uuid references auth.users (id) on delete set null,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    unique (factory_id, period_month)
);

create table if not exists public.payroll_items (
    id             uuid primary key default gen_random_uuid(),
    payroll_run_id uuid not null references public.payroll_runs (id) on delete cascade,
    factory_id     uuid not null references public.factories (id) on delete restrict,
    employee_id    uuid not null references public.employees (id) on delete restrict,
    basic_pay      numeric(12,2) not null default 0 check (basic_pay >= 0),
    allowances     numeric(12,2) not null default 0 check (allowances >= 0),
    deductions     numeric(12,2) not null default 0 check (deductions >= 0),
    net_pay        numeric(12,2) generated always as (basic_pay + allowances - deductions) stored,
    unique (payroll_run_id, employee_id),
    check (basic_pay + allowances - deductions >= 0)
);

create index if not exists employees_factory_idx on public.employees (factory_id, status);
create index if not exists attendance_factory_date_idx on public.attendance_records (factory_id, work_date desc);
create index if not exists attendance_employee_date_idx on public.attendance_records (employee_id, work_date desc);
create index if not exists payroll_runs_factory_period_idx on public.payroll_runs (factory_id, period_month desc);
create index if not exists payroll_items_factory_idx on public.payroll_items (factory_id);

-- ---------------------------------------------------------------------------
-- Helpers and guards (security definer, empty search_path, fully qualified)
-- ---------------------------------------------------------------------------
create or replace function public.can_manage_staff(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or (
            p_factory_id is not null
            and exists (
                select 1
                from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.role = 'factory_manager'
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.can_manage_payroll(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or (
            p_factory_id is not null
            and exists (
                select 1
                from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.role = 'accounts_payroll_officer'
                  and p.factory_id = p_factory_id
            )
        )
$$;

-- Attendance is an immutable audit trail: no updates, no deletes.
create or replace function public.reject_attendance_mutation()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    raise exception 'attendance records are immutable; insert a corrective row with notes instead';
end
$$;

drop trigger if exists attendance_immutable on public.attendance_records;
create trigger attendance_immutable
before update or delete on public.attendance_records
for each row execute function public.reject_attendance_mutation();

-- Keep the denormalised factory_id on payroll items in sync with the run.
create or replace function public.set_payroll_item_factory()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    select r.factory_id into new.factory_id
    from public.payroll_runs r
    where r.id = new.payroll_run_id;
    return new;
end
$$;

drop trigger if exists payroll_items_set_factory on public.payroll_items;
create trigger payroll_items_set_factory
before insert or update of payroll_run_id on public.payroll_items
for each row execute function public.set_payroll_item_factory();

-- draft -> approved is allowed; paid is only reachable through the RPC below.
create or replace function public.payroll_status_guard()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if tg_op = 'INSERT' and new.status = 'paid'
       and coalesce(current_setting('whitelight.allow_paid', true), '') <> 'on' then
        raise exception 'payroll runs cannot be created with status paid';
    end if;

    if tg_op = 'UPDATE' then
        if old.status = 'paid' then
            raise exception 'paid payroll runs are immutable';
        end if;
        if new.status = 'paid'
           and coalesce(current_setting('whitelight.allow_paid', true), '') <> 'on' then
            raise exception 'use public.mark_payroll_paid to mark a run paid';
        end if;
        if new.status = 'approved' and old.status <> 'draft' then
            raise exception 'only draft payroll runs can be approved';
        end if;
        if new.status = 'draft' and old.status <> 'draft' then
            raise exception 'approved payroll runs cannot return to draft';
        end if;
        new.updated_at := now();
    end if;

    return new;
end
$$;

drop trigger if exists payroll_runs_status_guard on public.payroll_runs;
create trigger payroll_runs_status_guard
before insert or update on public.payroll_runs
for each row execute function public.payroll_status_guard();

-- Explicit, audited transition to paid. Never called automatically by clients.
create or replace function public.mark_payroll_paid(p_run_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_factory uuid;
    v_status  text;
    v_period  date;
begin
    select r.factory_id, r.status, r.period_month
      into v_factory, v_status, v_period
      from public.payroll_runs r
     where r.id = p_run_id;

    if not found then
        raise exception 'payroll run not found';
    end if;
    if not public.can_manage_payroll(v_factory) then
        raise exception 'not allowed to mark this payroll run paid';
    end if;
    if v_status <> 'approved' then
        raise exception 'only approved payroll runs can be marked paid';
    end if;

    begin
        perform set_config('whitelight.allow_paid', 'on', true);
        update public.payroll_runs set status = 'paid' where id = p_run_id;
    exception when others then
        perform set_config('whitelight.allow_paid', '', true);
        raise;
    end;

    perform set_config('whitelight.allow_paid', '', true);

    insert into public.audit_logs
        (actor_id, action, entity_type, entity_id, factory_id, details)
    values
        (auth.uid(), 'payroll_marked_paid', 'payroll_runs', p_run_id::text, v_factory,
         jsonb_build_object('period_month', v_period::text));
end
$$;

drop trigger if exists employees_set_updated_at on public.employees;
create trigger employees_set_updated_at
before update on public.employees
for each row execute function public.set_updated_at();

-- ---------------------------------------------------------------------------
-- Row Level Security
-- ---------------------------------------------------------------------------
alter table public.employees          enable row level security;
alter table public.attendance_records enable row level security;
alter table public.payroll_runs       enable row level security;
alter table public.payroll_items      enable row level security;

-- employees: read in scope; owner/factory managers write in scope.
drop policy if exists "employees_select_scoped" on public.employees;
create policy "employees_select_scoped" on public.employees
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "employees_write_scoped" on public.employees;
create policy "employees_write_scoped" on public.employees
for all to authenticated
using (public.can_manage_staff(factory_id))
with check (public.can_manage_staff(factory_id));

-- attendance: read in scope, append in scope; deliberately no update/delete.
drop policy if exists "attendance_select_scoped" on public.attendance_records;
create policy "attendance_select_scoped" on public.attendance_records
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "attendance_insert_scoped" on public.attendance_records;
create policy "attendance_insert_scoped" on public.attendance_records
for insert to authenticated
with check (
    public.can_access_factory(factory_id)
    and created_by = auth.uid()
    and exists (
        select 1 from public.employees e
        where e.id = employee_id and e.factory_id = factory_id
    )
);

-- payroll: read in scope; owner/accounts officers write in scope.
drop policy if exists "payroll_runs_select_scoped" on public.payroll_runs;
create policy "payroll_runs_select_scoped" on public.payroll_runs
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "payroll_runs_write_scoped" on public.payroll_runs;
create policy "payroll_runs_write_scoped" on public.payroll_runs
for all to authenticated
using (public.can_manage_payroll(factory_id))
with check (public.can_manage_payroll(factory_id));

drop policy if exists "payroll_items_select_scoped" on public.payroll_items;
create policy "payroll_items_select_scoped" on public.payroll_items
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "payroll_items_write_scoped" on public.payroll_items;
create policy "payroll_items_write_scoped" on public.payroll_items
for all to authenticated
using (public.can_manage_payroll(factory_id))
with check (public.can_manage_payroll(factory_id));

-- ---------------------------------------------------------------------------
-- Grants (RLS still applies); anon gets nothing.
-- ---------------------------------------------------------------------------
grant usage on schema public to authenticated;
grant select, insert, update, delete on public.employees to authenticated;
grant select, insert on public.attendance_records to authenticated;
grant select, insert, update, delete on public.payroll_runs, public.payroll_items to authenticated;
grant usage, select on all sequences in schema public to authenticated;
grant execute on function public.mark_payroll_paid(uuid) to authenticated;

revoke all on public.employees, public.attendance_records,
    public.payroll_runs, public.payroll_items from anon;
revoke all on function public.mark_payroll_paid(uuid) from anon;

-- No seed data: employees, attendance and payroll are entered by staff.
-- Frozen factories/warehouses remain exactly as seeded in migration 001.
