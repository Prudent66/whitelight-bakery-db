// Post-launch reporting screens (Chapter 10 follow-up).
// Reports / Monthly Presentation / Distributor Performance — read-only views
// over the existing authoritative tables. No placeholder or hard-coded figures.
import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import { toAppError } from '../lib/api';
import { fetchAccountingSummary, fetchProfitLoss } from '../lib/accounting';
import {
  fetchReportBundle,
  fetchDistributorPerformance,
  rangeForMonth,
  type DistributorRow,
  type ReportsBundle,
  type ReportsRange,
} from '../lib/reports';
import { fetchAwards } from '../lib/operations';
import { fetchPeriods } from '../lib/finance';
import { Card, EmptyState, ErrorBox, Spinner, Badge } from '../components/ui';
import { formatMoney } from '../constants';

const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

function defaultRange(): ReportsRange {
  const now = new Date();
  const from = new Date(now.getFullYear(), now.getMonth(), 1);
  const pad = (n: number) => String(n).padStart(2, '0');
  return { from: `${from.getFullYear()}-${pad(from.getMonth() + 1)}-01`, to: `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate())}` };
}

function Stat({ label, value, tone }: { label: string; value: string; tone?: 'good' | 'warn' | 'bad' }) {
  return (
    <div className="stat-card">
      <div className={`stat-value${tone ? ` stat-${tone}` : ''}`}>{value}</div>
      <div className="stat-label">{label}</div>
    </div>
  );
}

function Chips({ items }: { items: { text: string; tone?: 'present' | 'late' | 'absent' }[] }) {
  if (!items.length) return null;
  return (
    <div className="summary-chips">
      {items.map((c, i) => (
        <span key={i} className={`chip chip-${c.tone ?? 'present'}`}>{c.text}</span>
      ))}
    </div>
  );
}

function useScopeFactoryIds() {
  const { scope, factories } = useApp();
  return useMemo(
    () =>
      scope.type === 'all'
        ? factories.map((f) => f.id)
        : scope.type === 'factory'
          ? [scope.factoryId]
          : scope.factoryIds,
    [scope, factories],
  );
}

// ---------- Reports ----------

