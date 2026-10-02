import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import { fetchItems, fetchWarehouses, fetchWarehouseLocations, logAudit, toAppError } from '../lib/api';
import {
  cancelSale,
  confirmSale,
  createCustomer,
  createFulfillment,
  createSale,
  createSalesReturn,
  fetchCustomer,
  fetchCustomerBalances,
  fetchCustomerFactories,
  fetchCustomerPayments,
  fetchCustomers,
  fetchFulfillmentLines,
  fetchFulfillments,
  fetchSale,
  fetchSaleLines,
  fetchSales,
  fetchSalesReturns,
  fetchSalesSummary,
  postCustomerPayment,
  postFulfillment,
  postSalesReturn,
  reverseFulfillment,
  reverseSalesReturn,
  setCustomerFactories,
  updateCustomer,
} from '../lib/sales';
import { Badge, Card, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import { formatMoney } from '../constants';
import type {
  Customer,
  CustomerBalance,
  CustomerPaymentRow,
  CustomerRow,
  SaleLine,
  SaleRow,
  SalesReturnRow,
  SalesSummary,
} from '../types';

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const CUSTOMER_TYPES = ['walk_in', 'distributor', 'retailer', 'supermarket', 'business'] as const;
const CUSTOMER_TYPE_LABEL: Record<string, string> = {
  walk_in: 'Walk-in',
  distributor: 'Distributor',
  retailer: 'Retailer',
  supermarket: 'Supermarket',
  business: 'Business',
};

const SALE_STATUS_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  draft: 'muted',
  confirmed: 'warn',
  partially_fulfilled: 'warn',
  fully_fulfilled: 'success',
  cancelled: 'danger',
  reversed: 'danger',
};

const PAY_STATUS_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  unpaid: 'danger',
  partially_paid: 'warn',
  paid: 'success',
};

function statusLabel(s: string): string {
  return s.replace(/_/g, ' ');
}

// ============================================================
// Customers list
// ============================================================

