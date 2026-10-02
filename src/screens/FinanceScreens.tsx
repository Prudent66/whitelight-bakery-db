import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import { logAudit, toAppError } from '../lib/api';
import {
  approveExpense,
  cancelExpense,
  createCategory,
  createExpense,
  fetchCategories,
  fetchExpense,
  fetchExpensePayments,
  fetchExpensePaymentsFor,
  fetchExpenses,
  fetchExpenseSummary,
  fetchFinancialSummary,
  fetchMonthlyReport,
  fetchPeriods,
  finalizePeriod,
  postExpensePayment,
  rejectExpense,
  reopenPeriod,
  reverseExpense,
  reverseExpensePayment,
  submitExpense,
  updateCategory,
  updateExpense,
} from '../lib/finance';
import { Badge, Card, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import { formatMoney } from '../constants';
import type {
  ExpenseCategory,
  ExpensePaymentRow,
  ExpenseRow,
  ExpenseSummary,
  FinancialPeriod,
  FinancialSummary,
} from '../types';

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const EXP_STATUS_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  draft: 'muted',
  pending_approval: 'warn',
  approved: 'warn',
  rejected: 'danger',
  paid: 'success',
  cancelled: 'muted',
  reversed: 'danger',
};

const PAY_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  unpaid: 'danger',
  partially_paid: 'warn',
  paid: 'success',
};

function statusLabel(s: string): string {
  return s.replace(/_/g, ' ');
}

const MONTH_NAMES = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

// ============================================================
// Expenses list
// ============================================================