export function ReportsScreen() {
  const factoryIds = useScopeFactoryIds();
  const { navigate, scope, factories } = useApp();
  const [range, setRange] = useState<ReportsRange>(defaultRange);
  const [bundle, setBundle] = useState<ReportsBundle | null>(null);
  const [pl, setPl] = useState<Awaited<ReturnType<typeof fetchProfitLoss>> | null>(null);
  const [acct, setAcct] = useState<Awaited<ReturnType<typeof fetchAccountingSummary>> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const scopeLabel = useMemo(
    () =>
      scope.type === 'all'
        ? 'All 7 Factories'
        : factories.find((f) => f.id === (scope.type === 'factory' ? scope.factoryId : scope.factoryIds[0]))?.name ?? 'Selected factories',
    [scope, factories],
  );

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [b, p, a] = await Promise.all([
        fetchReportBundle(factoryIds, range),
        fetchProfitLoss(factoryIds, range.from, range.to),
        fetchAccountingSummary(factoryIds),
      ]);
      setBundle(b);
      setPl(p);
      setAcct(a);
    } catch (err) {
      setError(toAppError(err, 'Could not load the report.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, range]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      <div className="filter-bar">
        <label className="field-label">From</label>
        <input type="date" value={range.from} onChange={(e) => setRange((r) => ({ ...r, from: e.target.value }))} />
        <label className="field-label">To</label>
        <input type="date" value={range.to} onChange={(e) => setRange((r) => ({ ...r, to: e.target.value }))} />
      </div>
      <p className="card-note">Scope: {scopeLabel}. Figures are computed live from real records in scope for the selected date range.</p>

      {loading ? (
        <Spinner label="Building reports..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : !bundle ? null : (
        <>
          <Card title="Sales">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(bundle.sales.net)}</strong><span>Net sales</span></div>
              <div><strong>{formatMoney(bundle.sales.paid)}</strong><span>Collected</span></div>
              <div><strong>{formatMoney(bundle.sales.outstanding)}</strong><span>Outstanding (period)</span></div>
            </div>
            <Chips items={[
              { text: `Sales orders: ${bundle.sales.count}` },
              { text: `Gross: ${formatMoney(bundle.sales.gross)}` },
              { text: `Returns: ${bundle.sales.returnsCount} (${formatMoney(bundle.sales.returnsValue)})`, tone: bundle.sales.returnsValue > 0 ? 'late' : 'present' },
              { text: `Customer payments: ${formatMoney(bundle.sales.customerPayments)}` },
              { text: `Customer outstanding (all open): ${formatMoney(bundle.sales.customerOutstandingCurrent)}` },
            ]} />
            <p className="card-note">Draft, cancelled and reversed sales are excluded. Net = gross − posted returns.</p>
          </Card>

          <Card title="Purchasing">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(bundle.purchasing.invoiceValue)}</strong><span>Supplier invoices</span></div>
              <div><strong>{formatMoney(bundle.purchasing.supplierPaid)}</strong><span>Supplier payments</span></div>
              <div><strong>{formatMoney(bundle.purchasing.supplierOutstanding)}</strong><span>Supplier outstanding</span></div>
            </div>
            <Chips items={[
              { text: `Purchase orders: ${bundle.purchasing.poCount} (${bundle.purchasing.poActive} active)` },
              { text: `Goods receipts posted: ${bundle.purchasing.receiptCount}` },
              { text: `Received inventory value: ${formatMoney(bundle.purchasing.receivedValue)}` },
            ]} />
            <p className="card-note">Supplier outstanding is the current open-invoice balance, not limited to the period.</p>
          </Card>

          <Card title="Inventory">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(bundle.inventory.value)}</strong><span>Inventory value</span></div>
              <div><strong>{String(bundle.inventory.lowCount)}</strong><span>Low stock items</span></div>
              <div><strong>{String(bundle.inventory.criticalCount)}</strong><span>Critical stock items</span></div>
            </div>
            <Chips items={[
              { text: `Stocked item/factory pairs: ${bundle.inventory.stockedItems}` },
              { text: `Near expiry: ${bundle.inventory.nearExpiryCount}`, tone: bundle.inventory.nearExpiryCount > 0 ? 'late' : 'present' },
              { text: `Expired: ${bundle.inventory.expiredCount}`, tone: bundle.inventory.expiredCount > 0 ? 'absent' : 'present' },
              { text: `Movements: ${bundle.inventory.movementsCount} (in ${formatMoney(bundle.inventory.movementsIn)} / out ${formatMoney(bundle.inventory.movementsOut)})` },
            ]} />
            <p className="card-note">Valuation uses weighted-average cost from inventory balances. Low/critical counts follow item reorder levels and minimum stock.</p>
          </Card>

          <Card title="Production">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{bundle.production.outputQty.toLocaleString()}</strong><span>Finished output</span></div>
              <div><strong>{formatMoney(bundle.production.consumptionCost)}</strong><span>Material consumption</span></div>
              <div><strong>{formatMoney(bundle.production.wasteValue)}</strong><span>Waste value</span></div>
            </div>
            <Chips items={[
              { text: `Batches in range: ${bundle.production.batches} (${bundle.production.completed} completed, ${bundle.production.inProgress} in progress)` },
              { text: `Waste quantity: ${bundle.production.wasteQty.toLocaleString()}`, tone: bundle.production.wasteQty > 0 ? 'late' : 'present' },
            ]} />
            <p className="card-note">Production cost is material-based (posted consumption at WAC). Output is measured in the batch unit.</p>
          </Card>

          <Card title="Expenses">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(bundle.expenses.total)}</strong><span>Expenses</span></div>
              <div><strong>{formatMoney(bundle.expenses.paymentsTotal)}</strong><span>Expense payments</span></div>
              <div><strong>{formatMoney(bundle.expenses.outstandingAmount)}</strong><span>Unpaid expenses</span></div>
            </div>
            <Chips items={[
              { text: `Expense records: ${bundle.expenses.count} (${bundle.expenses.approved} approved, ${bundle.expenses.paid} paid)` },
            ]} />
            {bundle.expenses.byCategory.length === 0 ? (
              <EmptyState icon="file" title="No expenses in the selected range" />
            ) : (
              <ul className="row-list">
                {bundle.expenses.byCategory.map((c) => (
                  <li key={c.name} className="row" style={{ cursor: 'default' }}>
                    <div className="row-main"><strong>{c.name}</strong></div>
                    <span className="chip chip-value">{formatMoney(c.amount)}</span>
                  </li>
                ))}
              </ul>
            )}
            <p className="card-note">Cancelled, reversed and rejected expenses are excluded.</p>
          </Card>

          <Card title="Accounting (Phase 8 engine)">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(pl?.revenue ?? 0)}</strong><span>Revenue (period)</span></div>
              <div><strong>{formatMoney(pl?.cogs ?? 0)}</strong><span>COGS (period)</span></div>
              <div><strong>{formatMoney(pl?.netResult ?? 0)}</strong><span>Net result (period)</span></div>
            </div>
            <Chips items={[
              { text: `Gross profit (period): ${formatMoney(pl?.grossProfit ?? 0)}` },
              { text: `Operating expenses (period): ${formatMoney(pl?.expenses ?? 0)}` },
              { text: `AR (ledger): ${formatMoney(acct?.ar ?? 0)}` },
              { text: `AP (ledger): ${formatMoney(acct?.ap ?? 0)}` },
              { text: `Trial balance: Dr ${formatMoney(acct?.totalDebit ?? 0)} / Cr ${formatMoney(acct?.totalCredit ?? 0)}` },
              { text: `Unposted source docs: ${acct?.unposted ?? 0}`, tone: (acct?.unposted ?? 0) > 0 ? 'late' : 'present' },
            ]} />
            <p className="card-note">
              Accounting figures come from the existing Phase 8 journal engine (posted journal lines only).
              Period figures are journal-date based; AR/AP and the trial balance are cumulative ledger positions.
            </p>
            <div className="btn-row">
              <button className="btn btn-sm" onClick={() => navigate('/trial-balance')}>Trial Balance</button>
              <button className="btn btn-sm" onClick={() => navigate('/profit-loss')}>Profit &amp; Loss</button>
              <button className="btn btn-sm" onClick={() => navigate('/balance-sheet')}>Balance Sheet</button>
              <button className="btn btn-sm" onClick={() => navigate('/general-ledger')}>General Ledger</button>
            </div>
          </Card>

          <Card title="Workforce & Operations">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{String(bundle.operations.employees)}</strong><span>Employees</span></div>
              <div><strong>{String(bundle.operations.deliveries.total)}</strong><span>Deliveries</span></div>
              <div><strong>{formatMoney(bundle.operations.payroll.gross)}</strong><span>Payroll gross</span></div>
            </div>
            <Chips items={[
              { text: `Active employees: ${bundle.operations.activeEmployees}` },
              ...Object.entries(bundle.operations.attendance).map(([k, v]) => ({ text: `Attendance ${k}: ${v}` })),
              { text: `Delivered: ${bundle.operations.deliveries.delivered} · failed: ${bundle.operations.deliveries.failed} · in flight: ${bundle.operations.deliveries.inFlight}` },
              { text: `Payroll runs: ${bundle.operations.payroll.runs} (net ${formatMoney(bundle.operations.payroll.net)})` },
            ]} />
            <p className="card-note">Attendance counts records dated in the range; deliveries by creation date; payroll by period month (cancelled/reversed runs excluded).</p>
          </Card>
        </>
      )}
    </div>
  );
}

