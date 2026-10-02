import { useCallback, useEffect, useState } from 'react';
import { fetchAuditLogs } from '../lib/api';
import { Card, EmptyState, ErrorBox, Spinner, Badge } from '../components/ui';
import { formatMoney } from '../constants';
import type { AuditLog } from '../types';

const ACTION_TONES: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  signup: 'muted',
  provision: 'success',
  update: 'warn',
  create: 'success',
  delete: 'danger',
  login: 'success',
  logout: 'muted',
  post: 'success',
  approve: 'success',
  reject: 'danger',
  reverse: 'danger',
  cancel: 'danger',
  finalize: 'success',
  reopen: 'warn',
  activate: 'success',
};

const MODULE_LABEL: Record<string, string> = {
  sale: 'Sale',
  sale_fulfillment: 'Sales Fulfillment',
  sales_return: 'Sales Return',
  customer_payment: 'Customer Payment',
  purchase_receipt: 'Goods Receipt',
  supplier_payment: 'Supplier Payment',
  purchase_return: 'Purchase Return',
  production_batch: 'Production Batch',
  production_plan: 'Production Plan',
  production_waste: 'Production Waste',
  recipe_version: 'Recipe Version',
  expense: 'Expense',
  expense_payment: 'Expense Payment',
  expense_category: 'Expense Category',
  financial_period: 'Financial Period',
  journal_entry: 'Journal Entry',
  chart_of_accounts: 'Chart of Accounts',
  delivery: 'Delivery',
  payroll_run: 'Payroll Run',
  payroll_accounting: 'Payroll Accounting',
  distributor_award: 'Distributor Award',
  leave_record: 'Leave Record',
};

// Human-readable one-line summary built from the audit payload (raw JSON stays intact below)
function summarize(a: AuditLog): string[] {
  const v = (a.new_value ?? {}) as Record<string, unknown>;
  const lines: string[] = [];
  const mod = MODULE_LABEL[a.module ?? ''] ?? a.module ?? 'System';
  const label = MODULE_LABEL[a.module ?? '']
    ? `${mod} ${a.action.charAt(0).toUpperCase()}${a.action.slice(1)}`
    : `${(a.module ?? 'System').replace(/_/g, ' ')} — ${a.action}`;
  lines.push(label);
  if (v.amount !== undefined) lines.push(`Amount: ${formatMoney(Number(v.amount))}`);
  if (v.total !== undefined) lines.push(`Amount: ${formatMoney(Number(v.total))}`);
  if (v.sale !== undefined) lines.push(`Sale: ${String(v.sale)}`);
  if (v.expense !== undefined) lines.push(`Expense: ${String(v.expense)}`);
  if (v.original !== undefined) lines.push(`Original: ${String(v.original)}`);
  if (v.reversed_movements !== undefined) lines.push(`Reversed movements: ${String(v.reversed_movements)}`);
  if (v.lines !== undefined) lines.push(`Lines: ${String(v.lines)}`);
  if (v.reason !== undefined) lines.push(`Reason: ${String(v.reason)}`);
  if (v.period) lines.push(`Period: ${String(v.period)}`);
  if (v.from && v.to) lines.push(`Status: ${String(v.from)} → ${String(v.to)}`);
  if (v.quantity !== undefined) lines.push(`Quantity: ${String(v.quantity)}`);
  if (v.output !== undefined) lines.push(`Output: ${String(v.output)}`);
  return lines;
}

function AuditItem({ a }: { a: AuditLog }) {
  const [showRaw, setShowRaw] = useState(false);
  const summary = summarize(a);
  return (
    <li className="audit-item">
      <div className="audit-top">
        <Badge text={a.action} tone={ACTION_TONES[a.action] ?? 'muted'} />
        <span className="audit-module">{MODULE_LABEL[a.module ?? ''] ?? a.module ?? 'system'}</span>
        <time>{new Date(a.created_at).toLocaleString()}</time>
      </div>
      <span className="audit-user">{a.user_email ?? 'system'}</span>
      <div className="audit-summary">
        {summary.map((line, i) => (
          <div key={i} className={i === 0 ? 'audit-title' : 'audit-line'}>{line}</div>
        ))}
        {a.record_id ? <span className="audit-record">Record: {a.record_id}</span> : null}
      </div>
      {a.new_value ? (
        <>
          <button className="btn btn-sm" onClick={() => setShowRaw((s) => !s)}>
            {showRaw ? 'Hide Raw Data' : 'View Raw Data'}
          </button>
          {showRaw ? (
            <pre className="audit-payload">{JSON.stringify(a.new_value, null, 2)}</pre>
          ) : null}
        </>
      ) : null}
    </li>
  );
}

export function AuditLogScreen() {
  const [logs, setLogs] = useState<AuditLog[]>([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(true);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async (nextPage: number, append: boolean) => {
    setLoading(true);
    setError(null);
    try {
      const rows = await fetchAuditLogs(nextPage);
      setLogs((prev) => (append ? [...prev, ...rows] : rows));
      setHasMore(rows.length === 25);
      setPage(nextPage);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not load the audit log.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load(0, false);
  }, [load]);

  return (
    <div className="screen">
      <Card title="Audit Trail">
        <p className="card-note">
          Every important action is recorded with user, module, timestamp and values.
          Human-readable summaries are shown first; the complete raw JSON remains available
          for forensic use. Owner-only visibility, enforced by the database.
        </p>
      </Card>

      {loading && logs.length === 0 ? (
        <Spinner label="Loading audit log..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={() => load(0, false)} />
      ) : logs.length === 0 ? (
        <EmptyState icon="shield" title="No audit entries yet" />
      ) : (
        <ul className="audit-list">
          {logs.map((a) => <AuditItem key={a.id} a={a} />)}
        </ul>
      )}

      {hasMore && !loading ? (
        <button className="btn btn-block" onClick={() => load(page + 1, true)}>
          Load More
        </button>
      ) : null}
      {loading && logs.length > 0 ? <Spinner /> : null}
    </div>
  );
}
