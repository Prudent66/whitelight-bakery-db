-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 2 SCHEMA
-- Departments / Employees / Attendance / Employee Performance
-- Extends the Phase 1 core schema (factories, profiles, roles,
-- permissions, audit_logs). No Phase 1 tables are modified
-- structurally and no duplicates are created.
-- ============================================================

-- ---------- Departments (shared across factories) ----------
create table if not exists public.departments (
  id uuid primary key default gen_random_uuid(),
  name text not null unique,
  description text,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ---------- Employees ----------
create sequence if not exists public.employee_number_seq start 1;

create table if not exists public.employees (
  id uuid primary key default gen_random_uuid(),
  employee_number text not null unique,
  factory_id uuid not null references public.factories(id),
  department_id uuid references public.departments(id),
  supervisor_id uuid references public.employees(id),
  user_id uuid unique references public.profiles(id),
  first_name text not null,
  last_name text not null,
  gender text check (gender in ('male', 'female', 'other', 'prefer_not_to_say')),
  date_of_birth date,
  phone text,
  email text,
  address text,
  date_joined date,
  position text not null default 'Worker',
  employment_status text not null default 'active'
    check (employment_status in ('active', 'on_leave', 'suspended', 'resigned', 'terminated', 'retired')),
  emergency_contact text,
  notes text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Automatic unique employee numbers: EMP-00001, EMP-00002, ...
create or replace function public.assign_employee_number()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.employee_number is null or new.employee_number = '' then
    new.employee_number := 'EMP-' || lpad(nextval('public.employee_number_seq')::text, 5, '0');
  end if;
  return new;
end;
$$;

drop trigger if exists trg_assign_employee_number on public.employees;
create trigger trg_assign_employee_number
  before insert on public.employees
  for each row execute function public.assign_employee_number();

-- ---------- Attendance ----------
create table if not exists public.attendance (
  id uuid primary key default gen_random_uuid(),
  employee_id uuid not null references public.employees(id) on delete cascade,
  factory_id uuid not null references public.factories(id),
  work_date date not null,
  status text not null
    check (status in ('present', 'absent', 'late', 'on_leave', 'excused', 'off_day')),
  check_in time,
  check_out time,
  notes text,
  is_correction boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (employee_id, work_date)
);

-- factory_id is derived from the employee's factory for integrity
create or replace function public.derive_attendance_factory()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  emp_factory uuid;
begin
  select factory_id into emp_factory from public.employees where id = new.employee_id;
  if emp_factory is null then
    raise exception 'Attendance requires a valid employee';
  end if;
  new.factory_id := emp_factory;
  return new;
end;
$$;

drop trigger if exists trg_derive_attendance_factory on public.attendance;
create trigger trg_derive_attendance_factory
  before insert or update on public.attendance
  for each row execute function public.derive_attendance_factory();

-- ---------- Employee Performance ----------
create table if not exists public.employee_performance (
  id uuid primary key default gen_random_uuid(),
  employee_id uuid not null references public.employees(id) on delete cascade,
  factory_id uuid not null references public.factories(id),
  review_period text not null,
  reviewer_id uuid references public.profiles(id),
  performance_status text not null default 'satisfactory'
    check (performance_status in ('excellent', 'good', 'satisfactory', 'needs_improvement', 'unsatisfactory')),
  goals text,
  comments text,
  notes text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (employee_id, review_period)
);

create or replace function public.derive_performance_factory()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  emp_factory uuid;
begin
  select factory_id into emp_factory from public.employees where id = new.employee_id;
  if emp_factory is null then
    raise exception 'Performance records require a valid employee';
  end if;
  new.factory_id := emp_factory;
  return new;
end;
$$;

drop trigger if exists trg_derive_performance_factory on public.employee_performance;
create trigger trg_derive_performance_factory
  before insert or update on public.employee_performance
  for each row execute function public.derive_performance_factory();

-- ---------- Indexes ----------
create index if not exists idx_employees_factory on public.employees (factory_id);
create index if not exists idx_employees_department on public.employees (department_id);
create index if not exists idx_employees_status on public.employees (employment_status);
create index if not exists idx_employees_name on public.employees (last_name, first_name);
create index if not exists idx_attendance_employee_date on public.attendance (employee_id, work_date);
create index if not exists idx_attendance_factory_date on public.attendance (factory_id, work_date);
create index if not exists idx_performance_employee on public.employee_performance (employee_id);

-- ---------- updated_at triggers ----------
drop trigger if exists touch_departments on public.departments;
create trigger touch_departments before update on public.departments
  for each row execute function public.touch_updated_at();
drop trigger if exists touch_employees on public.employees;
create trigger touch_employees before update on public.employees
  for each row execute function public.touch_updated_at();
drop trigger if exists touch_attendance on public.attendance;
create trigger touch_attendance before update on public.attendance
  for each row execute function public.touch_updated_at();
drop trigger if exists touch_employee_performance on public.employee_performance;
create trigger touch_employee_performance before update on public.employee_performance
  for each row execute function public.touch_updated_at();

-- ============================================================
-- ROW LEVEL SECURITY
-- Factory scoping reuses Phase 1 helpers:
--   public.can_access_factory(uuid)  +  public.has_permission(text)
-- ============================================================

alter table public.departments enable row level security;
alter table public.employees enable row level security;
alter table public.attendance enable row level security;
alter table public.employee_performance enable row level security;

-- departments: readable by users with employee/attendance visibility
create policy departments_select_hr on public.departments
  for select to authenticated using (
    public.has_permission('employees.view') or public.has_permission('attendance.view')
  );
create policy departments_manage on public.departments
  for all to authenticated
  using (public.has_permission('employees.manage'))
  with check (public.has_permission('employees.manage'));

-- employees: factory-scoped read, permission-scoped write
create policy employees_select_scoped on public.employees
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('employees.view')
  );
create policy employees_insert_scoped on public.employees
  for insert to authenticated with check (
    public.has_permission('employees.manage') and public.can_access_factory(factory_id)
  );
create policy employees_update_scoped on public.employees
  for update to authenticated
  using (public.has_permission('employees.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('employees.manage') and public.can_access_factory(factory_id));
-- No delete policy: employees leave the company via employment_status (history preserved).

-- attendance: factory-scoped read, HR/owner manage
create policy attendance_select_scoped on public.attendance
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('attendance.view')
  );
create policy attendance_insert_scoped on public.attendance
  for insert to authenticated with check (
    public.has_permission('attendance.manage') and public.can_access_factory(factory_id)
  );
create policy attendance_update_scoped on public.attendance
  for update to authenticated
  using (public.has_permission('attendance.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('attendance.manage') and public.can_access_factory(factory_id));
-- No delete policy: attendance history is preserved; corrections are updates with audit.

-- employee performance: factory-scoped read, manage permission to write
create policy performance_select_scoped on public.employee_performance
  for select to authenticated using (
    public.can_access_factory(factory_id) and public.has_permission('employee_performance.view')
  );
create policy performance_insert_scoped on public.employee_performance
  for insert to authenticated with check (
    public.has_permission('employee_performance.manage') and public.can_access_factory(factory_id)
  );
create policy performance_update_scoped on public.employee_performance
  for update to authenticated
  using (public.has_permission('employee_performance.manage') and public.can_access_factory(factory_id))
  with check (public.has_permission('employee_performance.manage') and public.can_access_factory(factory_id));
