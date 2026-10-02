-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 1 SEED DATA
-- Company, 7 factories, warehouses, roles, permissions
-- ============================================================

-- Company
insert into public.companies (name)
select 'WHITELIGHT BAKERY'
where not exists (select 1 from public.companies where name = 'WHITELIGHT BAKERY');

-- Exactly seven initial factories
insert into public.factories (company_id, code, name, city, state)
select c.id, v.code, v.name, v.city, v.state
from (values
  ('GMB1', 'Gombe Factory 1',   'Gombe',     'Gombe'),
  ('GMB2', 'Gombe Factory 2',   'Gombe',     'Gombe'),
  ('KNO1', 'Kano Factory',      'Kano',      'Kano'),
  ('YLA1', 'Yola Factory',      'Yola',      'Adamawa'),
  ('ABJ1', 'Abuja Factory 1',   'Abuja',     'FCT'),
  ('ABJ2', 'Abuja Factory 2',   'Abuja',     'FCT'),
  ('MDG1', 'Maiduguri Factory', 'Maiduguri', 'Borno')
) as v(code, name, city, state)
join public.companies c on c.name = 'WHITELIGHT BAKERY'
where not exists (select 1 from public.factories f where f.code = v.code);

-- One main warehouse per factory
insert into public.warehouses (factory_id, code, name, location, status)
select f.id, 'WH-' || f.code || '-01', 'Main Warehouse', f.city, 'active'
from public.factories f
where not exists (select 1 from public.warehouses w where w.factory_id = f.id and w.code = 'WH-' || f.code || '-01');

-- Default warehouse location per warehouse
insert into public.warehouse_locations (warehouse_id, name)
select w.id, 'General Storage'
from public.warehouses w
where not exists (
  select 1 from public.warehouse_locations l where l.warehouse_id = w.id and l.name = 'General Storage'
);

-- ---------- Roles ----------
insert into public.roles (code, name, description)
select v.code, v.name, v.description
from (values
  ('owner',                'Owner',                  'Full company-wide access to all factories and modules'),
  ('factory_manager',      'Factory Manager',        'Assigned factory operations and reports'),
  ('accountant',           'Accountant',             'Payments, balances, expenses, financial reports'),
  ('store_keeper',         'Store Keeper',           'Warehouses, inventory, stock movements, receiving, transfers'),
  ('sales_manager',        'Sales Manager',          'Customers, distributors, sales, invoices, receipts, sales reports'),
  ('production_manager',   'Production Manager',     'Recipes, production plans and batches, material consumption'),
  ('production_supervisor','Production Supervisor',  'Shift production supervision and batch execution'),
  ('sales_officer',        'Sales Officer',          'Customer sales and receipts'),
  ('hr_manager',           'HR Manager',             'Employees, attendance, leave, performance'),
  ('payroll_officer',      'Payroll Officer',        'Payroll data and salary reporting'),
  ('delivery_manager',     'Delivery Manager',       'Delivery operations and distribution'),
  ('driver',               'Driver',                 'Delivery execution and assigned routes'),
  ('qa_officer',           'Quality Assurance Officer', 'Batch quality inspection'),
  ('it_admin',             'IT/System Administrator','Users, roles, settings, audit, system administration')
) as v(code, name, description)
where not exists (select 1 from public.roles r where r.code = v.code);

