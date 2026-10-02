import { supabase } from './supabase';
import { toAppError } from './api';
import type {
  BatchConsumption,
  ProductionBatch,
  ProductionBatchRow,
  ProductionPlan,
  ProductionPlanRow,
  ProductionQcCheck,
  ProductionSummary,
  ProductionWaste,
  ProductionWasteRow,
  Recipe,
  RecipeIngredient,
  RecipeRow,
  RecipeVersion,
} from '../types';

// ---------- Recipes ----------

export async function fetchRecipes(filters: {
  search?: string;
  finishedItemId?: string;
  status?: string;
  factoryIds?: string[];
}): Promise<RecipeRow[]> {
  let q = supabase
    .from('recipes')
    .select('*, items ( id, item_code, name ), factories ( id, code, name )')
    .order('recipe_number');
  const s = filters.search?.trim();
  if (s) {
    const pat = `%${s.replace(/[%,()]/g, '')}%`;
    q = q.or(`recipe_name.ilike.${pat},recipe_number.ilike.${pat}`);
  }
  if (filters.finishedItemId) q = q.eq('finished_item_id', filters.finishedItemId);
  if (filters.status) q = q.eq('status', filters.status);
  if (filters.factoryIds?.length) q = q.in('factory_id', filters.factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load recipes.');
  return (data ?? []) as RecipeRow[];
}

export async function fetchRecipe(id: string): Promise<RecipeRow | null> {
  const { data, error } = await supabase
    .from('recipes')
    .select('*, items ( id, item_code, name ), factories ( id, code, name )')
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the recipe.');
  return (data ?? null) as RecipeRow | null;
}

export async function fetchRecipeVersions(recipeId: string): Promise<RecipeVersion[]> {
  const { data, error } = await supabase
    .from('recipe_versions')
    .select('*, units_of_measure ( id, code, name )')
    .eq('recipe_id', recipeId)
    .order('version_number', { ascending: false });
  if (error) throw toAppError(error, 'Could not load recipe versions.');
  return (data ?? []) as RecipeVersion[];
}

export async function fetchVersionIngredients(versionId: string): Promise<RecipeIngredient[]> {
  const { data, error } = await supabase
    .from('recipe_ingredients')
    .select('*, items ( id, item_code, name, requires_lot ), units_of_measure ( id, code, name )')
    .eq('recipe_version_id', versionId)
    .order('sequence');
  if (error) throw toAppError(error, 'Could not load recipe ingredients.');
  return (data ?? []) as RecipeIngredient[];
}

export async function createRecipe(payload: {
  recipe_name: string;
  finished_item_id: string;
  factory_id: string;
  description: string | null;
  notes: string | null;
  yield_quantity: number;
  ingredients: { item_id: string; quantity: number; is_optional: boolean }[];
}): Promise<Recipe> {
  const { data: recipe, error: rErr } = await supabase
    .from('recipes')
    .insert({
      recipe_name: payload.recipe_name,
      finished_item_id: payload.finished_item_id,
      factory_id: payload.factory_id,
      description: payload.description,
      notes: payload.notes,
    })
    .select()
    .single();
  if (rErr) throw toAppError(rErr, 'Could not create the recipe.');
  const typed = recipe as Recipe;
  try {
    const { data: version, error: vErr } = await supabase
      .from('recipe_versions')
      .insert({
        recipe_id: typed.id,
        version_number: 1,
        yield_quantity: payload.yield_quantity,
        yield_unit_id: (await supabase.from('items').select('unit_id').eq('id', payload.finished_item_id).single()).data!.unit_id,
        notes: 'Initial version',
      })
      .select()
      .single();
    if (vErr) throw vErr;
    const versionRow = version as RecipeVersion;
    const units = await itemUnitMap(payload.ingredients.map((i) => i.item_id));
    const { error: iErr } = await supabase.from('recipe_ingredients').insert(
      payload.ingredients.map((ing, idx) => ({
        recipe_version_id: versionRow.id,
        item_id: ing.item_id,
        quantity: ing.quantity,
        unit_id: units[ing.item_id],
        is_optional: ing.is_optional,
        sequence: idx + 1,
      })),
    );
    if (iErr) throw iErr;
  } catch (err) {
    await supabase.from('recipes').delete().eq('id', typed.id);
    throw toAppError(err, 'Could not create the recipe version or ingredients.');
  }
  return typed;
}

async function itemUnitMap(itemIds: string[]): Promise<Record<string, string>> {
  const unique = [...new Set(itemIds)];
  const { data, error } = await supabase.from('items').select('id, unit_id').in('id', unique);
  if (error) throw toAppError(error, 'Could not load item units.');
  const map: Record<string, string> = {};
  for (const row of (data ?? []) as { id: string; unit_id: string }[]) map[row.id] = row.unit_id;
  return map;
}

export async function updateRecipe(
  id: string,
  changes: Partial<Omit<Recipe, 'id' | 'recipe_number' | 'created_at'>>,
): Promise<Recipe> {
  const { data, error } = await supabase
    .from('recipes')
    .update(changes)
    .eq('id', id)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not update the recipe.');
  return data as Recipe;
}

export async function createRecipeVersion(payload: {
  recipe_id: string;
  yield_quantity: number;
  notes: string | null;
  ingredients: { item_id: string; quantity: number; is_optional: boolean }[];
}): Promise<RecipeVersion> {
  const versions = await fetchRecipeVersions(payload.recipe_id);
  const nextVersion = versions.reduce((max, v) => Math.max(max, v.version_number), 0) + 1;
  const finishedItem = (await supabase
    .from('recipes')
    .select('finished_item_id')
    .eq('id', payload.recipe_id)
    .single()).data as { finished_item_id: string };
  const unitId = (await supabase
    .from('items')
    .select('unit_id')
    .eq('id', finishedItem.finished_item_id)
    .single()).data!.unit_id;
  const { data, error } = await supabase
    .from('recipe_versions')
    .insert({
      recipe_id: payload.recipe_id,
      version_number: nextVersion,
      yield_quantity: payload.yield_quantity,
      yield_unit_id: unitId,
      notes: payload.notes,
    })
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not create the recipe version.');
  const version = data as RecipeVersion;
  const units = await itemUnitMap(payload.ingredients.map((i) => i.item_id));
  const { error: iErr } = await supabase.from('recipe_ingredients').insert(
    payload.ingredients.map((ing, idx) => ({
      recipe_version_id: version.id,
      item_id: ing.item_id,
      quantity: ing.quantity,
      unit_id: units[ing.item_id],
      is_optional: ing.is_optional,
      sequence: idx + 1,
    })),
  );
  if (iErr) {
    await supabase.from('recipe_versions').delete().eq('id', version.id);
    throw toAppError(iErr, 'Could not add the version ingredients.');
  }
  return version;
}

export async function addIngredient(payload: {
  recipe_version_id: string;
  item_id: string;
  quantity: number;
  is_optional: boolean;
  sequence: number;
}): Promise<void> {
  const units = await itemUnitMap([payload.item_id]);
  const unit_id = units[payload.item_id];
  if (!unit_id) throw toAppError(new Error('missing unit'), 'The ingredient item has no unit of measure.');
  const { error } = await supabase.from('recipe_ingredients').insert({ ...payload, unit_id });
  if (error) throw toAppError(error, 'Could not add the ingredient.');
}

export async function removeIngredient(ingredientId: string): Promise<void> {
  const { error } = await supabase.from('recipe_ingredients').delete().eq('id', ingredientId);
  if (error) throw toAppError(error, 'Could not remove the ingredient.');
}

export async function activateRecipeVersion(versionId: string): Promise<string> {
  const { data, error } = await supabase.rpc('activate_recipe_version', { p_version_id: versionId });
  if (error) throw toAppError(error, 'Could not activate the recipe version.');
  return data as string;
}

// ---------- Production plans ----------

export async function fetchPlans(filters: {
  factoryIds: string[];
  status?: string;
}): Promise<ProductionPlanRow[]> {
  let q = supabase
    .from('production_plans')
    .select(
      '*, recipes ( id, recipe_number, recipe_name ), factories ( id, code, name ), recipe_versions ( id, version_number, yield_quantity ), units_of_measure ( id, code, name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.status) q = q.eq('status', filters.status);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load production plans.');
  return (data ?? []) as ProductionPlanRow[];
}

export async function createPlan(payload: {
  factory_id: string;
  planned_date: string;
  recipe_id: string;
  recipe_version_id: string;
  target_quantity: number;
  unit_id: string;
  notes: string | null;
}): Promise<ProductionPlan> {
  const { data, error } = await supabase.from('production_plans').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the production plan.');
  return data as ProductionPlan;
}

export async function setPlanStatus(planId: string, status: string): Promise<string> {
  const { data, error } = await supabase.rpc('set_plan_status', { p_plan_id: planId, p_status: status });
  if (error) throw toAppError(error, 'Could not update the production plan.');
  return data as string;
}

// ---------- Production batches ----------

export async function fetchBatches(filters: {
  factoryIds: string[];
  status?: string;
  recipeId?: string;
}): Promise<ProductionBatchRow[]> {
  let q = supabase
    .from('production_batches')
    .select(
      '*, recipes ( id, recipe_number, recipe_name ), factories ( id, code, name ), warehouses ( id, name ), warehouse_locations ( id, name ), recipe_versions ( id, version_number, yield_quantity ), units_of_measure ( id, code, name ), production_plans ( id, plan_number )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.status) q = q.eq('status', filters.status);
  if (filters.recipeId) q = q.eq('recipe_id', filters.recipeId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load production batches.');
  return (data ?? []) as ProductionBatchRow[];
}

export async function fetchBatch(id: string): Promise<ProductionBatchRow | null> {
  const { data, error } = await supabase
    .from('production_batches')
    .select(
      '*, recipes ( id, recipe_number, recipe_name ), factories ( id, code, name ), warehouses ( id, name ), warehouse_locations ( id, name ), recipe_versions ( id, version_number, yield_quantity ), units_of_measure ( id, code, name ), production_plans ( id, plan_number )',
    )
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the production batch.');
  return (data ?? null) as ProductionBatchRow | null;
}

export async function fetchBatchConsumptions(batchId: string): Promise<BatchConsumption[]> {
  const { data, error } = await supabase
    .from('batch_consumptions')
    .select(
      '*, items ( id, item_code, name, units_of_measure ( id, code, name ) ), warehouses ( id, name ), warehouse_locations ( id, name )',
    )
    .eq('batch_id', batchId)
    .order('consumed_at');
  if (error) throw toAppError(error, 'Could not load batch consumption.');
  return (data ?? []) as unknown as BatchConsumption[];
}

export async function fetchBatchQcChecks(batchId: string): Promise<ProductionQcCheck[]> {
  const { data, error } = await supabase
    .from('production_quality_checks')
    .select('*')
    .eq('batch_id', batchId)
    .order('created_at', { ascending: false });
  if (error) throw toAppError(error, 'Could not load QC checks.');
  return (data ?? []) as ProductionQcCheck[];
}

export async function fetchBatchWaste(batchId: string): Promise<ProductionWasteRow[]> {
  const { data, error } = await supabase
    .from('production_waste')
    .select('*, production_batches ( id, batch_number ), items ( id, item_code, name ), warehouses ( id, name ), warehouse_locations ( id, name )')
    .eq('batch_id', batchId)
    .order('created_at', { ascending: false });
  if (error) throw toAppError(error, 'Could not load batch waste.');
  return (data ?? []) as ProductionWasteRow[];
}

export async function createBatch(payload: {
  production_plan_id: string | null;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  recipe_id: string;
  recipe_version_id: string;
  planned_quantity: number;
  unit_id: string;
  batch_date: string;
  notes: string | null;
}): Promise<ProductionBatch> {
  const { data, error } = await supabase.from('production_batches').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the production batch.');
  return data as ProductionBatch;
}

export async function scheduleBatch(batchId: string): Promise<string> {
  const { data, error } = await supabase.rpc('schedule_batch', { p_batch_id: batchId });
  if (error) throw toAppError(error, 'Could not schedule the batch.');
  return data as string;
}

export async function startBatch(batchId: string): Promise<string> {
  const { data, error } = await supabase.rpc('start_batch', { p_batch_id: batchId });
  if (error) throw toAppError(error, 'Could not start the batch.');
  return data as string;
}

export async function postBatchConsumption(
  batchId: string,
  lines: { item_id: string; quantity: number; warehouse_id: string; location_id: string; lot_number: string | null }[],
): Promise<{ lines: number; material_cost: number }> {
  const { data, error } = await supabase.rpc('post_batch_consumption', {
    p_batch_id: batchId,
    p_lines: lines,
  });
  if (error) throw toAppError(error, 'Could not post material consumption.');
  return data as { lines: number; material_cost: number };
}

export async function postBatchOutput(
  batchId: string,
  quantity: number,
  lotNumber: string | null,
): Promise<{ quantity: number; unit_cost: number; material_cost: number }> {
  const { data, error } = await supabase.rpc('post_batch_output', {
    p_batch_id: batchId,
    p_quantity: quantity,
    p_lot_number: lotNumber,
  });
  if (error) throw toAppError(error, 'Could not post the production output.');
  return data as { quantity: number; unit_cost: number; material_cost: number };
}

export async function submitBatchQc(batchId: string): Promise<string> {
  const { data, error } = await supabase.rpc('submit_batch_qc', { p_batch_id: batchId });
  if (error) throw toAppError(error, 'Could not submit the batch for QC.');
  return data as string;
}

export async function addQcCheck(payload: {
  batch_id: string;
  check_type: string;
  result: string;
  quantity_checked: number;
  failed_quantity: number;
  remarks: string | null;
}): Promise<void> {
  const { error } = await supabase.from('production_quality_checks').insert(payload);
  if (error) throw toAppError(error, 'Could not record the QC check.');
}

export async function completeBatch(batchId: string): Promise<string> {
  const { data, error } = await supabase.rpc('complete_batch', { p_batch_id: batchId });
  if (error) throw toAppError(error, 'Could not complete the batch.');
  return data as string;
}

export async function cancelBatch(batchId: string): Promise<string> {
  const { data, error } = await supabase.rpc('cancel_batch', { p_batch_id: batchId });
  if (error) throw toAppError(error, 'Could not cancel the batch.');
  return data as string;
}

export async function reverseBatch(batchId: string): Promise<{ reversed_movements: number }> {
  const { data, error } = await supabase.rpc('reverse_batch', { p_batch_id: batchId });
  if (error) throw toAppError(error, 'Could not reverse the batch.');
  return data as { reversed_movements: number };
}

// ---------- Waste ----------

export async function fetchProductionWaste(filters: {
  factoryIds: string[];
}): Promise<ProductionWasteRow[]> {
  let q = supabase
    .from('production_waste')
    .select(
      '*, production_batches!inner ( id, batch_number, factory_id ), items ( id, item_code, name ), warehouses ( id, name ), warehouse_locations ( id, name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('production_batches.factory_id', filters.factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load production waste.');
  return (data ?? []) as unknown as ProductionWasteRow[];
}

export async function createWaste(payload: {
  batch_id: string;
  item_id: string;
  warehouse_id: string;
  location_id: string;
  lot_number: string | null;
  quantity: number;
  reason: string;
  notes: string | null;
}): Promise<ProductionWaste> {
  const { data, error } = await supabase.from('production_waste').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the waste record.');
  return data as ProductionWaste;
}

export async function postProductionWaste(wasteId: string): Promise<string> {
  const { data, error } = await supabase.rpc('post_production_waste', { p_waste_id: wasteId });
  if (error) throw toAppError(error, 'Could not post the waste record.');
  return data as string;
}

// ---------- Production summary (dashboard) ----------

export async function fetchProductionSummary(factoryIds: string[]): Promise<ProductionSummary> {
  const monthStartIso = new Date(Date.now() - (new Date().getDate() - 1) * 86400000)
    .toISOString().slice(0, 10);
  const today = new Date().toISOString().slice(0, 10);

  let bq = supabase
    .from('production_batches')
    .select('id, status, actual_quantity, unit_id, batch_date, factory_id');
  if (factoryIds.length) bq = bq.in('factory_id', factoryIds);
  const { data: batches, error: e1 } = await bq;
  if (e1) throw toAppError(e1, 'Could not load production summary.');

  let cq = supabase
    .from('batch_consumptions')
    .select('quantity, unit_cost, consumed_at, production_batches!inner ( factory_id )');
  if (factoryIds.length) cq = cq.in('production_batches.factory_id', factoryIds);
  const { data: consumption, error: e2 } = await cq;
  if (e2) throw toAppError(e2, 'Could not load consumption summary.');

  let wquery = supabase.from('production_waste')
    .select('quantity, unit_cost, status, created_at, production_batches!inner ( factory_id )');
  if (factoryIds.length) wquery = wquery.in('production_batches.factory_id', factoryIds);
  const { data: waste, error: e3 } = await wquery;
  if (e3) throw toAppError(e3, 'Could not load waste summary.');

  const summary: ProductionSummary = {
    productionToday: 0,
    productionThisMonth: 0,
    batchesInProgress: 0,
    batchesPendingQc: 0,
    completedBatches: 0,
    materialCostThisMonth: 0,
    wasteValueThisMonth: 0,
    wasteQtyThisMonth: 0,
    failedQcBatches: 0,
  };

  const batchIds = new Set<string>();
  for (const b of (batches ?? []) as { id: string; status: string; actual_quantity: number; batch_date: string }[]) {
    if (b.status === 'in_progress') summary.batchesInProgress += 1;
    if (b.status === 'pending_qc') summary.batchesPendingQc += 1;
    if (b.status === 'completed') {
      summary.completedBatches += 1;
      if (b.batch_date >= monthStartIso) summary.productionThisMonth += b.actual_quantity;
      if (b.batch_date === today) summary.productionToday += b.actual_quantity;
    }
    batchIds.add(b.id);
  }
  for (const c of (consumption ?? []) as { quantity: number; unit_cost: number; consumed_at: string }[]) {
    if (c.consumed_at.slice(0, 10) >= monthStartIso) {
      summary.materialCostThisMonth += c.quantity * c.unit_cost;
    }
  }
  for (const w of (waste ?? []) as { quantity: number; unit_cost: number; status: string; created_at: string }[]) {
    if (w.status === 'posted' && w.created_at.slice(0, 10) >= monthStartIso) {
      summary.wasteQtyThisMonth += w.quantity;
      summary.wasteValueThisMonth += w.quantity * w.unit_cost;
    }
  }
  return summary;
}