export function ExpensesScreen() {
  const { scope, factories, hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('expenses.manage');
  const canApprove = hasPermission('expenses.approve');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<ExpenseRow[]>([]);
  const [categories, setCategories] = useState<ExpenseCategory[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [catFilter, setCatFilter] = useState('');
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [e, c] = await Promise.all([
        fetchExpenses({ factoryIds, status: statusFilter || undefined, categoryId: catFilter || undefined }),
        fetchCategories(),
      ]);
      setRows(e);
      setCategories(c);
    } catch (err) {
      setError(toAppError(err, 'Could not load expenses.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, statusFilter, catFilter]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const s = search.trim().toLowerCase();
    return !s || r.expense_number.toLowerCase().includes(s) || r.description.toLowerCase().includes(s) || (r.payee ?? '').toLowerCase().includes(s);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search expense number, description or payee" />
      <div className="filter-bar">
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All statuses</option>
          {['draft', 'pending_approval', 'approved', 'rejected', 'paid', 'cancelled', 'reversed'].map((s) => (
            <option key={s} value={s}>{statusLabel(s)}</option>
          ))}
        </select>
        <select value={catFilter} onChange={(e) => setCatFilter(e.target.value)}>
          <option value="">All categories</option>
          {categories.map((c) => <option key={c.id} value={c.id}>{c.category_name}</option>)}
        </select>
      </div>

      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Expense</button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading expenses..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="dollar" title="No expenses" text="Operational expenses for your scope will appear here." />
      ) : (
        <ul className="row-list">
          {filtered.map((e) => (
            <li key={e.id}>
              <button className="row" onClick={() => navigate('/expenses', e.id)}>
                <div className="row-main">
                  <strong>{e.expense_number}</strong>
                  <span>
                    {e.expense_categories?.category_name} · {e.factories?.name} · {e.expense_date} · {e.description.slice(0, 40)}
                  </span>
                </div>
                <Badge text={formatMoney(e.amount)} tone="muted" />
                <Badge text={e.status} tone={EXP_STATUS_TONE[e.status]} />
                {e.status === 'approved' ? <Badge text={e.payment_status} tone={PAY_TONE[e.payment_status]} /> : null}
                <Icon name="chevron" size={16} className="row-chevron" />
              </button>
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreateExpenseModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); toast('success', 'Expense created as draft.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreateExpenseModal({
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
  const [categories, setCategories] = useState<ExpenseCategory[]>([]);
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [categoryId, setCategoryId] = useState('');
  const [date, setDate] = useState(todayIso());
  const [description, setDescription] = useState('');
  const [amount, setAmount] = useState('');
  const [payee, setPayee] = useState('');
  const [method, setMethod] = useState('');
  const [reference, setReference] = useState('');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchCategories().then((c) => setCategories(c.filter((x) => x.is_active))).catch(() => setCategories([]));
  }, []);

  async function save() {
    setFormError(null);
    if (!factoryId) { setFormError('Select a factory.'); return; }
    if (!categoryId) { setFormError('Select a category.'); return; }
    if (!description.trim()) { setFormError('A description is required.'); return; }
    if ((Number(amount) || 0) <= 0) { setFormError('Amount must be greater than zero.'); return; }
    setSaving(true);
    try {
      await createExpense({
        factory_id: factoryId,
        category_id: categoryId,
        expense_date: date,
        description: description.trim(),
        amount: Number(amount),
        payee: payee.trim() || null,
        payment_method: method || null,
        reference: reference.trim() || null,
        notes: notes.trim() || null,
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the expense.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="New Expense" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Factory *">
          <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)} disabled={scopeFactories.length === 1}>
            <option value="">— Select factory —</option>
            {scopeFactories.map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
          </select>
        </Field>
        <Field label="Category *">
          <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
            <option value="">— Select category —</option>
            {categories.map((c) => <option key={c.id} value={c.id}>{c.category_name}</option>)}
          </select>
        </Field>
        <Field label="Expense Date *">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="Amount (₦) *">
          <input type="number" min="0" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} />
        </Field>
        <Field label="Payee">
          <input value={payee} onChange={(e) => setPayee(e.target.value)} />
        </Field>
        <Field label="Payment Method">
          <select value={method} onChange={(e) => setMethod(e.target.value)}>
            <option value="">— Not set —</option>
            <option value="cash">Cash</option>
            <option value="bank_transfer">Bank Transfer</option>
            <option value="pos">POS</option>
            <option value="other">Other</option>
          </select>
        </Field>
        <Field label="Reference">
          <input value={reference} onChange={(e) => setReference(e.target.value)} />
        </Field>
      </div>
      <Field label="Description *">
        <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={2} />
      </Field>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Draft Expense'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Expense detail
// ============================================================

export function ExpenseDetailScreen({ expenseId }: { expenseId: string }) {
  const { hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('expenses.manage');
  const canApprove = hasPermission('expenses.approve');
  const [expense, setExpense] = useState<ExpenseRow | null>(null);
  const [payments, setPayments] = useState<ExpensePaymentRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [payOpen, setPayOpen] = useState(false);
  const [rejectOpen, setRejectOpen] = useState(false);
  const [editOpen, setEditOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const e = await fetchExpense(expenseId);
      if (!e) { setError('Expense not found.'); return; }
      setExpense(e);
      setPayments(await fetchExpensePaymentsFor(expenseId));
    } catch (err) {
      setError(toAppError(err, 'Could not load the expense.').friendly);
    } finally {
      setLoading(false);
    }
  }, [expenseId]);

  useEffect(() => { void load(); }, [load]);

  if (loading) return <Spinner label="Loading expense..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!expense) return null;

  const outstanding = expense.amount - expense.paid_amount;

  async function runAction(fn: () => Promise<unknown>, msg: string) {
    try {
      await fn();
      toast('success', msg);
      await load();
    } catch (err) {
      toast('error', toAppError(err, 'Action failed.').friendly);
    }
  }

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{expense.expense_number}</span>
          <Badge text={expense.status} tone={EXP_STATUS_TONE[expense.status]} />
          {['approved', 'paid'].includes(expense.status) ? (
            <Badge text={expense.payment_status} tone={PAY_TONE[expense.payment_status]} />
          ) : null}
        </div>
        <h2>{expense.expense_categories?.category_name}</h2>
        <p className="factory-hero-meta">
          {expense.factories?.name} · {expense.expense_date}
          {expense.payee ? ` · Payee: ${expense.payee}` : ''}
        </p>
        <p className="factory-hero-meta">{expense.description}</p>
        <p className="factory-hero-meta">
          Amount {formatMoney(expense.amount)} · Paid {formatMoney(expense.paid_amount)}
        </p>
        {outstanding > 0 && ['approved', 'paid'].includes(expense.status) ? (
          <p className="factory-hero-meta danger-text">Outstanding {formatMoney(outstanding)}</p>
        ) : null}

        {canManage || canApprove ? (
          <div className="btn-row">
            {canManage && expense.status === 'draft' ? (
              <>
                <button className="btn" onClick={() => setEditOpen(true)}>Edit</button>
                <button className="btn btn-primary" onClick={() => void runAction(() => submitExpense(expense.id), 'Expense submitted for approval.')}>Submit for Approval</button>
                <button className="btn btn-danger" onClick={() => void runAction(() => cancelExpense(expense.id), 'Expense cancelled.')}>Cancel</button>
              </>
            ) : null}
            {canApprove && expense.status === 'pending_approval' ? (
              <>
                <button className="btn btn-primary" onClick={() => void runAction(() => approveExpense(expense.id), 'Expense approved.')}>Approve</button>
                <button className="btn btn-danger" onClick={() => setRejectOpen(true)}>Reject</button>
              </>
            ) : null}
            {canManage && ['approved', 'paid'].includes(expense.status) && outstanding > 0 ? (
              <button className="btn btn-primary" onClick={() => setPayOpen(true)}>Record Payment</button>
            ) : null}
            {canApprove && ['paid', 'approved'].includes(expense.status) ? (
              <button className="btn btn-danger" onClick={() => void runAction(() => reverseExpense(expense.id), 'Expense reversed.')}>Reverse Expense</button>
            ) : null}
          </div>
        ) : null}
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
                  <span>
                    {p.payment_date} · {statusLabel(p.payment_method)} · {formatMoney(p.amount)}
                    {p.reference ? ` · Ref ${p.reference}` : ''}
                  </span>
                </div>
                <Badge text={p.status} tone={p.status === 'posted' ? 'success' : 'danger'} />
                {canApprove && p.status === 'posted' ? (
                  <button
                    className="btn btn-sm"
                    onClick={() => void runAction(() => reverseExpensePayment(p.id), `Payment ${p.payment_number} reversed.`)}
                  >
                    Reverse
                  </button>
                ) : null}
              </li>
            ))}
          </ul>
        )}
        <p className="card-note">Payments are recorded and reversed only through controlled server functions. History is preserved.</p>
      </Card>

      <Card title="Navigation">
        <div className="btn-row">
          <button className="btn" onClick={() => navigate('/expenses')}>Back to Expenses</button>
        </div>
      </Card>

      {payOpen ? (
        <PayExpenseModal
          expense={expense}
          outstanding={outstanding}
          onClose={() => setPayOpen(false)}
          onSaved={async () => { setPayOpen(false); toast('success', 'Payment recorded.'); await load(); }}
        />
      ) : null}
      {rejectOpen ? (
        <RejectModal
          onClose={() => setRejectOpen(false)}
          onSaved={async (reason) => {
            setRejectOpen(false);
            await runAction(() => rejectExpense(expense.id, reason), 'Expense rejected.');
          }}
        />
      ) : null}
      {editOpen ? (
        <EditExpenseModal
          expense={expense}
          onClose={() => setEditOpen(false)}
          onSaved={async () => { setEditOpen(false); toast('success', 'Expense updated.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function PayExpenseModal({
  expense,
  outstanding,
  onClose,
  onSaved,
}: {
  expense: ExpenseRow;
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
    if ((Number(amount) || 0) <= 0) { setFormError('Payment amount must be greater than zero.'); return; }
    setSaving(true);
    try {
      await postExpensePayment({
        expense_id: expense.id,
        amount: Number(amount),
        payment_date: date,
        payment_method: method,
        reference: reference.trim() || null,
        notes: notes.trim() || null,
      });
      await logAudit({ action: 'payment', module: 'expense_payment', record_id: expense.expense_number, new_value: { amount: Number(amount) } });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not record the payment.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Record Payment — ${expense.expense_number}`} onClose={onClose}>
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

function RejectModal({ onClose, onSaved }: { onClose: () => void; onSaved: (reason: string) => Promise<void> }) {
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (!reason.trim()) { setFormError('A rejection reason is required.'); return; }
    setSaving(true);
    try {
      await onSaved(reason.trim());
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="Reject Expense" onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Rejection Reason *">
        <textarea value={reason} onChange={(e) => setReason(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-danger" onClick={save} disabled={saving}>
          {saving ? 'Rejecting...' : 'Reject Expense'}
        </button>
      </div>
    </Modal>
  );
}

function EditExpenseModal({
  expense,
  onClose,
  onSaved,
}: {
  expense: ExpenseRow;
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const [categories, setCategories] = useState<ExpenseCategory[]>([]);
  const [categoryId, setCategoryId] = useState(expense.category_id);
  const [date, setDate] = useState(expense.expense_date);
  const [description, setDescription] = useState(expense.description);
  const [amount, setAmount] = useState(String(expense.amount));
  const [payee, setPayee] = useState(expense.payee ?? '');
  const [reference, setReference] = useState(expense.reference ?? '');
  const [notes, setNotes] = useState(expense.notes ?? '');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchCategories().then((c) => setCategories(c.filter((x) => x.is_active))).catch(() => setCategories([]));
  }, []);

  async function save() {
    setFormError(null);
    if (!description.trim()) { setFormError('A description is required.'); return; }
    if ((Number(amount) || 0) <= 0) { setFormError('Amount must be greater than zero.'); return; }
    setSaving(true);
    try {
      await updateExpense(expense.id, {
        category_id: categoryId,
        expense_date: date,
        description: description.trim(),
        amount: Number(amount),
        payee: payee.trim() || null,
        reference: reference.trim() || null,
        notes: notes.trim() || null,
      });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not update the expense.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Edit ${expense.expense_number}`} onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Category *">
          <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
            {categories.map((c) => <option key={c.id} value={c.id}>{c.category_name}</option>)}
          </select>
        </Field>
        <Field label="Expense Date *">
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="Amount (₦) *">
          <input type="number" min="0" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} />
        </Field>
        <Field label="Payee">
          <input value={payee} onChange={(e) => setPayee(e.target.value)} />
        </Field>
        <Field label="Reference">
          <input value={reference} onChange={(e) => setReference(e.target.value)} />
        </Field>
      </div>
      <Field label="Description *">
        <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={2} />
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
// Expense categories
// ============================================================

export function ExpenseCategoriesScreen() {
  const { hasPermission, toast } = useApp();
  const canApprove = hasPermission('expenses.approve');
  const [rows, setRows] = useState<ExpenseCategory[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchCategories());
    } catch (err) {
      setError(toAppError(err, 'Could not load categories.').friendly);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      {canApprove ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Category</button>
      ) : null}
      {loading && rows.length === 0 ? (
        <Spinner label="Loading categories..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="dollar" title="No expense categories" />
      ) : (
        <ul className="row-list">
          {rows.map((c) => (
            <li key={c.id} className="warehouse-row">
              <div className="row-main">
                <strong>{c.category_name}</strong>
                <span>{c.category_code}{c.description ? ` · ${c.description}` : ''}</span>
              </div>
              <Badge text={c.is_active ? 'active' : 'inactive'} tone={c.is_active ? 'success' : 'muted'} />
              {canApprove ? (
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    try {
                      await updateCategory(c.id, { is_active: !c.is_active });
                      toast('success', `${c.category_name} ${c.is_active ? 'deactivated' : 'reactivated'}.`);
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not update the category.').friendly);
                    }
                  }}
                >
                  {c.is_active ? 'Deactivate' : 'Reactivate'}
                </button>
              ) : null}
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreateCategoryModal
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); toast('success', 'Category created.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreateCategoryModal({ onClose, onSaved }: { onClose: () => void; onSaved: () => Promise<void> }) {
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (!code.trim() || !name.trim()) { setFormError('Code and name are required.'); return; }
    setSaving(true);
    try {
      await createCategory({
        category_code: code.trim().toUpperCase(),
        category_name: name.trim(),
        description: description.trim() || null,
      });
      await logAudit({ action: 'create', module: 'expense_category', record_id: code.trim().toUpperCase() });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the category.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="New Expense Category" onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Category Code *" hint="Short uppercase code, e.g. ELEC">
        <input value={code} onChange={(e) => setCode(e.target.value)} />
      </Field>
      <Field label="Category Name *">
        <input value={name} onChange={(e) => setName(e.target.value)} />
      </Field>
      <Field label="Description">
        <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Category'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Expense payments list
// ============================================================

export function ExpensePaymentsScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<ExpensePaymentRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchExpensePayments({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load expense payments.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  const filtered = rows.filter((r) => {
    const s = search.trim().toLowerCase();
    return !s || r.payment_number.toLowerCase().includes(s) || (r.expenses?.expense_number ?? '').toLowerCase().includes(s);
  });

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search payment or expense number" />
      {loading && rows.length === 0 ? (
        <Spinner label="Loading payments..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="dollar" title="No expense payments" text="Payments are recorded from an approved expense." />
      ) : (
        <ul className="row-list">
          {filtered.map((p) => (
            <li key={p.id} className="warehouse-row">
              <div className="row-main">
                <strong>{p.payment_number}</strong>
                <span>
                  EXP {p.expenses?.expense_number} · {p.factories?.name} · {p.payment_date} · {statusLabel(p.payment_method)}
                </span>
              </div>
              <strong>{formatMoney(p.amount)}</strong>
              <Badge text={p.status} tone={p.status === 'posted' ? 'success' : 'danger'} />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

// ============================================================
// Financial periods
// ============================================================

export function FinancialPeriodsScreen() {
  const { hasPermission, toast } = useApp();
  const canApprove = hasPermission('expenses.approve');
  const [rows, setRows] = useState<FinancialPeriod[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchPeriods());
    } catch (err) {
      setError(toAppError(err, 'Could not load financial periods.').friendly);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      {loading && rows.length === 0 ? (
        <Spinner label="Loading financial periods..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="calendar" title="No financial periods" text="Period rows are created for months with activity." />
      ) : (
        <ul className="row-list">
          {rows.map((p) => (
            <li key={p.id} className="warehouse-row">
              <div className="row-main">
                <strong>{MONTH_NAMES[p.period_month - 1]} {p.period_year}</strong>
                <span>
                  {p.start_date} → {p.end_date}
                  {p.finalized_at ? ` · Finalized ${p.finalized_at.slice(0, 10)}` : ''}
                </span>
              </div>
              <Badge text={p.status} tone={p.status === 'finalized' ? 'success' : 'warn'} />
              {canApprove && p.status === 'open' ? (
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    try {
                      await finalizePeriod(p.period_year, p.period_month);
                      toast('success', 'Period finalized. Historical records in this month are now protected.');
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not finalize the period.').friendly);
                    }
                  }}
                >
                  Finalize
                </button>
              ) : null}
              {canApprove && p.status === 'finalized' ? (
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    try {
                      await reopenPeriod(p.period_year, p.period_month);
                      toast('info', 'Period reopened.');
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not reopen the period.').friendly);
                    }
                  }}
                >
                  Reopen
                </button>
              ) : null}
            </li>
          ))}
        </ul>
      )}
      <p className="card-note">
        Finalizing a period blocks new/edited expenses, payments and reversals dated in that month.
        All workflow items must be resolved before finalization.
      </p>
    </div>
  );
}

// ============================================================
// Financial reports (monthly operational summary)
// ============================================================

export function FinancialReportsScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<Awaited<ReturnType<typeof fetchMonthlyReport>>>([]);
  const [summary, setSummary] = useState<FinancialSummary | null>(null);
  const [expSummary, setExpSummary] = useState<ExpenseSummary | null>(null);
  const [year, setYear] = useState(new Date().getFullYear());
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [m, f, e] = await Promise.all([
        fetchMonthlyReport(factoryIds, year),
        fetchFinancialSummary(factoryIds),
        fetchExpenseSummary(factoryIds),
      ]);
      setRows(m);
      setSummary(f);
      setExpSummary(e);
    } catch (err) {
      setError(toAppError(err, 'Could not load the financial report.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, year]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      <div className="filter-bar">
        <select value={year} onChange={(e) => setYear(Number(e.target.value))}>
          {[2026, 2025].map((y) => <option key={y} value={y}>{y}</option>)}
        </select>
      </div>

      {loading ? (
        <Spinner label="Building financial report..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : (
        <>
          <Card title={`Operational Summary — ${MONTH_NAMES[new Date().getMonth()]} ${new Date().getFullYear()}`}>
            {summary ? (
              <>
                <div className="factory-hero-stats inv-stats">
                  <div>
                    <strong>{formatMoney(summary.salesThisMonth)}</strong>
                    <span>Sales this month</span>
                  </div>
                  <div>
                    <strong>{formatMoney(summary.purchasesThisMonth)}</strong>
                    <span>Purchases this month</span>
                  </div>
                  <div>
                    <strong>{formatMoney(summary.expensesThisMonth)}</strong>
                    <span>Operating expenses</span>
                  </div>
                </div>
                <div className="summary-chips">
                  <span className="chip chip-present">Customer payments: {formatMoney(summary.customerPaymentsThisMonth)}</span>
                  <span className="chip chip-present">Supplier payments: {formatMoney(summary.supplierPaymentsThisMonth)}</span>
                  {summary.customerOutstanding > 0 ? (
                    <span className="chip chip-absent">Customer outstanding: {formatMoney(summary.customerOutstanding)}</span>
                  ) : null}
                  {summary.supplierOutstanding > 0 ? (
                    <span className="chip chip-absent">Supplier outstanding: {formatMoney(summary.supplierOutstanding)}</span>
                  ) : null}
                  <span className="chip chip-late">Production material cost: {formatMoney(summary.productionMaterialCost)}</span>
                  {summary.wasteCost > 0 ? (
                    <span className="chip chip-absent">Waste cost: {formatMoney(summary.wasteCost)}</span>
                  ) : null}
                  <span className="chip chip-present">Expense payments: {formatMoney(summary.expensePaymentsThisMonth)}</span>
                </div>
              </>
            ) : <Spinner />}
            <p className="card-note">
              Operational summary only — NOT an audited accounting profit figure. Computed live from
              real sales, purchasing, production and expense records in scope.
            </p>
          </Card>

          <Card title="Expense Snapshot">
            {expSummary ? (
              <div className="summary-chips">
                <span className="chip chip-present">Expenses this month: {formatMoney(expSummary.expensesThisMonth)}</span>
                <span className="chip chip-late">Pending approval: {expSummary.pendingApproval}</span>
                <span className="chip chip-late">Approved unpaid: {expSummary.approvedUnpaid}</span>
                <span className="chip chip-present">Paid expenses: {expSummary.paidExpenses}</span>
                {expSummary.outstandingAmount > 0 ? (
                  <span className="chip chip-absent">Outstanding: {formatMoney(expSummary.outstandingAmount)}</span>
                ) : null}
              </div>
            ) : <Spinner />}
          </Card>

          <Card title={`Monthly Operational Summary — ${year}`}>
            {rows.length === 0 ? (
              <p className="card-note">No financial activity recorded for this year in scope.</p>
            ) : (
              <ul className="row-list">
                {rows.map((m) => (
                  <li key={m.month} className="warehouse-row">
                    <div className="row-main">
                      <strong>{m.month}</strong>
                      <span>
                        Sales {formatMoney(m.sales)} · Purchases {formatMoney(m.purchases)} ·
                        Material cost {formatMoney(m.productionMaterialCost)} · Expenses {formatMoney(m.expenses)}
                      </span>
                    </div>
                  </li>
                ))}
              </ul>
            )}
            <p className="card-note">
              Monthly figures are computed live from the authoritative transaction tables.
              Finalized periods protect the underlying records from modification.
            </p>
          </Card>
        </>
      )}
    </div>
  );
}