-- ---------- Permissions (module view/manage) ----------
insert into public.permissions (code, module, action)
select v.code, v.module, v.action
from (values
  ('dashboard.view',              'dashboard',              'view'),
  ('factories.view',              'factories',              'view'),
  ('database_overview.view',      'database_overview',      'view'),
  ('employees.view',              'employees',              'view'),
  ('employees.manage',            'employees',              'manage'),
  ('attendance.view',             'attendance',             'view'),
  ('attendance.manage',           'attendance',             'manage'),
  ('employee_performance.view',   'employee_performance',   'view'),
  ('employee_performance.manage', 'employee_performance',   'manage'),
  ('products.view',               'products',               'view'),
  ('products.manage',             'products',               'manage'),
  ('raw_materials.view',          'raw_materials',          'view'),
  ('raw_materials.manage',        'raw_materials',          'manage'),
  ('recipes.view',                'recipes',                'view'),
  ('recipes.manage',              'recipes',                'manage'),
  ('production.view',             'production',             'view'),
  ('production.manage',           'production',             'manage'),
  ('warehouses.view',             'warehouses',             'view'),
  ('warehouses.manage',           'warehouses',             'manage'),
  ('inventory.view',              'inventory',              'view'),
  ('inventory.manage',            'inventory',              'manage'),
  ('purchases.view',              'purchases',              'view'),
  ('purchases.manage',            'purchases',              'manage'),
  ('suppliers.view',              'suppliers',              'view'),
  ('suppliers.manage',            'suppliers',              'manage'),
  ('customers.view',              'customers',              'view'),
  ('customers.manage',            'customers',              'manage'),
  ('sales.view',                  'sales',                  'view'),
  ('sales.manage',                'sales',                  'manage'),
  ('outstanding_balances.view',   'outstanding_balances',   'view'),
  ('expenses.view',               'expenses',               'view'),
  ('expenses.manage',             'expenses',               'manage'),
  ('reports.view',                'reports',                'view'),
  ('monthly_presentation.view',   'monthly_presentation',   'view'),
  ('distributor_performance.view','distributor_performance','view'),
  ('awards.view',                 'awards',                 'view'),
  ('notifications.view',          'notifications',          'view'),
  ('settings.view',               'settings',               'view'),
  ('settings.manage',             'settings',               'manage'),
  ('audit_log.view',              'audit_log',              'view'),
  ('users_roles.view',            'users_roles',            'view'),
  ('users_roles.manage',          'users_roles',            'manage')
) as v(code, module, action)
where not exists (select 1 from public.permissions p where p.code = v.code);

-- ---------- Role permission mapping ----------
insert into public.role_permissions (role_id, permission_id)
-- Owner: everything
select r.id, p.id from public.roles r cross join public.permissions p
where r.code = 'owner'
on conflict do nothing;

insert into public.role_permissions (role_id, permission_id)
select r.id, p.id
from public.roles r
join public.permissions p on true
where (
  -- IT admin: all views plus system administration
  (r.code = 'it_admin' and (p.action = 'view' or p.code in ('users_roles.manage','settings.manage','audit_log.view')))
  -- Factory manager: full view of assigned-factory operations
  or (r.code = 'factory_manager' and p.action = 'view' and p.module not in ('database_overview','users_roles','audit_log','monthly_presentation','awards'))
  -- Accountant
  or (r.code = 'accountant' and p.code in ('dashboard.view','sales.view','outstanding_balances.view','expenses.view','expenses.manage','reports.view','suppliers.view','customers.view','purchases.view','notifications.view','settings.view'))
  -- Store keeper
  or (r.code = 'store_keeper' and p.code in ('dashboard.view','warehouses.view','warehouses.manage','inventory.view','inventory.manage','raw_materials.view','products.view','purchases.view','purchases.manage','notifications.view','settings.view'))
  -- Sales manager
  or (r.code = 'sales_manager' and p.code in ('dashboard.view','customers.view','customers.manage','sales.view','sales.manage','outstanding_balances.view','products.view','reports.view','distributor_performance.view','notifications.view','settings.view'))
  -- Production manager
  or (r.code = 'production_manager' and p.code in ('dashboard.view','products.view','recipes.view','recipes.manage','production.view','production.manage','raw_materials.view','inventory.view','reports.view','notifications.view','settings.view'))
  -- Production supervisor
  or (r.code = 'production_supervisor' and p.code in ('dashboard.view','production.view','recipes.view','raw_materials.view','inventory.view','notifications.view','settings.view'))
  -- Sales officer
  or (r.code = 'sales_officer' and p.code in ('dashboard.view','customers.view','sales.view','sales.manage','outstanding_balances.view','notifications.view','settings.view'))
  -- HR manager
  or (r.code = 'hr_manager' and p.code in ('dashboard.view','employees.view','employees.manage','attendance.view','attendance.manage','employee_performance.view','employee_performance.manage','reports.view','notifications.view','settings.view'))
  -- Payroll officer
  or (r.code = 'payroll_officer' and p.code in ('dashboard.view','employees.view','attendance.view','reports.view','notifications.view','settings.view'))
  -- Delivery manager
  or (r.code = 'delivery_manager' and p.code in ('dashboard.view','sales.view','customers.view','products.view','notifications.view','settings.view'))
  -- Driver
  or (r.code = 'driver' and p.code in ('sales.view','notifications.view'))
  -- QA officer
  or (r.code = 'qa_officer' and p.code in ('dashboard.view','production.view','inventory.view','notifications.view','settings.view'))
)
on conflict do nothing;