// ---------- Monthly Presentation ----------

export function MonthlyPresentationScreen() {
  const factoryIds = useScopeFactoryIds();
  const { scope, factories } = useApp();
  const now = new Date();
  const [year, setYear] = useState(now.getFullYear());
  const [month, setMonth] = useState(now.getMonth() + 1);
  const [bundle, setBundle] = useState<ReportsBundle | null>(null);
  const [pl, setPl] = useState<Awaited<ReturnType<typeof fetchProfitLoss>> | null>(null);
  const [periodStatus, setPeriodStatus] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const range = useMemo(() => rangeForMonth(year, month), [year, month]);

  const scopeLabel = useMemo(
    () =>
      scope.type === 'all'
        ? 'All 7 Factories'
        : factories.find((f) => f.id === (scope.type === 'factory' ? scope.factoryId : scope.factoryIds[0]))?.name ?? 'Selected factories',
    [scope, factories],
  );

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [b, p, periods] = await Promise.all([
        fetchReportBundle(factoryIds, range),
        fetchProfitLoss(factoryIds, range.from, range.to),
        fetchPeriods(),
      ]);
      setBundle(b);
      setPl(p);
      const match = periods.find((x) => x.period_year === year && x.period_month === month);
      setPeriodStatus(match ? match.status : 'no period record');
    } catch (err) {
      setError(toAppError(err, 'Could not build the monthly presentation.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, range, year, month]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      <div className="filter-bar">
        <select value={month} onChange={(e) => setMonth(Number(e.target.value))}>
          {MONTHS.map((m, i) => <option key={m} value={i + 1}>{m}</option>)}
        </select>
        <select value={year} onChange={(e) => setYear(Number(e.target.value))}>
          {[now.getFullYear(), now.getFullYear() - 1, now.getFullYear() - 2].map((y) => <option key={y} value={y}>{y}</option>)}
        </select>
        <Badge
          text={periodStatus === 'finalized' ? 'Period finalized' : periodStatus === 'open' ? 'Period open' : 'No period record'}
          tone={periodStatus === 'finalized' ? 'success' : periodStatus === 'open' ? 'warn' : 'muted'}
        />
      </div>
      <p className="card-note">Management summary for {MONTHS[month - 1]} {year} — scope: {scopeLabel}. All figures are calculated from the actual underlying records.</p>

      {loading ? (
        <Spinner label="Building the monthly summary..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : !bundle ? null : (
        <>
          <Card title="Sales">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(bundle.sales.gross)}</strong><span>Gross sales</span></div>
              <div><strong>{formatMoney(bundle.sales.returnsValue)}</strong><span>Returns</span></div>
              <div><strong>{formatMoney(bundle.sales.net)}</strong><span>Net sales</span></div>
            </div>
            <Chips items={[
              { text: `Customer payments received: ${formatMoney(bundle.sales.customerPayments)}` },
              { text: `Customer outstanding (all open): ${formatMoney(bundle.sales.customerOutstandingCurrent)}` },
              { text: `Orders: ${bundle.sales.count}` },
            ]} />
          </Card>

          <Card title="Purchasing">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(bundle.purchasing.invoiceValue)}</strong><span>Purchases (invoices)</span></div>
              <div><strong>{formatMoney(bundle.purchasing.supplierPaid)}</strong><span>Supplier payments</span></div>
              <div><strong>{formatMoney(bundle.purchasing.supplierOutstanding)}</strong><span>Supplier outstanding</span></div>
            </div>
            <Chips items={[
              { text: `Purchase orders: ${bundle.purchasing.poCount}` },
              { text: `Goods receipts posted: ${bundle.purchasing.receiptCount}` },
              { text: `Received inventory value: ${formatMoney(bundle.purchasing.receivedValue)}` },
            ]} />
          </Card>

          <Card title="Production">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{bundle.production.outputQty.toLocaleString()}</strong><span>Finished goods produced</span></div>
              <div><strong>{formatMoney(bundle.production.consumptionCost)}</strong><span>Material consumption cost</span></div>
              <div><strong>{formatMoney(bundle.production.wasteValue)}</strong><span>Waste</span></div>
            </div>
            <Chips items={[
              { text: `Batches: ${bundle.production.batches} (${bundle.production.completed} completed)` },
              { text: `Variance indicator: output ${bundle.production.outputQty.toLocaleString()} vs consumption ${formatMoney(bundle.production.consumptionCost)}` },
            ]} />
          </Card>

          <Card title="Expenses">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(bundle.expenses.total)}</strong><span>Operating expenses</span></div>
              <div><strong>{formatMoney(bundle.expenses.paymentsTotal)}</strong><span>Expense payments</span></div>
              <div><strong>{formatMoney(bundle.expenses.outstandingAmount)}</strong><span>Outstanding expenses</span></div>
            </div>
            {bundle.expenses.byCategory.length > 0 ? (
              <ul className="row-list">
                {bundle.expenses.byCategory.slice(0, 5).map((c) => (
                  <li key={c.name} className="row" style={{ cursor: 'default' }}>
                    <div className="row-main"><strong>{c.name}</strong></div>
                    <span className="chip chip-value">{formatMoney(c.amount)}</span>
                  </li>
                ))}
              </ul>
            ) : (
              <EmptyState icon="file" title="No expenses recorded for this month" />
            )}
          </Card>

          <Card title="Accounting (journal engine)">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(pl?.revenue ?? 0)}</strong><span>Revenue</span></div>
              <div><strong>{formatMoney(pl?.cogs ?? 0)}</strong><span>COGS</span></div>
              <div><strong>{formatMoney(pl?.netResult ?? 0)}</strong><span>Accounting P&amp;L (month)</span></div>
            </div>
            <Chips items={[
              { text: `Operating expenses (journals): ${formatMoney(pl?.expenses ?? 0)}` },
              { text: `Gross profit: ${formatMoney(pl?.grossProfit ?? 0)}` },
            ]} />
            <p className="card-note">Accounting P&amp;L is computed from posted journal lines dated in {MONTHS[month - 1]} {year} via the existing Phase 8 engine. Operational figures above are not an audited profit.</p>
          </Card>

          <Card title="Inventory & Operations">
            <div className="factory-hero-stats inv-stats">
              <div><strong>{formatMoney(bundle.inventory.value)}</strong><span>Inventory value (current)</span></div>
              <div><strong>{String(bundle.operations.employees)}</strong><span>Employees</span></div>
              <div><strong>{String(bundle.operations.deliveries.delivered)}</strong><span>Deliveries completed</span></div>
            </div>
            <Chips items={[
              { text: `Stock movements: ${bundle.inventory.movementsCount} (in ${formatMoney(bundle.inventory.movementsIn)} / out ${formatMoney(bundle.inventory.movementsOut)})` },
              { text: `Low stock: ${bundle.inventory.lowCount} · critical: ${bundle.inventory.criticalCount}` },
              { text: `Near expiry: ${bundle.inventory.nearExpiryCount} · expired: ${bundle.inventory.expiredCount}`, tone: bundle.inventory.expiredCount > 0 ? 'absent' : 'present' },
              { text: `Payroll: ${bundle.operations.payroll.runs} run(s), gross ${formatMoney(bundle.operations.payroll.gross)}` },
              { text: `Deliveries failed: ${bundle.operations.deliveries.failed}`, tone: bundle.operations.deliveries.failed > 0 ? 'absent' : 'present' },
            ]} />
          </Card>
        </>
      )}
    </div>
  );
}

