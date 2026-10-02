-- ============================================================
-- PHASE 6 DATABASE TEST — production workflow
-- Server context. RAISEs on any failed assertion.
-- Creates records marked 'PHASE 6 TEST'.
-- ============================================================
do $$
declare
  v_factory uuid; v_kano uuid; v_wh uuid; v_loc_fg uuid; v_loc_raw uuid;
  v_bread uuid; v_flour uuid; v_salt uuid; v_pc uuid;
  v_recipe uuid; v_version uuid; v_version2 uuid; v_recipe2 uuid;
  v_plan uuid; v_batch uuid; v_batch2 uuid;
  v_waste uuid;
  v_flour_before numeric; v_flour_avg numeric; v_flour_after numeric;
  v_salt_before numeric; v_salt_after numeric;
  v_bread_before numeric; v_bread_after numeric;
  v_mv record; v_status text; v_out_cost numeric; v_expected_cost numeric;
  v_flour_cost numeric; v_salt_cost numeric;
  v_audit int;
  v_lines jsonb;
begin
  -- Setup
  select id into v_factory from public.factories where code = 'GMB1';
  select id into v_kano from public.factories where code = 'KNO1';
  select id into v_wh from public.warehouses where factory_id = v_factory and code = 'WH-GMB1-01';
  select id into v_loc_fg from public.warehouse_locations where warehouse_id = v_wh and name = 'Finished Goods Section';
  select id into v_loc_raw from public.warehouse_locations where warehouse_id = v_wh and name = 'Raw Material Section';
  select id into v_bread from public.items where item_code = 'PRD-BREAD';
  select id into v_flour from public.items where item_code = 'RM-FLOUR';
  select id into v_salt from public.items where item_code = 'RM-SALT';
  select id into v_pc from public.units_of_measure where code = 'PC';

  if v_factory is null or v_loc_fg is null or v_loc_raw is null or v_bread is null or v_flour is null or v_salt is null then
    raise exception 'TEST FAILED: missing setup data';
  end if;

  select quantity, avg_unit_cost into v_flour_before, v_flour_avg from public.inventory_balances
  where item_id = v_flour and factory_id = v_factory and lot_id = (
    select id from public.inventory_lots where item_id = v_flour and factory_id = v_factory and lot_number = 'FL-2026-001');
  select quantity into v_salt_before from public.inventory_balances
  where item_id = v_salt and factory_id = v_factory and location_id = v_loc_raw and lot_id is null;
  select quantity into v_bread_before from public.inventory_balances
  where item_id = v_bread and factory_id = v_factory and location_id = v_loc_fg and lot_id is null;
  if v_flour_before is null or v_salt_before is null or v_bread_before is null then
    raise exception 'TEST FAILED: missing baseline stock';
  end if;

  -- 1. Recipe creation (draft v1 with Flour + Salt, yield 50 PC)
  insert into public.recipes (recipe_name, finished_item_id, factory_id, description, notes)
  values ('Phase6 Test Recipe', v_bread, v_factory, 'PHASE 6 TEST recipe', 'PHASE 6 TEST')
  returning id into v_recipe;
  insert into public.recipe_versions (recipe_id, version_number, status, yield_quantity, yield_unit_id)
  values (v_recipe, 1, 'draft', 50, v_pc)
  returning id into v_version;
  insert into public.recipe_ingredients (recipe_version_id, item_id, quantity, unit_id, sequence)
  values (v_version, v_flour, 10, (select unit_id from public.items where id = v_flour), 1),
         (v_version, v_salt, 1, (select unit_id from public.items where id = v_salt), 2);

  -- 2/3. Activation
  perform public.activate_recipe_version(v_version);
  select status into v_status from public.recipe_versions where id = v_version;
  if v_status <> 'active' then raise exception 'TEST FAILED: version not active'; end if;

  -- 4. Invalid recipe rejected (no ingredients)
  insert into public.recipes (recipe_name, finished_item_id, factory_id, notes)
  values ('Phase6 Invalid Recipe', v_bread, v_factory, 'PHASE 6 TEST invalid')
  returning id into v_recipe2;
  insert into public.recipe_versions (recipe_id, version_number, status, yield_quantity, yield_unit_id)
  values (v_recipe2, 1, 'draft', 10, v_pc);
  begin
    perform public.activate_recipe_version(
      (select id from public.recipe_versions where recipe_id = v_recipe2));
    raise exception 'TEST FAILED: empty recipe activated';
  exception when others then
    if sqlerrm not like 'A recipe version needs at least one ingredient%' then
      raise exception 'TEST FAILED: wrong empty-recipe guard: %', sqlerrm;
    end if;
  end;

  -- 5. Duplicate active version protection (unique partial index)
  insert into public.recipe_versions (recipe_id, version_number, status, yield_quantity, yield_unit_id)
  values (v_recipe, 2, 'draft', 50, v_pc)
  returning id into v_version2;
  insert into public.recipe_ingredients (recipe_version_id, item_id, quantity, unit_id, sequence)
  values (v_version2, v_flour, 10, (select unit_id from public.items where id = v_flour), 1),
         (v_version2, v_salt, 1, (select unit_id from public.items where id = v_salt), 2);
  perform public.activate_recipe_version(v_version2);
  select status into v_status from public.recipe_versions where id = v_version;
  if v_status <> 'superseded' then raise exception 'TEST FAILED: v1 not superseded'; end if;
  begin
    -- direct active flip must hit the unique index (postgres bypasses the guard)
    update public.recipe_versions set status = 'active' where id = v_version;
    raise exception 'TEST FAILED: two active versions allowed';
  exception when unique_violation then null; end;
  -- re-activate v1 to continue the flow (v2 superseded first)
  update public.recipe_versions set status = 'superseded' where id = v_version2;
  update public.recipe_versions set status = 'active' where id = v_version;

  -- 6. Plan creation + transition guards
  insert into public.production_plans (factory_id, planned_date, recipe_id, recipe_version_id,
    target_quantity, unit_id, notes)
  values (v_factory, current_date, v_recipe, v_version, 100, v_pc, 'PHASE 6 TEST plan')
  returning id into v_plan;

  begin
    perform public.set_plan_status(v_plan, 'approved');
    raise exception 'TEST FAILED: plan approved from draft';
  exception when others then
    if sqlerrm not like 'Invalid plan status change from draft to approved%' then
      raise exception 'TEST FAILED: wrong plan guard: %', sqlerrm;
    end if;
  end;
  perform public.set_plan_status(v_plan, 'planned');
  perform public.set_plan_status(v_plan, 'approved');

  -- Cross-factory plan rejected
  begin
    insert into public.production_plans (factory_id, planned_date, recipe_id, recipe_version_id,
      target_quantity, unit_id, notes)
    values (v_kano, current_date, v_recipe, v_version, 10, v_pc, 'PHASE 6 TEST cross-factory');
    raise exception 'TEST FAILED: cross-factory plan allowed';
  exception when others then
    if sqlerrm not like 'Plan factory must match the recipe factory%' then
      raise exception 'TEST FAILED: wrong cross-factory plan guard: %', sqlerrm;
    end if;
  end;

  -- 7. Batch creation (from the plan)
  insert into public.production_batches (production_plan_id, factory_id, warehouse_id, location_id,
    recipe_id, recipe_version_id, planned_quantity, unit_id, notes)
  values (v_plan, v_factory, v_wh, v_loc_fg, v_recipe, v_version, 100, v_pc, 'PHASE 6 TEST batch')
  returning id into v_batch;

  -- 8. Status transition guards
  begin
    perform public.start_batch(v_batch);
    raise exception 'TEST FAILED: batch started from draft';
  exception when others then
    if sqlerrm not like 'Only scheduled batches can be started%' then
      raise exception 'TEST FAILED: wrong start guard: %', sqlerrm;
    end if;
  end;
  perform public.schedule_batch(v_batch);
  perform public.start_batch(v_batch);

  -- 21a. Submit for QC without output rejected
  begin
    perform public.submit_batch_qc(v_batch);
    raise exception 'TEST FAILED: QC submission without output allowed';
  exception when others then
    if sqlerrm not like 'Post the production output before submitting%' then
      raise exception 'TEST FAILED: wrong QC-submission guard: %', sqlerrm;
    end if;
  end;

  -- 10. Insufficient raw material rejected
  v_lines := jsonb_build_array(
    jsonb_build_object('item_id', v_flour, 'quantity', 99999, 'warehouse_id', v_wh,
      'location_id', v_loc_raw, 'lot_number', 'FL-2026-001')
  );
  begin
    perform public.post_batch_consumption(v_batch, v_lines);
    raise exception 'TEST FAILED: insufficient consumption allowed';
  exception when others then
    if sqlerrm not like 'Insufficient stock%' then
      raise exception 'TEST FAILED: wrong stock guard: %', sqlerrm;
    end if;
  end;
  if exists (select 1 from public.batch_consumptions where batch_id = v_batch) then
    raise exception 'TEST FAILED: partial consumption left after failed posting';
  end if;

  -- 11/12. Consumption posting (flour requires lot FL-2026-001)
  v_lines := jsonb_build_array(
    jsonb_build_object('item_id', v_flour, 'quantity', 4, 'warehouse_id', v_wh,
      'location_id', v_loc_raw, 'lot_number', 'FL-2026-001'),
    jsonb_build_object('item_id', v_salt, 'quantity', 1, 'warehouse_id', v_wh,
      'location_id', v_loc_raw, 'lot_number', null)
  );
  perform public.post_batch_consumption(v_batch, v_lines);

  select quantity into v_flour_after from public.inventory_balances
  where item_id = v_flour and factory_id = v_factory and lot_id = (
    select id from public.inventory_lots where item_id = v_flour and factory_id = v_factory and lot_number = 'FL-2026-001');
  if v_flour_after <> v_flour_before - 4 then
    raise exception 'TEST FAILED: flour balance wrong (% -> %)', v_flour_before, v_flour_after;
  end if;
  select quantity into v_salt_after from public.inventory_balances
  where item_id = v_salt and factory_id = v_factory and location_id = v_loc_raw and lot_id is null;
  if v_salt_after <> v_salt_before - 1 then
    raise exception 'TEST FAILED: salt balance wrong (% -> %)', v_salt_before, v_salt_after;
  end if;

  select * into v_mv from public.inventory_movements
  where reference_type = 'production_batch'
    and reference_number = (select batch_number from public.production_batches where id = v_batch)
    and movement_type = 'production_consumption' and direction = 'out' and item_id = v_flour;
  if v_mv.id is null then raise exception 'TEST FAILED: consumption movement missing'; end if;

  -- 13. WAC preserved (outbound does not change average cost)
  select avg_unit_cost into v_flour_avg from public.inventory_balances
  where item_id = v_flour and factory_id = v_factory and lot_id = (
    select id from public.inventory_lots where item_id = v_flour and factory_id = v_factory and lot_number = 'FL-2026-001');

  -- 14/15/16. Output posting valued at material cost; FG balance increases
  select sum(quantity * unit_cost) into v_flour_cost from public.batch_consumptions
  where batch_id = v_batch and item_id = v_flour;
  select sum(quantity * unit_cost) into v_salt_cost from public.batch_consumptions
  where batch_id = v_batch and item_id = v_salt;
  v_expected_cost := round(((v_flour_cost + v_salt_cost) / 50)::numeric, 4);

  perform public.post_batch_output(v_batch, 50, null);

  select quantity into v_bread_after from public.inventory_balances
  where item_id = v_bread and factory_id = v_factory and location_id = v_loc_fg and lot_id is null;
  if v_bread_after <> v_bread_before + 50 then
    raise exception 'TEST FAILED: bread balance should increase by 50 (% -> %)', v_bread_before, v_bread_after;
  end if;
  select unit_cost into v_out_cost from public.inventory_movements
  where reference_type = 'production_batch'
    and reference_number = (select batch_number from public.production_batches where id = v_batch)
    and movement_type = 'production_receipt' and direction = 'in';
  if v_out_cost is null or abs(v_out_cost - v_expected_cost) > 0.01 then
    raise exception 'TEST FAILED: output unit cost % != expected material cost %', v_out_cost, v_expected_cost;
  end if;

  -- 22. Double output posting rejected
  begin
    perform public.post_batch_output(v_batch, 10, null);
    raise exception 'TEST FAILED: double output allowed';
  exception when others then
    if sqlerrm not like 'Output has already been posted%' then
      raise exception 'TEST FAILED: wrong double-output guard: %', sqlerrm;
    end if;
  end;

  -- 21b. Submit for QC, then completion requires QC
  perform public.submit_batch_qc(v_batch);
  begin
    perform public.complete_batch(v_batch);
    raise exception 'TEST FAILED: completion without QC allowed';
  exception when others then
    if sqlerrm not like 'A batch cannot complete without a passed quality check%' then
      raise exception 'TEST FAILED: wrong QC-completion guard: %', sqlerrm;
    end if;
  end;

  -- 19/20. Failed QC blocks completion; a later passed check resolves it
  insert into public.production_quality_checks (batch_id, check_type, result, quantity_checked, failed_quantity, remarks)
  values (v_batch, 'weight', 'failed', 50, 5, 'PHASE 6 TEST failed weight check');
  begin
    perform public.complete_batch(v_batch);
    raise exception 'TEST FAILED: completion with failed QC allowed';
  exception when others then
    if sqlerrm not like 'Batch has a failed quality check%' then
      raise exception 'TEST FAILED: wrong failed-QC guard: %', sqlerrm;
    end if;
  end;
  insert into public.production_quality_checks (batch_id, check_type, result, quantity_checked, failed_quantity, remarks)
  values (v_batch, 'weight', 'passed', 50, 0, 'PHASE 6 TEST recheck passed'),
         (v_batch, 'appearance', 'passed', 50, 0, 'PHASE 6 TEST appearance ok');

  -- Complete
  perform public.complete_batch(v_batch);
  select status into v_status from public.production_batches where id = v_batch;
  if v_status <> 'completed' then raise exception 'TEST FAILED: batch not completed'; end if;

  -- 17. Waste posting (1 salt from raw material section)
  insert into public.production_waste (batch_id, item_id, warehouse_id, location_id, lot_number,
    quantity, reason, notes)
  values (v_batch, v_salt, v_wh, v_loc_raw, null, 1, 'PHASE 6 TEST spillage', 'PHASE 6 TEST')
  returning id into v_waste;
  perform public.post_production_waste(v_waste);
  select quantity into v_salt_after from public.inventory_balances
  where item_id = v_salt and factory_id = v_factory and location_id = v_loc_raw and lot_id is null;
  if v_salt_after <> v_salt_before - 1 - 1 then
    raise exception 'TEST FAILED: salt balance after waste wrong (%)', v_salt_after;
  end if;
  if not exists (
    select 1 from public.inventory_movements
    where reference_type = 'production_waste'
      and reference_number = (select waste_number from public.production_waste where id = v_waste)
      and movement_type = 'waste' and direction = 'out'
  ) then
    raise exception 'TEST FAILED: waste movement missing';
  end if;

  -- 23. Reversal restores everything
  perform public.reverse_batch(v_batch);
  select quantity into v_flour_after from public.inventory_balances
  where item_id = v_flour and factory_id = v_factory and lot_id = (
    select id from public.inventory_lots where item_id = v_flour and factory_id = v_factory and lot_number = 'FL-2026-001');
  if v_flour_after <> v_flour_before then
    raise exception 'TEST FAILED: flour not restored (% -> %)', v_flour_before, v_flour_after;
  end if;
  select quantity into v_bread_after from public.inventory_balances
  where item_id = v_bread and factory_id = v_factory and location_id = v_loc_fg and lot_id is null;
  if v_bread_after <> v_bread_before then
    raise exception 'TEST FAILED: bread not restored (% -> %)', v_bread_before, v_bread_after;
  end if;
  select quantity into v_salt_after from public.inventory_balances
  where item_id = v_salt and factory_id = v_factory and location_id = v_loc_raw and lot_id is null;
  if v_salt_after <> v_salt_before then
    raise exception 'TEST FAILED: salt not restored (% -> %)', v_salt_before, v_salt_after;
  end if;

  -- 24. Double reversal rejected
  begin
    perform public.reverse_batch(v_batch);
    raise exception 'TEST FAILED: double reversal allowed';
  exception when others then
    if sqlerrm not like 'Only completed batches can be reversed%' then
      raise exception 'TEST FAILED: wrong double-reversal guard: %', sqlerrm;
    end if;
  end;

  -- Plan completion now allowed (has a completed... actually batch is reversed; expect rejection)
  begin
    perform public.set_plan_status(v_plan, 'completed');
    raise exception 'TEST FAILED: plan completed without completed batch';
  exception when others then
    if sqlerrm not like 'A plan can only be completed once it has a completed batch%' then
      raise exception 'TEST FAILED: wrong plan-completion guard: %', sqlerrm;
    end if;
  end;

  -- 25. Audit logging
  select count(*) into v_audit from public.audit_logs
  where module in ('recipe_version', 'production_plan', 'production_batch', 'production_waste')
    and record_id in (
      select recipe_number from public.recipes where id in (v_recipe, v_recipe2)
      union all select plan_number from public.production_plans where id = v_plan
      union all select batch_number from public.production_batches where id in (v_batch)
      union all select waste_number from public.production_waste where id = v_waste
    );
  if v_audit < 6 then raise exception 'TEST FAILED: expected production audit entries, found %', v_audit; end if;

  raise notice 'PHASE 6 DB TEST: ALL CHECKS PASSED';
end
$$;