export function CustomersScreen() {
  const { hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('customers.manage');
  const [rows, setRows] = useState<CustomerRow[]>([]);
  const [balances, setBalances] = useState<Record<string, CustomerBalance>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [typeFilter, setTypeFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [creditFilter, setCreditFilter] = useState('');
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [c, b] = await Promise.all([
        fetchCustomers({
          customerType: typeFilter || undefined,
          status: statusFilter || undefined,
          creditEnabled: creditFilter === '' ? undefined : creditFilter === 'credit',
        }),
        fetchCustomerBalances(),
      ]);
      setRows(c);
      setBalances(b);
    } catch (err) {
      setError(toAppError(err, 'Could not load customers.').friendly);
    } finally {
      setLoading(false);
    }
  }, [typeFilter, statusFilter, creditFilter]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const q = search.trim().toLowerCase();
    return !q || r.customer_name.toLowerCase().includes(q) || r.customer_code.toLowerCase().includes(q) || (r.phone ?? '').includes(q);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search customer, code or phone" />
      <div className="filter-bar">
        <select value={typeFilter} onChange={(e) => setTypeFilter(e.target.value)}>
          <option value="">All types</option>
          {CUSTOMER_TYPES.map((t) => <option key={t} value={t}>{CUSTOMER_TYPE_LABEL[t]}</option>)}
        </select>
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All statuses</option>
          <option value="active">Active</option>
          <option value="inactive">Inactive</option>
        </select>
        <select value={creditFilter} onChange={(e) => setCreditFilter(e.target.value)}>
          <option value="">All credit</option>
          <option value="credit">Credit enabled</option>
          <option value="nocredit">No credit</option>
        </select>
      </div>

      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Customer</button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading customers..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="users" title="No customers" text="Customers created in your scope will appear here." />
      ) : (
        <ul className="row-list">
          {filtered.map((c) => {
            const b = balances[c.id];
            return (
              <li key={c.id}>
                <button className="row" onClick={() => navigate('/customers', c.id)}>
                  <div className="row-main">
                    <strong>{c.customer_name}</strong>
                    <span>
                      {c.customer_code} · {CUSTOMER_TYPE_LABEL[c.customer_type] ?? c.customer_type}
                      {b ? ` · ${b.sale_count} sale${b.sale_count === 1 ? '' : 's'}` : ''}
                    </span>
                  </div>
                  {b && b.outstanding > 0 ? (
                    <Badge text={`Outstanding ${formatMoney(b.outstanding)}`} tone="danger" />
                  ) : null}
                  <Badge text={c.status} tone={c.status === 'active' ? 'success' : 'muted'} />
                  <Icon name="chevron" size={16} className="row-chevron" />
                </button>
              </li>
            );
          })}
        </ul>
      )}

      {createOpen ? (
        <CreateCustomerModal
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); toast('success', 'Customer created.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreateCustomerModal({
  onClose,
  onSaved,
}: {
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { factories } = useApp();
  const [name, setName] = useState('');
  const [type, setType] = useState<string>('retailer');
  const [contact, setContact] = useState('');
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');
  const [address, setAddress] = useState('');
  const [city, setCity] = useState('');
  const [state, setState] = useState('');
  const [creditEnabled, setCreditEnabled] = useState(false);
  const [creditLimit, setCreditLimit] = useState('');
  const [terms, setTerms] = useState('');
  const [notes, setNotes] = useState('');
  const [factoryIds, setFactoryIds] = useState<Set<string>>(new Set());
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  function toggleFactory(id: string) {
    const next = new Set(factoryIds);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setFactoryIds(next);
  }

  async function save() {
    setFormError(null);
    if (!name.trim()) { setFormError('Customer name is required.'); return; }
    if (creditEnabled && (Number(creditLimit) || 0) <= 0) { setFormError('Credit-enabled customers need a credit limit.'); return; }
    setSaving(true);
    try {
      await createCustomer({
        customer_name: name.trim(),
        customer_type: type,
        contact_person: contact.trim() || null,
        phone: phone.trim() || null,
        email: email.trim() || null,
        address: address.trim() || null,
        city: city.trim() || null,
        state: state.trim() || null,
        credit_enabled: creditEnabled,
        credit_limit: creditEnabled ? Number(creditLimit) : 0,
        payment_terms: terms.trim() || null,
        notes: notes.trim() || null,
        factory_ids: [...factoryIds],
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the customer.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="New Customer" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Customer Name *">
          <input value={name} onChange={(e) => setName(e.target.value)} />
        </Field>
        <Field label="Customer Type *">
          <select value={type} onChange={(e) => setType(e.target.value)}>
            {CUSTOMER_TYPES.map((t) => <option key={t} value={t}>{CUSTOMER_TYPE_LABEL[t]}</option>)}
          </select>
        </Field>
        <Field label="Contact Person">
          <input value={contact} onChange={(e) => setContact(e.target.value)} />
        </Field>
        <Field label="Phone">
          <input value={phone} onChange={(e) => setPhone(e.target.value)} />
        </Field>
        <Field label="Email">
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="City">
          <input value={city} onChange={(e) => setCity(e.target.value)} />
        </Field>
        <Field label="State">
          <input value={state} onChange={(e) => setState(e.target.value)} />
        </Field>
        <Field label="Payment Terms">
          <input value={terms} onChange={(e) => setTerms(e.target.value)} placeholder="e.g. Net 14, Cash on delivery" />
        </Field>
        <Field label="Credit Enabled">
          <select value={creditEnabled ? 'yes' : 'no'} onChange={(e) => setCreditEnabled(e.target.value === 'yes')}>
            <option value="no">No</option>
            <option value="yes">Yes</option>
          </select>
        </Field>
        {creditEnabled ? (
          <Field label="Credit Limit (₦) *">
            <input type="number" min="0" step="0.01" value={creditLimit} onChange={(e) => setCreditLimit(e.target.value)} />
          </Field>
        ) : null}
        <Field label="Address">
          <input value={address} onChange={(e) => setAddress(e.target.value)} />
        </Field>
      </div>
      <Field label="Factories" hint="Where this customer can buy">
        <div className="check-list">
          {factories.map((f) => (
            <label key={f.id} className="check-row">
              <input type="checkbox" checked={factoryIds.has(f.id)} onChange={() => toggleFactory(f.id)} />
              <span>{f.name}</span>
            </label>
          ))}
        </div>
      </Field>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Customer'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Customer detail
// ============================================================

export function CustomerDetailScreen({ customerId }: { customerId: string }) {
  const { factories, hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('customers.manage');
  const [customer, setCustomer] = useState<Customer | null>(null);
  const [factoryIds, setFactoryIds] = useState<string[]>([]);
  const [balance, setBalance] = useState<CustomerBalance | null>(null);
  const [sales, setSales] = useState<SaleRow[]>([]);
  const [payments, setPayments] = useState<CustomerPaymentRow[]>([]);
  const [returns, setReturns] = useState<SalesReturnRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [editOpen, setEditOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const c = await fetchCustomer(customerId);
      if (!c) { setError('Customer not found.'); return; }
      const [fids, bal, s, p, r] = await Promise.all([
        fetchCustomerFactories(customerId),
        fetchCustomerBalances(),
        fetchSales({ factoryIds: [], customerId }),
        fetchCustomerPayments({ factoryIds: [], customerId }),
        fetchSalesReturns({ factoryIds: [], customerId }),
      ]);
      setCustomer(c);
      setFactoryIds(fids);
      setBalance(bal[c.id] ?? null);
      setSales(s);
      setPayments(p);
      setReturns(r);
    } catch (err) {
      setError(toAppError(err, 'Could not load the customer.').friendly);
    } finally {
      setLoading(false);
    }
  }, [customerId]);

  useEffect(() => { void load(); }, [load]);

  if (loading) return <Spinner label="Loading customer..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!customer) return null;

  const linkedFactories = factories.filter((f) => factoryIds.includes(f.id));

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{customer.customer_code}</span>
          <Badge text={customer.status} tone={customer.status === 'active' ? 'success' : 'muted'} />
        </div>
        <h2>{customer.customer_name}</h2>
        <p className="factory-hero-meta">
          {CUSTOMER_TYPE_LABEL[customer.customer_type] ?? customer.customer_type}
          {customer.phone ? ` · ${customer.phone}` : ''}
          {customer.city ? ` · ${customer.city}` : ''}
          {customer.state ? `, ${customer.state}` : ''}
        </p>
        <p className="factory-hero-meta">
          Credit: {customer.credit_enabled ? `Enabled — limit ${formatMoney(customer.credit_limit)}` : 'Not enabled'}
          {customer.payment_terms ? ` · Terms: ${customer.payment_terms}` : ''}
        </p>
        {canManage ? (
          <div className="btn-row">
            <button className="btn" onClick={() => setEditOpen(true)}>Edit Customer</button>
            <button
              className="btn btn-danger"
              onClick={async () => {
                try {
                  await updateCustomer(customer.id, { status: customer.status === 'active' ? 'inactive' : 'active' });
                  await logAudit({
                    action: 'update', module: 'customer', record_id: customer.customer_code,
                    new_value: { status: customer.status === 'active' ? 'inactive' : 'active' },
                  });
                  toast('success', 'Customer status updated.');
                  await load();
                } catch (err) {
                  toast('error', toAppError(err, 'Could not update the customer.').friendly);
                }
              }}
            >
              {customer.status === 'active' ? 'Deactivate' : 'Reactivate'}
            </button>
          </div>
        ) : null}
      </Card>

      <Card title="Sales Summary">
        {balance ? (
          <>
            <div className="factory-hero-stats inv-stats">
              <div>
                <strong>{formatMoney(balance.total_sales)}</strong>
                <span>Total sales</span>
              </div>
              <div>
                <strong>{formatMoney(balance.total_paid)}</strong>
                <span>Total paid</span>
              </div>
              <div>
                <strong className={balance.outstanding > 0 ? 'danger-text' : undefined}>
                  {formatMoney(balance.outstanding)}
                </strong>
                <span>Outstanding</span>
              </div>
            </div>
            <div className="summary-chips">
              {balance.overdue_amount > 0 ? (
                <span className="chip chip-absent">Overdue: {formatMoney(balance.overdue_amount)}</span>
              ) : null}
              <span className="chip chip-late">Returns: {formatMoney(balance.total_returns)}</span>
              <span className="chip chip-present">
                {balance.sale_count} sale{balance.sale_count === 1 ? '' : 's'}
                {balance.last_sale_date ? ` · Last ${balance.last_sale_date}` : ' · No sales yet'}
              </span>
            </div>
          </>
        ) : (
          <Spinner />
        )}
        <p className="card-note">Balances are computed from real sales, payments and returns. Outstanding and overdue amounts are shown in red.</p>
      </Card>

      <Card title="Associated Factories">
        {linkedFactories.length === 0 ? (
          <p className="card-note">No factory links.</p>
        ) : (
          <div className="summary-chips">
            {linkedFactories.map((f) => <span key={f.id} className="chip chip-present">{f.name}</span>)}
          </div>
        )}
      </Card>

      <Card title="Sales">
        {sales.length === 0 ? (
          <EmptyState icon="cart" title="No sales for this customer" />
        ) : (
          <ul className="row-list">
            {sales.map((s) => (
              <li key={s.id}>
                <button className="row" onClick={() => navigate('/sales', s.id)}>
                  <div className="row-main">
                    <strong>{s.sale_number}</strong>
                    <span>{s.sale_date} · {statusLabel(s.sale_type)} · Total {formatMoney(s.total_amount)}</span>
                  </div>
                  <Badge text={s.payment_status} tone={PAY_STATUS_TONE[s.payment_status]} />
                  <Icon name="chevron" size={16} className="row-chevron" />
                </button>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card title="Payments">
        {payments.length === 0 ? (
          <p className="card-note">No payments recorded.</p>
        ) : (
          <ul className="row-list">
            {payments.map((p) => (
              <li key={p.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{p.payment_number}</strong>
                  <span>{p.payment_date} · {statusLabel(p.payment_method)} · SO {p.sales_orders?.sale_number}</span>
                </div>
                <strong>{formatMoney(p.amount)}</strong>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card title="Returns">
        {returns.length === 0 ? (
          <p className="card-note">No returns.</p>
        ) : (
          <ul className="row-list">
            {returns.map((r) => (
              <li key={r.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{r.return_number}</strong>
                  <span>{r.items?.name} · {r.quantity} · {r.reason}</span>
                </div>
                <Badge text={r.status} tone={r.status === 'posted' ? 'success' : r.status === 'reversed' ? 'danger' : 'muted'} />
              </li>
            ))}
          </ul>
        )}
      </Card>

      {editOpen ? (
        <EditCustomerModal
          customer={customer}
          factoryIds={factoryIds}
          onClose={() => setEditOpen(false)}
          onSaved={async () => { setEditOpen(false); toast('success', 'Customer updated.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function EditCustomerModal({
  customer,
  factoryIds,
  onClose,
  onSaved,
}: {
  customer: Customer;
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { factories } = useApp();
  const [name, setName] = useState(customer.customer_name);
  const [type, setType] = useState<string>(customer.customer_type);
  const [contact, setContact] = useState(customer.contact_person ?? '');
  const [phone, setPhone] = useState(customer.phone ?? '');
  const [email, setEmail] = useState(customer.email ?? '');
  const [address, setAddress] = useState(customer.address ?? '');
  const [city, setCity] = useState(customer.city ?? '');
  const [state, setState] = useState(customer.state ?? '');
  const [creditEnabled, setCreditEnabled] = useState(customer.credit_enabled);
  const [creditLimit, setCreditLimit] = useState(String(customer.credit_limit));
  const [terms, setTerms] = useState(customer.payment_terms ?? '');
  const [notes, setNotes] = useState(customer.notes ?? '');
  const [links, setLinks] = useState<Set<string>>(new Set(factoryIds));
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  function toggleFactory(id: string) {
    const next = new Set(links);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setLinks(next);
  }

  async function save() {
    setFormError(null);
    if (!name.trim()) { setFormError('Customer name is required.'); return; }
    setSaving(true);
    try {
      await updateCustomer(customer.id, {
        customer_name: name.trim(),
        customer_type: type as Customer['customer_type'],
        contact_person: contact.trim() || null,
        phone: phone.trim() || null,
        email: email.trim() || null,
        address: address.trim() || null,
        city: city.trim() || null,
        state: state.trim() || null,
        credit_enabled: creditEnabled,
        credit_limit: creditEnabled ? Number(creditLimit) : 0,
        payment_terms: terms.trim() || null,
        notes: notes.trim() || null,
      });
      await setCustomerFactories(customer.id, [...links]);
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not update the customer.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="Edit Customer" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Customer Name *">
          <input value={name} onChange={(e) => setName(e.target.value)} />
        </Field>
        <Field label="Customer Type *">
          <select value={type} onChange={(e) => setType(e.target.value)}>
            {CUSTOMER_TYPES.map((t) => <option key={t} value={t}>{CUSTOMER_TYPE_LABEL[t]}</option>)}
          </select>
        </Field>
        <Field label="Contact Person">
          <input value={contact} onChange={(e) => setContact(e.target.value)} />
        </Field>
        <Field label="Phone">
          <input value={phone} onChange={(e) => setPhone(e.target.value)} />
        </Field>
        <Field label="Email">
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="City">
          <input value={city} onChange={(e) => setCity(e.target.value)} />
        </Field>
        <Field label="State">
          <input value={state} onChange={(e) => setState(e.target.value)} />
        </Field>
        <Field label="Payment Terms">
          <input value={terms} onChange={(e) => setTerms(e.target.value)} />
        </Field>
        <Field label="Credit Enabled">
          <select value={creditEnabled ? 'yes' : 'no'} onChange={(e) => setCreditEnabled(e.target.value === 'yes')}>
            <option value="no">No</option>
            <option value="yes">Yes</option>
          </select>
        </Field>
        {creditEnabled ? (
          <Field label="Credit Limit (₦)">
            <input type="number" min="0" step="0.01" value={creditLimit} onChange={(e) => setCreditLimit(e.target.value)} />
          </Field>
        ) : null}
        <Field label="Address">
          <input value={address} onChange={(e) => setAddress(e.target.value)} />
        </Field>
      </div>
      <Field label="Factories">
        <div className="check-list">
          {factories.map((f) => (
            <label key={f.id} className="check-row">
              <input type="checkbox" checked={links.has(f.id)} onChange={() => toggleFactory(f.id)} />
              <span>{f.name}</span>
            </label>
          ))}
        </div>
      </Field>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Save Changes'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Sales list
// ============================================================

export function SalesScreen() {
  const { scope, factories, hasPermission, navigate } = useApp();
  const canManage = hasPermission('sales.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<SaleRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [payFilter, setPayFilter] = useState('');
  const [typeFilter, setTypeFilter] = useState('');
  const [factoryFilter, setFactoryFilter] = useState('');
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchSales({
        factoryIds: factoryFilter ? [factoryFilter] : factoryIds,
        status: statusFilter || undefined,
        paymentStatus: payFilter || undefined,
        saleType: typeFilter || undefined,
      }));
    } catch (err) {
      setError(toAppError(err, 'Could not load sales.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, statusFilter, payFilter, typeFilter, factoryFilter]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const q = search.trim().toLowerCase();
    return !q
      || r.sale_number.toLowerCase().includes(q)
      || (r.customers?.customer_name ?? '').toLowerCase().includes(q);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search sale number or customer" />
      <div className="filter-bar">
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All statuses</option>
          {['draft', 'confirmed', 'partially_fulfilled', 'fully_fulfilled', 'cancelled', 'reversed'].map((s) => (
            <option key={s} value={s}>{statusLabel(s)}</option>
          ))}
        </select>
        <select value={payFilter} onChange={(e) => setPayFilter(e.target.value)}>
          <option value="">All payment</option>
          {['unpaid', 'partially_paid', 'paid'].map((s) => (
            <option key={s} value={s}>{statusLabel(s)}</option>
          ))}
        </select>
        <select value={typeFilter} onChange={(e) => setTypeFilter(e.target.value)}>
          <option value="">All types</option>
          {['direct', 'credit', 'order'].map((s) => (
            <option key={s} value={s}>{statusLabel(s)} sale</option>
          ))}
        </select>
        <select value={factoryFilter} onChange={(e) => setFactoryFilter(e.target.value)}>
          <option value="">All factories</option>
          {factories.filter((f) => factoryIds.includes(f.id)).map((f) => (
            <option key={f.id} value={f.id}>{f.name}</option>
          ))}
        </select>
      </div>

      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Sale</button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading sales..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="cart" title="No sales" text="Sales created in your scope will appear here." />
      ) : (
        <ul className="row-list">
          {filtered.map((s) => (
            <li key={s.id}>
              <button className="row" onClick={() => navigate('/sales', s.id)}>
                <div className="row-main">
                  <strong>{s.sale_number}</strong>
                  <span>
                    {s.customers?.customer_name} · {s.factories?.name} · {s.sale_date} · {statusLabel(s.sale_type)}
                  </span>
                </div>
                <Badge text={formatMoney(s.total_amount)} tone="muted" />
                <Badge text={s.status} tone={SALE_STATUS_TONE[s.status]} />
                <Badge text={s.payment_status} tone={PAY_STATUS_TONE[s.payment_status]} />
                <Icon name="chevron" size={16} className="row-chevron" />
              </button>
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreateSaleModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async (sale) => {
            setCreateOpen(false);
            navigate('/sales', sale.id);
          }}
        />
      ) : null}
    </div>
  );
}

type DraftLine = { item_id: string; quantity: string; unit_price: string; line_discount: string; unit_id: string };

function CreateSaleModal({
  factoryIds,
  onClose,
  onSaved,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: (sale: SaleRow) => Promise<void>;
}) {
  const { factories, toast } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const [customers, setCustomers] = useState<CustomerRow[]>([]);
  const [items, setItems] = useState<Awaited<ReturnType<typeof fetchItems>>['rows']>([]);
  const [customerId, setCustomerId] = useState('');
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [saleType, setSaleType] = useState('direct');
  const [saleDate, setSaleDate] = useState(todayIso());
  const [dueDate, setDueDate] = useState('');
  const [deliveryDate, setDeliveryDate] = useState('');
  const [discount, setDiscount] = useState('0');
  const [notes, setNotes] = useState('');
  const [lines, setLines] = useState<DraftLine[]>([{ item_id: '', quantity: '', unit_price: '', line_discount: '0', unit_id: '' }]);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void (async () => {
      try {
        const [c, i] = await Promise.all([fetchCustomers({ status: 'active' }), fetchItems({ status: 'active' })]);
        setCustomers(c);
        setItems(i.rows);
      } catch {
        setCustomers([]);
        setItems([]);
      }
    })();
  }, []);

  const subtotal = lines.reduce((sum, l) => sum + (Number(l.quantity) || 0) * (Number(l.unit_price) || 0) - (Number(l.line_discount) || 0), 0);
  const total = Math.max(subtotal - (Number(discount) || 0), 0);

  function setLine(idx: number, patch: Partial<DraftLine>) {
    setLines((prev) => prev.map((l, i) => (i === idx ? { ...l, ...patch } : l)));
  }

  async function save() {
    setFormError(null);
    if (!customerId) { setFormError('Select a customer.'); return; }
    if (!factoryId) { setFormError('Select a factory.'); return; }
    const validLines = lines.filter((l) => l.item_id && Number(l.quantity) > 0);
    if (validLines.length === 0) { setFormError('Add at least one line with an item and quantity.'); return; }
    for (const l of validLines) {
      if (Number(l.unit_price) < 0 || Number(l.line_discount) < 0) { setFormError('Prices and discounts cannot be negative.'); return; }
    }
    setSaving(true);
    try {
      const sale = await createSale({
        customer_id: customerId,
        factory_id: factoryId,
        sale_type: saleType,
        sale_date: saleDate,
        due_date: dueDate || null,
        requested_delivery_date: deliveryDate || null,
        discount_amount: Number(discount) || 0,
        notes: notes.trim() || null,
        lines: validLines.map((l) => ({
          item_id: l.item_id,
          quantity: Number(l.quantity),
          unit_id: l.unit_id,
          unit_price: Number(l.unit_price),
          line_discount: Number(l.line_discount) || 0,
        })),
      });
      toast('success', `Sale ${sale.sale_number} created as draft.`);
      const row = await fetchSale(sale.id);
      await onSaved((row as SaleRow) ?? (sale as unknown as SaleRow));
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the sale.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="New Sale" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Customer *">
          <select value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
            <option value="">— Select customer —</option>
            {customers.map((c) => (
              <option key={c.id} value={c.id}>{c.customer_name} ({c.customer_code})</option>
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
        <Field label="Sale Type *">
          <select value={saleType} onChange={(e) => setSaleType(e.target.value)}>
            <option value="direct">Direct sale</option>
            <option value="credit">Credit sale</option>
            <option value="order">Order-based sale</option>
          </select>
        </Field>
        <Field label="Sale Date *">
          <input type="date" value={saleDate} onChange={(e) => setSaleDate(e.target.value)} />
        </Field>
        <Field label="Due Date" hint="For credit sales">
          <input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} />
        </Field>
        <Field label="Requested Delivery Date">
          <input type="date" value={deliveryDate} onChange={(e) => setDeliveryDate(e.target.value)} />
        </Field>
        <Field label="Order Discount (₦)">
          <input type="number" min="0" step="0.01" value={discount} onChange={(e) => setDiscount(e.target.value)} />
        </Field>
      </div>

      <div className="card-note">Lines — selling prices are recorded per sale and never change with cost.</div>
      {lines.map((l, idx) => (
        <div key={idx} className="filter-bar" style={{ alignItems: 'flex-end' }}>
          <Field label={idx === 0 ? 'Item *' : ''}>
            <select
              value={l.item_id}
              onChange={(e) => {
                const item = items.find((i) => i.id === e.target.value);
                setLine(idx, { item_id: e.target.value, unit_id: item?.unit_id ?? l.unit_id });
              }}
            >
              <option value="">— Select item —</option>
              {items.map((i) => <option key={i.id} value={i.id}>{i.name} ({i.item_code})</option>)}
            </select>
          </Field>
          <Field label={idx === 0 ? 'Qty *' : ''}>
            <input type="number" min="0" step="0.0001" value={l.quantity} onChange={(e) => setLine(idx, { quantity: e.target.value })} />
          </Field>
          <Field label={idx === 0 ? 'Unit Price (₦) *' : ''}>
            <input type="number" min="0" step="0.01" value={l.unit_price} onChange={(e) => setLine(idx, { unit_price: e.target.value })} />
          </Field>
          <Field label={idx === 0 ? 'Disc (₦)' : ''}>
            <input type="number" min="0" step="0.01" value={l.line_discount} onChange={(e) => setLine(idx, { line_discount: e.target.value })} />
          </Field>
          {lines.length > 1 ? (
            <button className="btn btn-sm" onClick={() => setLines((prev) => prev.filter((_, i) => i !== idx))}>✕</button>
          ) : null}
        </div>
      ))}
      <button className="btn btn-sm" onClick={() => setLines((prev) => [...prev, { item_id: '', quantity: '', unit_price: '', line_discount: '0', unit_id: '' }])}>
        + Add line
      </button>

      <div className="factory-hero-stats inv-stats">
        <div>
          <strong>{formatMoney(subtotal)}</strong>
          <span>Subtotal</span>
        </div>
        <div>
          <strong>{formatMoney(total)}</strong>
          <span>Total</span>
        </div>
      </div>

      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Draft Sale'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Sale detail
// ============================================================

type FlfRow = Awaited<ReturnType<typeof fetchFulfillments>>[number];
type PayRow = Awaited<ReturnType<typeof fetchCustomerPayments>>[number];

export function SaleDetailScreen({ saleId }: { saleId: string }) {
  const { hasPermission, navigate, toast, scope, factories } = useApp();
  const canManage = hasPermission('sales.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [sale, setSale] = useState<SaleRow | null>(null);
  const [lines, setLines] = useState<SaleLine[]>([]);
  const [fulfillments, setFulfillments] = useState<FlfRow[]>([]);
  const [payments, setPayments] = useState<PayRow[]>([]);
  const [returns, setReturns] = useState<SalesReturnRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [fulfillOpen, setFulfillOpen] = useState(false);
  const [payOpen, setPayOpen] = useState(false);
  const [returnOpen, setReturnOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const s = await fetchSale(saleId);
      if (!s) { setError('Sale not found.'); return; }
      const [l, f, p, r] = await Promise.all([
        fetchSaleLines(saleId),
        fetchFulfillments(saleId),
        fetchCustomerPayments({ factoryIds: [], customerId: s.customer_id }),
        fetchSalesReturns({ factoryIds: [], saleId }),
      ]);
      setSale(s);
      setLines(l);
      setFulfillments(f);
      setPayments(p.filter((x) => x.sale_id === saleId));
      setReturns(r);
    } catch (err) {
      setError(toAppError(err, 'Could not load the sale.').friendly);
    } finally {
      setLoading(false);
    }
  }, [saleId]);

  useEffect(() => { void load(); }, [load]);

  if (loading) return <Spinner label="Loading sale..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!sale) return null;

  const outstanding = sale.total_amount - sale.paid_amount - sale.returned_amount;
  const overdue = sale.due_date && sale.due_date < todayIso() && outstanding > 0;
  const isDraft = sale.status === 'draft';

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{sale.sale_number}</span>
          <Badge text={sale.status} tone={SALE_STATUS_TONE[sale.status]} />
          <Badge text={sale.payment_status} tone={PAY_STATUS_TONE[sale.payment_status]} />
        </div>
        <h2>{sale.customers?.customer_name}</h2>
        <p className="factory-hero-meta">
          {sale.factories?.name} · {statusLabel(sale.sale_type)} sale · {sale.sale_date}
          {sale.due_date ? ` · Due ${sale.due_date}` : ''}
        </p>
        <p className="factory-hero-meta">
          Total {formatMoney(sale.total_amount)} · Paid {formatMoney(sale.paid_amount)}
          {sale.returned_amount > 0 ? ` · Returned ${formatMoney(sale.returned_amount)}` : ''}
        </p>
        {outstanding > 0 ? (
          <p className="factory-hero-meta danger-text">Outstanding {formatMoney(outstanding)}{overdue ? ' · OVERDUE' : ''}</p>
        ) : null}

        {canManage ? (
          <div className="btn-row">
            {isDraft ? (
              <>
                <button
                  className="btn btn-primary"
                  onClick={async () => {
                    try {
                      await confirmSale(sale.id);
                      await logAudit({ action: 'confirm', module: 'sale', record_id: sale.sale_number });
                      toast('success', `Sale ${sale.sale_number} confirmed.`);
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not confirm the sale.').friendly);
                    }
                  }}
                >
                  Confirm Sale
                </button>
                <button
                  className="btn btn-danger"
                  onClick={async () => {
                    try {
                      await cancelSale(sale.id);
                      await logAudit({ action: 'cancel', module: 'sale', record_id: sale.sale_number });
                      toast('info', `Sale ${sale.sale_number} cancelled.`);
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not cancel the sale.').friendly);
                    }
                  }}
                >
                  Cancel Sale
                </button>
              </>
            ) : null}
            {['confirmed', 'partially_fulfilled', 'fully_fulfilled'].includes(sale.status) ? (
              <>
                <button className="btn btn-primary" onClick={() => setFulfillOpen(true)}>Fulfill Stock</button>
                {outstanding > 0 ? <button className="btn" onClick={() => setPayOpen(true)}>Record Payment</button> : null}
                <button className="btn" onClick={() => setReturnOpen(true)}>New Return</button>
              </>
            ) : null}
          </div>
        ) : null}
      </Card>

      <Card title="Sale Lines">
        <ul className="row-list">
          {lines.map((l) => (
            <li key={l.id} className="warehouse-row">
              <div className="row-main">
                <strong>{l.items?.name} ({l.items?.item_code})</strong>
                <span>
                  {l.quantity} {l.units_of_measure?.code} × {formatMoney(l.unit_price)}
                  {l.line_discount > 0 ? ` − ${formatMoney(l.line_discount)}` : ''} = {formatMoney(l.line_total)}
                </span>
                <span className="perf-comments">
                  Fulfilled {l.quantity_fulfilled} / Returned {l.quantity_returned}
                </span>
              </div>
            </li>
          ))}
        </ul>
        <p className="card-note">
          Subtotal {formatMoney(sale.subtotal)} · Discount {formatMoney(sale.discount_amount)} · Total {formatMoney(sale.total_amount)}
        </p>
      </Card>

      <Card title="Fulfillments">
        {fulfillments.length === 0 ? (
          <p className="card-note">No fulfillments yet.</p>
        ) : (
          <ul className="row-list">
            {fulfillments.map((f) => (
              <li key={f.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{f.fulfillment_number}</strong>
                  <span>{f.warehouses?.name} / {f.warehouse_locations?.name} · {f.fulfillment_date}</span>
                </div>
                <Badge text={f.status} tone={f.status === 'posted' ? 'success' : f.status === 'reversed' ? 'danger' : 'muted'} />
                {canManage && f.status === 'posted' ? (
                  <button
                    className="btn btn-sm"
                    onClick={async () => {
                      try {
                        const res = await reverseFulfillment(f.id);
                        await logAudit({ action: 'reverse', module: 'sale_fulfillment', record_id: f.fulfillment_number, new_value: res });
                        toast('success', `Fulfillment ${f.fulfillment_number} reversed — stock restored.`);
                        await load();
                      } catch (err) {
                        toast('error', toAppError(err, 'Could not reverse the fulfillment.').friendly);
                      }
                    }}
                  >
                    Reverse
                  </button>
                ) : null}
              </li>
            ))}
          </ul>
        )}
        <p className="card-note">Posting a fulfillment decreases inventory through the authoritative ledger ('sale' movement).</p>
      </Card>

      <Card title="Payments">
        {payments.length === 0 ? (
          <p className="card-note">No payments recorded.</p>
        ) : (
          <ul className="row-list">
            {payments.map((p) => (
              <li key={p.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{p.payment_number}</strong>
                  <span>{p.payment_date} · {statusLabel(p.payment_method)}{p.reference ? ` · Ref ${p.reference}` : ''}</span>
                </div>
                <strong>{formatMoney(p.amount)}</strong>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card title="Returns">
        {returns.length === 0 ? (
          <p className="card-note">No returns for this sale.</p>
        ) : (
          <ul className="row-list">
            {returns.map((r) => (
              <li key={r.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{r.return_number}</strong>
                  <span>{r.items?.name} · {r.quantity} · {r.reason}</span>
                </div>
                <Badge text={r.status} tone={r.status === 'posted' ? 'success' : r.status === 'reversed' ? 'danger' : 'muted'} />
                {canManage && r.status === 'posted' ? (
                  <button
                    className="btn btn-sm"
                    onClick={async () => {
                      try {
                        const res = await reverseSalesReturn(r.id);
                        await logAudit({ action: 'reverse', module: 'sales_return', record_id: r.return_number, new_value: res });
                        toast('success', `Return ${r.return_number} reversed.`);
                        await load();
                      } catch (err) {
                        toast('error', toAppError(err, 'Could not reverse the return.').friendly);
                      }
                    }}
                  >
                    Reverse
                  </button>
                ) : null}
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card title="Navigation">
        <div className="btn-row">
          <button className="btn" onClick={() => navigate('/customers', sale.customer_id)}>Open Customer</button>
          <button className="btn" onClick={() => navigate('/sales')}>Back to Sales</button>
        </div>
      </Card>

      {fulfillOpen ? (
        <FulfillModal
          sale={sale}
          lines={lines}
          onClose={() => setFulfillOpen(false)}
          onSaved={async () => {
            setFulfillOpen(false);
            toast('success', 'Fulfillment posted — stock reduced.');
            await load();
          }}
        />
      ) : null}
      {payOpen ? (
        <PaymentModal
          sale={sale}
          outstanding={outstanding}
          onClose={() => setPayOpen(false)}
          onSaved={async () => { setPayOpen(false); toast('success', 'Payment recorded.'); await load(); }}
        />
      ) : null}
      {returnOpen ? (
        <ReturnModal
          sale={sale}
          lines={lines}
          factoryIds={factoryIds}
          onClose={() => setReturnOpen(false)}
          onSaved={async () => { setReturnOpen(false); toast('info', 'Return saved as draft — post it from Sales Returns.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function FulfillModal({
  sale,
  lines,
  onClose,
  onSaved,
}: {
  sale: SaleRow;
  lines: SaleLine[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { toast } = useApp();
  const [warehouses, setWarehouses] = useState<Awaited<ReturnType<typeof fetchWarehouses>>>([]);
  const [locations, setLocations] = useState<Awaited<ReturnType<typeof fetchWarehouseLocations>>>([]);
  const [warehouseId, setWarehouseId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [date, setDate] = useState(todayIso());
  const [quantities, setQuantities] = useState<Record<string, string>>({});
  const [lotNumbers, setLotNumbers] = useState<Record<string, string>>({});
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    setWarehouseId('');
    setLocationId('');
    void fetchWarehouses(sale.factory_id).then(setWarehouses).catch(() => setWarehouses([]));
  }, [sale.factory_id]);

  useEffect(() => {
    setLocationId('');
    if (!warehouseId) { setLocations([]); return; }
    void fetchWarehouseLocations(warehouseId).then(setLocations).catch(() => setLocations([]));
  }, [warehouseId]);

  const openLines = lines.filter((l) => l.quantity_fulfilled < l.quantity);

  async function save() {
    setFormError(null);
    if (!warehouseId || !locationId) { setFormError('Select warehouse and location.'); return; }
    const flLines = openLines
      .map((l) => ({
        sale_line_id: l.id,
        item_id: l.item_id,
        quantity: Number(quantities[l.id] ?? ''),
        lot_number: lotNumbers[l.id]?.trim() || null,
      }))
      .filter((l) => l.quantity > 0);
    if (flLines.length === 0) { setFormError('Enter a quantity for at least one line.'); return; }
    for (const fl of flLines) {
      const line = lines.find((l) => l.id === fl.sale_line_id)!;
      if (fl.quantity > line.quantity - line.quantity_fulfilled + 0.0001) {
        setFormError('A fulfillment quantity exceeds the remaining ordered quantity.');
        return;
      }
      if (line.items?.requires_lot && !fl.lot_number) {
        setFormError('A lot-tracked item needs a lot number.');
        return;
      }
    }
    setSaving(true);
    try {
      const flf = await createFulfillment({
        sale_id: sale.id,
        factory_id: sale.factory_id,
        warehouse_id: warehouseId,
        location_id: locationId,
        fulfillment_date: date,
        notes: null,
        lines: flLines,
      });
      await postFulfillment(flf.id);
      await logAudit({ action: 'post', module: 'sale_fulfillment', record_id: flf.fulfillment_number, new_value: { sale: sale.sale_number } });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not post the fulfillment.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Fulfill ${sale.sale_number}`} onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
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
        <Field label="Date *">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
      </div>
      <div className="card-note">Enter the quantity to fulfill now (partial fulfillment allowed). Stock is validated server-side.</div>
      {openLines.map((l) => (
        <div key={l.id} className="filter-bar" style={{ alignItems: 'flex-end' }}>
          <Field label="Item">
            <input value={`${l.items?.name} — remaining ${l.quantity - l.quantity_fulfilled}`} disabled />
          </Field>
          <Field label="Fulfill Qty *">
            <input
              type="number"
              min="0"
              step="0.0001"
              value={quantities[l.id] ?? ''}
              onChange={(e) => setQuantities((prev) => ({ ...prev, [l.id]: e.target.value }))}
            />
          </Field>
          {l.items?.requires_lot ? (
            <Field label="Lot Number *">
              <input
                value={lotNumbers[l.id] ?? ''}
                onChange={(e) => setLotNumbers((prev) => ({ ...prev, [l.id]: e.target.value }))}
              />
            </Field>
          ) : null}
        </div>
      ))}
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Posting...' : 'Create & Post Fulfillment'}
        </button>
      </div>
    </Modal>
  );
}

function PaymentModal({
  sale,
  outstanding,
  onClose,
  onSaved,
}: {
  sale: SaleRow;
  outstanding: number;
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const [amount, setAmount] = useState(String(outstanding));
  const [method, setMethod] = useState('cash');
  const [date, setDate] = useState(todayIso());
  const [reference, setReference] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (Number(amount) <= 0) { setFormError('Payment amount must be greater than zero.'); return; }
    setSaving(true);
    try {
      await postCustomerPayment({
        sale_id: sale.id,
        amount: Number(amount),
        payment_date: date,
        payment_method: method,
        reference: reference.trim() || null,
        notes: notes.trim() || null,
      });
      await logAudit({ action: 'payment', module: 'customer_payment', record_id: sale.sale_number, new_value: { amount: Number(amount) } });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not record the payment.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Record Payment — ${sale.sale_number}`} onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <p className="modal-hint">Outstanding balance: {formatMoney(outstanding)}</p>
      <Field label="Amount (₦) *">
        <input type="number" min="0" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} />
      </Field>
      <Field label="Payment Method *">
        <select value={method} onChange={(e) => setMethod(e.target.value)}>
          <option value="cash">Cash</option>
          <option value="bank_transfer">Bank Transfer</option>
          <option value="pos">POS</option>
          <option value="other">Other</option>
        </select>
      </Field>
      <Field label="Payment Date *">
        <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
      </Field>
      <Field label="Reference">
        <input value={reference} onChange={(e) => setReference(e.target.value)} />
      </Field>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Recording...' : 'Record Payment'}
        </button>
      </div>
    </Modal>
  );
}

function ReturnModal({
  sale,
  lines,
  factoryIds,
  onClose,
  onSaved,
}: {
  sale: SaleRow;
  lines: SaleLine[];
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { factories } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const returnable = lines.filter((l) => l.quantity_fulfilled - l.quantity_returned > 0);
  const [lineId, setLineId] = useState(returnable[0]?.id ?? '');
  const [quantity, setQuantity] = useState('');
  const [unitPrice, setUnitPrice] = useState(returnable[0] ? String(returnable[0].unit_price) : '');
  const [lotNumber, setLotNumber] = useState('');
  const [reason, setReason] = useState('');
  const [warehouseId, setWarehouseId] = useState('');
  const [locationId, setLocationId] = useState('');
  const [warehouses, setWarehouses] = useState<Awaited<ReturnType<typeof fetchWarehouses>>>([]);
  const [locations, setLocations] = useState<Awaited<ReturnType<typeof fetchWarehouseLocations>>>([]);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const selectedLine = lines.find((l) => l.id === lineId);

  useEffect(() => {
    setWarehouseId('');
    setLocationId('');
    void fetchWarehouses(sale.factory_id).then(setWarehouses).catch(() => setWarehouses([]));
  }, [sale.factory_id]);

  useEffect(() => {
    setLocationId('');
    if (!warehouseId) { setLocations([]); return; }
    void fetchWarehouseLocations(warehouseId).then(setLocations).catch(() => setLocations([]));
  }, [warehouseId]);

  async function save() {
    setFormError(null);
    if (!lineId) { setFormError('Select a line to return.'); return; }
    if (Number(quantity) <= 0) { setFormError('Return quantity must be greater than zero.'); return; }
    if (!reason.trim()) { setFormError('A reason is required.'); return; }
    if (!warehouseId || !locationId) { setFormError('Select warehouse and location.'); return; }
    if (selectedLine?.items?.requires_lot && !lotNumber.trim()) { setFormError('A lot-tracked item needs a lot number.'); return; }
    setSaving(true);
    try {
      await createSalesReturn({
        sale_id: sale.id,
        sale_line_id: lineId,
        customer_id: sale.customer_id,
        factory_id: sale.factory_id,
        warehouse_id: warehouseId,
        location_id: locationId,
        item_id: selectedLine!.item_id,
        quantity: Number(quantity),
        unit_price: Number(unitPrice) || 0,
        lot_number: lotNumber.trim() || null,
        reason: reason.trim(),
        notes: null,
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the return.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`New Return — ${sale.sale_number}`} onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      {returnable.length === 0 ? (
        <p className="modal-hint">Nothing can be returned — no fulfilled quantities remain.</p>
      ) : (
        <>
          <div className="form-grid">
            <Field label="Line *">
              <select
                value={lineId}
                onChange={(e) => {
                  setLineId(e.target.value);
                  const l = lines.find((x) => x.id === e.target.value);
                  if (l) setUnitPrice(String(l.unit_price));
                }}
              >
                {returnable.map((l) => (
                  <option key={l.id} value={l.id}>
                    {l.items?.name} — returnable {l.quantity_fulfilled - l.quantity_returned}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Quantity *" hint={`Max ${selectedLine ? selectedLine.quantity_fulfilled - selectedLine.quantity_returned : 0}`}>
              <input type="number" min="0" step="0.0001" value={quantity} onChange={(e) => setQuantity(e.target.value)} />
            </Field>
            <Field label="Unit Price (₦)" hint="Credit value returned to the customer">
              <input type="number" min="0" step="0.01" value={unitPrice} onChange={(e) => setUnitPrice(e.target.value)} />
            </Field>
            {selectedLine?.items?.requires_lot ? (
              <Field label="Lot Number *" hint="Lot must exist at this location">
                <input value={lotNumber} onChange={(e) => setLotNumber(e.target.value)} />
              </Field>
            ) : null}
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
        </>
      )}
    </Modal>
  );
}

// ============================================================
// Customer payments list
// ============================================================

export function CustomerPaymentsScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<CustomerPaymentRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchCustomerPayments({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load payments.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const q = search.trim().toLowerCase();
    return !q
      || r.payment_number.toLowerCase().includes(q)
      || (r.customers?.customer_name ?? '').toLowerCase().includes(q)
      || (r.sales_orders?.sale_number ?? '').toLowerCase().includes(q);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search receipt number, customer or sale" />
      {loading && rows.length === 0 ? (
        <Spinner label="Loading payments..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="dollar" title="No customer payments" text="Payments are recorded from a sale's detail screen." />
      ) : (
        <ul className="row-list">
          {filtered.map((p) => (
            <li key={p.id} className="warehouse-row">
              <div className="row-main">
                <strong>{p.payment_number}</strong>
                <span>
                  {p.customers?.customer_name} · SO {p.sales_orders?.sale_number} · {p.payment_date} · {statusLabel(p.payment_method)}
                </span>
              </div>
              <strong>{formatMoney(p.amount)}</strong>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

// ============================================================
// Sales returns list
// ============================================================

export function SalesReturnsScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('sales.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<SalesReturnRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchSalesReturns({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load returns.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const q = search.trim().toLowerCase();
    return !q
      || r.return_number.toLowerCase().includes(q)
      || (r.sales_orders?.sale_number ?? '').toLowerCase().includes(q)
      || (r.customers?.customer_name ?? '').toLowerCase().includes(q);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search return number, sale or customer" />
      {loading && rows.length === 0 ? (
        <Spinner label="Loading returns..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="cart" title="No sales returns" text="Returns are created from a sale's detail screen." />
      ) : (
        <ul className="row-list">
          {filtered.map((r) => (
            <li key={r.id} className="warehouse-row">
              <div className="row-main">
                <strong>{r.return_number}</strong>
                <span>
                  {r.customers?.customer_name} · SO {r.sales_orders?.sale_number} · {r.items?.name} · {r.quantity}
                  {r.lot_number ? ` · Lot ${r.lot_number}` : ''}
                </span>
                <span className="perf-comments">{r.reason}</span>
              </div>
              <Badge text={r.status} tone={r.status === 'posted' ? 'success' : r.status === 'reversed' ? 'danger' : 'muted'} />
              {canManage && r.status === 'draft' ? (
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    try {
                      const num = await postSalesReturn(r.id);
                      await logAudit({ action: 'post', module: 'sales_return', record_id: r.id, new_value: { return_number: num } });
                      toast('success', `Return ${num} posted — stock restored.`);
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not post the return.').friendly);
                    }
                  }}
                >
                  Post
                </button>
              ) : null}
              {canManage && r.status === 'posted' ? (
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    try {
                      const res = await reverseSalesReturn(r.id);
                      await logAudit({ action: 'reverse', module: 'sales_return', record_id: r.id, new_value: res });
                      toast('success', `Return ${r.return_number} reversed.`);
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not reverse the return.').friendly);
                    }
                  }}
                >
                  Reverse
                </button>
              ) : null}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

// ============================================================
// Dashboard summary loader (used by DashboardScreen)
// ============================================================

export async function loadSalesSummaryForScope(factoryIds: string[]): Promise<SalesSummary> {
  return fetchSalesSummary(factoryIds);
}
