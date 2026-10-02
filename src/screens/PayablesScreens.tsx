import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  createInvoice,
  createReturn,
  fetchInvoices,
  fetchPayments,
  fetchReceipt,
  fetchReceiptLines,
  fetchReceipts,
  fetchReturns,
  fetchSuppliers,
  postPayment,
  postReturn,
} from '../lib/purchasing';
import { fetchItems, fetchWarehouses, fetchWarehouseLocations, logAudit, toAppError } from '../lib/api';
import { Badge, Card, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import { formatMoney } from '../constants';
import type { GoodsReceiptLineRow, GoodsReceiptRow, PurchaseReturnRow, Supplier, SupplierInvoiceRow, SupplierPaymentRow, Warehouse, WarehouseLocation } from '../types';

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

// ---------- Goods Receipts list ----------

export function ReceiptsScreen() {
  const { scope, factories, navigate } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<GoodsReceiptRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchReceipts({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load receipts.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const q = search.trim().toLowerCase();
    return !q || r.grn_number.toLowerCase().includes(q) || (r.suppliers?.supplier_name ?? '').toLowerCase().includes(q);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search receipt number or supplier" />
      {loading && rows.length === 0 ? (
        <Spinner label="Loading receipts..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="cart" title="No goods receipts" text="Receipts are created from approved purchase orders." />
      ) : (
        <ul className="row-list">
          {filtered.map((r) => (
            <li key={r.id}>
              <button className="row" onClick={() => navigate('/purchase-receiving', r.id)}>
                <div className="row-main">
                  <strong>{r.grn_number}</strong>
                  <span>
                    {r.suppliers?.supplier_name} · {r.factories?.name} · {r.receipt_date}
                  </span>
                </div>
                <Badge text={r.status} tone={r.status === 'posted' ? 'success' : r.status === 'reversed' ? 'danger' : 'muted'} />
                <Icon name="chevron" size={16} className="row-chevron" />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

export function ReceiptDetailScreen({ receiptId }: { receiptId: string }) {
  const { navigate } = useApp();
  const [receipt, setReceipt] = useState<GoodsReceiptRow | null>(null);
  const [lines, setLines] = useState<GoodsReceiptLineRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void (async () => {
      try {
        const r = await fetchReceipt(receiptId);
        if (!r) { setError('Receipt not found.'); return; }
        setReceipt(r);
        setLines(await fetchReceiptLines(receiptId));
      } catch (err) {
        setError(toAppError(err, 'Could not load the receipt.').friendly);
      } finally {
        setLoading(false);
      }
    })();
  }, [receiptId]);

  if (loading) return <Spinner label="Loading receipt..." />;
  if (error) return <ErrorBox text={error} onRetry={() => window.location.reload()} />;
  if (!receipt) return null;

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{receipt.grn_number}</span>
          <Badge text={receipt.status} tone={receipt.status === 'posted' ? 'success' : receipt.status === 'reversed' ? 'danger' : 'muted'} />
        </div>
        <h2>{receipt.suppliers?.supplier_name}</h2>
        <p className="factory-hero-meta">
          PO {receipt.purchase_orders?.po_number} · {receipt.factories?.name}
        </p>
        <p className="factory-hero-meta">
          {receipt.warehouses?.name} / {receipt.warehouse_locations?.name} · {receipt.receipt_date}
          {receipt.posted_at ? ` · Posted ${new Date(receipt.posted_at).toLocaleString()}` : ''}
        </p>
      </Card>

      <Card title="Receipt Lines">
        <ul className="mini-list">
          {lines.map((l) => (
            <li key={l.id}>
              <div className="row-main">
                <strong>{l.items?.name}</strong>
                <span>
                  Received {l.quantity_received} · Rejected {l.quantity_rejected} · Accepted {l.accepted_quantity}
                  {' · @ '}{formatMoney(l.unit_cost)}
                  {l.lot_number ? ` · Lot ${l.lot_number}` : ''}
                  {l.expiry_date ? ` · Exp ${l.expiry_date}` : ''}
                </span>
              </div>
              <strong>{formatMoney(l.accepted_quantity * l.unit_cost)}</strong>
            </li>
          ))}
        </ul>
      </Card>

      <button className="btn btn-block" onClick={() => navigate('/purchase-receiving')}>
        <Icon name="chevron" size={16} className="flip-h" />
        Back to Receipts
      </button>
    </div>
  );
}

// ---------- Supplier Invoices ----------

export function InvoicesScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('purchases.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );

  const [rows, setRows] = useState<SupplierInvoiceRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [statusFilter, setStatusFilter] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [payFor, setPayFor] = useState<SupplierInvoiceRow | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchInvoices({ factoryIds, status: statusFilter || undefined }));
    } catch (err) {
      setError(toAppError(err, 'Could not load invoices.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, statusFilter]);

  useEffect(() => { void load(); }, [load]);

  const today = todayIso();

  return (
    <div className="screen">
      <div className="filter-bar">
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All Statuses</option>
          <option value="unpaid">Unpaid</option>
          <option value="partially_paid">Partially Paid</option>
          <option value="paid">Paid</option>
          <option value="cancelled">Cancelled</option>
        </select>
      </div>

      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>Record Supplier Invoice</button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading invoices..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="file" title="No supplier invoices" />
      ) : (
        <ul className="row-list">
          {rows.map((i) => {
            const out = i.total_amount - i.paid_amount;
            const overdue = out > 0 && i.due_date && i.due_date < today && i.status !== 'cancelled';
            return (
              <li key={i.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{i.invoice_number}</strong>
                  <span>
                    {i.suppliers?.supplier_name} · {i.invoice_date}
                    {i.due_date ? ` · Due ${i.due_date}` : ''}
                    {i.purchase_orders ? ` · PO ${i.purchase_orders.po_number}` : ''}
                  </span>
                  <span className={out > 0 ? 'inv-value danger-text' : 'inv-value'}>
                    Total {formatMoney(i.total_amount)} · Outstanding {formatMoney(out)}
                  </span>
                </div>
                <div className="badge-col">
                  <Badge
                    text={overdue ? 'OVERDUE' : i.status.replace(/_/g, ' ')}
                    tone={overdue || i.status === 'cancelled' ? 'danger' : i.status === 'paid' ? 'success' : 'warn'}
                  />
                  {canManage && out > 0 && i.status !== 'cancelled' ? (
                    <button className="btn btn-sm" onClick={() => setPayFor(i)}>Pay</button>
                  ) : null}
                </div>
              </li>
            );
          })}
        </ul>
      )}

      {createOpen ? (
        <CreateInvoiceModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); await load(); }}
          toast={toast}
        />
      ) : null}

      {payFor ? (
        <PayInvoiceModal
          invoice={payFor}
          onClose={() => setPayFor(null)}
          onSaved={async () => { setPayFor(null); await load(); }}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

function CreateInvoiceModal({
  factoryIds,
  onClose,
  onSaved,
  toast,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const { factories } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const [suppliers, setSuppliers] = useState<Supplier[]>([]);
  const [supplierId, setSupplierId] = useState('');
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [invoiceNumber, setInvoiceNumber] = useState('');
  const [invoiceDate, setInvoiceDate] = useState(todayIso());
  const [dueDate, setDueDate] = useState('');
  const [subtotal, setSubtotal] = useState('');
  const [otherCharges, setOtherCharges] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchSuppliers().then(setSuppliers).catch(() => setSuppliers([]));
  }, []);

  async function save() {
    setFormError(null);
    if (!supplierId) { setFormError('Select a supplier.'); return; }
    if (!factoryId) { setFormError('Select a factory.'); return; }
    if (!invoiceNumber.trim()) { setFormError('Invoice number is required.'); return; }
    if (Number(subtotal) <= 0) { setFormError('Subtotal must be greater than zero.'); return; }
    setSaving(true);
    try {
      await createInvoice({
        supplier_id: supplierId,
        factory_id: factoryId,
        po_id: null,
        invoice_number: invoiceNumber.trim(),
        invoice_date: invoiceDate,
        due_date: dueDate || null,
        subtotal: Number(subtotal),
        other_charges: Number(otherCharges) || 0,
        notes: notes.trim() || null,
      });
      toast('success', 'Invoice recorded.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the invoice.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="Record Supplier Invoice" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Supplier *">
          <select value={supplierId} onChange={(e) => setSupplierId(e.target.value)}>
            <option value="">— Select supplier —</option>
            {suppliers.map((s) => (
              <option key={s.id} value={s.id}>{s.supplier_name}</option>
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
        <Field label="Invoice Number *">
          <input value={invoiceNumber} onChange={(e) => setInvoiceNumber(e.target.value)} />
        </Field>
        <Field label="Invoice Date *">
          <input type="date" value={invoiceDate} onChange={(e) => setInvoiceDate(e.target.value)} />
        </Field>
        <Field label="Due Date">
          <input type="date" value={dueDate} min={invoiceDate} onChange={(e) => setDueDate(e.target.value)} />
        </Field>
        <Field label="Subtotal (₦) *">
          <input type="number" min="0" step="0.01" value={subtotal} onChange={(e) => setSubtotal(e.target.value)} />
        </Field>
        <Field label="Other Charges (₦)">
          <input type="number" min="0" step="0.01" value={otherCharges} onChange={(e) => setOtherCharges(e.target.value)} />
        </Field>
      </div>
      <Field label="Notes"><textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} /></Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Record Invoice'}
        </button>
      </div>
    </Modal>
  );
}

function PayInvoiceModal({
  invoice,
  onClose,
  onSaved,
  toast,
}: {
  invoice: SupplierInvoiceRow;
  onClose: () => void;
  onSaved: () => Promise<void>;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const outstanding = invoice.total_amount - invoice.paid_amount;
  const [amount, setAmount] = useState(String(outstanding));
  const [paymentDate, setPaymentDate] = useState(todayIso());
  const [method, setMethod] = useState('cash');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (Number(amount) <= 0) { setFormError('Payment amount must be greater than zero.'); return; }
    if (Number(amount) > outstanding + 0.0001) {
      setFormError(`Payment cannot exceed the outstanding ${formatMoney(outstanding)}.`);
      return;
    }
    setSaving(true);
    try {
      const payNo = await postPayment({
        invoice_id: invoice.id,
        amount: Number(amount),
        payment_date: paymentDate,
        payment_method: method,
        notes: notes.trim() || null,
      });
      await logAudit({ action: 'payment', module: 'supplier_invoice', record_id: invoice.id, new_value: { payment_number: payNo, amount: Number(amount) } });
      toast('success', `Payment ${payNo} recorded.`);
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not record the payment.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title={`Pay ${invoice.invoice_number}`} onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <p className="modal-hint">
        {invoice.suppliers?.supplier_name} · Outstanding{' '}
        <span className="danger-text">{formatMoney(outstanding)}</span>
      </p>
      <Field label="Amount (₦) *">
        <input type="number" min="0" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} />
      </Field>
      <div className="form-grid">
        <Field label="Payment Date *">
          <input type="date" value={paymentDate} max={todayIso()} onChange={(e) => setPaymentDate(e.target.value)} />
        </Field>
        <Field label="Payment Method">
          <select value={method} onChange={(e) => setMethod(e.target.value)}>
            <option value="cash">Cash</option>
            <option value="bank_transfer">Bank Transfer</option>
            <option value="cheque">Cheque</option>
            <option value="pos">POS</option>
            <option value="other">Other</option>
          </select>
        </Field>
      </div>
      <Field label="Notes"><textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} /></Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Recording...' : 'Record Payment'}
        </button>
      </div>
    </Modal>
  );
}

// ---------- Supplier Payments list ----------

export function PaymentsScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<SupplierPaymentRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void (async () => {
      try {
        setRows(await fetchPayments({ factoryIds }));
      } catch (err) {
        setError(toAppError(err, 'Could not load payments.').friendly);
      } finally {
        setLoading(false);
      }
    })();
  }, [factoryIds]);

  if (loading && rows.length === 0) return <Spinner label="Loading payments..." />;
  if (error) return <ErrorBox text={error} />;

  return (
    <div className="screen">
      {rows.length === 0 ? (
        <EmptyState icon="dollar" title="No supplier payments" />
      ) : (
        <ul className="row-list">
          {rows.map((p) => (
            <li key={p.id} className="warehouse-row">
              <div className="row-main">
                <strong>{p.payment_number}</strong>
                <span>
                  {p.suppliers?.supplier_name} · {p.supplier_invoices?.invoice_number} · {p.payment_date}
                </span>
              </div>
              <span className="inv-value">{formatMoney(p.amount)}</span>
              <Badge text={p.payment_method.replace(/_/g, ' ')} tone="muted" />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

// ---------- Purchase Returns ----------

export function ReturnsScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('purchases.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<PurchaseReturnRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchReturns({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load returns.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Purchase Return</button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading returns..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="cart" title="No purchase returns" />
      ) : (
        <ul className="row-list">
          {rows.map((r) => (
            <li key={r.id} className="warehouse-row">
              <div className="row-main">
                <strong>{r.return_number}</strong>
                <span>
                  {r.suppliers?.supplier_name} · {r.items?.name} · {r.quantity}
                  {r.lot_number ? ` · Lot ${r.lot_number}` : ''}
                </span>
                <span className="perf-comments">{r.reason}</span>
              </div>
              <Badge
                text={r.status}
                tone={r.status === 'posted' ? 'success' : r.status === 'cancelled' ? 'danger' : 'muted'}
              />
              {canManage && r.status === 'draft' ? (
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    try {
                      const num = await postReturn(r.id);
                      await logAudit({ action: 'post', module: 'purchase_return', record_id: r.id, new_value: { return_number: num } });
                      toast('success', `Return ${num} posted — stock reduced.`);
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not post the return.').friendly);
                    }
                  }}
                >
                  Post
                </button>
              ) : null}
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreateReturnModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); await load(); }}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

function CreateReturnModal({
  factoryIds,
  onClose,
  onSaved,
  toast,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const { factories } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const [suppliers, setSuppliers] = useState<Supplier[]>([]);
  const [items, setItems] = useState<{ id: string; name: string; item_code: string; requires_lot: boolean }[]>([]);
  const [supplierId, setSupplierId] = useState('');
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [warehouses, setWarehouses] = useState<Warehouse[]>([]);
  const [warehouseId, setWarehouseId] = useState('');
  const [locations, setLocations] = useState<WarehouseLocation[]>([]);
  const [locationId, setLocationId] = useState('');
  const [itemId, setItemId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [unitCost, setUnitCost] = useState('');
  const [lotNumber, setLotNumber] = useState('');
  const [reason, setReason] = useState('');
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

  useEffect(() => {
    setWarehouseId('');
    setLocationId('');
    if (!factoryId) { setWarehouses([]); return; }
    void fetchWarehouses(factoryId).then(setWarehouses).catch(() => setWarehouses([]));
  }, [factoryId]);

  useEffect(() => {
    setLocationId('');
    if (!warehouseId) { setLocations([]); return; }
    void fetchWarehouseLocations(warehouseId).then(setLocations).catch(() => setLocations([]));  }, [warehouseId]);

  const selectedItem = items.find((i) => i.id === itemId);

  async function save() {
    setFormError(null);
    if (!supplierId) { setFormError('Select a supplier.'); return; }
    if (!factoryId || !warehouseId || !locationId) { setFormError('Select factory, warehouse and location.'); return; }
    if (!itemId) { setFormError('Select an item.'); return; }
    if (Number(quantity) <= 0) { setFormError('Quantity must be greater than zero.'); return; }
    if (!reason.trim()) { setFormError('A reason is required.'); return; }
    if (selectedItem?.requires_lot && !lotNumber.trim()) {
      setFormError('This item requires a lot number.');
      return;
    }
    setSaving(true);
    try {
      await createReturn({
        supplier_id: supplierId,
        grn_id: null,
        factory_id: factoryId,
        warehouse_id: warehouseId,
        location_id: locationId,
        item_id: itemId,
        quantity: Number(quantity),
        unit_cost: Number(unitCost) || 0,
        lot_number: lotNumber.trim() || null,
        reason: reason.trim(),
        notes: null,
      });
      toast('info', 'Return saved as draft — post it to reduce stock.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the return.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="New Purchase Return" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Supplier *">
          <select value={supplierId} onChange={(e) => setSupplierId(e.target.value)}>
            <option value="">— Select supplier —</option>
            {suppliers.map((s) => (
              <option key={s.id} value={s.id}>{s.supplier_name}</option>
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
        <Field label="Item *">
          <select value={itemId} onChange={(e) => setItemId(e.target.value)}>
            <option value="">— Select item —</option>
            {items.map((i) => (
              <option key={i.id} value={i.id}>{i.name} ({i.item_code})</option>
            ))}
          </select>
        </Field>
        <Field label="Quantity *">
          <input type="number" min="0" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)} />
        </Field>
        <Field label="Unit Cost (₦)">
          <input type="number" min="0" step="0.01" value={unitCost} onChange={(e) => setUnitCost(e.target.value)} />
        </Field>
        {selectedItem?.requires_lot ? (
          <Field label="Lot Number *" hint="Lot must exist at this location">
            <input value={lotNumber} onChange={(e) => setLotNumber(e.target.value)} />
          </Field>
        ) : null}
      </div>
      <Field label="Reason *" hint="Damaged, expired, wrong item, quality rejection...">
        <textarea value={reason} onChange={(e) => setReason(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Draft Return'}
        </button>
      </div>
    </Modal>
  );
}
