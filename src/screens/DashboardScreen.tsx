import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchDashboard,
  fetchInventorySummary,
  fetchWorkforceSummary,
  type DashboardData,
} from '../lib/api';
import { fetchPurchasingSummary } from '../lib/purchasing';
import { fetchSalesSummary } from '../lib/sales';
import { fetchProductionSummary } from '../lib/production';
import { fetchExpenseSummary, fetchFinancialSummary } from '../lib/finance';
import { Card, EmptyState, ErrorBox, Modal, Spinner, StatCard, Badge } from '../components/ui';
import { Icon } from '../components/Icon';
import { scopeLabelText } from '../components/scopeLabel';
import { formatMoney } from '../constants';
import type { ExpenseSummary, FinancialSummary, InventorySummary, ProductionSummary, PurchasingSummary, SalesSummary, Scope } from '../types';

function ScopeSelector() {
  const { scope, setScope, factories, isOwner } = useApp();
  const [open, setOpen] = useState(false);
  const [selected, setSelected] = useState<Set<string>>(new Set());

  if (!isOwner) return null;

  function openModal() {
    setSelected(
      new Set(scope.type === 'multi' ? scope.factoryIds : scope.type === 'factory' ? [scope.factoryId] : []),
    );
    setOpen(true);
  }

  function apply() {
    if (selected.size === 0) setScope({ type: 'all' });
    else if (selected.size === 1) setScope({ type: 'factory', factoryId: [...selected][0] });
    else setScope({ type: 'multi', factoryIds: [...selected] });
    setOpen(false);
  }

  return (
    <>
      <div className="scope-bar">
        <button
          className={`scope-option ${scope.type === 'all' ? 'active' : ''}`}
          onClick={() => setScope({ type: 'all' })}
        >
          All Factories
        </button>
        <button className="scope-option" onClick={openModal}>
          <Icon name="check" size={14} />
          {scope.type === 'all' ? 'Select Factories' : 'Change Selection'}
        </button>
      </div>

      <Modal open={open} title="Select Factories" onClose={() => setOpen(false)}>
        <p className="modal-hint">Choose one or more factories for the dashboard scope.</p>
        <div className="check-list">
          {factories.map((f) => (
            <label key={f.id} className="check-row">
              <input
                type="checkbox"
                checked={selected.has(f.id)}
                onChange={(e) => {
                  const next = new Set(selected);
                  if (e.target.checked) next.add(f.id);
                  else next.delete(f.id);
                  setSelected(next);
                }}
              />
              <span>{f.name}</span>
            </label>
          ))}
        </div>
        <div className="btn-row">
          <button className="btn" onClick={() => { setSelected(new Set()); setScope({ type: 'all' }); setOpen(false); }}>
            All Factories
          </button>
          <button className="btn btn-primary" onClick={apply}>
            Apply ({selected.size || 'All'})
          </button>
        </div>
      </Modal>
    </>
  );
}

