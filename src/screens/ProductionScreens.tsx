import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import { fetchItems, fetchWarehouses, fetchWarehouseLocations, logAudit, toAppError } from '../lib/api';
import {
  activateRecipeVersion,
  addIngredient,
  addQcCheck,
  cancelBatch,
  completeBatch,
  createBatch,
  createPlan,
  createRecipe,
  createRecipeVersion,
  createWaste,
  fetchBatch,
  fetchBatchConsumptions,
  fetchBatchQcChecks,
  fetchBatchWaste,
  fetchBatches,
  fetchPlans,
  fetchProductionWaste,
  fetchRecipe,
  fetchRecipeVersions,
  fetchRecipes,
  fetchVersionIngredients,
  postBatchConsumption,
  postBatchOutput,
  postProductionWaste,
  removeIngredient,
  reverseBatch,
  scheduleBatch,
  setPlanStatus,
  startBatch,
  submitBatchQc,
} from '../lib/production';
import { Badge, Card, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import { formatMoney } from '../constants';
import type {
  BatchConsumption,
  ProductionBatchRow,
  ProductionPlanRow,
  ProductionQcCheck,
  RecipeIngredient,
  RecipeRow,
  RecipeVersion,
} from '../types';

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const BATCH_STATUS_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  draft: 'muted',
  scheduled: 'muted',
  in_progress: 'warn',
  pending_qc: 'warn',
  completed: 'success',
  cancelled: 'danger',
  reversed: 'danger',
};

const VERSION_STATUS_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  draft: 'muted',
  active: 'success',
  superseded: 'muted',
  archived: 'muted',
};

function statusLabel(s: string): string {
  return s.replace(/_/g, ' ');
}

// ============================================================
// Recipes list + detail
// ============================================================

