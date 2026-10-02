import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  createPurchaseOrder,
  createReceiptWithLines,
  fetchPurchaseOrder,
  fetchPurchaseOrderItems,
  fetchPurchaseOrders,
  fetchReceipts,
  fetchSuppliers,
  postReceipt,
  reverseReceipt,
  setPurchaseOrderStatus,
} from '../lib/purchasing';
import {
  fetchItems,
  fetchWarehouses,
  fetchWarehouseLocations,
  logAudit,
  toAppError,
} from '../lib/api';
import { Badge, Card, ConfirmDialog, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import { formatMoney } from '../constants';
import type {
  GoodsReceiptRow,
  ItemRow,
  POStatus,
  PurchaseOrderItemRow,
  PurchaseOrderRow,
  Supplier,
  Warehouse,
  WarehouseLocation,
} from '../types';

const STATUS_TONES: Record<string, 'success' | 'warn' | 'danger' | 'muted'> = {
  draft: 'muted',
  submitted: 'warn',
  approved: 'success',
  partially_received: 'warn',
  fully_received: 'success',
  cancelled: 'danger',
};

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function PurchaseOrdersScreen() {
  const { scope, factories, hasPermission, navigate } = useApp();
  const canManage = hasPermission('purchases.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );

  const [rows, setRows] = useState<PurchaseOrderRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchPurchaseOrders({ factoryIds, status: statusFilter || undefined }));
    } catch (err) {
      setError(toAppError(err, 'Could not load purchase orders.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, statusFilter]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const q = search.trim().toLowerCase();
    return !q || r.po_number.toLowerCase().includes(q) || (r.suppliers?.supplier_name ?? '').toLowerCase().includes(q);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search PO number or supplier" />
      <div className="filter-bar">
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All Statuses</option>
          <option value="draft">Draft</option>
          <option value="submitted">Submitted</option>
          <option value="approved">Approved</option>
          <option value="partially_received">Partially Received</option>
          <option value="fully_received">Fully Received</option>
          <option value="cancelled">Cancelled</option>
        </select>
      </div>

      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Purchase Order</button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading purchase orders..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="cart" title="No purchase orders found" />
      ) : (
        <ul className="row-list">
          {filtered.map((p) => (
            <li key={p.id}>
              <button className="row" onClick={() => navigate('/purchase-orders', p.id)}>
                <div className="row-main">
                  <strong>{p.po_number}</strong>
                  <span>
                    {p.suppliers?.supplier_name} · {p.factories?.name} · {p.order_date}
                  </span>
                </div>
                <Badge text={p.status.replace(/_/g, ' ')} tone={STATUS_TONES[p.status] ?? 'muted'} />
                <Icon name="chevron" size={16} className="row-chevron" />
              </button>
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreatePOModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreatePOModal({
  factoryIds,
  onClose,
  onSaved,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { toast, factories } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const [suppliers, setSuppliers] = useState<Supplier[]>([]);
  const [items, setItems] = useState<ItemRow[]>([]);
  const [supplierId, setSupplierId] = useState('');
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [orderDate, setOrderDate] = useState(todayIso());
  const [expectedDate, setExpectedDate] = useState('');
  const [notes, setNotes] = useState('');
  const [lines, setLines] = useState<{ item_id: string; quantity: string; unit_price: string }[]>([
    { item_id: '', quantity: '', unit_price: '' },
  ]);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void (async () => {
      try {
        const [s, i] = await Promise.all([fetchSuppliers(), fetchItems({ status: 'active' })]);
        setSuppliers(s);
        setItems(i.rows);
      } catch {
        setSuppliers([]);
        setItems([]);
      }
    })();
  }, []);

  function setLine(idx: number, key: 'item_id' | 'quantity' | 'unit_price', v: string) {
    setLines((prev) => prev.map((l, i) => (i === idx ? { ...l, [key]: v } : l)));
  }

  async function save() {
    setFormError(null);
    if (!supplierId) { setFormError('Select a supplier.'); return; }
    if (!factoryId) { setFormError('Select a factory.'); return; }
    const validLines = lines.filter((l) => l.item_id && Number(l.quantity) > 0);
    if (validLines.length === 0) { setFormError('Add at least one item line with a quantity.'); return; }
    for (const l of validLines) {
      if (Number(l.quantity) <= 0) { setFormError('Quantities must be greater than zero.'); return; }
      if (Number(l.unit_price) < 0) { setFormError('Unit prices cannot be negative.'); return; }
    }
    setSaving(true);
    try {
      const po = await createPurchaseOrder({
        supplier_id: supplierId,
        factory_id: factoryId,
        order_date: orderDate,
        expected_date: expectedDate || null,
        notes: notes.trim() || null,
        items: validLines.map((l) => {
          const item = items.find((i) => i.id === l.item_id)!;
          return {
            item_id: l.item_id,
            quantity: Number(l.quantity),
            unit_id: item.unit_id,
            unit_price: Number(l.unit_price) || 0,
          };
        }),
      });
      await logAudit({ action: 'create', module: 'purchase_order', record_id: po.id, new_value: { po_number: po.po_number } });
      toast('success', `Purchase order ${po.po_number} created as draft.`);
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the purchase order.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="New Purchase Order" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Supplier *">
          <select value={supplierId} onChange={(e) => setSupplierId(e.target.value)}>
            <option value="">— Select supplier —</option>
            {suppliers.filter((s) => s.status === 'active').map((s) => (
              <option key={s.id} value={s.id}>{s.supplier_name} ({s.supplier_code})</option>
            ))}
          </select>
        </Field>
        <Field label="Factory *">
          <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)} disabled={scopeFactories.length === 1}>
            <option value="">— Select factory —</option>
            {scopeFactories.map((f) => (
              <option key={f.id} value={f.id}>{f.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Order Date *">
          <input type="date" value={orderDate} onChange={(e) => setOrderDate(e.target.value)} />
        </Field>
        <Field label="Expected Delivery">
          <input type="date" value={expectedDate} min={orderDate} onChange={(e) => setExpectedDate(e.target.value)} />
        </Field>
      </div>

      <span className="field-label">Order Lines *</span>
      {lines.map((l, idx) => (
        <div key={idx} className="po-line">
          <select value={l.item_id} onChange={(e) => setLine(idx, 'item_id', e.target.value)}>
            <option value="">— Select item —</option>
            {items.map((i) => (
              <option key={i.id} value={i.id}>{i.name} ({i.item_code})</option>
            ))}
          </select>
          <input type="number" min="0" step="0.0001" placeholder="Qty" value={l.quantity} onChange={(e) => setLine(idx, 'quantity', e.target.value)} />
          <input type="number" min="0" step="0.01" placeholder="₦ / unit" value={l.unit_price} onChange={(e) => setLine(idx, 'unit_price', e.target.value)} />
          {lines.length > 1 ? (
            <button className="icon-btn" onClick={() => setLines((p) => p.filter((_, i) => i !== idx))} aria-label="Remove line">✕</button>
          ) : null}
        </div>
      ))}
      <button className="btn btn-sm" onClick={() => setLines((p) => [...p, { item_id: '', quantity: '', unit_price: '' }])}>
        Add Line
      </button>

      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Creating...' : 'Create Draft PO'}
        </button>
      </div>
    </Modal>
  );
}

export function PurchaseOrderDetailScreen({ poId }: { poId: string }) {
  const { hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('purchases.manage');

  const [po, setPo] = useState<PurchaseOrderRow | null>(null);
  const [lines, setLines] = useState<PurchaseOrderItemRow[]>([]);
  const [receipts, setReceipts] = useState<GoodsReceiptRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [receiveOpen, setReceiveOpen] = useState(false);
  const [cancelOpen, setCancelOpen] = useState(false);
  const [reversing, setReversing] = useState<GoodsReceiptRow | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const p = await fetchPurchaseOrder(poId);
      if (!p) { setError('Purchase order not found or not authorized.'); return; }
      setPo(p);
      setLines(await fetchPurchaseOrderItems(poId));
      setReceipts(await fetchReceipts({ factoryIds: [], poId }));
    } catch (err) {
      setError(toAppError(err, 'Could not load the purchase order.').friendly);
    } finally {
      setLoading(false);
    }
  }, [poId]);

  useEffect(() => { void load(); }, [load]);

  async function changeStatus(status: POStatus) {
    if (!po) return;
    try {
      await setPurchaseOrderStatus(po.id, status, { status: po.status });
      await logAudit({
        action: status === 'approved' ? 'approve' : status === 'cancelled' ? 'cancel' : 'update',
        module: 'purchase_order',
        record_id: po.id,
        previous_value: { status: po.status },
        new_value: { status },
      });
      toast('success', `Purchase order ${status.replace(/_/g, ' ')}.`);
      await load();
    } catch (err) {
      toast('error', toAppError(err, 'Could not update the purchase order.').friendly);
    }
  }

  async function submit() {
    if (!po) return;
    if (lines.length === 0) { toast('error', 'Add lines before submitting.'); return; }
    await changeStatus('submitted');
  }

  if (loading) return <Spinner label="Loading purchase order..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!po) return null;

  const total = lines.reduce((n, l) => n + l.quantity * l.unit_price, 0);

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{po.po_number}</span>
          <Badge text={po.status.replace(/_/g, ' ')} tone={STATUS_TONES[po.status] ?? 'muted'} />
        </div>
        <h2>{po.suppliers?.supplier_name}</h2>
        <p className="factory-hero-meta">
          {po.factories?.name} · Ordered {po.order_date}
          {po.expected_date ? ` · Expected ${po.expected_date}` : ''}
        </p>
        {po.approved_at ? (
          <p className="factory-hero-meta">Approved {new Date(po.approved_at).toLocaleDateString()}</p>
        ) : null}
        <div className="factory-hero-stats">
          <div><strong>{formatMoney(total)}</strong><span>Order value</span></div>
          <div><strong>{lines.length}</strong><span>Lines</span></div>
          <div><strong>{receipts.filter((r) => r.status === 'posted').length}</strong><span>Receipts</span></div>
        </div>
        {canManage && po.status === 'draft' ? (
          <button className="btn btn-primary btn-block" onClick={submit}>Submit for Approval</button>
        ) : null}
        {canManage && po.status === 'submitted' ? (
          <button className="btn btn-primary btn-block" onClick={() => changeStatus('approved')}>Approve Purchase Order</button>
        ) : null}
        {canManage && (po.status === 'approved' || po.status === 'partially_received') ? (
          <button className="btn btn-primary btn-block" onClick={() => setReceiveOpen(true)}>Receive Goods</button>
        ) : null}
        {canManage && ['draft', 'submitted'].includes(po.status) ? (
          <button className="btn btn-danger btn-block" onClick={() => setCancelOpen(true)}>Cancel PO</button>
        ) : null}
      </Card>

      <Card title="Order Lines">
        {lines.length === 0 ? <p className="card-note">No lines.</p> : (
          <ul className="mini-list">
            {lines.map((l) => (
              <li key={l.id}>
                <div className="row-main">
                  <strong>{l.items?.name}</strong>
                  <span>
                    {l.quantity} {l.units_of_measure?.code} @ {formatMoney(l.unit_price)}
                    {' · '}Received {l.quantity_received} ({Math.round((l.quantity_received / l.quantity) * 100)}%)
                  </span>
                </div>
                <strong>{formatMoney(l.quantity * l.unit_price)}</strong>
              </li>
            ))}
          </ul>
        )}
        {po.notes ? <p className="card-note">{po.notes}</p> : null}
      </Card>

      <Card title="Goods Receipts">
        {receipts.length === 0 ? <p className="card-note">No receipts against this PO yet.</p> : (
          <ul className="row-list">
            {receipts.map((r) => (
              <li key={r.id} className="warehouse-row">
                <button className="row-main" onClick={() => navigate('/purchase-receiving', r.id)}>
                  <strong>{r.grn_number}</strong>
                  <span>{r.receipt_date} · {r.warehouses?.name}</span>
                </button>
                <Badge
                  text={r.status}
                  tone={r.status === 'posted' ? 'success' : r.status === 'reversed' ? 'danger' : 'muted'}
                />
                {canManage && r.status === 'posted' ? (
                  <button className="btn btn-sm" onClick={() => setReversing(r)}>Reverse</button>
                ) : null}
              </li>
            ))}
          </ul>
        )}
      </Card>

      <button className="btn btn-block" onClick={() => navigate('/purchase-orders')}>
        <Icon name="chevron" size={16} className="flip-h" />
        Back to Purchase Orders
      </button>

      {receiveOpen ? (
        <ReceiveModal
          po={po}
          lines={lines}
          onClose={() => setReceiveOpen(false)}
          onSaved={async () => { setReceiveOpen(false); await load(); }}
        />
      ) : null}

      <ConfirmDialog
        open={cancelOpen}
        title="Cancel Purchase Order"
        message="Cancel this purchase order? Cancelled POs cannot be modified or received."
        confirmLabel="Cancel PO"
        danger
        onConfirm={async () => { setCancelOpen(false); await changeStatus('cancelled'); }}
        onCancel={() => setCancelOpen(false)}
      />

      <ConfirmDialog
        open={Boolean(reversing)}
        title="Reverse Goods Receipt"
        message={`Reverse receipt ${reversing?.grn_number}? The inventory movements are reversed through the controlled ledger and PO quantities are restored.`}
        confirmLabel="Reverse"
        danger
        onConfirm={async () => {
          const target = reversing;
          setReversing(null);
          if (!target) return;
          try {
            const res = await reverseReceipt(target.id);
            await logAudit({ action: 'reverse', module: 'goods_receipt', record_id: target.id, new_value: res });
            toast('success', `Receipt reversed (${res.reversed_movements} movements).`);
            await load();
          } catch (err) {
            toast('error', toAppError(err, 'Could not reverse the receipt.').friendly);
          }
        }}
        onCancel={() => setReversing(null)}
      />
    </div>
  );
}

function ReceiveModal({
  po,
  lines,
  onClose,
  onSaved,
}: {
  po: PurchaseOrderRow;
  lines: PurchaseOrderItemRow[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { toast } = useApp();
  const [warehouses, setWarehouses] = useState<Warehouse[]>([]);
  const [locations, setLocations] = useState<WarehouseLocation[]>([]);
  const [warehouseId, setWarehouseId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [receiptDate, setReceiptDate] = useState(todayIso());
  const [notes, setNotes] = useState('');
  const [quantities, setQuantities] = useState<Record<string, { received: string; rejected: string; cost: string; lot: string; expiry: string }>>({});
  const [saving, setSaving] = useState(false);
  const [postAfter, setPostAfter] = useState(true);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchWarehouses(po.factory_id).then(setWarehouses).catch(() => setWarehouses([]));
  }, [po.factory_id]);

  useEffect(() => {
    setLocationId('');
    if (!warehouseId) { setLocations([]); return; }
    void fetchWarehouseLocations(warehouseId).then(setLocations).catch(() => setLocations([]));
  }, [warehouseId]);

  function lineState(id: string) {
    return quantities[id] ?? { received: '', rejected: '', cost: '', lot: '', expiry: '' };
  }

  function setLineState(id: string, patch: Partial<{ received: string; rejected: string; cost: string; lot: string; expiry: string }>) {
    setQuantities((p) => ({ ...p, [id]: { ...lineState(id), ...patch } }));
  }

  async function save() {
    setFormError(null);
    if (!warehouseId) { setFormError('Select the receiving warehouse.'); return; }
    if (!locationId) { setFormError('Select the receiving location.'); return; }
    const receiptLines = lines
      .map((l) => {
        const st = lineState(l.id);
        return {
          po_item_id: l.id,
          item_id: l.item_id,
          quantity_received: Number(st.received) || 0,
          quantity_rejected: Number(st.rejected) || 0,
          unit_cost: Number(st.cost) || 0,
          lot_number: st.lot.trim() || null,
          expiry_date: st.expiry || null,
        };
      })
      .filter((l) => l.quantity_received > 0);
    if (receiptLines.length === 0) {
      setFormError('Enter a received quantity for at least one item.');
      return;
    }
    for (const l of receiptLines) {
      if (l.quantity_received - l.quantity_rejected <= 0) {
        setFormError('Accepted quantity (received − rejected) must be greater than zero.');
        return;
      }
      const poLine = lines.find((pl) => pl.id === l.po_item_id)!;
      if (l.quantity_received + poLine.quantity_received > poLine.quantity + 0.0001) {
        setFormError(`Received quantity for ${poLine.items?.name} would exceed the ordered quantity.`);
        return;
      }
      if (poLine.items?.requires_lot && !l.lot_number) {
        setFormError(`${poLine.items?.name} requires a lot number.`);
        return;
      }
    }
    setSaving(true);
    try {
      const receipt = await createReceiptWithLines({
        po_id: po.id,
        supplier_id: po.supplier_id,
        factory_id: po.factory_id,
        warehouse_id: warehouseId,
        location_id: locationId,
        receipt_date: receiptDate,
        notes: notes.trim() || null,
        lines: receiptLines,
      });
      await logAudit({ action: 'create', module: 'goods_receipt', record_id: receipt.id, new_value: { grn: receipt.grn_number, po: po.po_number } });
      if (postAfter) {
        const res = await postReceipt(receipt.id);
        toast('success', `Receipt ${receipt.grn_number} posted — ${res.movements} stock movements.`);
      } else {
        toast('success', `Receipt ${receipt.grn_number} saved as draft.`);
      }
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not save the receipt.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title={`Receive Goods — ${po.po_number}`} onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Receiving Warehouse *">
          <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="">— Select warehouse —</option>
            {warehouses.map((w) => (
              <option key={w.id} value={w.id}>{w.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Receiving Location *">
          <select value={locationId} onChange={(e) => setLocationId(e.target.value)}>
            <option value="">— Select location —</option>
            {locations.map((l) => (
              <option key={l.id} value={l.id}>{l.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Receipt Date *">
          <input type="date" value={receiptDate} max={todayIso()} onChange={(e) => setReceiptDate(e.target.value)} />
        </Field>
      </div>

      <span className="field-label">Receipt Lines</span>
      {lines.map((l) => {
        const remaining = l.quantity - l.quantity_received;
        const st = lineState(l.id);
        return (
          <div key={l.id} className="receive-line">
            <div className="row-main">
              <strong>{l.items?.name}</strong>
              <span>
                Ordered {l.quantity} {l.units_of_measure?.code} · Received {l.quantity_received} · Remaining {remaining}
              </span>
            </div>
            <div className="po-line">
              <input type="number" min="0" step="0.0001" placeholder="Received" value={st.received} onChange={(e) => setLineState(l.id, { received: e.target.value })} />
              <input type="number" min="0" step="0.0001" placeholder="Rejected" value={st.rejected} onChange={(e) => setLineState(l.id, { rejected: e.target.value })} />
              <input type="number" min="0" step="0.01" placeholder="₦/unit" value={st.cost} onChange={(e) => setLineState(l.id, { cost: e.target.value })} />
            </div>
            {l.items?.requires_lot ? (
              <div className="po-line">
                <input placeholder="Lot number *" value={st.lot} onChange={(e) => setLineState(l.id, { lot: e.target.value })} />
                <input type="date" title="Expiry date" value={st.expiry} onChange={(e) => setLineState(l.id, { expiry: e.target.value })} />
              </div>
            ) : null}
          </div>
        );
      })}

      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <label className="check-row">
        <input type="checkbox" checked={postAfter} onChange={(e) => setPostAfter(e.target.checked)} />
        <span>Post immediately (records inventory movements and updates weighted-average cost)</span>
      </label>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : postAfter ? 'Save & Post Receipt' : 'Save Draft Receipt'}
        </button>
      </div>
    </Modal>
  );
}
