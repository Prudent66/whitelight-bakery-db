import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  createSupplier,
  fetchSuppliers,
  fetchSupplier,
  fetchSupplierBalances,
  fetchInvoices,
  fetchPurchaseOrders,
  updateSupplier,
} from '../lib/purchasing';
import { toAppError } from '../lib/api';
import { Badge, Card, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import { formatMoney } from '../constants';
import type { PurchaseOrderRow, Supplier, SupplierBalance, SupplierInvoiceRow } from '../types';

export function SuppliersScreen() {
  const { hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('suppliers.manage');
  const [rows, setRows] = useState<Supplier[]>([]);
  const [balances, setBalances] = useState<Record<string, SupplierBalance>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<Supplier | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchSuppliers(search));
      setBalances(await fetchSupplierBalances());
    } catch (err) {
      setError(toAppError(err, 'Could not load suppliers.').friendly);
    } finally {
      setLoading(false);
    }
  }, [search]);

  useEffect(() => {
    void load();
  }, [load]);

  async function toggleStatus(s: Supplier) {
    try {
      await updateSupplier(s.id, { status: s.status === 'active' ? 'inactive' : 'active' });
      toast('success', `Supplier ${s.status === 'active' ? 'deactivated' : 'activated'}.`);
      await load();
    } catch (err) {
      toast('error', toAppError(err, 'Could not update the supplier.').friendly);
    }
  }

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search suppliers" />
      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => { setEditing(null); setFormOpen(true); }}>
          Add Supplier
        </button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading suppliers..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="truck" title="No suppliers found" />
      ) : (
        <ul className="row-list">
          {rows.map((s) => {
            const bal = balances[s.id];
            return (
              <li key={s.id} className="warehouse-row">
                <button className="row-main" onClick={() => navigate('/suppliers', s.id)}>
                  <strong>{s.supplier_name}</strong>
                  <span>
                    {s.supplier_code}
                    {s.city ? ` · ${s.city}` : ''}
                    {s.payment_terms ? ` · ${s.payment_terms}` : ''}
                  </span>
                  {bal && bal.outstanding > 0 ? (
                    <span className="inv-value danger-text">Outstanding: {formatMoney(bal.outstanding)}</span>
                  ) : null}
                </button>
                <div className="badge-col">
                  <Badge text={s.status} tone={s.status === 'active' ? 'success' : 'muted'} />
                  {bal && bal.overdue_amount > 0 ? <Badge text="OVERDUE" tone="danger" /> : null}
                </div>
                {canManage ? (
                  <div className="item-actions">
                    <button className="btn btn-sm" onClick={() => { setEditing(s); setFormOpen(true); }}>Edit</button>
                    <button className="btn btn-sm" onClick={() => toggleStatus(s)}>
                      {s.status === 'active' ? 'Deactivate' : 'Activate'}
                    </button>
                  </div>
                ) : null}
              </li>
            );
          })}
        </ul>
      )}

      {formOpen ? (
        <SupplierFormModal
          editing={editing}
          onClose={() => { setFormOpen(false); setEditing(null); }}
          onSaved={async () => { setFormOpen(false); setEditing(null); await load(); }}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

export function SupplierDetailScreen({ supplierId }: { supplierId: string }) {
  const { navigate, hasPermission, toast } = useApp();
  const canManage = hasPermission('suppliers.manage');
  const [supplier, setSupplier] = useState<Supplier | null>(null);
  const [balances, setBalances] = useState<Record<string, SupplierBalance>>({});
  const [pos, setPos] = useState<PurchaseOrderRow[]>([]);
  const [invoices, setInvoices] = useState<SupplierInvoiceRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [editOpen, setEditOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const s = await fetchSupplier(supplierId);
      if (!s) { setError('Supplier not found.'); return; }
      setSupplier(s);
      setBalances(await fetchSupplierBalances());
      setPos(await fetchPurchaseOrders({ factoryIds: [], supplierId }));
      setInvoices(await fetchInvoices({ factoryIds: [], supplierId }));
    } catch (err) {
      setError(toAppError(err, 'Could not load the supplier.').friendly);
    } finally {
      setLoading(false);
    }
  }, [supplierId]);

  useEffect(() => { void load(); }, [load]);

  if (loading) return <Spinner label="Loading supplier..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!supplier) return null;

  const bal = balances[supplier.id];
  const outstanding = bal?.outstanding ?? 0;
  const overdue = bal?.overdue_amount ?? 0;

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{supplier.supplier_code}</span>
          <Badge text={supplier.status} tone={supplier.status === 'active' ? 'success' : 'muted'} />
        </div>
        <h2>{supplier.supplier_name}</h2>
        <p className="factory-hero-meta">
          {supplier.contact_person ?? 'No contact'}
          {supplier.phone ? ` · ${supplier.phone}` : ''}
          {supplier.payment_terms ? ` · ${supplier.payment_terms}` : ''}
        </p>
        <div className="factory-hero-stats">
          <div>
            <strong className={outstanding > 0 ? 'danger-text' : undefined}>{formatMoney(outstanding)}</strong>
            <span>Outstanding</span>
          </div>
          <div>
            <strong className={overdue > 0 ? 'danger-text' : undefined}>{formatMoney(overdue)}</strong>
            <span>Overdue</span>
          </div>
          <div>
            <strong>{formatMoney(bal?.total_invoiced ?? 0)}</strong>
            <span>Total invoiced</span>
          </div>
        </div>
        {canManage ? (
          <button className="btn btn-primary btn-block" onClick={() => setEditOpen(true)}>Edit Supplier</button>
        ) : null}
      </Card>

      <Card title="Purchase Orders">
        {pos.length === 0 ? <p className="card-note">No purchase orders yet.</p> : (
          <ul className="row-list">
            {pos.slice(0, 6).map((p) => (
              <li key={p.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{p.po_number}</strong>
                  <span>{p.order_date} · {p.factories?.name}</span>
                </div>
                <Badge text={p.status.replace(/_/g, ' ')} tone={p.status === 'fully_received' ? 'success' : p.status === 'cancelled' ? 'danger' : 'muted'} />
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card title="Invoices">
        {invoices.length === 0 ? <p className="card-note">No invoices yet.</p> : (
          <ul className="row-list">
            {invoices.slice(0, 8).map((i) => {
              const out = i.total_amount - i.paid_amount;
              return (
                <li key={i.id} className="warehouse-row">
                  <div className="row-main">
                    <strong>{i.invoice_number}</strong>
                    <span>{i.invoice_date}{i.due_date ? ` · Due ${i.due_date}` : ''}</span>
                  </div>
                  <span className={out > 0 ? 'inv-value danger-text' : 'inv-value'}>
                    {formatMoney(out)} due
                  </span>
                  <Badge text={i.status.replace(/_/g, ' ')} tone={i.status === 'paid' ? 'success' : i.status === 'cancelled' ? 'danger' : out > 0 && i.due_date && i.due_date < new Date().toISOString().slice(0, 10) ? 'danger' : 'warn'} />
                </li>
              );
            })}
          </ul>
        )}
      </Card>

      <button className="btn btn-block" onClick={() => navigate('/suppliers')}>
        <Icon name="chevron" size={16} className="flip-h" />
        Back to Suppliers
      </button>

      {editOpen ? (
        <SupplierFormModal
          editing={supplier}
          onClose={() => setEditOpen(false)}
          onSaved={async () => { setEditOpen(false); await load(); }}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

function SupplierFormModal({
  editing,
  onClose,
  onSaved,
  toast,
}: {
  editing: Supplier | null;
  onClose: () => void;
  onSaved: () => Promise<void>;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const [values, setValues] = useState({
    supplier_name: editing?.supplier_name ?? '',
    contact_person: editing?.contact_person ?? '',
    phone: editing?.phone ?? '',
    email: editing?.email ?? '',
    address: editing?.address ?? '',
    city: editing?.city ?? '',
    state: editing?.state ?? '',
    payment_terms: editing?.payment_terms ?? '',
    notes: editing?.notes ?? '',
  });
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  function set(k: keyof typeof values, v: string) {
    setValues((p) => ({ ...p, [k]: v }));
  }

  async function save() {
    setFormError(null);
    if (!values.supplier_name.trim()) { setFormError('Supplier name is required.'); return; }
    setSaving(true);
    try {
      const payload = {
        supplier_name: values.supplier_name.trim(),
        contact_person: values.contact_person.trim() || null,
        phone: values.phone.trim() || null,
        email: values.email.trim() || null,
        address: values.address.trim() || null,
        city: values.city.trim() || null,
        state: values.state.trim() || null,
        payment_terms: values.payment_terms.trim() || null,
        notes: values.notes.trim() || null,
      };
      if (editing) await updateSupplier(editing.id, payload);
      else await createSupplier(payload);
      toast('success', editing ? 'Supplier updated.' : 'Supplier created.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not save the supplier.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title={editing ? `Edit ${editing.supplier_name}` : 'Add Supplier'} onClose={onClose} wide>
      {editing ? <p className="modal-hint">Code: {editing.supplier_code} (assigned automatically)</p> : null}
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Supplier Name *"><input value={values.supplier_name} onChange={(e) => set('supplier_name', e.target.value)} /></Field>
        <Field label="Contact Person"><input value={values.contact_person} onChange={(e) => set('contact_person', e.target.value)} /></Field>
        <Field label="Phone"><input value={values.phone} onChange={(e) => set('phone', e.target.value)} inputMode="tel" /></Field>
        <Field label="Email"><input value={values.email} onChange={(e) => set('email', e.target.value)} inputMode="email" /></Field>
        <Field label="City"><input value={values.city} onChange={(e) => set('city', e.target.value)} /></Field>
        <Field label="State"><input value={values.state} onChange={(e) => set('state', e.target.value)} /></Field>
        <Field label="Payment Terms" hint="e.g. Net 30, Cash on delivery"><input value={values.payment_terms} onChange={(e) => set('payment_terms', e.target.value)} /></Field>
      </div>
      <Field label="Address"><input value={values.address} onChange={(e) => set('address', e.target.value)} /></Field>
      <Field label="Notes"><textarea value={values.notes} onChange={(e) => set('notes', e.target.value)} rows={2} /></Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : editing ? 'Save Changes' : 'Create Supplier'}
        </button>
      </div>
    </Modal>
  );
}