export function DashboardScreen() {
  const { scope, factories, isOwner, navigate } = useApp();
  const [data, setData] = useState<DashboardData | null>(null);
  const [workforce, setWorkforce] = useState<Awaited<ReturnType<typeof fetchWorkforceSummary>> | null>(null);
  const [inventory, setInventory] = useState<InventorySummary | null>(null);
  const [purchasing, setPurchasing] = useState<PurchasingSummary | null>(null);
  const [sales, setSales] = useState<SalesSummary | null>(null);
  const [production, setProduction] = useState<ProductionSummary | null>(null);
  const [finance, setFinance] = useState<FinancialSummary | null>(null);
  const [expense, setExpense] = useState<ExpenseSummary | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const d = await fetchDashboard(
        scope,
        factories.map((f) => f.id),
      );
      setData(d);
      const ids =
        scope.type === 'factory'
          ? [scope.factoryId]
          : scope.type === 'multi'
            ? scope.factoryIds
            : factories.map((f) => f.id);
      setWorkforce(await fetchWorkforceSummary(ids));
      setInventory(await fetchInventorySummary(ids));
      setPurchasing(await fetchPurchasingSummary(ids));
      setSales(await fetchSalesSummary(ids));
      setProduction(await fetchProductionSummary(ids));
      setFinance(await fetchFinancialSummary(ids));
      setExpense(await fetchExpenseSummary(ids));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not load the dashboard.');
    } finally {
      setLoading(false);
    }
  }, [scope, factories]);

  useEffect(() => {
    void load();
  }, [load]);

  const scopeFactories = data?.factories ?? [];

  return (
    <div className="screen">
      <ScopeSelector />

      {loading && !data ? (
        <Spinner label="Loading dashboard..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : (
        <>
          <div className="scope-banner">
            <span className="scope-banner-label">Current Scope</span>
            <strong>{scopeLabelText(scope, factories)}</strong>
          </div>

          <div className="stat-grid">
            <StatCard
              label="Total Factories"
              value={scopeFactories.length}
              icon="factory"
              onClick={() => navigate('/factories')}
            />
            <StatCard label="Warehouses" value={data?.totalWarehouses ?? 0} icon="database" />
            <StatCard
              label="Employees"
              value={workforce?.totalEmployees ?? 0}
              icon="users"
              note={workforce ? `${workforce.activeEmployees} active` : undefined}
            />
          </div>

          <Card title="Workforce — Today's Attendance">
            {workforce ? (
              Object.keys(workforce.attendanceToday).length ? (
                <div className="summary-chips">
                  {Object.entries(workforce.attendanceToday)
                    .sort()
                    .map(([status, count]) => (
                      <span key={status} className={`chip chip-${status}`}>
                        {status.replace('_', ' ')}: {count}
                      </span>
                    ))}
                </div>
              ) : (
                <p className="card-note">No attendance has been recorded for today yet.</p>
              )
            ) : (
              <Spinner />
            )}
            <p className="card-note">Counts come directly from today's attendance records in scope.</p>
          </Card>

          <Card title="Inventory Overview">
            {inventory ? (
              <>
                <div className="factory-hero-stats inv-stats">
                  <div>
                    <strong>{formatMoney(inventory.totalValue)}</strong>
                    <span>Inventory value</span>
                  </div>
                  <div>
                    <strong>{inventory.stockedItems}</strong>
                    <span>Items in stock</span>
                  </div>
                  <div>
                    <strong className={inventory.criticalStock.length ? 'danger-text' : undefined}>
                      {inventory.criticalStock.length}
                    </strong>
                    <span>Critical stock</span>
                  </div>
                </div>
                <div className="summary-chips">
                  {inventory.lowStock.length > 0 ? (
                    <span className="chip chip-late">Low stock: {inventory.lowStock.length}</span>
                  ) : null}
                  {inventory.nearExpiry.length > 0 ? (
                    <span className="chip chip-late">Near expiry: {inventory.nearExpiry.length}</span>
                  ) : null}
                  {inventory.expired.length > 0 ? (
                    <span className="chip chip-absent">Expired: {inventory.expired.length}</span>
                  ) : null}
                  {inventory.lowStock.length + inventory.nearExpiry.length + inventory.expired.length + inventory.criticalStock.length === 0 ? (
                    <span className="chip chip-present">All stock levels OK</span>
                  ) : null}
                </div>
              </>
            ) : (
              <Spinner />
            )}
            <p className="card-note">
              Value and alerts are computed from live inventory balances, average costs and
              lot expiry dates in scope. No figures are hard-coded.
            </p>
          </Card>

          <Card title="Purchasing Overview">
            {purchasing ? (
              <>
                <div className="factory-hero-stats inv-stats">
                  <div>
                    <strong>{purchasing.activeSuppliers}</strong>
                    <span>Active suppliers</span>
                  </div>
                  <div>
                    <strong>{purchasing.posAwaitingApproval}</strong>
                    <span>POs awaiting approval</span>
                  </div>
                  <div>
                    <strong>{formatMoney(purchasing.purchasesThisMonth)}</strong>
                    <span>Purchases this month</span>
                  </div>
                </div>
                <div className="summary-chips">
                  <span className="chip chip-late">Unpaid invoices: {purchasing.unpaidInvoices}</span>
                  {purchasing.unpaidAmount > 0 ? (
                    <span className="chip chip-absent">Unpaid: {formatMoney(purchasing.unpaidAmount)}</span>
                  ) : null}
                  {purchasing.overdueAmount > 0 ? (
                    <span className="chip chip-absent">Overdue: {formatMoney(purchasing.overdueAmount)}</span>
                  ) : null}
                  {purchasing.partiallyReceived > 0 ? (
                    <span className="chip chip-late">Partially received POs: {purchasing.partiallyReceived}</span>
                  ) : null}
                  {purchasing.unpaidInvoices === 0 ? (
                    <span className="chip chip-present">No unpaid supplier invoices</span>
                  ) : null}
                </div>
              </>
            ) : (
              <Spinner />
            )}
            <p className="card-note">Figures come from real supplier invoices, purchase orders and payment records in scope.</p>
          </Card>

          <Card title="Sales Overview">
            {sales ? (
              <>
                <div className="factory-hero-stats inv-stats">
                  <div>
                    <strong>{formatMoney(sales.salesThisMonth)}</strong>
                    <span>Sales this month</span>
                  </div>
                  <div>
                    <strong>{formatMoney(sales.salesToday)}</strong>
                    <span>Sales today</span>
                  </div>
                  <div>
                    <strong className={sales.outstandingAmount > 0 ? 'danger-text' : undefined}>
                      {formatMoney(sales.outstandingAmount)}
                    </strong>
                    <span>Outstanding</span>
                  </div>
                </div>
                <div className="summary-chips">
                  <span className="chip chip-present">{sales.salesCount} sales</span>
                  {sales.unpaidSales > 0 ? (
                    <span className="chip chip-absent">Unpaid sales: {sales.unpaidSales}</span>
                  ) : null}
                  {sales.partiallyPaidSales > 0 ? (
                    <span className="chip chip-late">Partially paid: {sales.partiallyPaidSales}</span>
                  ) : null}
                  {sales.overdueAmount > 0 ? (
                    <span className="chip chip-absent">Overdue: {formatMoney(sales.overdueAmount)}</span>
                  ) : null}
                  {sales.returnsCount > 0 ? (
                    <span className="chip chip-late">Returns: {sales.returnsCount} ({formatMoney(sales.returnsThisMonth)})</span>
                  ) : null}
                  {sales.salesCount === 0 ? (
                    <span className="chip chip-present">No sales recorded yet in scope</span>
                  ) : null}
                </div>
              </>
            ) : (
              <Spinner />
            )}
            <p className="card-note">
              Figures come from real sales orders, payments and sales returns in scope.
              Outstanding and overdue amounts are shown in red. Nothing is hard-coded.
            </p>
          </Card>

          <Card title="Production Overview">
            {production ? (
              <>
                <div className="factory-hero-stats inv-stats">
                  <div>
                    <strong>{production.productionThisMonth.toLocaleString()}</strong>
                    <span>Output this month (units)</span>
                  </div>
                  <div>
                    <strong>{production.batchesInProgress}</strong>
                    <span>In progress</span>
                  </div>
                  <div>
                    <strong className={production.batchesPendingQc > 0 ? undefined : undefined}>
                      {production.batchesPendingQc}
                    </strong>
                    <span>Pending QC</span>
                  </div>
                </div>
                <div className="summary-chips">
                  <span className="chip chip-present">Completed batches: {production.completedBatches}</span>
                  <span className="chip chip-late">Material cost: {formatMoney(production.materialCostThisMonth)}</span>
                  {production.wasteQtyThisMonth > 0 ? (
                    <span className="chip chip-absent">
                      Waste: {production.wasteQtyThisMonth} ({formatMoney(production.wasteValueThisMonth)})
                    </span>
                  ) : null}
                  {production.productionToday > 0 ? (
                    <span className="chip chip-present">Today: {production.productionToday.toLocaleString()}</span>
                  ) : null}
                </div>
              </>
            ) : (
              <Spinner />
            )}
            <p className="card-note">
              Figures come from real production batches, consumption postings and waste records in scope.
              Output is measured in the batch unit; costs are material-based.
            </p>
          </Card>

          <Card title="Expenses & Financial Overview">
            {finance ? (
              <>
                <div className="factory-hero-stats inv-stats">
                  <div>
                    <strong>{formatMoney(finance.expensesThisMonth)}</strong>
                    <span>Operating expenses</span>
                  </div>
                  <div>
                    <strong>{formatMoney(finance.customerOutstanding)}</strong>
                    <span>Customer outstanding</span>
                  </div>
                  <div>
                    <strong>{formatMoney(finance.supplierOutstanding)}</strong>
                    <span>Supplier outstanding</span>
                  </div>
                </div>
                <div className="summary-chips">
                  <span className="chip chip-present">Sales: {formatMoney(finance.salesThisMonth)}</span>
                  <span className="chip chip-present">Purchases: {formatMoney(finance.purchasesThisMonth)}</span>
                  <span className="chip chip-late">Material cost: {formatMoney(finance.productionMaterialCost)}</span>
                  {expense && expense.pendingApproval > 0 ? (
                    <span className="chip chip-absent">Expenses pending approval: {expense.pendingApproval}</span>
                  ) : null}
                </div>
              </>
            ) : (
              <Spinner />
            )}
            <p className="card-note">
              Operational financial summary — NOT an audited accounting profit. Computed live from
              real sales, purchasing, production and expense records in scope.
            </p>
          </Card>

          <Card title="Business Metrics">
            <div className="future-grid">
              <div className="future-row"><span>Live reports (sales, purchasing, inventory, production, expenses, accounting)</span><button className="btn btn-sm" onClick={() => navigate('/reports')}>Open Reports</button></div>
              <div className="future-row"><span>Monthly management presentation</span><button className="btn btn-sm" onClick={() => navigate('/monthly')}>Open</button></div>
              <div className="future-row"><span>Distributor performance ranking</span><button className="btn btn-sm" onClick={() => navigate('/distributors')}>Open</button></div>
              <div className="future-row"><span>General Ledger &amp; Journals</span><button className="btn btn-sm" onClick={() => navigate('/general-ledger')}>Open</button></div>
              <div className="future-row"><span>Trial Balance</span><button className="btn btn-sm" onClick={() => navigate('/trial-balance')}>Open</button></div>
              <div className="future-row"><span>Profit &amp; Loss</span><button className="btn btn-sm" onClick={() => navigate('/profit-loss')}>Open</button></div>
              <div className="future-row"><span>Balance Sheet</span><button className="btn btn-sm" onClick={() => navigate('/balance-sheet')}>Open</button></div>
              <div className="future-row"><span>Accounts Receivable / Payable</span><button className="btn btn-sm" onClick={() => navigate('/accounts-receivable')}>Open</button></div>
              <div className="future-row">
                <span>Cash-flow statement</span>
                <span className="future-note">Not implemented</span>
              </div>
            </div>
            <p className="card-note">
              Accounting statements run on the implemented Phase 8 journal engine. All links open live screens
              computed from real database records; no sample or hard-coded numbers are shown.
            </p>
          </Card>

          <Card
            title="Factory Comparison"
            action={<span className="card-action-hint">Warehouses</span>}
          >
            {scopeFactories.length === 0 ? (
              <EmptyState icon="factory" title="No factories in scope" />
            ) : (
              <ul className="row-list">
                {scopeFactories.map((f) => (
                  <li key={f.id}>
                    <button className="row" onClick={() => navigate('/factories', f.id)}>
                      <div className="row-main">
                        <strong>{f.name}</strong>
                        <span>
                          {f.city ?? ''}
                          {f.city && f.state ? ', ' : ''}
                          {f.state ?? ''} · {f.warehouses?.length ?? 0} warehouse
                          {(f.warehouses?.length ?? 0) === 1 ? '' : 's'}
                        </span>
                      </div>
                      <Badge text={f.status} tone={f.status === 'active' ? 'success' : 'muted'} />
                      <Icon name="chevron" size={16} className="row-chevron" />
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </Card>

          {isOwner ? (
            <Card title="Recent Activity">
              {(data?.recentActivity.length ?? 0) === 0 ? (
                <EmptyState icon="shield" title="No activity recorded yet" />
              ) : (
                <ul className="activity-list">
                  {data!.recentActivity.map((a) => (
                    <li key={a.id}>
                      <span className={`activity-dot action-${a.action}`} />
                      <div>
                        <strong>{a.action}</strong>
                        <span>
                          {a.module ?? 'system'} · {a.user_email ?? 'system'} ·{' '}
                          {new Date(a.created_at).toLocaleString()}
                        </span>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
          ) : null}
        </>
      )}
    </div>
  );
}