// ---------- Distributor Performance ----------

export function DistributorPerformanceScreen() {
  const factoryIds = useScopeFactoryIds();
  const { scope, factories } = useApp();
  const [range, setRange] = useState<ReportsRange>(defaultRange);
  const [distributor, setDistributor] = useState('all');
  const [rows, setRows] = useState<DistributorRow[]>([]);
  const [awards, setAwards] = useState<Awaited<ReturnType<typeof fetchAwards>>>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const scopeLabel = useMemo(
    () =>
      scope.type === 'all'
        ? 'All 7 Factories'
        : factories.find((f) => f.id === (scope.type === 'factory' ? scope.factoryId : scope.factoryIds[0]))?.name ?? 'Selected factories',
    [scope, factories],
  );

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [r, a] = await Promise.all([
        fetchDistributorPerformance(factoryIds, range),
        fetchAwards(factoryIds),
      ]);
      setRows(r);
      setAwards(a);
    } catch (err) {
      setError(toAppError(err, 'Could not load distributor performance.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds, range]);

  useEffect(() => { void load(); }, [load]);

  const filtered = useMemo(
    () => (distributor === 'all' ? rows : rows.filter((r) => r.customerId === distributor)),
    [rows, distributor],
  );

  const monthKey = `${range.from.slice(0, 7)}`;
  const awardsForPeriod = useMemo(
    () => awards.filter((a) => `${a.period_year}-${String(a.period_month).padStart(2, '0')}` === monthKey),
    [awards, monthKey],
  );

  return (
    <div className="screen">
      <div className="filter-bar">
        <label className="field-label">From</label>
        <input type="date" value={range.from} onChange={(e) => setRange((r) => ({ ...r, from: e.target.value }))} />
        <label className="field-label">To</label>
        <input type="date" value={range.to} onChange={(e) => setRange((r) => ({ ...r, to: e.target.value }))} />
        <select value={distributor} onChange={(e) => setDistributor(e.target.value)}>
          <option value="all">All distributors</option>
          {rows.map((r) => <option key={r.customerId} value={r.customerId}>{r.name}</option>)}
        </select>
      </div>
      <p className="card-note">
        Scope: {scopeLabel}. The ordering below is a factual sales-performance ranking by net sales for the selected
        period — it is informational only. Monthly distributor awards remain governed by the Awards module.
      </p>

      {loading ? (
        <Spinner label="Loading distributor performance..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="users" title="No distributor sales found for the selected period" />
      ) : (
        <Card title={`Distributors — ${range.from} to ${range.to}`}>
          <ul className="row-list">
            {filtered.map((r, i) => (
              <li key={r.customerId} className="row" style={{ cursor: 'default' }}>
                <span className="badge badge-muted">#{i + 1}</span>
                <div className="row-main">
                  <strong>{r.name}</strong>
                  <span>{r.orderCount} order(s) · {r.factories.join(', ') || '—'}</span>
                </div>
                <div className="badge-col">
                  <Badge text={`Net ${formatMoney(r.net)}`} tone="success" />
                  {r.returnsValue > 0 ? <Badge text={`Returns ${formatMoney(r.returnsValue)}`} tone="warn" /> : null}
                  {r.outstanding > 0 ? <Badge text={`Outstanding ${formatMoney(r.outstanding)}`} tone="danger" /> : null}
                </div>
              </li>
            ))}
          </ul>
          <p className="card-note">Gross sales exclude draft/cancelled/reversed orders; returns are posted sales returns; net = gross − returns. Outstanding is open balance on in-period orders.</p>
        </Card>
      )}

      {awardsForPeriod.length > 0 ? (
        <Card title={`Recorded awards — ${monthKey}`}>
          <ul className="row-list">
            {awardsForPeriod.map((a) => (
              <li key={a.id} className="row" style={{ cursor: 'default' }}>
                <div className="row-main">
                  <strong>{a.factories?.name ?? 'Factory'}</strong>
                  <span>{a.customers?.customer_name ?? '—'} · {a.gift_description || 'gift'}</span>
                </div>
                <Badge text={a.status} tone={a.status === 'finalized' ? 'success' : 'muted'} />
              </li>
            ))}
          </ul>
        </Card>
      ) : null}
    </div>
  );
}
