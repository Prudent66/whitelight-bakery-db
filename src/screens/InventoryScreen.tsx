import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchCategories,
  fetchInventoryBalances,
  fetchInventorySummary,
  fetchWarehouses,
  fetchWarehouseLocations,
  logAudit,
  postStockMovement,
  toAppError,
} from '../lib/api';
import { Badge, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner } from '../components/ui';
import { formatMoney } from '../constants';
import type { InventoryBalanceRow, InventorySummary, ProductCategory, Warehouse, WarehouseLocation } from '../types';

export type StockStatus = 'ok' | 'low' | 'critical' | 'out';

export function stockStatusOf(row: InventoryBalanceRow): StockStatus {
  const item = row.items!;
  if (row.quantity <= 0) return 'out';
  if (row.quantity <= item.min_stock) return 'critical';
  if (item.reorder_level > item.min_stock && row.quantity <= item.reorder_level) return 'low';
  return 'ok';
}

export function expiryStatusOf(row: InventoryBalanceRow): 'expired' | 'near' | null {
  const expiry = row.inventory_lots?.expiry_date;
  if (!expiry) return null;
  const today = new Date().toISOString().slice(0, 10);
  const near = new Date(Date.now() + 30 * 86400000).toISOString().slice(0, 10);
  if (expiry < today) return 'expired';
  if (expiry <= near) return 'near';
  return null;
}

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function InventoryScreen() {
  const { scope, factories, hasPermission, navigate } = useApp();
  const canManage = hasPermission('inventory.manage');

  const factoryIds = useMemo(
    () =>
      scope.type === 'all'
        ? factories.map((f) => f.id)
        : scope.type === 'factory'
          ? [scope.factoryId]
          : scope.factoryIds,
    [scope, factories],
  );

  const [rows, setRows] = useState<InventoryBalanceRow[]>([]);
  const [summary, setSummary] = useState<InventorySummary | null>(null);
  const [warehouses, setWarehouses] = useState<Warehouse[]>([]);
  const [categories, setCategories] = useState<ProductCategory[]>([]);
  const [locations, setLocations] = useState<WarehouseLocation[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [search, setSearch] = useState('');
  const [warehouseFilter, setWarehouseFilter] = useState('');
  const [locationFilter, setLocationFilter] = useState('');
  const [categoryFilter, setCategoryFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [expiryFilter, setExpiryFilter] = useState('');
  const [lotFilter, setLotFilter] = useState('');
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [osOpen, setOsOpen] = useState(false);

  const load = useCallback(
    async (nextPage: number, append: boolean) => {
      setLoading(true);
      setError(null);
      try {
        const { rows: data, hasMore: more } = await fetchInventoryBalances({
          factoryIds,
          warehouseId: warehouseFilter || undefined,
          locationId: locationFilter || undefined,
          categoryId: categoryFilter || undefined,
          search: search || undefined,
          lotNumber: lotFilter || undefined,
          page: nextPage,
        });
        setRows((prev) => (append ? [...prev, ...data] : data));
        setHasMore(more);
        setPage(nextPage);
        setSummary(await fetchInventorySummary(factoryIds));
      } catch (err) {
        setError(toAppError(err, 'Could not load inventory.').friendly);
      } finally {
        setLoading(false);
      }
    },
    [factoryIds, warehouseFilter, locationFilter, categoryFilter, search, lotFilter],
  );

  useEffect(() => {
    void load(0, false);
  }, [load]);

  useEffect(() => {
    void (async () => {
      try {
        const [whs, cats] = await Promise.all([fetchWarehouses(), fetchCategories()]);
        setWarehouses(whs);
        setCategories(cats);
      } catch {
        // filters degrade gracefully
      }
    })();
  }, []);

  useEffect(() => {
    setLocationFilter('');
    if (!warehouseFilter) {
      setLocations([]);
      return;
    }
    void fetchWarehouseLocations(warehouseFilter)
      .then(setLocations)
      .catch(() => setLocations([]));
  }, [warehouseFilter]);

  const filtered = rows.filter((r) => {
    if (statusFilter) {
      const st = stockStatusOf(r);
      if (st !== statusFilter) return false;
    }
    if (expiryFilter) {
      const ex = expiryStatusOf(r);
      if (expiryFilter === 'expired' && ex !== 'expired') return false;
      if (expiryFilter === 'near' && ex !== 'near') return false;
      if (expiryFilter === 'none' && ex !== null) return false;
    }
    return true;
  });

  const activeFilters = [warehouseFilter, locationFilter, categoryFilter, statusFilter, expiryFilter, lotFilter, search].filter(Boolean).length;

  return (
    <div className="screen">
      {summary ? (
        <div className="summary-chips">
          <span className="chip chip-value">Value: {formatMoney(summary.totalValue)}</span>
          {summary.criticalStock.length > 0 ? (
            <span className="chip chip-absent">Critical: {summary.criticalStock.length}</span>
          ) : null}
          {summary.lowStock.length > 0 ? (
            <span className="chip chip-late">Low: {summary.lowStock.length}</span>
          ) : null}
          {summary.nearExpiry.length > 0 ? (
            <span className="chip chip-late">Near expiry: {summary.nearExpiry.length}</span>
          ) : null}
          {summary.expired.length > 0 ? (
            <span className="chip chip-absent">Expired: {summary.expired.length}</span>
          ) : null}
          {summary.criticalStock.length + summary.lowStock.length + summary.nearExpiry.length + summary.expired.length === 0 ? (
            <span className="chip chip-present">All stock levels OK</span>
          ) : null}
        </div>
      ) : null}

      <SearchInput value={search} onChange={setSearch} placeholder="Search inventory by item name or code" />

      <div className="filter-bar">
        <select value={warehouseFilter} onChange={(e) => setWarehouseFilter(e.target.value)}>
          <option value="">All Warehouses</option>
          {warehouses
            .filter((w) => factoryIds.includes(w.factory_id))
            .map((w) => (
              <option key={w.id} value={w.id}>{w.name}</option>
            ))}
        </select>
        <select value={locationFilter} onChange={(e) => setLocationFilter(e.target.value)} disabled={!warehouseFilter}>
          <option value="">All Locations</option>
          {locations.map((l) => (
            <option key={l.id} value={l.id}>{l.name}</option>
          ))}
        </select>
        <select value={categoryFilter} onChange={(e) => setCategoryFilter(e.target.value)}>
          <option value="">All Categories</option>
          {categories.map((c) => (
            <option key={c.id} value={c.id}>{c.name}</option>
          ))}
        </select>
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All Stock Statuses</option>
          <option value="ok">OK</option>
          <option value="low">Low</option>
          <option value="critical">Critical</option>
          <option value="out">Out of stock</option>
        </select>
        <select value={expiryFilter} onChange={(e) => setExpiryFilter(e.target.value)}>
          <option value="">All Expiry States</option>
          <option value="none">Has expiry</option>
          <option value="near">Near expiry</option>
          <option value="expired">Expired</option>
        </select>
        <input
          className="lot-input"
          value={lotFilter}
          onChange={(e) => setLotFilter(e.target.value)}
          placeholder="Lot number"
        />
        {activeFilters > 0 ? (
          <button
            className="btn btn-sm"
            onClick={() => {
              setWarehouseFilter(''); setLocationFilter(''); setCategoryFilter('');
              setStatusFilter(''); setExpiryFilter(''); setLotFilter(''); setSearch('');
            }}
          >
            Clear ({activeFilters})
          </button>
        ) : null}
      </div>

      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setOsOpen(true)}>
          Record Opening Stock
        </button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading inventory..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={() => load(0, false)} />
      ) : filtered.length === 0 ? (
        <EmptyState
          icon="box"
          title="No stock records found"
          text={activeFilters ? 'Try clearing filters.' : 'Record opening stock to begin tracking inventory.'}
        />
      ) : (
        <ul className="row-list">
          {filtered.map((r) => {
            const st = stockStatusOf(r);
            const ex = expiryStatusOf(r);
            return (
              <li key={r.id} className="warehouse-row inv-row">
                <button className="row-main" onClick={() => navigate('/inventory', r.item_id)}>
                  <strong>{r.items?.name}</strong>
                  <span>
                    {r.items?.item_code}
                    {r.factories && scope.type !== 'factory' ? ` · ${r.factories.name}` : ''}
                    {` · ${r.warehouses?.name} / ${r.warehouse_locations?.name}`}
                    {r.inventory_lots ? ` · Lot ${r.inventory_lots.lot_number}` : ''}
                  </span>
                  <span className="inv-value">
                    {r.quantity} {r.units_of_measure?.code} @ {formatMoney(r.avg_unit_cost)} = {formatMoney(r.quantity * r.avg_unit_cost)}
                  </span>
                </button>
                <div className="badge-col">
                  {st === 'critical' ? <Badge text="CRITICAL" tone="danger" /> : null}
                  {st === 'low' ? <Badge text="LOW" tone="warn" /> : null}
                  {st === 'out' ? <Badge text="OUT" tone="danger" /> : null}
                  {ex === 'expired' ? <Badge text="EXPIRED" tone="danger" /> : null}
                  {ex === 'near' ? <Badge text="NEAR EXPIRY" tone="warn" /> : null}
                  {st === 'ok' && !ex ? <Badge text="OK" tone="success" /> : null}
                </div>
              </li>
            );
          })}
        </ul>
      )}

      {hasMore && !loading ? (
        <button className="btn btn-block" onClick={() => load(page + 1, true)}>Load More</button>
      ) : null}

      {osOpen ? (
        <OpeningStockModal
          factoryIds={factoryIds}
          onClose={() => setOsOpen(false)}
          onSaved={() => { setOsOpen(false); void load(0, false); }}
        />
      ) : null}
    </div>
  );
}