export function RecipesScreen() {
  const { hasPermission, navigate, factories } = useApp();
  const canManage = hasPermission('recipes.manage');
  const [rows, setRows] = useState<RecipeRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchRecipes({
        search,
        status: statusFilter || undefined,
        factoryIds: factories.map((f) => f.id),
      }));
    } catch (err) {
      setError(toAppError(err, 'Could not load recipes.').friendly);
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [search, statusFilter]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search recipe name or number" />
      <div className="filter-bar">
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All statuses</option>
          <option value="active">Active</option>
          <option value="inactive">Inactive</option>
        </select>
      </div>

      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Recipe</button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading recipes..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="flask" title="No recipes" text="Recipes define how finished products are produced." />
      ) : (
        <ul className="row-list">
          {rows.map((r) => (
            <li key={r.id}>
              <button className="row" onClick={() => navigate('/recipes', r.id)}>
                <div className="row-main">
                  <strong>{r.recipe_name}</strong>
                  <span>{r.recipe_number} · {r.items?.name} · {r.factories?.name}</span>
                </div>
                <Badge text={r.status} tone={r.status === 'active' ? 'success' : 'muted'} />
                <Icon name="chevron" size={16} className="row-chevron" />
              </button>
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreateRecipeModal
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreateRecipeModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => Promise<void> }) {
  const { factories, toast } = useApp();
  const [items, setItems] = useState<Awaited<ReturnType<typeof fetchItems>>['rows']>([]);
  const [name, setName] = useState('');
  const [finishedItemId, setFinishedItemId] = useState('');
  const [factoryId, setFactoryId] = useState('');
  const [description, setDescription] = useState('');
  const [yieldQty, setYieldQty] = useState('');
  const [ingredients, setIngredients] = useState<{ item_id: string; quantity: string; is_optional: boolean }[]>([
    { item_id: '', quantity: '', is_optional: false },
  ]);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchItems({ status: 'active' }).then((r) => setItems(r.rows)).catch(() => setItems([]));
  }, []);

  async function save() {
    setFormError(null);
    if (!name.trim()) { setFormError('Recipe name is required.'); return; }
    if (!finishedItemId) { setFormError('Select the finished product.'); return; }
    if (!factoryId) { setFormError('Select a factory.'); return; }
    if ((Number(yieldQty) || 0) <= 0) { setFormError('Batch yield must be greater than zero.'); return; }
    const ings = ingredients.filter((i) => i.item_id && Number(i.quantity) > 0);
    if (ings.length === 0) { setFormError('Add at least one ingredient with a quantity.'); return; }
    setSaving(true);
    try {
      await createRecipe({
        recipe_name: name.trim(),
        finished_item_id: finishedItemId,
        factory_id: factoryId,
        description: description.trim() || null,
        notes: null,
        yield_quantity: Number(yieldQty),
        ingredients: ings.map((i) => ({ item_id: i.item_id, quantity: Number(i.quantity), is_optional: i.is_optional })),
      });
      toast('success', 'Recipe created with draft v1.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the recipe.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="New Recipe" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Recipe Name *">
          <input value={name} onChange={(e) => setName(e.target.value)} />
        </Field>
        <Field label="Finished Product *">
          <select value={finishedItemId} onChange={(e) => setFinishedItemId(e.target.value)}>
            <option value="">— Select finished product —</option>
            {items.filter((i) => i.item_type === 'finished_product').map((i) => (
              <option key={i.id} value={i.id}>{i.name} ({i.item_code})</option>
            ))}
          </select>
        </Field>
        <Field label="Factory *">
          <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)}>
            <option value="">— Select factory —</option>
            {factories.map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
          </select>
        </Field>
        <Field label="Batch Yield *">
          <input type="number" min="0" step="0.0001" value={yieldQty} onChange={(e) => setYieldQty(e.target.value)} />
        </Field>
        <Field label="Description">
          <input value={description} onChange={(e) => setDescription(e.target.value)} />
        </Field>
      </div>
      <div className="card-note">Ingredients — quantities are per batch yield.</div>
      {ingredients.map((ing, idx) => (
        <div key={idx} className="filter-bar" style={{ alignItems: 'flex-end' }}>
          <Field label={idx === 0 ? 'Ingredient *' : ''}>
            <select
              value={ing.item_id}
              onChange={(e) => setIngredients((prev) => prev.map((p, i) => (i === idx ? { ...p, item_id: e.target.value } : p)))}
            >
              <option value="">— Select item —</option>
              {items.filter((i) => i.item_type === 'raw_material').map((i) => (
                <option key={i.id} value={i.id}>{i.name} ({i.item_code})</option>
              ))}
            </select>
          </Field>
          <Field label={idx === 0 ? 'Quantity *' : ''}>
            <input
              type="number"
              min="0"
              step="0.0001"
              value={ing.quantity}
              onChange={(e) => setIngredients((prev) => prev.map((p, i) => (i === idx ? { ...p, quantity: e.target.value } : p)))}
            />
          </Field>
          <Field label={idx === 0 ? 'Optional' : ''}>
            <select
              value={ing.is_optional ? 'yes' : 'no'}
              onChange={(e) => setIngredients((prev) => prev.map((p, i) => (i === idx ? { ...p, is_optional: e.target.value === 'yes' } : p)))}
            >
              <option value="no">No</option>
              <option value="yes">Yes</option>
            </select>
          </Field>
          {ingredients.length > 1 ? (
            <button className="btn btn-sm" onClick={() => setIngredients((prev) => prev.filter((_, i) => i !== idx))}>✕</button>
          ) : null}
        </div>
      ))}
      <button
        className="btn btn-sm"
        onClick={() => setIngredients((prev) => [...prev, { item_id: '', quantity: '', is_optional: false }])}
      >
        + Add ingredient
      </button>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Recipe'}
        </button>
      </div>
    </Modal>
  );
}

export function RecipeDetailScreen({ recipeId }: { recipeId: string }) {
  const { hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('recipes.manage');
  const [recipe, setRecipe] = useState<RecipeRow | null>(null);
  const [versions, setVersions] = useState<RecipeVersion[]>([]);
  const [selectedVersionId, setSelectedVersionId] = useState<string | null>(null);
  const [ingredients, setIngredients] = useState<RecipeIngredient[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [versionOpen, setVersionOpen] = useState(false);
  const [ingredientOpen, setIngredientOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const r = await fetchRecipe(recipeId);
      if (!r) { setError('Recipe not found.'); return; }
      const vs = await fetchRecipeVersions(recipeId);
      setRecipe(r);
      setVersions(vs);
      const active = vs.find((v) => v.status === 'active') ?? vs[0];
      setSelectedVersionId((prev) => prev ?? active?.id ?? null);
    } catch (err) {
      setError(toAppError(err, 'Could not load the recipe.').friendly);
    } finally {
      setLoading(false);
    }
  }, [recipeId]);

  useEffect(() => { void load(); }, [load]);

  const loadIngredients = useCallback(async (versionId: string) => {
    setIngredients(await fetchVersionIngredients(versionId));
  }, []);

  useEffect(() => {
    if (selectedVersionId) void loadIngredients(selectedVersionId);
  }, [selectedVersionId, loadIngredients]);

  if (loading) return <Spinner label="Loading recipe..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!recipe) return null;

  const selectedVersion = versions.find((v) => v.id === selectedVersionId);

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{recipe.recipe_number}</span>
          <Badge text={recipe.status} tone={recipe.status === 'active' ? 'success' : 'muted'} />
        </div>
        <h2>{recipe.recipe_name}</h2>
        <p className="factory-hero-meta">
          {recipe.items?.name} · {recipe.factories?.name}
        </p>
        {recipe.description ? <p className="factory-hero-meta">{recipe.description}</p> : null}
      </Card>

      <Card title="Versions" action={canManage ? <button className="btn btn-sm" onClick={() => setVersionOpen(true)}>New Version</button> : null}>
        {versions.length === 0 ? (
          <p className="card-note">No versions yet.</p>
        ) : (
          <ul className="row-list">
            {versions.map((v) => (
              <li key={v.id} className="warehouse-row">
                <button className="row" style={{ flex: 1 }} onClick={() => setSelectedVersionId(v.id)}>
                  <div className="row-main">
                    <strong>Version {v.version_number}</strong>
                    <span>Yield {v.yield_quantity} · Effective {v.effective_from}</span>
                  </div>
                  <Badge text={v.status} tone={VERSION_STATUS_TONE[v.status]} />
                </button>
                {canManage && v.status === 'draft' ? (
                  <button
                    className="btn btn-sm"
                    onClick={async () => {
                      try {
                        const res = await activateRecipeVersion(v.id);
                        await logAudit({ action: 'activate', module: 'recipe_version', record_id: res });
                        toast('success', `${res} activated.`);
                        await load();
                      } catch (err) {
                        toast('error', toAppError(err, 'Could not activate the version.').friendly);
                      }
                    }}
                  >
                    Activate
                  </button>
                ) : null}
              </li>
            ))}
          </ul>
        )}
        <p className="card-note">Activating a draft version supersedes the currently active one. Historical batches keep the version they used.</p>
      </Card>

      {selectedVersion ? (
        <Card title={`Ingredients — v${selectedVersion.version_number} (${selectedVersion.status})`}
          action={canManage && selectedVersion.status === 'draft' ? (
            <button className="btn btn-sm" onClick={() => setIngredientOpen(true)}>Add Ingredient</button>
          ) : null}
        >
          {ingredients.length === 0 ? (
            <p className="card-note">No ingredients on this version yet.</p>
          ) : (
            <ul className="row-list">
              {ingredients.map((ing) => (
                <li key={ing.id} className="warehouse-row">
                  <div className="row-main">
                    <strong>{ing.items?.name}</strong>
                    <span>
                      {ing.quantity} {ing.units_of_measure?.code}
                      {ing.is_optional ? ' · optional' : ''}
                    </span>
                  </div>
                  {canManage && selectedVersion.status === 'draft' ? (
                    <button
                      className="btn btn-sm"
                      onClick={async () => {
                        try {
                          await removeIngredient(ing.id);
                          toast('info', 'Ingredient removed.');
                          await loadIngredients(selectedVersion.id);
                        } catch (err) {
                          toast('error', toAppError(err, 'Could not remove the ingredient.').friendly);
                        }
                      }}
                    >
                      Remove
                    </button>
                  ) : null}
                </li>
              ))}
            </ul>
          )}
        </Card>
      ) : null}

      <Card title="Navigation">
        <div className="btn-row">
          <button className="btn" onClick={() => navigate('/recipes')}>Back to Recipes</button>
        </div>
      </Card>

      {versionOpen ? (
        <NewVersionModal
          recipe={recipe}
          onClose={() => setVersionOpen(false)}
          onSaved={async () => {
            setVersionOpen(false);
            toast('success', 'Draft version created.');
            await load();
          }}
        />
      ) : null}
      {ingredientOpen && selectedVersion ? (
        <AddIngredientModal
          versionId={selectedVersion.id}
          existingItemIds={ingredients.map((i) => i.item_id)}
          onClose={() => setIngredientOpen(false)}
          onSaved={async () => {
            setIngredientOpen(false);
            toast('success', 'Ingredient added.');
            await loadIngredients(selectedVersion.id);
          }}
        />
      ) : null}
    </div>
  );
}

