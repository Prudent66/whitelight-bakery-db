-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 5 SEED DATA
-- One controlled walk-in master customer + clearly marked
-- DEVELOPMENT SEED RECORD customers for testing.
-- ============================================================

-- Master walk-in customer (single controlled record; walk-in sales
-- reference this customer instead of creating duplicates)
insert into public.customers (customer_name, customer_type, credit_enabled, credit_limit, notes, status)
select 'Walk-in Customer', 'walk_in', false, 0,
  'Master record for walk-in sales. Shared across all factories; not a development test record.',
  'active'
where not exists (
  select 1 from public.customers where customer_name = 'Walk-in Customer' and customer_type = 'walk_in'
);

-- Link the walk-in customer to all seven factories
insert into public.customer_factories (customer_id, factory_id)
select c.id, f.id
from public.customers c
cross join public.factories f
where c.customer_name = 'Walk-in Customer' and c.customer_type = 'walk_in'
on conflict do nothing;

-- Development seed customers (clearly marked, for testing only)
insert into public.customers (customer_name, customer_type, phone, city, state,
  credit_enabled, credit_limit, payment_terms, notes, status)
select v.customer_name, v.customer_type, v.phone, v.city, v.state,
  v.credit_enabled, v.credit_limit, v.payment_terms,
  'DEVELOPMENT SEED RECORD — created for Phase 5 testing; not a real business customer.',
  'active'
from (values
  ('Gombe Retail Partners', 'retailer', '08031112223', 'Gombe', 'Gombe', true, 500000, 'Net 14'),
  ('Abuja Supermarket Ltd', 'supermarket', '08032223334', 'Abuja', 'FCT', false, 0, 'Cash on delivery')
) as v(customer_name, customer_type, phone, city, state, credit_enabled, credit_limit, payment_terms)
where not exists (select 1 from public.customers c where c.customer_name = v.customer_name);

-- Factory relationships for the dev customers (Gombe -> GMB1/GMB2, Abuja -> ABJ1)
insert into public.customer_factories (customer_id, factory_id)
select c.id, f.id
from public.customers c
join public.factories f on (c.customer_name like 'Gombe%' and f.code in ('GMB1', 'GMB2'))
  or (c.customer_name like 'Abuja%' and f.code in ('ABJ1', 'ABJ2'))
where c.notes like 'DEVELOPMENT SEED RECORD%'
on conflict do nothing;
