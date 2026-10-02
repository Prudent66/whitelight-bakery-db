import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchItem,
  fetchItemBalances,
  fetchItemMovements,
  fetchWarehouses,
  fetchWarehouseLocations,
  logAudit,
  postStockMovement,
  postStockTransfer,
  reverseMovement,
  toAppError,
} from '../lib/api';
import { Badge, Card, ConfirmDialog, EmptyState, ErrorBox, Field, Modal, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import { MOVEMENT_TYPE_LABELS, formatMoney } from '../constants';
import { OpeningStockModal, expiryStatusOf, stockStatusOf } from './InventoryScreen';
import type {
  InventoryBalanceRow,
  InventoryMovementRow,
  ItemRow,
  Warehouse,
  WarehouseLocation,
} from '../types';

export function InventoryDetailScreen({ itemId }: { itemId: string }) {
  const { hasPermission, navigate, scope, factories, toast } = useApp();
  const canManage = hasPermission('inventory.manage');

  const factoryIds =
    scope.type === 'all'
      ? factories.map((f) => f.id)
      : scope.type === 'factory'
        ? [scope.factoryId]
        : scope.factoryIds;

  const [item, setItem] = useState<ItemRow | null>(null);
  const [balances, setBalances] = useState<InventoryBalanceRow[]>([]);
  const [movements, setMovements] = useState<InventoryMovementRow[]>([]);
  const [mPage, setMPage] = useState(0);
  const [mHasMore, setMHasMore] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [action, setAction] = useState<{
    kind: 'adjust' | 'waste' | 'transfer';
    balance: InventoryBalanceRow;
  } | null>(null);
  const [osOpen, setOsOpen] = useState(false);
  const [reverseTarget, setReverseTarget] = useState<InventoryMovementRow | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const it = await fetchItem(itemId);
      if (!it) {
        setError('Item not found.');
        return;
      }
      setItem(it);
      const bl = await fetchItemBalances(itemId);
      setBalances(bl.filter((b) => factoryIds.includes(b.factory_id)));
      const mv = await fetchItemMovements(itemId, 0);
      setMovements(mv.rows);
      setMHasMore(mv.hasMore);
      setMPage(0);
    } catch (err) {
      setError(toAppError(err, 'Could not load the item.').friendly);
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [itemId, factoryIds.join(',')]);

  useEffect(() => {
    void load();
  }, [load]);

  async function loadMoreMovements() {
    const next = mPage + 1;
    const mv = await fetchItemMovements(itemId, next);
    setMovements((prev) => [...prev, ...mv.rows]);
    setMHasMore(mv.hasMore);
    setMPage(next);
  }

  if (loading) return <Spinner label="Loading item..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!item) return null;

  const totalQty = balances.reduce((n, b) => n + b.quantity, 0);
  const totalValue = balances.reduce((n, b) => n + b.quantity * b.avg_unit_cost, 0);
  const statuses = balances.map((b) => stockStatusOf(b));
  const overall = statuses.includes('critical') || statuses.includes('out')
    ? 'critical'
    : statuses.includes('low')
      ? 'low'
      : 'ok';
  const expiryStates = balances.map((b) => expiryStatusOf(b));
  const hasExpired = expiryStates.includes('expired');
  const hasNear = expiryStates.includes('near');
  const unitCode = item.units_of_measure?.code ?? '';

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{item.item_code}</span>
          <Badge text={item.status} tone={item.status === 'active' ? 'success' : 'muted'} />
        </div>
        <h2>{item.name}</h2>
        <p className="factory-hero-meta">
          {item.product_categories?.name ?? 'Uncategorized'} · {item.units_of_measure?.name} ({unitCode})
          {item.requires_lot ? ' · Lot-tracked' : ''}
        </p>
        <div className="factory-hero-stats">
          <div>
            <strong>{totalQty}</strong>
            <span>Total in scope ({unitCode})</span>
          </div>
          <div>
            <strong>{formatMoney(totalValue)}</strong>
            <span>Inventory value</span>
          </div>
          <div>
            <strong>{balances.length}</strong>
            <span>Stock records</span>
          </div>
        </div>
        <div className="summary-chips">
          {overall === 'critical' ? <span className="chip chip-absent">Critical stock level</span> : null}
          {overall === 'low' ? <span className="chip chip-late">Low stock — reorder</span> : null}
          {overall === 'ok' ? <span className="chip chip-present">Stock OK</span> : null}
          {hasExpired ? <span className="chip chip-absent">Expired lot on hand</span> : null}
          {hasNear ? <span className="chip chip-late">Near expiry</span> : null}
        </div>
        <p className="card-note">
          Min stock {item.min_stock} · Reorder level {item.reorder_level}
          {item.shelf_life_days ? ` · Shelf life ${item.shelf_life_days} days` : ''}
        </p>
        {canManage ? (
          <button className="btn btn-primary btn-block" onClick={() => setOsOpen(true)}>
            Record Opening Stock
          </button>
        ) : null}
      </Card>

      <Card title="Stock by Location">
        {balances.length === 0 ? (
          <EmptyState icon="box" title="No stock in your scope" text="Post opening stock to begin tracking." />
        ) : (
          <ul className="row-list">
            {balances.map((b) => (
              <li key={b.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{b.warehouses?.name} / {b.warehouse_locations?.name}</strong>
                  <span>
                    {b.factories?.name}
                    {b.inventory_lots ? ` · Lot ${b.inventory_lots.lot_number}` : ''}
                    {b.inventory_lots?.expiry_date ? ` · Exp ${b.inventory_lots.expiry_date}` : ''}
                  </span>
                  <span className="inv-value">
                    {b.quantity} {unitCode} @ {formatMoney(b.avg_unit_cost)} = {formatMoney(b.quantity * b.avg_unit_cost)}
                  </span>
                </div>
                <div className="badge-col">
                  {stockStatusOf(b) === 'critical' ? <Badge text="CRITICAL" tone="danger" /> : null}
                  {stockStatusOf(b) === 'low' ? <Badge text="LOW" tone="warn" /> : null}
                  {stockStatusOf(b) === 'out' ? <Badge text="OUT" tone="danger" /> : null}
                  {expiryStatusOf(b) === 'expired' ? <Badge text="EXPIRED" tone="danger" /> : null}
                  {expiryStatusOf(b) === 'near' ? <Badge text="NEAR EXPIRY" tone="warn" /> : null}
                </div>
                {canManage && b.quantity > 0 ? (
                  <div className="item-actions">
                    <button className="btn btn-sm" onClick={() => setAction({ kind: 'adjust', balance: b })}>Adjust</button>
                    <button className="btn btn-sm" onClick={() => setAction({ kind: 'waste', balance: b })}>Waste</button>
                    <button className="btn btn-sm" onClick={() => setAction({ kind: 'transfer', balance: b })}>Transfer</button>
                  </div>
                ) : null}
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card title="Movement History (Ledger)">
        {movements.length === 0 ? (
          <p className="card-note">No movements recorded yet.</p>
        ) : (
          <ul className="mini-list movements-list">
            {movements.map((m) => (
              <li key={m.id} className="movement-row">
                <div className="row-main">
                  <strong>
                    {MOVEMENT_TYPE_LABELS[m.movement_type] ?? m.movement_type}
                    <span className={m.direction === 'in' ? 'dir-in' : 'dir-out'}>
                      {m.direction === 'in' ? ' ↑' : ' ↓'} {m.quantity} {unitCode}
                    </span>
                  </strong>
                  <span>
                    {m.movement_date} · {m.warehouses?.name} / {m.warehouse_locations?.name}
                    {m.inventory_lots ? ` · Lot ${m.inventory_lots.lot_number}` : ''}
                    {` · @ ${formatMoney(m.unit_cost)}`}
                    {m.reference_number ? ` · Ref ${m.reference_number}` : ''}
                    {m.profiles ? ` · by ${m.profiles.full_name}` : ''}
                  </span>
                  {m.notes ? <span className="perf-comments">{m.notes}</span> : null}
                </div>
                <div className="badge-col">
                  {m.status === 'reversed' ? <Badge text="REVERSED" tone="danger" /> : <Badge text={m.direction.toUpperCase()} tone={m.direction === 'in' ? 'success' : 'warn'} />}
                  {canManage && m.status === 'posted' ? (
                    <button className="btn btn-sm" onClick={() => setReverseTarget(m)}>Reverse</button>
                  ) : null}
                </div>
              </li>
            ))}
          </ul>
        )}
        {mHasMore ? (
          <button className="btn btn-block" onClick={loadMoreMovements}>Load More</button>
        ) : null}
      </Card>

      <button className="btn btn-block" onClick={() => navigate('/inventory')}>
        <Icon name="chevron" size={16} className="flip-h" />
        Back to Inventory
      </button>

      {osOpen ? (
        <OpeningStockModal
          factoryIds={factoryIds}
          fixedItem={{
            id: item.id, name: item.name, item_code: item.item_code, requires_lot: item.requires_lot,
          }}
          onClose={() => setOsOpen(false)}
          onSaved={() => { setOsOpen(false); void load(); }}
        />
      ) : null}

      {action?.kind === 'adjust' ? (
        <AdjustModal
          balance={action.balance}
          unitCode={unitCode}
          onClose={() => setAction(null)}
          onSaved={() => { setAction(null); void load(); }}
        />
      ) : null}
      {action?.kind === 'waste' ? (
        <WasteModal
          balance={action.balance}
          unitCode={unitCode}
          onClose={() => setAction(null)}
          onSaved={() => { setAction(null); void load(); }}
        />
      ) : null}
      {action?.kind === 'transfer' ? (
        <TransferModal
          balance={action.balance}
          factoryIds={factoryIds}
          onClose={() => setAction(null)}
          onSaved={() => { setAction(null); void load(); }}
        />
      ) : null}
      {reverseTarget ? (
        <ConfirmDialog
          open
          title="Reverse Movement"
          message={`Create a controlled reversal of ${MOVEMENT_TYPE_LABELS[reverseTarget.movement_type]} (${reverseTarget.quantity} ${unitCode})? The original stays in the ledger marked as reversed.`}
          confirmLabel="Reverse"
          danger
          onConfirm={async () => {
            const target = reverseTarget;
            setReverseTarget(null);
            try {
              await reverseMovement(target.id);
              await logAudit({
                action: 'reverse',
                module: 'inventory',
                record_id: target.id,
                previous_value: { status: 'posted', quantity: target.quantity },
                new_value: { status: 'reversed' },
              });
              toast('success', 'Movement reversed.');
              void load();
            } catch (err) {
              toast('error', toAppError(err, 'Could not reverse the movement.').friendly);
            }
          }}
          onCancel={() => setReverseTarget(null)}
        />
      ) : null}
    </div>
  );
}

function useLocationOptions(factoryId: string) {
  const [warehouses, setWarehouses] = useState<Warehouse[]>([]);
  const [locations, setLocations] = useState<WarehouseLocation[]>([]);
  useEffect(() => {
    if (!factoryId) { setWarehouses([]); setLocations([]); return; }
    void fetchWarehouses(factoryId).then(setWarehouses).catch(() => setWarehouses([]));
  }, [factoryId]);
  useEffect(() => {
    setLocations([]);
    if (!warehouses.length) return;
    void Promise.all(warehouses.map((w) => fetchWarehouseLocations(w.id)))
      .then((lists) => setLocations(lists.flat()))
      .catch(() => setLocations([]));
  }, [warehouses]);
  return { warehouses, locations };
}

function AdjustModal({
  balance,
  unitCode,
  onClose,
  onSaved,
}: {
  balance: InventoryBalanceRow;
  unitCode: string;
  onClose: () => void;
  onSaved: () => Promise<void> | void;
}) {
  const { toast } = useApp();
  const [direction, setDirection] = useState<'in' | 'out'>('in');
  const [qty, setQty] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (!qty || Number(qty) <= 0) { setFormError('Enter the adjustment quantity.'); return; }
    if (!notes.trim()) { setFormError('A reason is required for every adjustment.'); return; }
    if (direction === 'out' && Number(qty) > balance.quantity) {
      setFormError(`Cannot decrease by more than the available ${balance.quantity} ${unitCode}.`);
      return;
    }
    setSaving(true);
    try {
      await postStockMovement({
        item_id: balance.item_id,
        factory_id: balance.factory_id,
        warehouse_id: balance.warehouse_id,
        location_id: balance.location_id,
        lot_number: balance.inventory_lots?.lot_number ?? null,
        expiry_date: null,
        movement_type: 'adjustment',
        direction,
        quantity: Number(qty),
        unit_cost: direction === 'in' ? balance.avg_unit_cost : null,
        reference_type: 'adjustment',
        movement_date: new Date().toISOString().slice(0, 10),
        notes: notes.trim(),
      });
      await logAudit({
        action: 'update',
        module: 'inventory_adjustment',
        record_id: balance.id,
        previous_value: { quantity: balance.quantity },
        new_value: {
          quantity: direction === 'in' ? balance.quantity + Number(qty) : balance.quantity - Number(qty),
          direction, reason: notes.trim(),
        },
      });
      toast('success', 'Adjustment posted.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not post the adjustment.').friendly);
    } finally {
      setSaving(false);
    }
  }

  const newQty = direction === 'in'
    ? balance.quantity + (Number(qty) || 0)
    : balance.quantity - (Number(qty) || 0);

  return (
    <Modal open title={`Adjust Stock — ${balance.items?.name}`} onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <p className="modal-hint">
        Current: {balance.quantity} {unitCode}
        {balance.inventory_lots ? ` · Lot ${balance.inventory_lots.lot_number}` : ''}
      </p>
      <Field label="Adjustment Type">
        <select value={direction} onChange={(e) => setDirection(e.target.value as 'in' | 'out')}>
          <option value="in">Increase (count surplus)</option>
          <option value="out">Decrease (count shortage)</option>
        </select>
      </Field>
      <Field label={`Quantity (${unitCode}) *`}>
        <input type="number" min="0" step="0.0001" value={qty} onChange={(e) => setQty(e.target.value)} />
      </Field>
      <Field label="New Quantity (resulting)">
        <input value={newQty} readOnly disabled />
      </Field>
      <Field label="Reason *" hint="Physical count difference, damage, approved correction...">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Posting...' : 'Post Adjustment'}
        </button>
      </div>
    </Modal>
  );
}

function WasteModal({
  balance,
  unitCode,
  onClose,
  onSaved,
}: {
  balance: InventoryBalanceRow;
  unitCode: string;
  onClose: () => void;
  onSaved: () => Promise<void> | void;
}) {
  const { toast } = useApp();
  const [qty, setQty] = useState('');
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (!qty || Number(qty) <= 0) { setFormError('Enter the waste quantity.'); return; }
    if (Number(qty) > balance.quantity) {
      setFormError(`Cannot waste more than the available ${balance.quantity} ${unitCode}.`);
      return;
    }
    if (!reason.trim()) { setFormError('A reason is required.'); return; }
    setSaving(true);
    try {
      await postStockMovement({
        item_id: balance.item_id,
        factory_id: balance.factory_id,
        warehouse_id: balance.warehouse_id,
        location_id: balance.location_id,
        lot_number: balance.inventory_lots?.lot_number ?? null,
        expiry_date: null,
        movement_type: 'waste',
        direction: 'out',
        quantity: Number(qty),
        unit_cost: null,
        reference_type: 'waste',
        movement_date: new Date().toISOString().slice(0, 10),
        notes: reason.trim(),
      });
      await logAudit({
        action: 'create',
        module: 'inventory_waste',
        record_id: balance.id,
        new_value: { quantity: Number(qty), reason: reason.trim(), previous_quantity: balance.quantity },
      });
      toast('success', 'Waste recorded.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not record waste.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title={`Record Waste — ${balance.items?.name}`} onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <p className="modal-hint">
        Available: {balance.quantity} {unitCode} (valued at average cost {formatMoney(balance.avg_unit_cost)})
        {balance.inventory_lots ? ` · Lot ${balance.inventory_lots.lot_number}` : ''}
      </p>
      <Field label={`Waste Quantity (${unitCode}) *`}>
        <input type="number" min="0" step="0.0001" value={qty} onChange={(e) => setQty(e.target.value)} />
      </Field>
      <Field label="Reason *" hint="Damaged, expired, spillage, production waste...">
        <textarea value={reason} onChange={(e) => setReason(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-danger" onClick={save} disabled={saving}>
          {saving ? 'Posting...' : 'Record Waste'}
        </button>
      </div>
    </Modal>
  );
}

function TransferModal({
  balance,
  factoryIds,
  onClose,
  onSaved,
}: {
  balance: InventoryBalanceRow;
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void> | void;
}) {
  const { toast, factories } = useApp();
  const [toFactoryId, setToFactoryId] = useState(balance.factory_id);
  const [toWarehouseId, setToWarehouseId] = useState('');
  const [toLocationId, setToLocationId] = useState('');
  const [qty, setQty] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const { warehouses, locations } = useLocationOptions(toFactoryId);

  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));

  useEffect(() => {
    setToWarehouseId('');
    setToLocationId('');
  }, [toFactoryId]);

  async function save() {
    setFormError(null);
    if (!toFactoryId) { setFormError('Select the destination factory.'); return; }
    if (!toWarehouseId) { setFormError('Select the destination warehouse.'); return; }
    if (!toLocationId) { setFormError('Select the destination location.'); return; }
    if (toFactoryId === balance.factory_id && toWarehouseId === balance.warehouse_id && toLocationId === balance.location_id) {
      setFormError('Destination must differ from the source.');
      return;
    }
    if (!qty || Number(qty) <= 0) { setFormError('Enter the transfer quantity.'); return; }
    if (Number(qty) > balance.quantity) {
      setFormError(`Cannot transfer more than the available ${balance.quantity}.`);
      return;
    }
    setSaving(true);
    try {
      await postStockTransfer({
        item_id: balance.item_id,
        from_factory_id: balance.factory_id,
        from_warehouse_id: balance.warehouse_id,
        from_location_id: balance.location_id,
        to_factory_id: toFactoryId,
        to_warehouse_id: toWarehouseId,
        to_location_id: toLocationId,
        lot_number: balance.inventory_lots?.lot_number ?? null,
        quantity: Number(qty),
        notes: notes.trim() || null,
      });
      await logAudit({
        action: 'create',
        module: 'inventory_transfer',
        record_id: balance.id,
        new_value: { quantity: Number(qty), to_factory: toFactoryId },
      });
      toast('success', 'Transfer posted — out and in movements recorded.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not post the transfer.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title={`Transfer — ${balance.items?.name}`} onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <p className="modal-hint">
        From: {balance.factories?.name} / {balance.warehouses?.name} / {balance.warehouse_locations?.name}
        {' · '}Available: {balance.quantity}
        {balance.inventory_lots ? ` · Lot ${balance.inventory_lots.lot_number} transfers with the stock` : ''}
      </p>
      <div className="form-grid">
        <Field label="Destination Factory *">
          <select value={toFactoryId} onChange={(e) => setToFactoryId(e.target.value)}>
            {scopeFactories.map((f) => (
              <option key={f.id} value={f.id}>{f.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Destination Warehouse *">
          <select value={toWarehouseId} onChange={(e) => setToWarehouseId(e.target.value)}>
            <option value="">— Select warehouse —</option>
            {warehouses.map((w) => (
              <option key={w.id} value={w.id}>{w.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Destination Location *">
          <select value={toLocationId} onChange={(e) => setToLocationId(e.target.value)}>
            <option value="">— Select location —</option>
            {locations
              .filter((l) => l.warehouse_id === toWarehouseId)
              .map((l) => (
                <option key={l.id} value={l.id}>{l.name}</option>
              ))}
          </select>
        </Field>
        <Field label="Quantity *">
          <input type="number" min="0" step="0.0001" value={qty} onChange={(e) => setQty(e.target.value)} />
        </Field>
      </div>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Posting...' : 'Post Transfer'}
        </button>
      </div>
    </Modal>
  );
}