function NewVersionModal({
  recipe,
  onClose,
  onSaved,
}: {
  recipe: RecipeRow;
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { toast } = useApp();
  const [items, setItems] = useState<Awaited<ReturnType<typeof fetchItems>>['rows']>([]);
  const [yieldQty, setYieldQty] = useState('');
  const [ingredients, setIngredients] = useState<{ item_id: string; quantity: string; is_optional: boolean }[]>([
    { item_id: '', quantity: '', is_optional: false },
  ]);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchItems({ status: 'active' }).then((r) => setItems(r.rows)).catch(() => setItems([]));
  }, []);

  async function save() {
    setFormError(null);
    if ((Number(yieldQty) || 0) <= 0) { setFormError('Batch yield must be greater than zero.'); return; }
    const ings = ingredients.filter((i) => i.item_id && Number(i.quantity) > 0);
    if (ings.length === 0) { setFormError('Add at least one ingredient with a quantity.'); return; }
    setSaving(true);
    try {
      await createRecipeVersion({
        recipe_id: recipe.id,
        yield_quantity: Number(yieldQty),
        notes: null,
        ingredients: ings.map((i) => ({ item_id: i.item_id, quantity: Number(i.quantity), is_optional: i.is_optional })),
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the version.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`New Version — ${recipe.recipe_name}`} onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Batch Yield *">
        <input type="number" min="0" step="0.0001" value={yieldQty} onChange={(e) => setYieldQty(e.target.value)} />
      </Field>
      {ingredients.map((ing, idx) => (
        <div key={idx} className="filter-bar" style={{ alignItems: 'flex-end' }}>
          <Field label={idx === 0 ? 'Ingredient *' : ''}>
            <select
              value={ing.item_id}
              onChange={(e) => setIngredients((prev) => prev.map((p, i) => (i === idx ? { ...p, item_id: e.target.value } : p)))}
            >
              <option value="">— Select item —</option>
              {items.filter((i) => i.item_type === 'raw_material').map((i) => (
                <option key={i.id} value={i.id}>{i.name} ({i.item_code})</option>
              ))}
            </select>
          </Field>
          <Field label={idx === 0 ? 'Quantity *' : ''}>
            <input
              type="number"
              min="0"
              step="0.0001"
              value={ing.quantity}
              onChange={(e) => setIngredients((prev) => prev.map((p, i) => (i === idx ? { ...p, quantity: e.target.value } : p)))}
            />
          </Field>
          <Field label={idx === 0 ? 'Optional' : ''}>
            <select
              value={ing.is_optional ? 'yes' : 'no'}
              onChange={(e) => setIngredients((prev) => prev.map((p, i) => (i === idx ? { ...p, is_optional: e.target.value === 'yes' } : p)))}
            >
              <option value="no">No</option>
              <option value="yes">Yes</option>
            </select>
          </Field>
          {ingredients.length > 1 ? (
            <button className="btn btn-sm" onClick={() => setIngredients((prev) => prev.filter((_, i) => i !== idx))}>✕</button>
          ) : null}
        </div>
      ))}
      <button
        className="btn btn-sm"
        onClick={() => setIngredients((prev) => [...prev, { item_id: '', quantity: '', is_optional: false }])}
      >
        + Add ingredient
      </button>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Draft Version'}
        </button>
      </div>
    </Modal>
  );
}

function AddIngredientModal({
  versionId,
  existingItemIds,
  onClose,
  onSaved,
}: {
  versionId: string;
  existingItemIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const [items, setItems] = useState<Awaited<ReturnType<typeof fetchItems>>['rows']>([]);
  const [itemId, setItemId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [optional, setOptional] = useState(false);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchItems({ status: 'active' }).then((r) => setItems(r.rows)).catch(() => setItems([]));
  }, []);

  async function save() {
    setFormError(null);
    if (!itemId) { setFormError('Select an item.'); return; }
    if (existingItemIds.includes(itemId)) { setFormError('This item is already an ingredient.'); return; }
    if ((Number(quantity) || 0) <= 0) { setFormError('Quantity must be greater than zero.'); return; }
    setSaving(true);
    try {
      await addIngredient({
        recipe_version_id: versionId,
        item_id: itemId,
        quantity: Number(quantity),
        is_optional: optional,
        sequence: existingItemIds.length + 1,
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not add the ingredient.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="Add Ingredient" onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Item *">
        <select value={itemId} onChange={(e) => setItemId(e.target.value)}>
          <option value="">— Select item —</option>
          {items.map((i) => (
            <option key={i.id} value={i.id} disabled={existingItemIds.includes(i.id)}>
              {i.name} ({i.item_code}){existingItemIds.includes(i.id) ? ' — already added' : ''}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Quantity *">
        <input type="number" min="0" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)} />
      </Field>
      <Field label="Optional">
        <select value={optional ? 'yes' : 'no'} onChange={(e) => setOptional(e.target.value === 'yes')}>
          <option value="no">No</option>
          <option value="yes">Yes</option>
        </select>
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Add Ingredient'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Production plans
// ============================================================

export function ProductionPlansScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('production.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<ProductionPlanRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchPlans({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load production plans.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Production Plan</button>
      ) : null}
      {loading && rows.length === 0 ? (
        <Spinner label="Loading plans..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="trending" title="No production plans" text="Plans schedule production against an active recipe version." />
      ) : (
        <ul className="row-list">
          {rows.map((p) => (
            <li key={p.id} className="warehouse-row">
              <div className="row-main">
                <strong>{p.plan_number}</strong>
                <span>
                  {p.recipes?.recipe_name} v{p.recipe_versions?.version_number} · {p.factories?.name} · {p.planned_date} · Target {p.target_quantity} {p.units_of_measure?.code}
                </span>
              </div>
              <Badge
                text={p.status}
                tone={p.status === 'approved' || p.status === 'completed' ? 'success' : p.status === 'cancelled' ? 'danger' : 'warn'}
              />
              {canManage && p.status === 'draft' ? (
                <button className="btn btn-sm" onClick={async () => {
                  try {
                    await setPlanStatus(p.id, 'planned');
                    toast('success', `${p.plan_number} marked as planned.`);
                    await load();
                  } catch (err) {
                    toast('error', toAppError(err, 'Could not update the plan.').friendly);
                  }
                }}>Mark Planned</button>
              ) : null}
              {canManage && p.status === 'planned' ? (
                <button className="btn btn-sm" onClick={async () => {
                  try {
                    await setPlanStatus(p.id, 'approved');
                    await logAudit({ action: 'approve', module: 'production_plan', record_id: p.plan_number });
                    toast('success', `${p.plan_number} approved.`);
                    await load();
                  } catch (err) {
                    toast('error', toAppError(err, 'Could not approve the plan.').friendly);
                  }
                }}>Approve</button>
              ) : null}
              {canManage && ['draft', 'planned'].includes(p.status) ? (
                <button className="btn btn-sm" onClick={async () => {
                  try {
                    await setPlanStatus(p.id, 'cancelled');
                    toast('info', `${p.plan_number} cancelled.`);
                    await load();
                  } catch (err) {
                    toast('error', toAppError(err, 'Could not cancel the plan.').friendly);
                  }
                }}>Cancel</button>
              ) : null}
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreatePlanModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); toast('success', 'Plan created as draft.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreatePlanModal({
  factoryIds,
  onClose,
  onSaved,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { factories } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const [recipes, setRecipes] = useState<RecipeRow[]>([]);
  const [recipeId, setRecipeId] = useState('');
  const [versions, setVersions] = useState<RecipeVersion[]>([]);
  const [versionId, setVersionId] = useState('');
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [date, setDate] = useState(todayIso());
  const [targetQty, setTargetQty] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchRecipes({ factoryIds, status: 'active' }).then(setRecipes).catch(() => setRecipes([]));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    setVersionId('');
    if (!recipeId) { setVersions([]); return; }
    void fetchRecipeVersions(recipeId).then((vs) => setVersions(vs.filter((v) => v.status === 'active')));
  }, [recipeId]);

  const selectedRecipe = recipes.find((r) => r.id === recipeId);
  const selectedVersion = versions.find((v) => v.id === versionId);
  const [expected, setExpected] = useState<{ name: string; code: string; unit: string; qty: number }[]>([]);
  const [unitId, setUnitId] = useState('');

  useEffect(() => {
    setExpected([]);
    setUnitId('');
    if (!versionId) return;
    void (async () => {
      try {
        const [ings, vs] = await Promise.all([fetchVersionIngredients(versionId), fetchRecipeVersions(recipeId)]);
        const version = vs.find((v) => v.id === versionId);
        if (version) setUnitId(version.yield_unit_id);
        const target = Number(targetQty) || 0;
        setExpected(ings.map((ing) => ({
          name: ing.items?.name ?? '',
          code: ing.items?.item_code ?? '',
          unit: ing.units_of_measure?.code ?? '',
          qty: Math.round(((ing.quantity * target) / (version?.yield_quantity || 1)) * 10000) / 10000,
        })));
      } catch {
        setExpected([]);
      }
    })();
  }, [versionId, targetQty, recipeId]);

  async function save() {
    setFormError(null);
    if (!factoryId) { setFormError('Select a factory.'); return; }
    if (!recipeId || !versionId) { setFormError('Select a recipe and its active version.'); return; }
    if ((Number(targetQty) || 0) <= 0) { setFormError('Target quantity must be greater than zero.'); return; }
    setSaving(true);
    try {
      await createPlan({
        factory_id: factoryId,
        planned_date: date,
        recipe_id: recipeId,
        recipe_version_id: versionId,
        target_quantity: Number(targetQty),
        unit_id: unitId,
        notes: notes.trim() || null,
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the plan.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="New Production Plan" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Factory *">
          <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)} disabled={scopeFactories.length === 1}>
            <option value="">— Select factory —</option>
            {scopeFactories.map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
          </select>
        </Field>
        <Field label="Recipe *">
          <select value={recipeId} onChange={(e) => setRecipeId(e.target.value)}>
            <option value="">— Select recipe —</option>
            {recipes.filter((r) => !factoryId || r.factory_id === factoryId).map((r) => (
              <option key={r.id} value={r.id}>{r.recipe_name} ({r.recipe_number})</option>
            ))}
          </select>
        </Field>
        <Field label="Recipe Version *">
          <select value={versionId} onChange={(e) => setVersionId(e.target.value)} disabled={!recipeId}>
            <option value="">— Select active version —</option>
            {versions.map((v) => <option key={v.id} value={v.id}>v{v.version_number} — yield {v.yield_quantity}</option>)}
          </select>
        </Field>
        <Field label="Planned Date *">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="Target Quantity *" hint={selectedVersion ? `Yield per batch: ${selectedVersion.yield_quantity}` : undefined}>
          <input type="number" min="0" step="0.0001" value={targetQty} onChange={(e) => setTargetQty(e.target.value)} />
        </Field>
      </div>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      {expected.length > 0 ? (
        <div className="card-note">
          Expected material requirements (recipe × target / yield):
          {expected.map((e) => ` ${e.name} ${e.qty} ${e.unit};`).join('').replace(/;$/, '')}
        </div>
      ) : null}
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Plan'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Production batches list
// ============================================================

export function ProductionBatchesScreen() {
  const { scope, factories, hasPermission, navigate } = useApp();
  const canManage = hasPermission('production.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<ProductionBatchRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchBatches({ factoryIds, status: statusFilter || undefined }));
    } catch (err) {
      setError(toAppError(err, 'Could not load production batches.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, statusFilter]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const q = search.trim().toLowerCase();
    return !q || r.batch_number.toLowerCase().includes(q) || (r.recipes?.recipe_name ?? '').toLowerCase().includes(q);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search batch number or recipe" />
      <div className="filter-bar">
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All statuses</option>
          {['draft', 'scheduled', 'in_progress', 'pending_qc', 'completed', 'cancelled', 'reversed'].map((s) => (
            <option key={s} value={s}>{statusLabel(s)}</option>
          ))}
        </select>
      </div>

      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Production Batch</button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading batches..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="trending" title="No production batches" text="Batches execute a recipe version and post stock through the ledger." />
      ) : (
        <ul className="row-list">
          {filtered.map((b) => (
            <li key={b.id}>
              <button className="row" onClick={() => navigate('/production', b.id)}>
                <div className="row-main">
                  <strong>{b.batch_number}</strong>
                  <span>
                    {b.recipes?.recipe_name} v{b.recipe_versions?.version_number} · {b.factories?.name} · {b.batch_date}
                  </span>
                </div>
                <Badge text={b.status} tone={BATCH_STATUS_TONE[b.status]} />
                <Icon name="chevron" size={16} className="row-chevron" />
              </button>
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreateBatchModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async (batch) => { setCreateOpen(false); navigate('/production', batch.id); }}
        />
      ) : null}
    </div>
  );
}

function CreateBatchModal({
  factoryIds,
  onClose,
  onSaved,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: (batch: ProductionBatchRow) => Promise<void>;
}) {
  const { factories } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const [recipes, setRecipes] = useState<RecipeRow[]>([]);
  const [recipeId, setRecipeId] = useState('');
  const [versions, setVersions] = useState<RecipeVersion[]>([]);
  const [versionId, setVersionId] = useState('');
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [warehouses, setWarehouses] = useState<Awaited<ReturnType<typeof fetchWarehouses>>>([]);
  const [warehouseId, setWarehouseId] = useState('');
  const [locations, setLocations] = useState<Awaited<ReturnType<typeof fetchWarehouseLocations>>>([]);
  const [locationId, setLocationId] = useState('');
  const [plans, setPlans] = useState<ProductionPlanRow[]>([]);
  const [planId, setPlanId] = useState('');
  const [date, setDate] = useState(todayIso());
  const [plannedQty, setPlannedQty] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchRecipes({ factoryIds, status: 'active' }).then(setRecipes).catch(() => setRecipes([]));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    setVersionId('');
    if (!recipeId) { setVersions([]); return; }
    void fetchRecipeVersions(recipeId).then((vs) => setVersions(vs.filter((v) => v.status === 'active')));
  }, [recipeId]);

  useEffect(() => {
    setWarehouseId('');
    setLocationId('');
    setPlanId('');
    if (!factoryId) { setWarehouses([]); setPlans([]); return; }
    void fetchWarehouses(factoryId).then(setWarehouses).catch(() => setWarehouses([]));
    void fetchPlans({ factoryIds: [factoryId], status: 'approved' }).then(setPlans).catch(() => setPlans([]));
  }, [factoryId]);

  useEffect(() => {
    setLocationId('');
    if (!warehouseId) { setLocations([]); return; }
    void fetchWarehouseLocations(warehouseId).then(setLocations).catch(() => setLocations([]));
  }, [warehouseId]);

  const selectedVersion = versions.find((v) => v.id === versionId);

  async function save() {
    setFormError(null);
    if (!factoryId) { setFormError('Select a factory.'); return; }
    if (!recipeId || !versionId) { setFormError('Select a recipe and its active version.'); return; }
    if (!warehouseId || !locationId) { setFormError('Select the output warehouse and location.'); return; }
    if ((Number(plannedQty) || 0) <= 0) { setFormError('Planned quantity must be greater than zero.'); return; }
    setSaving(true);
    try {
      const batch = await createBatch({
        production_plan_id: planId || null,
        factory_id: factoryId,
        warehouse_id: warehouseId,
        location_id: locationId,
        recipe_id: recipeId,
        recipe_version_id: versionId,
        planned_quantity: Number(plannedQty),
        unit_id: selectedVersion!.yield_unit_id,
        batch_date: date,
        notes: notes.trim() || null,
      });
      const row = await fetchBatch(batch.id);
      await onSaved((row as ProductionBatchRow) ?? (batch as unknown as ProductionBatchRow));
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the batch.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="New Production Batch" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Factory *">
          <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)} disabled={scopeFactories.length === 1}>
            <option value="">— Select factory —</option>
            {scopeFactories.map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
          </select>
        </Field>
        <Field label="Recipe *">
          <select value={recipeId} onChange={(e) => setRecipeId(e.target.value)}>
            <option value="">— Select recipe —</option>
            {recipes.filter((r) => !factoryId || r.factory_id === factoryId).map((r) => (
              <option key={r.id} value={r.id}>{r.recipe_name} ({r.recipe_number})</option>
            ))}
          </select>
        </Field>
        <Field label="Recipe Version *">
          <select value={versionId} onChange={(e) => setVersionId(e.target.value)} disabled={!recipeId}>
            <option value="">— Select active version —</option>
            {versions.map((v) => <option key={v.id} value={v.id}>v{v.version_number} — yield {v.yield_quantity}</option>)}
          </select>
        </Field>
        <Field label="From Plan (optional)">
          <select value={planId} onChange={(e) => setPlanId(e.target.value)} disabled={!factoryId}>
            <option value="">— No plan —</option>
            {plans.filter((p) => p.recipe_id === recipeId).map((p) => (
              <option key={p.id} value={p.id}>{p.plan_number} — target {p.target_quantity}</option>
            ))}
          </select>
        </Field>
        <Field label="Output Warehouse *">
          <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">— Select warehouse —</option>
            {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </select>
        </Field>
        <Field label="Output Location *">
          <select value={locationId} onChange={(e) => setLocationId(e.target.value)} disabled={!warehouseId}>
            <option value="">— Select location —</option>
            {locations.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
          </select>
        </Field>
        <Field label="Batch Date *">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="Planned Quantity *" hint={selectedVersion ? `Yield per batch: ${selectedVersion.yield_quantity}` : undefined}>
          <input type="number" min="0" step="0.0001" value={plannedQty} onChange={(e) => setPlannedQty(e.target.value)} />
        </Field>
      </div>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Batch'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Batch detail — workflow, consumption, output, QC, waste, variance
// ============================================================

type ConsumpRow = Awaited<ReturnType<typeof fetchBatchConsumptions>>[number];

export function ProductionBatchDetailScreen({ batchId }: { batchId: string }) {
  const { hasPermission, navigate, toast, scope, factories } = useApp();
  const canManage = hasPermission('production.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [batch, setBatch] = useState<ProductionBatchRow | null>(null);
  const [ingredients, setIngredients] = useState<RecipeIngredient[]>([]);
  const [consumptions, setConsumptions] = useState<ConsumpRow[]>([]);
  const [qcChecks, setQcChecks] = useState<ProductionQcCheck[]>([]);
  const [waste, setWaste] = useState<Awaited<ReturnType<typeof fetchBatchWaste>>>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [consumeOpen, setConsumeOpen] = useState(false);
  const [outputOpen, setOutputOpen] = useState(false);
  const [qcOpen, setQcOpen] = useState(false);
  const [wasteOpen, setWasteOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const b = await fetchBatch(batchId);
      if (!b) { setError('Batch not found.'); return; }
      const [ings, cons, qc, w] = await Promise.all([
        fetchVersionIngredients(b.recipe_version_id),
        fetchBatchConsumptions(batchId),
        fetchBatchQcChecks(batchId),
        fetchBatchWaste(batchId),
      ]);
      setBatch(b);
      setIngredients(ings);
      setConsumptions(cons);
      setQcChecks(qc);
      setWaste(w);
    } catch (err) {
      setError(toAppError(err, 'Could not load the batch.').friendly);
    } finally {
      setLoading(false);
    }
  }, [batchId]);

  useEffect(() => { void load(); }, [load]);

  if (loading) return <Spinner label="Loading batch..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!batch) return null;

  const yieldQty = batch.recipe_versions?.yield_quantity ?? 1;
  const outputFactor = (batch.actual_quantity || 0) / (yieldQty || 1);
  const actualQtyByItem: Record<string, number> = {};
  for (const c of consumptions) actualQtyByItem[c.item_id] = (actualQtyByItem[c.item_id] ?? 0) + c.quantity;
  const variance = ingredients.map((ing) => {
    const expected = ing.quantity * outputFactor;
    const actual = actualQtyByItem[ing.item_id] ?? 0;
    const diff = actual - expected;
    return {
      name: ing.items?.name ?? '',
      expected,
      actual,
      diff,
      pct: expected > 0 ? Math.round((diff / expected) * 10000) / 100 : 0,
    };
  });
  const totalMaterialCost = consumptions.reduce((s, c) => s + c.quantity * c.unit_cost, 0);
  const unitCost = batch.actual_quantity > 0 ? totalMaterialCost / batch.actual_quantity : 0;
  const isDraft = batch.status === 'draft';

  async function runAction(fn: () => Promise<unknown>, successMsg: string) {
    try {
      await fn();
      toast('success', successMsg);
      await load();
    } catch (err) {
      toast('error', toAppError(err, 'Action failed.').friendly);
    }
  }

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{batch.batch_number}</span>
          <Badge text={batch.status} tone={BATCH_STATUS_TONE[batch.status]} />
        </div>
        <h2>{batch.recipes?.recipe_name} v{batch.recipe_versions?.version_number}</h2>
        <p className="factory-hero-meta">
          {batch.factories?.name} · {batch.warehouses?.name} / {batch.warehouse_locations?.name} · {batch.batch_date}
          {batch.production_plans ? ` · Plan ${batch.production_plans.plan_number}` : ''}
        </p>
        <p className="factory-hero-meta">
          Planned {batch.planned_quantity} · Actual output {batch.actual_quantity} {batch.units_of_measure?.code}
        </p>
        <p className="factory-hero-meta">
          Material cost {formatMoney(totalMaterialCost)}
          {batch.actual_quantity > 0 ? ` · Unit cost ${formatMoney(unitCost)} (material-based)` : ''}
        </p>

        {canManage ? (
          <div className="btn-row">
            {isDraft ? (
              <>
                <button className="btn btn-primary" onClick={() => void runAction(() => scheduleBatch(batch.id), 'Batch scheduled.')}>Schedule</button>
                <button className="btn btn-danger" onClick={() => void runAction(() => cancelBatch(batch.id), 'Batch cancelled.')}>Cancel</button>
              </>
            ) : null}
            {batch.status === 'scheduled' ? (
              <>
                <button className="btn btn-primary" onClick={() => void runAction(() => startBatch(batch.id), 'Batch started.')}>Start Production</button>
                <button className="btn btn-danger" onClick={() => void runAction(() => cancelBatch(batch.id), 'Batch cancelled.')}>Cancel</button>
              </>
            ) : null}
            {batch.status === 'in_progress' ? (
              <>
                <button className="btn btn-primary" onClick={() => setConsumeOpen(true)}>Consume Materials</button>
                <button className="btn" onClick={() => setOutputOpen(true)}>Post Output</button>
                <button className="btn" onClick={() => setWasteOpen(true)}>Record Waste</button>
                <button className="btn" onClick={() => void runAction(() => submitBatchQc(batch.id), 'Batch submitted for QC.')}>Submit for QC</button>
              </>
            ) : null}
            {batch.status === 'pending_qc' ? (
              <>
                <button className="btn" onClick={() => setQcOpen(true)}>Record QC Check</button>
                <button className="btn btn-primary" onClick={() => void runAction(() => completeBatch(batch.id), 'Batch completed.')}>Complete Batch</button>
                <button className="btn" onClick={() => setWasteOpen(true)}>Record Waste</button>
              </>
            ) : null}
            {batch.status === 'completed' ? (
              <>
                <button className="btn btn-danger" onClick={() => void runAction(() => reverseBatch(batch.id), 'Batch reversed — stock restored.')}>Reverse Batch</button>
                <button className="btn" onClick={() => setWasteOpen(true)}>Record Waste</button>
              </>
            ) : null}
          </div>
        ) : null}
      </Card>

      <Card title="Material Requirement & Variance">
        <ul className="row-list">
          {variance.map((v) => (
            <li key={v.name} className="warehouse-row">
              <div className="row-main">
                <strong>{v.name}</strong>
                <span>
                  Expected {Math.round(v.expected * 10000) / 10000} · Actual {Math.round(v.actual * 10000) / 10000} · Diff {v.diff > 0 ? '+' : ''}{Math.round(v.diff * 10000) / 10000}
                </span>
              </div>
              {Math.abs(v.pct) > 10 ? (
                <Badge text={`${v.pct > 0 ? '+' : ''}${v.pct}%`} tone="danger" />
              ) : Math.abs(v.pct) > 2 ? (
                <Badge text={`${v.pct > 0 ? '+' : ''}${v.pct}%`} tone="warn" />
              ) : (
                <Badge text={`${v.pct > 0 ? '+' : ''}${v.pct}%`} tone="success" />
              )}
            </li>
          ))}
        </ul>
        <p className="card-note">
          Expected = recipe quantity × actual output / yield. Variance is calculated from immutable
          recipe and consumption data and cannot be edited.
        </p>
      </Card>

      <Card title="Material Consumption">
        {consumptions.length === 0 ? (
          <p className="card-note">No materials consumed yet.</p>
        ) : (
          <ul className="row-list">
            {consumptions.map((c) => (
              <li key={c.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{c.items?.name}</strong>
                  <span>
                    {c.quantity} {c.items?.units_of_measure?.code} @ {formatMoney(c.unit_cost)} · {c.warehouses?.name} / {c.warehouse_locations?.name}
                    {c.lot_number ? ` · Lot ${c.lot_number}` : ''}
                  </span>
                </div>
                <strong>{formatMoney(c.quantity * c.unit_cost)}</strong>
              </li>
            ))}
          </ul>
        )}
        <p className="card-note">Consumption posts 'production_consumption' movements through the authoritative inventory ledger.</p>
      </Card>

      <Card title="Quality Checks">
        {qcChecks.length === 0 ? (
          <p className="card-note">No QC checks recorded.</p>
        ) : (
          <ul className="row-list">
            {qcChecks.map((q) => (
              <li key={q.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{statusLabel(q.check_type)}</strong>
                  <span>
                    Checked {q.quantity_checked} · Failed {q.failed_quantity}
                    {q.remarks ? ` · ${q.remarks}` : ''}
                  </span>
                </div>
                <Badge
                  text={q.result}
                  tone={q.result === 'passed' ? 'success' : q.result === 'failed' ? 'danger' : q.result === 'conditional' ? 'warn' : 'muted'}
                />
              </li>
            ))}
          </ul>
        )}
        <p className="card-note">A failed latest QC check blocks completion. Batch completion requires at least one passed check.</p>
      </Card>

      <Card title="Waste">
        {waste.length === 0 ? (
          <p className="card-note">No waste recorded for this batch.</p>
        ) : (
          <ul className="row-list">
            {waste.map((w) => (
              <li key={w.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{w.waste_number}</strong>
                  <span>{w.items?.name} · {w.quantity} · {w.reason}</span>
                </div>
                <Badge text={w.status} tone={w.status === 'posted' ? 'success' : 'muted'} />
                {canManage && w.status === 'draft' ? (
                  <button className="btn btn-sm" onClick={() => void runAction(() => postProductionWaste(w.id), `${w.waste_number} posted — stock reduced.`)}>Post</button>
                ) : null}
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card title="Navigation">
        <div className="btn-row">
          <button className="btn" onClick={() => navigate('/recipes', batch.recipe_id)}>Open Recipe</button>
          <button className="btn" onClick={() => navigate('/production')}>Back to Batches</button>
        </div>
      </Card>

      {consumeOpen ? (
        <ConsumeModal
          batch={batch}
          ingredients={ingredients}
          onClose={() => setConsumeOpen(false)}
          onSaved={async () => {
            setConsumeOpen(false);
            toast('success', 'Material consumption posted — stock reduced.');
            await load();
          }}
        />
      ) : null}
      {outputOpen ? (
        <OutputModal
          batch={batch}
          onClose={() => setOutputOpen(false)}
          onSaved={async () => {
            setOutputOpen(false);
            toast('success', 'Production output posted — finished goods increased.');
            await load();
          }}
        />
      ) : null}
      {qcOpen ? (
        <QcModal
          batch={batch}
          onClose={() => setQcOpen(false)}
          onSaved={async () => {
            setQcOpen(false);
            toast('success', 'QC check recorded.');
            await logAudit({ action: 'qc', module: 'production_batch', record_id: batch.batch_number });
            await load();
          }}
        />
      ) : null}
      {wasteOpen ? (
        <WasteModal
          batch={batch}
          factoryIds={factoryIds}
          onClose={() => setWasteOpen(false)}
          onSaved={async () => {
            setWasteOpen(false);
            toast('info', 'Waste saved as draft — post it to reduce stock.');
            await load();
          }}
        />
      ) : null}
    </div>
  );
}

function ConsumeModal({
  batch,
  ingredients,
  onClose,
  onSaved,
}: {
  batch: ProductionBatchRow;
  ingredients: RecipeIngredient[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const [warehouses, setWarehouses] = useState<Awaited<ReturnType<typeof fetchWarehouses>>>([]);
  const [locations, setLocations] = useState<Awaited<ReturnType<typeof fetchWarehouseLocations>>>([]);
  const [warehouseId, setWarehouseId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [lines, setLines] = useState<Record<string, { qty: string; lot: string }>>({});
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    setWarehouseId('');
    setLocationId('');
    void fetchWarehouses(batch.factory_id).then(setWarehouses).catch(() => setWarehouses([]));
  }, [batch.factory_id]);

  useEffect(() => {
    setLocationId('');
    if (!warehouseId) { setLocations([]); return; }
    void fetchWarehouseLocations(warehouseId).then(setLocations).catch(() => setLocations([]));
  }, [warehouseId]);

  async function save() {
    setFormError(null);
    if (!warehouseId || !locationId) { setFormError('Select the raw material warehouse and location.'); return; }
    const postLines = ingredients
      .filter((ing) => Number(lines[ing.item_id]?.qty ?? '') > 0)
      .map((ing) => ({
        item_id: ing.item_id,
        quantity: Number(lines[ing.item_id].qty),
        warehouse_id: warehouseId,
        location_id: locationId,
        lot_number: lines[ing.item_id]?.lot?.trim() || null,
      }));
    if (postLines.length === 0) { setFormError('Enter a quantity for at least one material.'); return; }
    for (const ing of ingredients) {
      const qty = Number(lines[ing.item_id]?.qty ?? '');
      if (qty > 0 && ing.items?.requires_lot && !lines[ing.item_id]?.lot?.trim()) {
        setFormError(`A lot number is required for ${ing.items?.name}.`);
        return;
      }
    }
    setSaving(true);
    try {
      await postBatchConsumption(batch.id, postLines);
      await logAudit({ action: 'consume', module: 'production_batch', record_id: batch.batch_number, new_value: { lines: postLines.length } });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not post consumption.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Consume Materials — ${batch.batch_number}`} onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Material Warehouse *">
          <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">— Select warehouse —</option>
            {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </select>
        </Field>
        <Field label="Material Location *">
          <select value={locationId} onChange={(e) => setLocationId(e.target.value)} disabled={!warehouseId}>
            <option value="">— Select location —</option>
            {locations.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
          </select>
        </Field>
      </div>
      <div className="card-note">
        Expected quantities are pre-filled from the recipe (planned {batch.planned_quantity} / yield
        {' '}{batch.recipe_versions?.yield_quantity}). Adjust actuals and enter lot numbers for lot-tracked materials.
      </div>
      {ingredients.map((ing) => {
        const expected = (ing.quantity * batch.planned_quantity) / (batch.recipe_versions?.yield_quantity || 1);
        return (
          <div key={ing.item_id} className="filter-bar" style={{ alignItems: 'flex-end' }}>
            <Field label={ing.items?.name ?? 'Item'}>
              <input value={`Expected ${Math.round(expected * 10000) / 10000} ${ing.units_of_measure?.code}${ing.is_optional ? ' (optional)' : ''}`} disabled />
            </Field>
            <Field label="Actual Qty">
              <input
                type="number"
                min="0"
                step="0.0001"
                value={lines[ing.item_id]?.qty ?? ''}
                onChange={(e) => setLines((prev) => ({ ...prev, [ing.item_id]: { qty: e.target.value, lot: prev[ing.item_id]?.lot ?? '' } }))}
              />
            </Field>
            {ing.items?.requires_lot ? (
              <Field label="Lot Number *">
                <input
                  value={lines[ing.item_id]?.lot ?? ''}
                  onChange={(e) => setLines((prev) => ({ ...prev, [ing.item_id]: { qty: prev[ing.item_id]?.qty ?? '', lot: e.target.value } }))}
                />
              </Field>
            ) : null}
          </div>
        );
      })}
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Posting...' : 'Post Consumption'}
        </button>
      </div>
    </Modal>
  );
}

function OutputModal({
  batch,
  onClose,
  onSaved,
}: {
  batch: ProductionBatchRow;
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const [quantity, setQuantity] = useState(String(batch.planned_quantity));
  const [lotNumber, setLotNumber] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if ((Number(quantity) || 0) <= 0) { setFormError('Output quantity must be greater than zero.'); return; }
    setSaving(true);
    try {
      await postBatchOutput(batch.id, Number(quantity), lotNumber.trim() || null);
      await logAudit({ action: 'output', module: 'production_batch', record_id: batch.batch_number, new_value: { quantity: Number(quantity) } });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not post the output.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Post Output — ${batch.batch_number}`} onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <p className="modal-hint">
        Output enters inventory at the actual material consumption cost through the existing
        weighted-average mechanism.
      </p>
      <Field label={`Output Quantity (${batch.units_of_measure?.code}) *`}>
        <input type="number" min="0" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)} />
      </Field>
      <Field label="Output Lot Number" hint="Traceability reference for this batch's output">
        <input value={lotNumber} onChange={(e) => setLotNumber(e.target.value)} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Posting...' : 'Post Output'}
        </button>
      </div>
    </Modal>
  );
}

function QcModal({
  batch,
  onClose,
  onSaved,
}: {
  batch: ProductionBatchRow;
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const [checkType, setCheckType] = useState('general_quality');
  const [result, setResult] = useState('passed');
  const [qtyChecked, setQtyChecked] = useState(String(batch.actual_quantity || 0));
  const [failedQty, setFailedQty] = useState('0');
  const [remarks, setRemarks] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if ((Number(qtyChecked) || 0) < 0 || (Number(failedQty) || 0) < 0) { setFormError('Quantities cannot be negative.'); return; }
    if (Number(failedQty) > Number(qtyChecked)) { setFormError('Failed quantity cannot exceed the checked quantity.'); return; }
    setSaving(true);
    try {
      await addQcCheck({
        batch_id: batch.id,
        check_type: checkType,
        result,
        quantity_checked: Number(qtyChecked) || 0,
        failed_quantity: Number(failedQty) || 0,
        remarks: remarks.trim() || null,
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not record the QC check.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Record QC Check — ${batch.batch_number}`} onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Check Type *">
        <select value={checkType} onChange={(e) => setCheckType(e.target.value)}>
          <option value="appearance">Appearance</option>
          <option value="weight">Weight / Quantity</option>
          <option value="packaging">Packaging</option>
          <option value="general_quality">General Quality</option>
        </select>
      </Field>
      <Field label="Result *">
        <select value={result} onChange={(e) => setResult(e.target.value)}>
          <option value="passed">Passed</option>
          <option value="failed">Failed</option>
          <option value="conditional">Conditional</option>
          <option value="pending">Pending</option>
        </select>
      </Field>
      <Field label="Quantity Checked">
        <input type="number" min="0" step="0.0001" value={qtyChecked} onChange={(e) => setQtyChecked(e.target.value)} />
      </Field>
      <Field label="Failed Quantity">
        <input type="number" min="0" step="0.0001" value={failedQty} onChange={(e) => setFailedQty(e.target.value)} />
      </Field>
      <Field label="Remarks">
        <textarea value={remarks} onChange={(e) => setRemarks(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Record Check'}
        </button>
      </div>
    </Modal>
  );
}

function WasteModal({
  batch,
  factoryIds,
  onClose,
  onSaved,
}: {
  batch: ProductionBatchRow;
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { factories } = useApp();
  const [items, setItems] = useState<Awaited<ReturnType<typeof fetchItems>>['rows']>([]);
  const [warehouses, setWarehouses] = useState<Awaited<ReturnType<typeof fetchWarehouses>>>([]);
  const [locations, setLocations] = useState<Awaited<ReturnType<typeof fetchWarehouseLocations>>>([]);
  const [itemId, setItemId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [lotNumber, setLotNumber] = useState('');
  const [warehouseId, setWarehouseId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchItems({ status: 'active' }).then((r) => setItems(r.rows)).catch(() => setItems([]));
    void fetchWarehouses(batch.factory_id).then(setWarehouses).catch(() => setWarehouses([]));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [batch.factory_id]);

  useEffect(() => {
    setLocationId('');
    if (!warehouseId) { setLocations([]); return; }
    void fetchWarehouseLocations(warehouseId).then(setLocations).catch(() => setLocations([]));
  }, [warehouseId]);

  const selectedItem = items.find((i) => i.id === itemId);

  async function save() {
    setFormError(null);
    if (!itemId) { setFormError('Select the wasted item.'); return; }
    if ((Number(quantity) || 0) <= 0) { setFormError('Quantity must be greater than zero.'); return; }
    if (!warehouseId || !locationId) { setFormError('Select warehouse and location.'); return; }
    if (!reason.trim()) { setFormError('A reason is required.'); return; }
    if (selectedItem?.requires_lot && !lotNumber.trim()) { setFormError('A lot-tracked item needs a lot number.'); return; }
    setSaving(true);
    try {
      await createWaste({
        batch_id: batch.id,
        item_id: itemId,
        warehouse_id: warehouseId,
        location_id: locationId,
        lot_number: lotNumber.trim() || null,
        quantity: Number(quantity),
        reason: reason.trim(),
        notes: null,
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the waste record.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Record Waste — ${batch.batch_number}`} onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Item *">
          <select value={itemId} onChange={(e) => setItemId(e.target.value)}>
            <option value="">— Select item —</option>
            {items.map((i) => <option key={i.id} value={i.id}>{i.name} ({i.item_code})</option>)}
          </select>
        </Field>
        <Field label="Quantity *">
          <input type="number" min="0" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)} />
        </Field>
        <Field label="Warehouse *">
          <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">— Select warehouse —</option>
            {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
          </select>
        </Field>
        <Field label="Location *">
          <select value={locationId} onChange={(e) => setLocationId(e.target.value)} disabled={!warehouseId}>
            <option value="">— Select location —</option>
            {locations.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
          </select>
        </Field>
        {selectedItem?.requires_lot ? (
          <Field label="Lot Number *">
            <input value={lotNumber} onChange={(e) => setLotNumber(e.target.value)} />
          </Field>
        ) : null}
      </div>
      <Field label="Reason *" hint="Spillage, burnt, damaged, expired, production waste...">
        <textarea value={reason} onChange={(e) => setReason(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Draft Waste'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Production waste list
// ============================================================

export function ProductionWasteScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('production.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<Awaited<ReturnType<typeof fetchProductionWaste>>>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchProductionWaste({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load production waste.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      {loading && rows.length === 0 ? (
        <Spinner label="Loading waste records..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="alert" title="No production waste" text="Waste is recorded from a production batch." />
      ) : (
        <ul className="row-list">
          {rows.map((w) => (
            <li key={w.id} className="warehouse-row">
              <div className="row-main">
                <strong>{w.waste_number}</strong>
                <span>
                  {w.production_batches?.batch_number} · {w.items?.name} · {w.quantity} · {w.reason}
                </span>
              </div>
              <Badge text={w.status} tone={w.status === 'posted' ? 'success' : 'muted'} />
              {canManage && w.status === 'draft' ? (
                <button className="btn btn-sm" onClick={async () => {
                  try {
                    await postProductionWaste(w.id);
                    toast('success', `${w.waste_number} posted — stock reduced.`);
                    await load();
                  } catch (err) {
                    toast('error', toAppError(err, 'Could not post the waste.').friendly);
                  }
                }}>Post</button>
              ) : null}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

// ============================================================
// Production reports
// ============================================================

export function ProductionReportsScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [batches, setBatches] = useState<ProductionBatchRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [statusFilter, setStatusFilter] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setBatches(await fetchBatches({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load the production report.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  const filtered = batches.filter((b) => {
    if (fromDate && b.batch_date < fromDate) return false;
    if (toDate && b.batch_date > toDate) return false;
    if (statusFilter && b.status !== statusFilter) return false;
    return true;
  });

  const byProduct = new Map<string, { output: number; batches: number; cost: number }>();
  for (const b of filtered) {
    const key = b.recipes?.recipe_name ?? 'Unknown';
    const entry = byProduct.get(key) ?? { output: 0, batches: 0, cost: 0 };
    if (b.status === 'completed') {
      entry.output += b.actual_quantity;
      entry.batches += 1;
    }
    byProduct.set(key, entry);
  }

  return (
    <div className="screen">
      <div className="filter-bar">
        <input type="date" value={fromDate} onChange={(e) => setFromDate(e.target.value)} />
        <input type="date" value={toDate} onChange={(e) => setToDate(e.target.value)} />
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All statuses</option>
          {['scheduled', 'in_progress', 'pending_qc', 'completed', 'cancelled', 'reversed'].map((s) => (
            <option key={s} value={s}>{statusLabel(s)}</option>
          ))}
        </select>
      </div>

      {loading && batches.length === 0 ? (
        <Spinner label="Building production report..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : (
        <>
          <Card title="Production by Product (filtered)">
            {byProduct.size === 0 ? (
              <p className="card-note">No completed batches in the filter range.</p>
            ) : (
              <ul className="row-list">
                {[...byProduct.entries()].map(([name, e]) => (
                  <li key={name} className="warehouse-row">
                    <div className="row-main">
                      <strong>{name}</strong>
                      <span>{e.batches} completed batch{e.batches === 1 ? '' : 'es'}</span>
                    </div>
                    <strong>{e.output}</strong>
                  </li>
                ))}
              </ul>
            )}
            <p className="card-note">Figures come from real completed batches in scope. Costs are material-based.</p>
          </Card>

          <Card title="Batch History">
            {filtered.length === 0 ? (
              <p className="card-note">No batches match the filters.</p>
            ) : (
              <ul className="row-list">
                {filtered.map((b) => (
                  <li key={b.id} className="warehouse-row">
                    <div className="row-main">
                      <strong>{b.batch_number}</strong>
                      <span>
                        {b.recipes?.recipe_name} · {b.factories?.name} · {b.batch_date} · Planned {b.planned_quantity} / Actual {b.actual_quantity}
                      </span>
                    </div>
                    <Badge text={b.status} tone={BATCH_STATUS_TONE[b.status]} />
                  </li>
                ))}
              </ul>
            )}
          </Card>
        </>
      )}
    </div>
  );
}
