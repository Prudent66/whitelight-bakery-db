-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 6 SEED DATA
-- Development recipes (marked DEVELOPMENT SEED RECORD) for the
-- three existing finished products at Gombe Factory 1.
-- Uses the EXISTING items and units; no duplicates created.
-- Quantities are data-driven and editable in the UI.
-- ============================================================

-- Create the three recipes at Gombe Factory 1
insert into public.recipes (recipe_name, finished_item_id, factory_id, description, notes)
select v.recipe_name,
  (select id from public.items where item_code = v.item_code),
  (select id from public.factories where code = 'GMB1'),
  v.description,
  'DEVELOPMENT SEED RECORD — Phase 6 demonstration recipe; quantities are editable.'
from (values
  ('Bread Recipe', 'PRD-BREAD', 'Standard white bread — DEVELOPMENT SEED RECORD'),
  ('Cake Recipe', 'PRD-CAKE', 'Vanilla cake — DEVELOPMENT SEED RECORD'),
  ('Doughnut Recipe', 'PRD-DOUGHNUT', 'Ring doughnut — DEVELOPMENT SEED RECORD')
) as v(recipe_name, item_code, description)
where not exists (select 1 from public.recipes r where r.recipe_name = v.recipe_name);

-- Create draft v1 versions (yield per batch)
insert into public.recipe_versions (recipe_id, version_number, status, yield_quantity, yield_unit_id, notes)
select r.id, 1, 'draft',
  v.yield_qty,
  (select unit_id from public.items where id = r.finished_item_id),
  'DEVELOPMENT SEED RECORD — initial version'
from public.recipes r
join (values
  ('Bread Recipe', 100),
  ('Cake Recipe', 50),
  ('Doughnut Recipe', 80)
) as v(recipe_name, yield_qty) on v.recipe_name = r.recipe_name
where not exists (select 1 from public.recipe_versions rv where rv.recipe_id = r.id);

-- Ingredients per version (units from the EXISTING item master defaults)
insert into public.recipe_ingredients (recipe_version_id, item_id, quantity, unit_id, sequence, is_optional)
select rv.id,
  i.id,
  v.quantity,
  i.unit_id,
  v.seq,
  v.is_optional
from (values
  ('Bread Recipe', 'RM-FLOUR', 60, 1, false),
  ('Bread Recipe', 'RM-SUGAR', 5, 2, false),
  ('Bread Recipe', 'RM-YEAST', 3, 3, false),
  ('Bread Recipe', 'RM-SALT', 2, 4, false),
  ('Bread Recipe', 'RM-BUTTER', 2, 5, false),
  ('Bread Recipe', 'RM-EGGS', 2, 6, true),
  ('Bread Recipe', 'RM-MILK', 2, 7, true),
  ('Cake Recipe', 'RM-FLOUR', 15, 1, false),
  ('Cake Recipe', 'RM-SUGAR', 8, 2, false),
  ('Cake Recipe', 'RM-BUTTER', 3, 3, false),
  ('Cake Recipe', 'RM-EGGS', 5, 4, false),
  ('Cake Recipe', 'RM-MILK', 2, 5, true),
  ('Doughnut Recipe', 'RM-FLOUR', 20, 1, false),
  ('Doughnut Recipe', 'RM-SUGAR', 6, 2, false),
  ('Doughnut Recipe', 'RM-YEAST', 2, 3, false),
  ('Doughnut Recipe', 'RM-MILK', 2, 4, true),
  ('Doughnut Recipe', 'RM-VEGOIL', 2, 5, true)
) as v(recipe_name, item_code, quantity, seq, is_optional)
join public.recipes r on r.recipe_name = v.recipe_name
join public.recipe_versions rv on rv.recipe_id = r.id and rv.version_number = 1
join public.items i on i.item_code = v.item_code
where not exists (
  select 1 from public.recipe_ingredients ri
  where ri.recipe_version_id = rv.id and ri.item_id = i.id
);

-- Activate the v1 versions (server context; guard allows postgres)
update public.recipe_versions rv
set status = 'active', updated_at = now()
from public.recipes r
where rv.recipe_id = r.id and rv.version_number = 1 and rv.status = 'draft'
  and r.notes like 'DEVELOPMENT SEED RECORD%';
