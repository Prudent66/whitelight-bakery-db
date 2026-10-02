import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import { logAudit, toAppError } from '../lib/api';
import {
  createAccount,
  fetchAccounts,
  fetchApAging,
  fetchArAging,
  fetchAccountingSummary,
  fetchJournalLines,
  fetchJournals,
  fetchLedgerLines,
  fetchProfitLoss,
  fetchReconciliation,
  fetchTrialBalance,
  fetchUnpostedItems,
  postSource,
  reverseJournal,
  updateAccount,
  type LedgerLine,
} from '../lib/accounting';
import { Badge, Card, EmptyState, ErrorBox, Field, Modal, Spinner } from '../components/ui';
import { formatMoney } from '../constants';
import type {
  Account,
  AgingRow,
  JournalEntryRow,
  JournalLine,
  TrialBalanceRow,
} from '../types';

const ACCOUNT_TYPE_LABEL: Record<string, string> = {
  asset: 'Asset',
  liability: 'Liability',
  equity: 'Equity',
  revenue: 'Revenue',
  cogs: 'Cost of Goods Sold',
  expense: 'Operating Expense',
};

const JE_STATUS_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  draft: 'muted',
  posted: 'success',
  reversed: 'danger',
};

// ============================================================
// Accounting dashboard
// ============================================================