export function OpeningStockModal({
  factoryIds,
  fixedItem,
  onClose,
  onSaved,
}: {
  factoryIds: string[];
  fixedItem?: { id: string; name: string; item_code: string; requires_lot: boolean } | null;
  onClose: () => void;
  onSaved: () => Promise<void> | void;
}) {
  const { toast, factories } = useApp();
  const [items, setItems] = useState<{ id: string; name: string; item_code: string; requires_lot: boolean }[]>([]);
  const [itemId, setItemId] = useState(fixedItem?.id ?? '');
  const [factoryId, setFactoryId] = useState(factoryIds.length === 1 ? factoryIds[0] : '');
  const [warehouses, setWarehouses] = useState<Warehouse[]>([]);
  const [warehouseId, setWarehouseId] = useState('');
  const [locations, setLocations] = useState<WarehouseLocation[]>([]);
  const [locationId, setLocationId] = useState('');
  const [lotNumber, setLotNumber] = useState('');
  const [expiryDate, setExpiryDate] = useState('');
  const [quantity, setQuantity] = useState('');
  const [unitCost, setUnitCost] = useState('');
  const [date, setDate] = useState(todayIso());
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));

  useEffect(() => {
    if (fixedItem) return;
    void (async () => {
      try {
        const { fetchItems } = await import('../lib/api');
        const { rows } = await fetchItems({ status: 'active' });
        setItems(rows);
      } catch {
        setItems([]);
      }
    })();
  }, [fixedItem]);

  useEffect(() => {
    setWarehouseId('');
    setLocationId('');
    if (!factoryId) { setWarehouses([]); return; }
    void fetchWarehouses(factoryId).then(setWarehouses).catch(() => setWarehouses([]));
  }, [factoryId]);

  useEffect(() => {
    setLocationId('');
    if (!warehouseId) { setLocations([]); return; }
    void fetchWarehouseLocations(warehouseId).then(setLocations).catch(() => setLocations([]));
  }, [warehouseId]);

  async function save() {
    setFormError(null);
    const item = fixedItem ?? items.find((i) => i.id === itemId);
    if (!item) { setFormError('Select an item.'); return; }
    if (!factoryId) { setFormError('Select a factory.'); return; }
    if (!warehouseId) { setFormError('Select a warehouse.'); return; }
    if (!locationId) { setFormError('Select a location.'); return; }
    if (!quantity || Number(quantity) <= 0) { setFormError('Quantity must be greater than zero.'); return; }
    if (unitCost === '' || Number(unitCost) < 0) { setFormError('Enter a valid unit cost.'); return; }
    if ((fixedItem?.requires_lot || item.requires_lot) && !lotNumber.trim()) {
      setFormError('This item is tracked by lot — enter a lot number.');
      return;
    }
    setSaving(true);
    try {
      await postStockMovement({
        item_id: item.id,
        factory_id: factoryId,
        warehouse_id: warehouseId,
        location_id: locationId,
        lot_number: lotNumber.trim() || null,
        expiry_date: expiryDate || null,
        movement_type: 'opening_stock',
        direction: 'in',
        quantity: Number(quantity),
        unit_cost: Number(unitCost),
        reference_type: 'opening_stock',
        movement_date: date,
        notes: notes.trim() || null,
      });
      await logAudit({
        action: 'create',
        module: 'inventory_opening_stock',
        record_id: item.id,
        new_value: { item: item.name, quantity: Number(quantity), unit_cost: Number(unitCost), date },
      });
      toast('success', 'Opening stock posted.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not post opening stock.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="Record Opening Stock" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      {fixedItem ? (
        <p className="modal-hint">Item: {fixedItem.name} ({fixedItem.item_code})</p>
      ) : (
        <Field label="Item *">
          <select value={itemId} onChange={(e) => setItemId(e.target.value)}>
            <option value="">— Select item —</option>
            {items.map((i) => (
              <option key={i.id} value={i.id}>{i.name} ({i.item_code})</option>
            ))}
          </select>
        </Field>
      )}
      <div className="form-grid">
        <Field label="Factory *">
          <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)} disabled={factoryIds.length === 1}>
            <option value="">— Select factory —</option>
            {scopeFactories.map((f) => (
              <option key={f.id} value={f.id}>{f.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Warehouse *">
          <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">— Select warehouse —</option>
            {warehouses.map((w) => (
              <option key={w.id} value={w.id}>{w.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Location *">
          <select value={locationId} onChange={(e) => setLocationId(e.target.value)}>
            <option value="">— Select location —</option>
            {locations.map((l) => (
              <option key={l.id} value={l.id}>{l.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Quantity *">
          <input type="number" min="0" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)} />
        </Field>
        <Field label="Unit Cost (₦) *">
          <input type="number" min="0" step="0.01" value={unitCost} onChange={(e) => setUnitCost(e.target.value)} />
        </Field>
        <Field label="Date *">
          <input type="date" value={date} max={todayIso()} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="Lot / Batch Number" hint="Required for lot-tracked items.">
          <input value={lotNumber} onChange={(e) => setLotNumber(e.target.value)} />
        </Field>
        <Field label="Expiry Date" hint="Leave empty for non-expiring items.">
          <input type="date" value={expiryDate} onChange={(e) => setExpiryDate(e.target.value)} />
        </Field>
      </div>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <p className="card-note">
        Opening stock posts a real inventory ledger movement and updates the weighted-average cost.
        It never overwrites an existing balance directly.
      </p>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Posting...' : 'Post Opening Stock'}
        </button>
      </div>
    </Modal>
  );
}
