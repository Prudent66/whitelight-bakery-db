-- Phase 12: Ensure every item has a non-empty unit value.
-- Uses btrim() (never pg_catalog.trim()) to clean whitespace.
-- If any item somehow has a null/empty unit, this backfills it based on kind.
--
--   * finished_product → 'pcs'
--   * raw_material     → 'kg' (default fallback)
--
-- This migration is idempotent: running it multiple times produces the same result.

create or replace function public.ensure_item_units()
returns void
language plpgsql
set search_path = public
as $$
begin
    -- Backfill unit for finished products (no unit or empty/whitespace)
    update public.items
    set unit = btrim('pcs')
    where kind = 'finished_product'
      and (unit is null or btrim(unit) = '');

    -- Backfill unit for raw materials (no unit or empty/whitespace)
    update public.items
    set unit = btrim('kg')
    where kind = 'raw_material'
      and (unit is null or btrim(unit) = '');

    -- Catch-all: any remaining item without a unit gets the neutral 'pcs' unit.
    update public.items
    set unit = btrim('pcs')
    where unit is null or btrim(unit) = '';
end
$$;

-- Run the backfill once after creating the function
select public.ensure_item_units();

-- Add a check constraint so no item can be created/updated without a unit.
-- If the constraint already exists (e.g. from a previous run), the do-update logic below is idempotent.
do $$
begin
    -- Use pg_try_advisory_lock to safely add the constraint in concurrent runs
    perform pg_advisory_xact_lock(12345);

    -- Attempt to add the constraint; if it already exists, ignore the error
    begin
        alter table public.items
        add constraint items_unit_not_null check (unit is not null and btrim(unit) <> '');
    exception
        when duplicate_object then
        -- Constraint already exists; nothing to do
        null;
    end;
end $$;

comment on function public.ensure_item_units() is 'Backfills unit on items if missing; idempotent, uses btrim() only.';
comment on constraint items_unit_not_null on public.items is 'Ensures every item has a non-empty unit value.';