export function AccountingDashboardScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('accounting.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [summary, setSummary] = useState<Awaited<ReturnType<typeof fetchAccountingSummary>> | null>(null);
  const [unposted, setUnposted] = useState<Awaited<ReturnType<typeof fetchUnpostedItems>>>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [posting, setPosting] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [s, u] = await Promise.all([
        fetchAccountingSummary(factoryIds),
        fetchUnpostedItems(factoryIds),
      ]);
      setSummary(s);
      setUnposted(u);
    } catch (err) {
      setError(toAppError(err, 'Could not load the accounting dashboard.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  async function postOne(rpc: string, id: string, label: string) {
    setPosting(id);
    try {
      const num = await postSource(rpc, id);
      toast('success', `Posted ${num}.`);
      await load();
    } catch (err) {
      toast('error', toAppError(err, `Could not post ${label}.`).friendly);
    } finally {
      setPosting(null);
    }
  }

  if (loading && !summary) return <Spinner label="Loading accounting..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;

  return (
    <div className="screen">
      <Card title="Posted Accounting Data">
        {summary ? (
          <>
            <div className="factory-hero-stats inv-stats">
              <div>
                <strong>{formatMoney(summary.revenue)}</strong>
                <span>Revenue</span>
              </div>
              <div>
                <strong>{formatMoney(summary.cogs)}</strong>
                <span>COGS</span>
              </div>
              <div>
                <strong>{formatMoney(summary.grossProfit)}</strong>
                <span>Gross profit</span>
              </div>
            </div>
            <div className="factory-hero-stats inv-stats">
              <div>
                <strong>{formatMoney(summary.expenses)}</strong>
                <span>Operating expenses</span>
              </div>
              <div>
                <strong>{formatMoney(summary.netResult)}</strong>
                <span>Net result</span>
              </div>
              <div>
                <strong>{summary.totalDebit === summary.totalCredit ? 'Balanced' : 'IMBALANCED'}</strong>
                <span>Trial balance</span>
              </div>
            </div>
            <div className="summary-chips">
              <span className="chip chip-present">Cash {formatMoney(summary.cash)}</span>
              <span className="chip chip-present">Bank {formatMoney(summary.bank)}</span>
              {summary.ar > 0 ? <span className="chip chip-absent">AR {formatMoney(summary.ar)}</span> : null}
              {summary.ap > 0 ? <span className="chip chip-absent">AP {formatMoney(summary.ap)}</span> : null}
              <span className="chip chip-late">RM inventory {formatMoney(summary.inventoryRm)}</span>
              <span className="chip chip-late">FG inventory {formatMoney(summary.inventoryFg)}</span>
            </div>
          </>
        ) : (
          <Spinner />
        )}
        <p className="card-note">POSTED ACCOUNTING DATA — computed only from posted journal entries. The operational modules remain authoritative for business data.</p>
      </Card>

      <Card title={`Unposted Operational Documents (${summary?.unposted ?? 0})`}>
        {canManage ? (
          unposted.length === 0 ? (
            <p className="card-note">All eligible operational documents are posted.</p>
          ) : (
            unposted.map((group) => (
              <div key={group.key}>
                <p className="card-note"><strong>{group.label}</strong> ({group.items.length})</p>
                <ul className="row-list">
                  {group.items.slice(0, 8).map((it) => (
                    <li key={it.id} className="warehouse-row">
                      <div className="row-main"><strong>{it.label}</strong></div>
                      <button
                        className="btn btn-sm"
                        disabled={posting === it.id}
                        onClick={() => void postOne(group.rpc, it.id, group.label)}
                      >
                        {posting === it.id ? 'Posting...' : 'Post'}
                      </button>
                    </li>
                  ))}
                  {group.items.length > 8 ? (
                    <li className="card-note">…and {group.items.length - 8} more</li>
                  ) : null}
                </ul>
              </div>
            ))
          )
        ) : (
          <p className="card-note">You do not have permission to post accounting journals.</p>
        )}
        <p className="card-note">
          Each posting creates a balanced double-entry journal referencing the existing operational
          transaction. Duplicate postings are rejected by the database.
        </p>
      </Card>
    </div>
  );
}

// ============================================================
// Chart of accounts
// ============================================================

export function ChartOfAccountsScreen() {
  const { hasPermission, toast } = useApp();
  const canManage = hasPermission('accounting.manage');
  const [rows, setRows] = useState<Account[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchAccounts());
    } catch (err) {
      setError(toAppError(err, 'Could not load accounts.').friendly);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Account</button>
      ) : null}
      {loading && rows.length === 0 ? (
        <Spinner label="Loading chart of accounts..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : (
        <ul className="row-list">
          {rows.map((a) => (
            <li key={a.id} className="warehouse-row">
              <div className="row-main">
                <strong>{a.account_code} · {a.account_name}</strong>
                <span>
                  {ACCOUNT_TYPE_LABEL[a.account_type]} · {a.normal_balance}
                  {a.is_system_account ? ' · system' : ''}
                </span>
              </div>
              <Badge text={a.is_active ? 'active' : 'inactive'} tone={a.is_active ? 'success' : 'muted'} />
              {canManage && a.is_active ? (
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    try {
                      await updateAccount(a.id, { is_active: false });
                      await logAudit({ action: 'deactivate', module: 'chart_of_accounts', record_id: a.account_code });
                      toast('success', `${a.account_name} deactivated.`);
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not deactivate the account.').friendly);
                    }
                  }}
                >
                  Deactivate
                </button>
              ) : null}
              {canManage && !a.is_active ? (
                <button
                  className="btn btn-sm"
                  onClick={async () => {
                    try {
                      await updateAccount(a.id, { is_active: true });
                      toast('success', `${a.account_name} reactivated.`);
                      await load();
                    } catch (err) {
                      toast('error', toAppError(err, 'Could not reactivate the account.').friendly);
                    }
                  }}
                >
                  Reactivate
                </button>
              ) : null}
            </li>
          ))}
        </ul>
      )}

      {createOpen ? (
        <CreateAccountModal
          accounts={rows}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); toast('success', 'Account created.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreateAccountModal({
  accounts,
  onClose,
  onSaved,
}: {
  accounts: Account[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const parents = accounts.filter((a) => !a.parent_account_id);
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [type, setType] = useState('expense');
  const [normalBalance, setNormalBalance] = useState('debit');
  const [parentId, setParentId] = useState('');
  const [description, setDescription] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (!code.trim() || !name.trim()) { setFormError('Code and name are required.'); return; }
    setSaving(true);
    try {
      await createAccount({
        account_code: code.trim(),
        account_name: name.trim(),
        account_type: type,
        normal_balance: normalBalance,
        parent_account_id: parentId || null,
        description: description.trim() || null,
      });
      await logAudit({ action: 'create', module: 'chart_of_accounts', record_id: code.trim() });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the account.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="New Account" onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Account Code *">
        <input value={code} onChange={(e) => setCode(e.target.value)} />
      </Field>
      <Field label="Account Name *">
        <input value={name} onChange={(e) => setName(e.target.value)} />
      </Field>
      <Field label="Account Type *">
        <select
          value={type}
          onChange={(e) => {
            setType(e.target.value);
            setNormalBalance(['liability', 'equity', 'revenue'].includes(e.target.value) ? 'credit' : 'debit');
          }}
        >
          {Object.entries(ACCOUNT_TYPE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
      </Field>
      <Field label="Normal Balance *">
        <select value={normalBalance} onChange={(e) => setNormalBalance(e.target.value)}>
          <option value="debit">Debit</option>
          <option value="credit">Credit</option>
        </select>
      </Field>
      <Field label="Parent Account">
        <select value={parentId} onChange={(e) => setParentId(e.target.value)}>
          <option value="">— None (top level) —</option>
          {parents.map((p) => <option key={p.id} value={p.id}>{p.account_code} · {p.account_name}</option>)}
        </select>
      </Field>
      <Field label="Description">
        <textarea value={description} onChange={(e) => setDescription(e.target.value)} rows={2} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Account'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Journals
// ============================================================

export function JournalsScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('accounting.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<JournalEntryRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [expanded, setExpanded] = useState<string | null>(null);
  const [lines, setLines] = useState<JournalLine[]>([]);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchJournals({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load journals.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  async function toggle(journalId: string) {
    if (expanded === journalId) { setExpanded(null); return; }
    setExpanded(journalId);
    try {
      setLines(await fetchJournalLines(journalId));
    } catch (err) {
      toast('error', toAppError(err, 'Could not load journal lines.').friendly);
    }
  }

  return (
    <div className="screen">
      {loading && rows.length === 0 ? (
        <Spinner label="Loading journals..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="file" title="No journals" text="Post operational documents from the Accounting dashboard." />
      ) : (
        <ul className="row-list">
          {rows.map((j) => (
            <li key={j.id}>
              <div className="warehouse-row">
                <button className="row" style={{ flex: 1 }} onClick={() => void toggle(j.id)}>
                  <div className="row-main">
                    <strong>{j.journal_number}</strong>
                    <span>
                      {j.journal_date} · {j.description.slice(0, 44)} · {formatMoney(j.total_debit)}
                    </span>
                  </div>
                  <Badge text={j.status} tone={JE_STATUS_TONE[j.status]} />
                </button>
                {canManage && j.status === 'posted' ? (
                  <button
                    className="btn btn-sm"
                    onClick={async () => {
                      try {
                        const num = await reverseJournal(j.id);
                        await logAudit({ action: 'reverse', module: 'journal_entry', record_id: num, new_value: { original: j.journal_number } });
                        toast('success', `${j.journal_number} reversed as ${num}.`);
                        await load();
                      } catch (err) {
                        toast('error', toAppError(err, 'Could not reverse the journal.').friendly);
                      }
                    }}
                  >
                    Reverse
                  </button>
                ) : null}
              </div>
              {expanded === j.id ? (
                <ul className="row-list">
                  {lines.filter((l) => l.journal_entry_id === j.id).map((l) => (
                    <li key={l.id} className="warehouse-row">
                      <div className="row-main">
                        <strong>{l.chart_of_accounts?.account_code} · {l.chart_of_accounts?.account_name}</strong>
                        <span>{l.description ?? ''}</span>
                      </div>
                      {l.debit > 0 ? <strong>DR {formatMoney(l.debit)}</strong> : <strong>CR {formatMoney(l.credit)}</strong>}
                    </li>
                  ))}
                </ul>
              ) : null}
            </li>
          ))}
        </ul>
      )}
      <p className="card-note">Posted journals are immutable. Reversals create a mirror entry referencing the original.</p>
    </div>
  );
}

// ============================================================
// General ledger
// ============================================================

export function GeneralLedgerScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [accountId, setAccountId] = useState('');
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [lines, setLines] = useState<LedgerLine[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setAccounts(await fetchAccounts());
      setLines(await fetchLedgerLines({
        factoryIds,
        accountId: accountId || undefined,
        fromDate: fromDate || undefined,
        toDate: toDate || undefined,
      }));
    } catch (err) {
      setError(toAppError(err, 'Could not load the general ledger.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, accountId, fromDate, toDate]);

  useEffect(() => { void load(); }, [load]);

  let running = 0;
  return (
    <div className="screen">
      <div className="filter-bar">
        <select value={accountId} onChange={(e) => setAccountId(e.target.value)}>
          <option value="">All accounts</option>
          {accounts.map((a) => <option key={a.id} value={a.id}>{a.account_code} · {a.account_name}</option>)}
        </select>
        <input type="date" value={fromDate} onChange={(e) => setFromDate(e.target.value)} />
        <input type="date" value={toDate} onChange={(e) => setToDate(e.target.value)} />
      </div>

      {loading && lines.length === 0 ? (
        <Spinner label="Building the general ledger..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : lines.length === 0 ? (
        <EmptyState icon="file" title="No ledger activity" text="Posted journals will appear here." />
      ) : (
        <ul className="row-list">
          {lines.map((l) => {
            running += l.debit - l.credit;
            return (
              <li key={l.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{l.journal_entries?.journal_number} · {l.chart_of_accounts?.account_code}</strong>
                  <span>
                    {l.journal_entries?.journal_date} · {l.journal_entries?.description.slice(0, 40)}
                  </span>
                </div>
                <div style={{ textAlign: 'right' }}>
                  {l.debit > 0 ? <div>DR {formatMoney(l.debit)}</div> : <div>CR {formatMoney(l.credit)}</div>}
                  <span className="perf-comments">Balance {formatMoney(running)}</span>
                </div>
              </li>
            );
          })}
        </ul>
      )}
      <p className="card-note">Running balance {accountId ? 'for the selected account' : 'across all accounts'}; posted history is read-only. Ledger is limited to the most recent 500 journals in range.</p>
    </div>
  );
}

// ============================================================
// Trial balance / P&L / Balance sheet
// ============================================================

export function TrialBalanceScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [data, setData] = useState<Awaited<ReturnType<typeof fetchTrialBalance>> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await fetchTrialBalance({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load the trial balance.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  if (loading && !data) return <Spinner label="Building trial balance..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!data) return null;

  return (
    <div className="screen">
      <Card title="Trial Balance (posted journals)">
        <ul className="row-list">
          {data.rows.map((r: TrialBalanceRow) => (
            <li key={r.account.id} className="warehouse-row">
              <div className="row-main">
                <strong>{r.account.account_code} · {r.account.account_name}</strong>
              </div>
              {r.debit > 0 ? <strong>DR {formatMoney(r.debit)}</strong> : <strong>CR {formatMoney(r.credit)}</strong>}
            </li>
          ))}
        </ul>
        <div className="factory-hero-stats inv-stats">
          <div><strong>{formatMoney(data.totalDebit)}</strong><span>Total debits</span></div>
          <div><strong>{formatMoney(data.totalCredit)}</strong><span>Total credits</span></div>
          <div>
            <strong className={data.totalDebit === data.totalCredit ? undefined : 'danger-text'}>
              {data.totalDebit === data.totalCredit ? 'BALANCED' : 'IMBALANCED'}
            </strong>
            <span>Status</span>
          </div>
        </div>
        <p className="card-note">POSTED ACCOUNTING DATA only. Discrepancies are never hidden.</p>
      </Card>
    </div>
  );
}

export function ProfitLossScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [data, setData] = useState<Awaited<ReturnType<typeof fetchProfitLoss>> | null>(null);
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await fetchProfitLoss(factoryIds, fromDate || undefined, toDate || undefined));
    } catch (err) {
      setError(toAppError(err, 'Could not load the P&L.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, fromDate, toDate]);

  useEffect(() => { void load(); }, [load]);

  if (loading && !data) return <Spinner label="Building P&L..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!data) return null;

  return (
    <div className="screen">
      <div className="filter-bar">
        <input type="date" value={fromDate} onChange={(e) => setFromDate(e.target.value)} />
        <input type="date" value={toDate} onChange={(e) => setToDate(e.target.value)} />
      </div>
      <Card title="Profit &amp; Loss (posted journals)">
        <div className="factory-hero-stats inv-stats">
          <div><strong>{formatMoney(data.revenue)}</strong><span>Revenue</span></div>
          <div><strong>{formatMoney(data.cogs)}</strong><span>COGS</span></div>
          <div><strong>{formatMoney(data.grossProfit)}</strong><span>Gross profit</span></div>
        </div>
        <div className="factory-hero-stats inv-stats">
          <div><strong>{formatMoney(data.expenses)}</strong><span>Operating expenses</span></div>
          <div>
            <strong className={data.netResult >= 0 ? undefined : 'danger-text'}>
              {formatMoney(data.netResult)}
            </strong>
            <span>Net result</span>
          </div>
        </div>
        <p className="card-note">
          Formal accounting P&L from posted journal entries only — distinct from the Phase 7
          operational summary. Revenue net of returns; COGS at weighted-average cost.
        </p>
      </Card>
    </div>
  );
}

export function BalanceSheetScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [tb, setTb] = useState<Awaited<ReturnType<typeof fetchTrialBalance>> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setTb(await fetchTrialBalance({ factoryIds }));
    } catch (err) {
      setError(toAppError(err, 'Could not load the balance sheet.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  if (loading && !tb) return <Spinner label="Building balance sheet..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!tb) return null;

  const assets = tb.rows.filter((r) => r.account.account_type === 'asset');
  const liabilities = tb.rows.filter((r) => r.account.account_type === 'liability');
  const equity = tb.rows.filter((r) => r.account.account_type === 'equity');
  const sum = (rows: TrialBalanceRow[]) =>
    rows.reduce((s, r) => s + (r.account.normal_balance === 'credit' ? r.credit - r.debit : r.debit - r.credit), 0);
  const revenue = sum(tb.rows.filter((r) => r.account.account_type === 'revenue'));
  const cogs = sum(tb.rows.filter((r) => r.account.account_type === 'cogs'));
  const expenses = sum(tb.rows.filter((r) => r.account.account_type === 'expense'));
  const currentResult = revenue - cogs - expenses;
  const assetsTotal = sum(assets);
  const liabTotal = sum(liabilities);
  const eqTotal = sum(equity);
  const difference = assetsTotal - (liabTotal + eqTotal + currentResult);

  return (
    <div className="screen">
      <Card title="Balance Sheet (posted journals)">
        <p className="card-note"><strong>ASSETS</strong></p>
        <ul className="row-list">
          {assets.map((r) => (
            <li key={r.account.id} className="warehouse-row">
              <div className="row-main"><strong>{r.account.account_code} · {r.account.account_name}</strong></div>
              <strong>{formatMoney(r.debit - r.credit)}</strong>
            </li>
          ))}
          <li className="warehouse-row"><div className="row-main"><strong>Total Assets</strong></div><strong>{formatMoney(assetsTotal)}</strong></li>
        </ul>
        <p className="card-note"><strong>LIABILITIES</strong></p>
        <ul className="row-list">
          {liabilities.map((r) => (
            <li key={r.account.id} className="warehouse-row">
              <div className="row-main"><strong>{r.account.account_code} · {r.account.account_name}</strong></div>
              <strong>{formatMoney(r.credit - r.debit)}</strong>
            </li>
          ))}
          <li className="warehouse-row"><div className="row-main"><strong>Total Liabilities</strong></div><strong>{formatMoney(liabTotal)}</strong></li>
        </ul>
        <p className="card-note"><strong>EQUITY</strong></p>
        <ul className="row-list">
          {equity.map((r) => (
            <li key={r.account.id} className="warehouse-row">
              <div className="row-main"><strong>{r.account.account_code} · {r.account.account_name}</strong></div>
              <strong>{formatMoney(r.credit - r.debit)}</strong>
            </li>
          ))}
          <li className="warehouse-row"><div className="row-main"><strong>Current Period Result</strong></div><strong>{formatMoney(currentResult)}</strong></li>
          <li className="warehouse-row"><div className="row-main"><strong>Total Equity</strong></div><strong>{formatMoney(eqTotal + currentResult)}</strong></li>
        </ul>
        <div className="factory-hero-stats inv-stats">
          <div><strong>{formatMoney(assetsTotal)}</strong><span>Assets</span></div>
          <div><strong>{formatMoney(liabTotal + eqTotal + currentResult)}</strong><span>Liabilities + Equity</span></div>
          <div>
            <strong className={difference === 0 ? undefined : 'danger-text'}>
              {difference === 0 ? 'BALANCED' : `DIFF ${formatMoney(difference)}`}
            </strong>
            <span>Equation check</span>
          </div>
        </div>
        <p className="card-note">
          If the equation does not balance, the difference is shown in red. This happens when
          operational documents are partially posted (e.g. revenue posted but COGS not yet).
          Nothing is ever auto-balanced.
        </p>
      </Card>
    </div>
  );
}

// ============================================================
// AR / AP aging
// ============================================================

function AgingTable({ title, rows, note }: { title: string; rows: AgingRow[]; note: string }) {
  return (
    <Card title={title}>
      {rows.length === 0 ? (
        <p className="card-note">No outstanding balances.</p>
      ) : (
        <ul className="row-list">
          {rows.map((r) => (
            <li key={r.party_id} className="warehouse-row">
              <div className="row-main">
                <strong>{r.party_name}</strong>
                <span>
                  {r.factory_name} · Current {formatMoney(r.buckets.current)} · 1-30 {formatMoney(r.buckets.d1_30)} ·
                  31-60 {formatMoney(r.buckets.d31_60)} · 61-90 {formatMoney(r.buckets.d61_90)} ·
                  90+ {formatMoney(r.buckets.d90plus)}
                </span>
              </div>
              <strong className={r.overdue > 0 ? 'danger-text' : undefined}>
                {formatMoney(r.outstanding)}
              </strong>
            </li>
          ))}
        </ul>
      )}
      <p className="card-note">{note}</p>
    </Card>
  );
}

export function AccountsReceivableScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<AgingRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchArAging(factoryIds));
    } catch (err) {
      setError(toAppError(err, 'Could not load AR.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  if (loading && rows.length === 0) return <Spinner label="Loading accounts receivable..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  return <AgingTable title="Accounts Receivable — Aging" rows={rows} note="From the authoritative Phase 5 sales/payments data. Overdue amounts are shown in red with the total." />;
}

export function AccountsPayableScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<AgingRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchApAging(factoryIds));
    } catch (err) {
      setError(toAppError(err, 'Could not load AP.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  if (loading && rows.length === 0) return <Spinner label="Loading accounts payable..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  return <AgingTable title="Accounts Payable — Aging" rows={rows} note="From the authoritative Phase 4 supplier invoices/payments. Overdue amounts are shown in red." />;
}

// ============================================================
// Reconciliation
// ============================================================

export function ReconciliationScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [data, setData] = useState<Awaited<ReturnType<typeof fetchReconciliation>> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await fetchReconciliation(factoryIds));
    } catch (err) {
      setError(toAppError(err, 'Could not run reconciliation.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  if (loading && !data) return <Spinner label="Running reconciliation..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!data) return null;

  const row = (label: string, v: { accounting: number; operational: number; difference: number }) => (
    <li className="warehouse-row">
      <div className="row-main">
        <strong>{label}</strong>
        <span>Accounting {formatMoney(v.accounting)} · Operational {formatMoney(v.operational)}</span>
      </div>
      <strong className={v.difference !== 0 ? 'danger-text' : undefined}>
        {v.difference === 0 ? 'MATCHED' : `DIFF ${formatMoney(v.difference)}`}
      </strong>
    </li>
  );

  return (
    <div className="screen">
      <Card title="Accounting vs Operational Reconciliation">
        <ul className="row-list">
          {row('Accounts Receivable', data.ar)}
          {row('Accounts Payable', data.ap)}
          {row('Revenue (Sales)', data.revenue)}
        </ul>
        <p className="card-note">
          Differences are expected until all operational documents are posted to accounting.
          Figures are never silently adjusted — post the outstanding documents from the Accounting
          dashboard, then re-run this reconciliation.
        </p>
      </Card>
    </div>
  );
}
