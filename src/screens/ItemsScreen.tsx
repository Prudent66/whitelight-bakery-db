import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  createItem,
  fetchCategories,
  fetchItems,
  fetchUnits,
  logAudit,
  toAppError,
  updateItem,
} from '../lib/api';
import { Badge, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner } from '../components/ui';
import { ITEM_TYPES, labelOf } from '../constants';
import type { ItemRow, ItemType, ProductCategory, UnitOfMeasure } from '../types';

export function ItemsScreen({ defaultType }: { defaultType?: ItemType }) {
  const { hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('products.manage');

  const [rows, setRows] = useState<ItemRow[]>([]);
  const [units, setUnits] = useState<UnitOfMeasure[]>([]);
  const [categories, setCategories] = useState<ProductCategory[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [typeFilter, setTypeFilter] = useState(defaultType ?? '');
  const [statusFilter, setStatusFilter] = useState('active');
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<ItemRow | null>(null);

  const load = useCallback(
    async (nextPage: number, append: boolean) => {
      setLoading(true);
      setError(null);
      try {
        const { rows: data, hasMore: more } = await fetchItems({
          search: search || undefined,
          itemType: typeFilter || undefined,
          status: statusFilter || undefined,
          page: nextPage,
        });
        setRows((prev) => (append ? [...prev, ...data] : data));
        setHasMore(more);
        setPage(nextPage);
      } catch (err) {
        setError(toAppError(err, 'Could not load items.').friendly);
      } finally {
        setLoading(false);
      }
    },
    [search, typeFilter, statusFilter],
  );

  useEffect(() => {
    void load(0, false);
  }, [load]);

  useEffect(() => {
    void (async () => {
      try {
        const [u, c] = await Promise.all([fetchUnits(), fetchCategories()]);
        setUnits(u);
        setCategories(c);
      } catch {
        // form dropdowns degrade gracefully
      }
    })();
  }, []);

  async function handleSaved() {
    setFormOpen(false);
    setEditing(null);
    await load(0, false);
  }

  async function toggleStatus(item: ItemRow) {
    try {
      await updateItem(item.id, { status: item.status === 'active' ? 'inactive' : 'active' });
      await logAudit({
        action: 'update',
        module: 'items',
        record_id: item.id,
        previous_value: { status: item.status },
        new_value: { status: item.status === 'active' ? 'inactive' : 'active' },
      });
      toast('success', `Item ${item.status === 'active' ? 'deactivated' : 'activated'}.`);
      await load(0, false);
    } catch (err) {
      toast('error', toAppError(err, 'Could not update the item.').friendly);
    }
  }

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search items by name, code or description" />

      <div className="filter-bar">
        <select value={typeFilter} onChange={(e) => setTypeFilter(e.target.value)}>
          <option value="">All Types</option>
          {ITEM_TYPES.map((t) => (
            <option key={t.value} value={t.value}>{t.label}</option>
          ))}
        </select>
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All Statuses</option>
          <option value="active">Active</option>
          <option value="inactive">Inactive</option>
        </select>
      </div>

      {canManage ? (
        <button
          className="btn btn-primary btn-block"
          onClick={() => {
            setEditing(null);
            setFormOpen(true);
          }}
        >
          Add Item
        </button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading items..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={() => load(0, false)} />
      ) : rows.length === 0 ? (
        <EmptyState icon="box" title="No items found" text="Add your first product or raw material." />
      ) : (
        <ul className="row-list">
          {rows.map((it) => (
            <li key={it.id} className="warehouse-row item-row">
              <button className="row-main item-main" onClick={() => navigate('/inventory', it.id)}>
                <strong>{it.name}</strong>
                <span>
                  {it.item_code} · {it.units_of_measure?.code ?? ''}
                  {it.product_categories ? ` · ${it.product_categories.name}` : ''}
                </span>
              </button>
              <Badge
                text={labelOf(ITEM_TYPES, it.item_type)}
                tone={it.item_type === 'finished_product' ? 'success' : 'muted'}
              />
              <Badge
                text={it.status}
                tone={it.status === 'active' ? 'success' : 'muted'}
              />
              {canManage ? (
                <div className="item-actions">
                  <button className="btn btn-sm" onClick={() => { setEditing(it); setFormOpen(true); }}>
                    Edit
                  </button>
                  <button className="btn btn-sm" onClick={() => toggleStatus(it)}>
                    {it.status === 'active' ? 'Deactivate' : 'Activate'}
                  </button>
                </div>
              ) : null}
            </li>
          ))}
        </ul>
      )}

      {hasMore && !loading ? (
        <button className="btn btn-block" onClick={() => load(page + 1, true)}>Load More</button>
      ) : null}

      {formOpen ? (
        <ItemFormModal
          open
          editing={editing}
          defaultType={defaultType}
          units={units}
          categories={categories}
          onClose={() => { setFormOpen(false); setEditing(null); }}
          onSaved={handleSaved}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

function ItemFormModal({
  open,
  editing,
  defaultType,
  units,
  categories,
  onClose,
  onSaved,
  toast,
}: {
  open: boolean;
  editing: ItemRow | null;
  defaultType?: ItemType;
  units: UnitOfMeasure[];
  categories: ProductCategory[];
  onClose: () => void;
  onSaved: () => Promise<void>;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const [name, setName] = useState(editing?.name ?? '');
  const [itemType, setItemType] = useState<string>(editing?.item_type ?? defaultType ?? 'finished_product');
  const [categoryId, setCategoryId] = useState(editing?.category_id ?? '');
  const [unitId, setUnitId] = useState(editing?.unit_id ?? '');
  const [description, setDescription] = useState(editing?.description ?? '');
  const [barcode, setBarcode] = useState(editing?.barcode ?? '');
  const [minStock, setMinStock] = useState(String(editing?.min_stock ?? 0));
  const [reorderLevel, setReorderLevel] = useState(String(editing?.reorder_level ?? 0));
  const [requiresLot, setRequiresLot] = useState(editing?.requires_lot ?? false);
  const [shelfLife, setShelfLife] = useState(editing?.shelf_life_days ? String(editing.shelf_life_days) : '');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    if (open) {
      setName(editing?.name ?? '');
      setItemType(editing?.item_type ?? defaultType ?? 'finished_product');
      setCategoryId(editing?.category_id ?? '');
      setUnitId(editing?.unit_id ?? '');
      setDescription(editing?.description ?? '');
      setBarcode(editing?.barcode ?? '');
      setMinStock(String(editing?.min_stock ?? 0));
      setReorderLevel(String(editing?.reorder_level ?? 0));
      setRequiresLot(editing?.requires_lot ?? false);
      setShelfLife(editing?.shelf_life_days ? String(editing.shelf_life_days) : '');
      setFormError(null);
    }
  }, [open, editing, defaultType]);

  async function save() {
    setFormError(null);
    if (!name.trim()) { setFormError('Item name is required.'); return; }
    if (!unitId) { setFormError('Select a unit of measure.'); return; }
    setSaving(true);
    try {
      const payload = {
        name: name.trim(),
        item_type: itemType as ItemType,
        category_id: categoryId || null,
        unit_id: unitId,
        description: description.trim() || null,
        barcode: barcode.trim() || null,
        min_stock: Number(minStock) || 0,
        reorder_level: Number(reorderLevel) || 0,
        requires_lot: requiresLot,
        shelf_life_days: shelfLife ? Number(shelfLife) : null,
      };
      if (editing) {
        await updateItem(editing.id, payload);
        await logAudit({
          action: 'update', module: 'items', record_id: editing.id,
          previous_value: { name: editing.name, status: editing.status },
          new_value: { name: payload.name },
        });
      } else {
        const created = await createItem(payload);
        await logAudit({
          action: 'create', module: 'items', record_id: created.id,
          new_value: { item_code: created.item_code, name: created.name },
        });
      }
      toast('success', editing ? 'Item updated.' : 'Item created.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not save the item.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open={open} title={editing ? `Edit ${editing.name}` : 'Add Item'} onClose={onClose} wide>
      {editing ? (
        <p className="modal-hint">Item code: {editing.item_code} (assigned automatically)</p>
      ) : null}
      {formError ? <div className="error-box">{formError}</div> : null}

      <div className="form-grid">
        <Field label="Item Name *">
          <input value={name} onChange={(e) => setName(e.target.value)} />
        </Field>
        <Field label="Item Type">
          <select value={itemType} onChange={(e) => setItemType(e.target.value)} disabled={Boolean(defaultType) && !editing}>
            {ITEM_TYPES.map((t) => (
              <option key={t.value} value={t.value}>{t.label}</option>
            ))}
          </select>
        </Field>
        <Field label="Category">
          <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
            <option value="">— Not categorized —</option>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>{c.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Unit of Measure *">
          <select value={unitId} onChange={(e) => setUnitId(e.target.value)}>
            <option value="">— Select unit —</option>
            {units.map((u) => (
              <option key={u.id} value={u.id}>{u.name} ({u.code})</option>
            ))}
          </select>
        </Field>
        <Field label="Minimum Stock" hint="At or below this = critical (red).">
          <input type="number" min="0" step="0.0001" value={minStock} onChange={(e) => setMinStock(e.target.value)} />
        </Field>
        <Field label="Reorder Level" hint="At or below this = low stock (warning).">
          <input type="number" min="0" step="0.0001" value={reorderLevel} onChange={(e) => setReorderLevel(e.target.value)} />
        </Field>
        <Field label="Shelf Life (days)" hint="Leave empty if the item does not expire.">
          <input type="number" min="1" value={shelfLife} onChange={(e) => setShelfLife(e.target.value)} />
        </Field>
        <Field label="Barcode">
          <input value={barcode} onChange={(e) => setBarcode(e.target.value)} />
        </Field>
      </div>

      <label className="check-row" style={{ marginBottom: 12 }}>
        <input type="checkbox" checked={requiresLot} onChange={(e) => setRequiresLot(e.target.checked)} />
        <span>This item is tracked by lot/batch number</span>
      </label>

      <Field label="Description">
        <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={2} />
      </Field>

      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : editing ? 'Save Changes' : 'Create Item'}
        </button>
      </div>
    </Modal>
  );
}
