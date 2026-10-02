-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 7 SEED DATA
-- Expense category master (operational data, not dev-test) +
-- clearly marked DEVELOPMENT SEED RECORD expenses + the current
-- financial period row.
-- ============================================================

insert into public.expense_categories (category_code, category_name, description)
select v.code, v.name, v.descr
from (values
  ('ELEC', 'Electricity', 'Power supply and generator running costs'),
  ('WATER', 'Water', 'Water supply for production and cleaning'),
  ('FUEL', 'Fuel', 'Vehicle and generator fuel'),
  ('DIESEL', 'Diesel', 'Diesel for generators and delivery trucks'),
  ('TRANSPORT', 'Transportation', 'Goods and staff transportation'),
  ('DELIVERY', 'Delivery', 'Customer delivery costs'),
  ('REPAIRS', 'Repairs', 'Equipment and building repairs'),
  ('MAINT', 'Maintenance', 'Preventive maintenance'),
  ('PACKAGING', 'Packaging', 'Non-inventory packaging supplies'),
  ('CLEANING', 'Cleaning', 'Cleaning materials and services'),
  ('SECURITY', 'Security', 'Security services and equipment'),
  ('OFFICE', 'Office Supplies', 'Stationery and office consumables'),
  ('COMMS', 'Communication', 'Phone, internet and airtime'),
  ('RENT', 'Rent', 'Facility and equipment rent'),
  ('UTILITIES', 'Utilities', 'Other utilities'),
  ('MARKETING', 'Marketing', 'Advertising and promotions'),
  ('GOVFEES', 'Government Fees', 'Licenses, levies and statutory fees'),
  ('BANK', 'Bank Charges', 'Bank fees and transfer charges'),
  ('MISC', 'Miscellaneous', 'Other operational expenses')
) as v(code, name, descr)
where not exists (select 1 from public.expense_categories c where c.category_code = v.code);

-- Current financial period (October 2026) as open
insert into public.financial_periods (period_year, period_month, start_date, end_date, status)
select 2026, 10, date '2026-10-01', date '2026-10-31', 'open'
where not exists (
  select 1 from public.financial_periods where period_year = 2026 and period_month = 10
);

-- Development seed expenses (clearly marked, Gombe Factory 1)
insert into public.expenses (factory_id, category_id, expense_date, description, amount,
  status, payee, notes)
select (select id from public.factories where code = 'GMB1'),
  (select id from public.expense_categories where category_code = v.cat),
  v.edate, v.descr, v.amt, v.status, v.payee,
  'DEVELOPMENT SEED RECORD — Phase 7 testing; not a real business expense.'
from (values
  ('DIESEL', date '2026-10-01', 'Generator diesel — development test', 85000, 'approved', 'NNPC Station'),
  ('ELEC', date '2026-10-02', 'Electricity unit purchase — development test', 42000, 'pending_approval', 'Jos Electric'),
  ('CLEANING', date '2026-10-03', 'Factory cleaning service — development test', 30000, 'draft', 'CleanCo')
) as v(cat, edate, descr, amt, status, payee)
where not exists (
  select 1 from public.expenses e where e.description = v.descr
);
