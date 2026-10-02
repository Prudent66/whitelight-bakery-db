-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 3 SEED DATA
-- Units, categories, item master, warehouse locations,
-- and clearly-marked DEVELOPMENT stock for testing.
-- ============================================================

-- ---------- Units of measure ----------
insert into public.units_of_measure (code, name)
select v.code, v.name
from (values
  ('KG',   'Kilogram'),
  ('G',    'Gram'),
  ('L',    'Litre'),
  ('ML',   'Millilitre'),
  ('PC',   'Piece'),
  ('BAG',  'Bag'),
  ('CTN',  'Carton'),
  ('PACK', 'Pack'),
  ('TRAY', 'Tray'),
  ('BOX',  'Box')
) as v(code, name)
where not exists (select 1 from public.units_of_measure u where u.code = v.code);

-- ---------- Categories ----------
insert into public.product_categories (code, name, description)
select v.code, v.name, v.description
from (values
  ('RAW',        'Raw Materials',       'Ingredients and production inputs'),
  ('FINISHED',   'Finished Products',   'Products ready for sale'),
  ('PACKAGING',  'Packaging Materials', 'Bags, cartons and wrapping'),
  ('MAINTENANCE','Maintenance Items',   'Spare parts and consumables'),
  ('OTHER',      'Other',               'Other approved stock')
) as v(code, name, description)
where not exists (select 1 from public.product_categories c where c.code = v.code);

-- ---------- Item master ----------
insert into public.items (item_code, name, category_id, item_type, unit_id, description,
  min_stock, reorder_level, requires_lot, shelf_life_days, status)
select
  v.sku, v.name,
  (select id from public.product_categories where code = v.cat),
  v.item_type,
  (select id from public.units_of_measure where code = v.unit),
  v.description, v.min_stock, v.reorder_level, v.requires_lot, v.shelf_life, 'active'
from (values
  ('PRD-BREAD',    'Bread',         'FINISHED',    'finished_product', 'PC',  'Sliced bread loaf',        50, 100, false, 4,    null),
  ('PRD-CAKE',     'Cake',          'FINISHED',    'finished_product', 'PC',  'Assorted cakes',           20, 40,  false, 7,    null),
  ('PRD-DOUGHNUT', 'Doughnut',      'FINISHED',    'finished_product', 'PC',  'Glazed doughnuts',         30, 60,  false, 3,    null),
  ('RM-FLOUR',     'Flour',         'RAW',         'raw_material',     'BAG', 'Wheat flour, 50kg bag',    10, 20,  true,  180,  null),
  ('RM-SUGAR',     'Sugar',         'RAW',         'raw_material',     'BAG', 'Granulated sugar, 50kg',   8,  15,  true,  365,  null),
  ('RM-YEAST',     'Yeast',         'RAW',         'raw_material',     'PACK','Instant yeast 500g pack',  10, 20,  true,  90,   null),
  ('RM-SALT',      'Salt',          'RAW',         'raw_material',     'BAG', 'Iodized salt, 25kg bag',   5,  10,  false, null, null),
  ('RM-BUTTER',    'Butter',        'RAW',         'raw_material',     'BOX', 'Butter 25kg box',          10, 15,  true,  120,  null),
  ('RM-VEGOIL',    'Vegetable Oil', 'RAW',         'raw_material',     'CTN', 'Vegetable oil, 20L carton',6,  12,  false, 240,  null),
  ('RM-EGGS',      'Eggs',          'RAW',         'raw_material',     'CTN', 'Eggs, 30-piece crate (optional ingredient)', 10, 20, true, 21, null),
  ('RM-MILK',      'Milk',          'RAW',         'raw_material',     'PACK','Milk powder 500g pack (optional ingredient)', 8, 16, true, 270, null)
) as v(sku, name, cat, item_type, unit, description, min_stock, reorder_level, requires_lot, shelf_life, extra)
where not exists (select 1 from public.items i where i.item_code = v.sku);

-- ---------- Warehouse locations (extends Phase 1 warehouses) ----------
insert into public.warehouse_locations (warehouse_id, name)
select w.id, v.name
from public.warehouses w
cross join (values ('Raw Material Section'), ('Finished Goods Section')) as v(name)
where not exists (
  select 1 from public.warehouse_locations l
  where l.warehouse_id = w.id and l.name = v.name
);

-- ============================================================
-- DEVELOPMENT STOCK (Gombe Factory 1 only, clearly marked)
-- ============================================================
do $$
declare
  v_wh uuid; v_loc_raw uuid; v_loc_fin uuid;
  v_factory uuid;
  v_row record;
begin
  if exists (select 1 from public.inventory_movements) then
    raise notice 'Inventory movements already exist; development stock seed skipped';
    return;
  end if;

  select id into v_factory from public.factories where code = 'GMB1';
  select id into v_wh from public.warehouses where factory_id = v_factory and code = 'WH-GMB1-01';
  select id into v_loc_raw from public.warehouse_locations where warehouse_id = v_wh and name = 'Raw Material Section';
  select id into v_loc_fin from public.warehouse_locations where warehouse_id = v_wh and name = 'Finished Goods Section';

  -- Raw materials with lots
  for v_row in
    select i.id as item_id, d.qty, d.cost, d.lot, d.expiry
    from (values
      ('RM-FLOUR',  40, 45000, 'FL-2026-001', current_date + 180),
      ('RM-SUGAR',  25, 52000, 'SG-2026-001', current_date + 300),
      ('RM-YEAST',  60, 3500,  'YS-2026-001', current_date + 10),      -- near expiry (warning)
      ('RM-BUTTER', 5,  58000, 'BT-2026-001', current_date + 90),      -- below min stock (critical, red)
      ('RM-EGGS',   15, 4500,  'EG-2026-001', current_date - 5)        -- expired (red)
    ) as d(sku, qty, cost, lot, expiry)
    join public.items i on i.item_code = d.sku
  loop
    perform public.post_stock_movement(
      v_row.item_id, v_factory, v_wh, v_loc_raw,
      v_row.lot, v_row.expiry,
      'opening_stock', 'in', v_row.qty, v_row.cost,
      'dev_seed', 'DEV-SEED-OS-' || v_row.lot, current_date,
      'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');
  end loop;

  -- Salt without lot
  perform public.post_stock_movement(
    (select id from public.items where item_code = 'RM-SALT'),
    v_factory, v_wh, v_loc_raw,
    null, null,
    'opening_stock', 'in', 12, 18000,
    'dev_seed', 'DEV-SEED-OS-SALT', current_date,
    'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');

  -- Finished goods (no lots)
  for v_row in
    select i.id as item_id, d.qty, d.cost
    from (values
      ('PRD-BREAD',    120, 480),
      ('PRD-CAKE',     35,  1500),
      ('PRD-DOUGHNUT', 60,  350)
    ) as d(sku, qty, cost)
    join public.items i on i.item_code = d.sku
  loop
    perform public.post_stock_movement(
      v_row.item_id, v_factory, v_wh, v_loc_fin,
      null, null,
      'opening_stock', 'in', v_row.qty, v_row.cost,
      'dev_seed', 'DEV-SEED-OS-FG', current_date,
      'DEVELOPMENT SEED RECORD — marked for testing, safe to remove');
  end loop;
end $$;
