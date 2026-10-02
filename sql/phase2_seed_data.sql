-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 2 SEED DATA
-- Departments + controlled DEVELOPMENT seed records
-- Development rows are marked in `notes` and safe to remove.
-- ============================================================

-- ---------- Departments (shared across all factories) ----------
insert into public.departments (name, description)
select v.name, v.description
from (values
  ('Management',            'Factory and company management'),
  ('Accounting/Finance',    'Accounts, finance and payments'),
  ('Store/Warehouse',       'Stores, warehouses and stock control'),
  ('Production',            'Bakery production operations'),
  ('Sales',                 'Sales, customers and distribution'),
  ('Human Resources',       'Employees, attendance and welfare'),
  ('Payroll',               'Salaries and payroll administration'),
  ('Delivery/Logistics',    'Delivery and distribution operations'),
  ('Quality Assurance',     'Product and process quality control'),
  ('Information Technology','Systems, users and IT support')
) as v(name, description)
where not exists (select 1 from public.departments d where d.name = v.name);

-- ---------- DEVELOPMENT employees (marked, only if table empty) ----------
do $$
declare
  v_company uuid;
  v_fac record;
  v_dept_mgmt uuid; v_dept_prod uuid; v_dept_sales uuid; v_dept_store uuid;
  v_dept_hr uuid; v_dept_acc uuid;
begin
  if exists (select 1 from public.employees) then
    raise notice 'Employees already exist; development seed skipped';
    return;
  end if;

  select id into v_company from public.companies where name = 'WHITELIGHT BAKERY';
  select id into v_dept_mgmt from public.departments where name = 'Management';
  select id into v_dept_prod from public.departments where name = 'Production';
  select id into v_dept_sales from public.departments where name = 'Sales';
  select id into v_dept_store from public.departments where name = 'Store/Warehouse';
  select id into v_dept_hr    from public.departments where name = 'Human Resources';
  select id into v_dept_acc   from public.departments where name = 'Accounting/Finance';

  for v_fac in select id, code, name from public.factories order by code loop
    insert into public.employees (factory_id, department_id, first_name, last_name, gender,
      date_of_birth, phone, email, address, date_joined, position, employment_status, emergency_contact, notes)
    values (v_fac.id, v_dept_mgmt, 'Aisha', 'Bello', 'female', '1985-04-12', '08030000001',
      'aisha.bello.dev@whitelightbakery.test', v_fac.name || ' staff quarters', '2021-01-04',
      'Factory Manager', 'active', '08030000901',
      'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');

    insert into public.employees (factory_id, department_id, first_name, last_name, gender,
      date_of_birth, phone, email, address, date_joined, position, employment_status, emergency_contact, notes)
    values (v_fac.id, v_dept_prod, 'Ibrahim', 'Musa', 'male', '1990-09-23', '08030000002',
      'ibrahim.musa.dev@whitelightbakery.test', v_fac.name || ' vicinity', '2022-03-14',
      'Production Supervisor', 'active', '08030000902',
      'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');

    insert into public.employees (factory_id, department_id, first_name, last_name, gender,
      date_of_birth, phone, email, address, date_joined, position, employment_status, emergency_contact, notes)
    values (v_fac.id, v_dept_sales, 'Grace', 'Okafor', 'female', '1993-12-05', '08030000003',
      'grace.okafor.dev@whitelightbakery.test', v_fac.name || ' vicinity', '2023-06-01',
      'Sales Officer', 'active', '08030000903',
      'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');

    if v_fac.code = 'GMB1' then
      insert into public.employees (factory_id, department_id, first_name, last_name, gender,
        date_of_birth, phone, email, address, date_joined, position, employment_status, emergency_contact, notes)
      values (v_fac.id, v_dept_store, 'Yusuf', 'Abdullahi', 'male', '1988-02-17', '08030000004',
        'yusuf.abdullahi.dev@whitelightbakery.test', v_fac.name || ' vicinity', '2020-11-09',
        'Store Keeper', 'active', '08030000904',
        'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');

      insert into public.employees (factory_id, department_id, first_name, last_name, gender,
        date_of_birth, phone, email, address, date_joined, position, employment_status, emergency_contact, notes)
      values (v_fac.id, v_dept_hr, 'Fatima', 'Sani', 'female', '1991-07-30', '08030000005',
        'fatima.sani.dev@whitelightbakery.test', v_fac.name || ' vicinity', '2022-08-22',
        'HR Manager', 'on_leave', '08030000905',
        'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');

      insert into public.employees (factory_id, department_id, first_name, last_name, gender,
        date_of_birth, phone, email, address, date_joined, position, employment_status, emergency_contact, notes)
      values (v_fac.id, v_dept_acc, 'Chinedu', 'Eze', 'male', '1987-05-11', '08030000006',
        'chinedu.eze.dev@whitelightbakery.test', v_fac.name || ' vicinity', '2021-05-17',
        'Accountant', 'active', '08030000906',
        'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');
    end if;
  end loop;

  -- Supervisors: the Factory Manager supervises others in the same factory
  update public.employees e
  set supervisor_id = m.id
  from public.employees m
  where m.factory_id = e.factory_id
    and m.position = 'Factory Manager'
    and e.position <> 'Factory Manager'
    and e.supervisor_id is null;

  -- Today's attendance for the development employees
  insert into public.attendance (employee_id, factory_id, work_date, status, check_in, check_out, notes)
  select e.id, e.factory_id, current_date,
    case when e.position = 'Factory Manager' then 'late' else 'present' end,
    case when e.position = 'Factory Manager' then time '08:37' else time '07:55' end,
    null,
    'DEVELOPMENT SEED — initial daily record'
  from public.employees e
  where e.employment_status = 'active'
  on conflict (employee_id, work_date) do nothing;

  -- A small number of performance reviews (development data)
  insert into public.employee_performance (employee_id, factory_id, review_period, reviewer_id,
    performance_status, goals, comments, notes)
  select e.id, e.factory_id, to_char(current_date, 'YYYY-"Q"Q'), null,
    case when e.position = 'Production Supervisor' then 'good' else 'excellent' end,
    'Maintain production targets and waste reduction',
    'Performing consistently; marked development review for testing',
    'DEVELOPMENT SEED RECORD — marked for testing, safe to remove'
  from public.employees e
  where e.factory_id = (select id from public.factories where code = 'GMB1')
  on conflict (employee_id, review_period) do nothing;
end $$;
