// Post-launch reporting layer (Chapter 10 follow-up).
// READ-ONLY: every query here only SELECTs from the existing authoritative
// operational/accounting tables (Phases 3–9). No new tables, no writes.
// RLS continues to govern row visibility server-side; factory/date filters
// here only narrow the presentation the same way the existing
// fetchMonthlyReport / fetch*Summary helpers do.
import { supabase } from './supabase';
import { toAppError } from './api';

export type ReportsRange = { from: string; to: string };

export type SalesReport = {
  count: number;
  gross: number;
  paid: number;
  outstanding: number;
  returnsCount: number;
  returnsValue: number;
  net: number;
  customerPayments: number;
  customerOutstandingCurrent: number;
};

export type PurchasingReport = {
  poCount: number;
  poActive: number;
  receiptCount: number;
  receivedValue: number;
  invoiceCount: number;
  invoiceValue: number;
  supplierPaid: number;
  supplierOutstanding: number;
};

export type InventoryReport = {
  value: number;
  stockedItems: number;
  lowCount: number;
  criticalCount: number;
  nearExpiryCount: number;
  expiredCount: number;
  movementsIn: number;
  movementsOut: number;
  movementsCount: number;
};

export type ProductionReport = {
  batches: number;
  completed: number;
  inProgress: number;
  outputQty: number;
  consumptionCost: number;
  wasteQty: number;
  wasteValue: number;
};

export type ExpensesReport = {
  count: number;
  total: number;
  approved: number;
  paid: number;
  outstandingAmount: number;
  paymentsTotal: number;
  byCategory: { name: string; amount: number }[];
};

export type OperationsReport = {
  employees: number;
  activeEmployees: number;
  attendance: Record<string, number>;
  deliveries: { total: number; delivered: number; failed: number; inFlight: number };
  payroll: { runs: number; gross: number; net: number };
};

export type ReportsBundle = {
  sales: SalesReport;
  purchasing: PurchasingReport;
  inventory: InventoryReport;
  production: ProductionReport;
  expenses: ExpensesReport;
  operations: OperationsReport;
};

function nextDay(dateStr: string): string {
  const d = new Date(dateStr + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + 1);
  return d.toISOString().slice(0, 10);
}

function monthStart(year: number, month: number): string {
  return `${year}-${String(month).padStart(2, '0')}-01`;
}

function monthEnd(year: number, month: number): string {
  const d = new Date(Date.UTC(year, month, 0));
  return d.toISOString().slice(0, 10);
}

export function rangeForMonth(year: number, month: number): ReportsRange {
  return { from: monthStart(year, month), to: monthEnd(year, month) };
}

/* eslint-disable @typescript-eslint/no-explicit-any */
async function all(opts: {
  factoryIds: string[];
  table: string;
  cols: string;
  dateCol?: string;
  range?: ReportsRange;
  factoryCol?: string | null;
  extra?: (q: any) => any;
}): Promise<unknown[]> {
  let q: any = supabase.from(opts.table).select(opts.cols);
  const fcol = opts.factoryCol === undefined ? 'factory_id' : opts.factoryCol;
  if (opts.factoryIds.length && fcol) q = q.in(fcol, opts.factoryIds);
  if (opts.dateCol && opts.range) {
    const ts = ['created_at', 'consumed_at', 'dispatched_at', 'delivered_at'].includes(opts.dateCol);
    if (ts) {
      q = q.gte(opts.dateCol, opts.range.from).lt(opts.dateCol, nextDay(opts.range.to));
    } else {
      q = q.gte(opts.dateCol, opts.range.from).lte(opts.dateCol, opts.range.to);
    }
  }
  if (opts.extra) q = opts.extra(q);
  const { data, error } = await q;
  if (error) throw toAppError(error, `Could not load ${opts.table} for the report.`);
  return (data ?? []) as unknown[];
}

// Company totals for the Database Overview screen — read-only counts over
// the existing tables; RLS governs row visibility server-side.
export type CompanyTotals = {
  products: number;
  rawMaterials: number;
  inventoryValue: number;
  customers: number;
  suppliers: number;
  sales: number;
  productionBatches: number;
  outstanding: number;
};

export async function fetchCompanyTotals(): Promise<CompanyTotals> {
  const [items, inv, custCount, supCount, sales, batches, custOut, supOut] = await Promise.all([
    (async () => {
      const { data, error } = await supabase.from('items').select('item_type');
      if (error) throw toAppError(error, 'Could not count items.');
      return (data ?? []) as { item_type: string }[];
    })(),
    (async () => {
      const { data, error } = await supabase.from('inventory_balances').select('quantity, avg_unit_cost');
      if (error) throw toAppError(error, 'Could not compute inventory value.');
      return (data ?? []) as { quantity: number; avg_unit_cost: number }[];
    })(),
    (async () => {
      const { count, error } = await supabase.from('customers').select('id', { count: 'exact', head: true });
      if (error) throw toAppError(error, 'Could not count customers.');
      return count ?? 0;
    })(),
    (async () => {
      const { count, error } = await supabase.from('suppliers').select('id', { count: 'exact', head: true });
      if (error) throw toAppError(error, 'Could not count suppliers.');
      return count ?? 0;
    })(),
    (async () => {
      const { data, error } = await supabase.from('sales_orders').select('status');
      if (error) throw toAppError(error, 'Could not count sales.');
      return (data ?? []) as { status: string }[];
    })(),
    (async () => {
      const { data, error } = await supabase.from('production_batches').select('status');
      if (error) throw toAppError(error, 'Could not count production batches.');
      return (data ?? []) as { status: string }[];
    })(),
    currentSalesOutstanding([]),
    currentSupplierOutstanding([]),
  ]);

  return {
    products: items.filter((i) => i.item_type === 'finished_product').length,
    rawMaterials: items.filter((i) => i.item_type === 'raw_material').length,
    inventoryValue: inv.reduce((s, b) => s + b.quantity * b.avg_unit_cost, 0),
    customers: custCount,
    suppliers: supCount,
    sales: sales.filter((s) => !['draft', 'cancelled', 'reversed'].includes(s.status)).length,
    productionBatches: batches.filter((b) => b.status !== 'cancelled').length,
    outstanding: custOut + supOut,
  };
}

// Current (all-time) outstanding per factory scope, computed from open sales.
async function currentSalesOutstanding(factoryIds: string[]): Promise<number> {
  let q = supabase
    .from('sales_orders')
    .select('total_amount, paid_amount, returned_amount, status, factory_id');
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load outstanding sales.');
  let out = 0;
  for (const s of (data ?? []) as { total_amount: number; paid_amount: number; returned_amount: number; status: string }[]) {
    if (['draft', 'cancelled', 'reversed'].includes(s.status)) continue;
    const o = s.total_amount - s.paid_amount - s.returned_amount;
    if (o > 0) out += o;
  }
  return out;
}

// Current (all-time) supplier outstanding from open invoices.
async function currentSupplierOutstanding(factoryIds: string[]): Promise<number> {
  let q = supabase.from('supplier_invoices').select('total_amount, paid_amount, status, factory_id');
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load supplier outstanding.');
  let out = 0;
  for (const i of (data ?? []) as { total_amount: number; paid_amount: number; status: string }[]) {
    if (i.status === 'cancelled') continue;
    const o = i.total_amount - i.paid_amount;
    if (o > 0) out += o;
  }
  return out;
}

export async function fetchReportBundle(
  factoryIds: string[],
  range: ReportsRange,
): Promise<ReportsBundle> {
  const f = { factoryIds, range };
  const [sales, returns, custPay, pos, grns, sinv, spay, balances, lots, movements, batches, cons, waste, expenses, expPay, dels, runs] = await Promise.all([
    all({ ...f, table: 'sales_orders', cols: 'total_amount, paid_amount, returned_amount, status, sale_date, factory_id', dateCol: 'sale_date' }),
    all({ ...f, table: 'sales_returns', cols: 'quantity, unit_price, status, created_at, factory_id', dateCol: 'created_at', extra: (q) => q.eq('status', 'posted') }),
    all({ ...f, table: 'customer_payments', cols: 'amount, payment_date, factory_id', dateCol: 'payment_date' }),
    all({ ...f, table: 'purchase_orders', cols: 'status, order_date, factory_id', dateCol: 'order_date' }),
    all({ ...f, table: 'goods_receipts', cols: 'status, receipt_date, factory_id', dateCol: 'receipt_date' }),
    all({ ...f, table: 'supplier_invoices', cols: 'total_amount, paid_amount, status, invoice_date, factory_id', dateCol: 'invoice_date' }),
    all({ ...f, table: 'supplier_payments', cols: 'amount, payment_date, factory_id', dateCol: 'payment_date' }),
    all({ ...f, table: 'inventory_balances', cols: 'quantity, avg_unit_cost, item_id, factory_id, items ( min_stock, reorder_level )' }),
    all({ ...f, table: 'inventory_lots', cols: 'quantity, expiry_date, factory_id', extra: (q) => q.gt('quantity', 0).not('expiry_date', 'is', null) }),
    all({ ...f, table: 'inventory_movements', cols: 'direction, total_cost, movement_date, factory_id', dateCol: 'movement_date', extra: (q) => q.eq('status', 'posted') }),
    all({ ...f, table: 'production_batches', cols: 'status, actual_quantity, batch_date, factory_id', dateCol: 'batch_date' }),
    all({ ...f, table: 'batch_consumptions', cols: 'quantity, unit_cost, consumed_at, production_batches!inner ( factory_id )', dateCol: 'consumed_at', factoryCol: 'production_batches.factory_id' }),
    all({ ...f, table: 'production_waste', cols: 'quantity, unit_cost, status, created_at, production_batches!inner ( factory_id )', dateCol: 'created_at', factoryCol: 'production_batches.factory_id', extra: (q) => q.eq('status', 'posted') }),
    all({ ...f, table: 'expenses', cols: 'amount, expense_date, status, factory_id, expense_categories ( category_name )', dateCol: 'expense_date' }),
    all({ ...f, table: 'expense_payments', cols: 'amount, payment_date, status, factory_id', dateCol: 'payment_date' }),
    all({ ...f, table: 'deliveries', cols: 'status, created_at, factory_id', dateCol: 'created_at' }),
    all({ ...f, table: 'payroll_runs', cols: 'period_year, period_month, status, total_gross, total_net, factory_id' }),
  ]);

  const [empTotal, empActive, attendance, supOut, custOut] = await Promise.all([
    (async () => {
      let q = supabase.from('employees').select('id', { count: 'exact', head: true });
      if (factoryIds.length) q = q.in('factory_id', factoryIds);
      const { count, error } = await q;
      if (error) throw toAppError(error, 'Could not count employees.');
      return count ?? 0;
    })(),
    (async () => {
      let q = supabase.from('employees').select('id', { count: 'exact', head: true }).eq('employment_status', 'active');
      if (factoryIds.length) q = q.in('factory_id', factoryIds);
      const { count, error } = await q;
      if (error) throw toAppError(error, 'Could not count active employees.');
      return count ?? 0;
    })(),
    all({ ...f, table: 'attendance', cols: 'status, work_date, factory_id', dateCol: 'work_date' }),
    currentSupplierOutstanding(factoryIds),
    currentSalesOutstanding(factoryIds),
  ]);

  // Sales
  const salesR: SalesReport = { count: 0, gross: 0, paid: 0, outstanding: 0, returnsCount: 0, returnsValue: 0, net: 0, customerPayments: 0, customerOutstandingCurrent: custOut };
  for (const s of sales as { total_amount: number; paid_amount: number; returned_amount: number; status: string }[]) {
    if (['draft', 'cancelled', 'reversed'].includes(s.status)) continue;
    salesR.count += 1;
    salesR.gross += s.total_amount;
    salesR.paid += s.paid_amount;
    const o = s.total_amount - s.paid_amount - s.returned_amount;
    if (o > 0) salesR.outstanding += o;
  }
  for (const r of returns as { quantity: number; unit_price: number }[]) {
    salesR.returnsCount += 1;
    salesR.returnsValue += r.quantity * r.unit_price;
  }
  for (const p of custPay as { amount: number }[]) salesR.customerPayments += p.amount;
  salesR.net = salesR.gross - salesR.returnsValue;

  // Purchasing
  const pur: PurchasingReport = { poCount: 0, poActive: 0, receiptCount: 0, receivedValue: 0, invoiceCount: 0, invoiceValue: 0, supplierPaid: 0, supplierOutstanding: supOut };
  for (const p of pos as { status: string }[]) {
    pur.poCount += 1;
    if (!['draft', 'cancelled'].includes(p.status)) pur.poActive += 1;
  }
  for (const g of grns as { status: string }[]) if (g.status === 'posted') pur.receiptCount += 1;
  for (const m of movements as { direction: string; total_cost: number; movement_type: string }[]) {
    if (m.movement_type === 'purchase_receipt' && m.direction === 'in') pur.receivedValue += m.total_cost;
  }
  for (const i of sinv as { total_amount: number; status: string }[]) {
    if (i.status === 'cancelled') continue;
    pur.invoiceCount += 1;
    pur.invoiceValue += i.total_amount;
  }
  for (const p of spay as { amount: number }[]) pur.supplierPaid += p.amount;

  // Inventory
  const today = new Date().toISOString().slice(0, 10);
  const nearLimit = new Date(Date.now() + 30 * 86400000).toISOString().slice(0, 10);
  const inv: InventoryReport = { value: 0, stockedItems: 0, lowCount: 0, criticalCount: 0, nearExpiryCount: 0, expiredCount: 0, movementsIn: 0, movementsOut: 0, movementsCount: 0 };
  const perItemFactory = new Map<string, { qty: number; min: number; reorder: number }>();
  for (const b of balances as { quantity: number; avg_unit_cost: number; item_id: string; factory_id: string; items: { min_stock: number; reorder_level: number } | null }[]) {
    inv.value += b.quantity * b.avg_unit_cost;
    const key = `${b.item_id}:${b.factory_id}`;
    const prev = perItemFactory.get(key);
    if (prev) {
      prev.qty += b.quantity;
    } else {
      perItemFactory.set(key, { qty: b.quantity, min: b.items?.min_stock ?? 0, reorder: b.items?.reorder_level ?? 0 });
    }
  }
  for (const v of perItemFactory.values()) {
    if (v.qty <= 0) continue;
    inv.stockedItems += 1;
    if (v.qty <= v.min) inv.criticalCount += 1;
    else if (v.qty <= v.reorder) inv.lowCount += 1;
  }
  for (const l of lots as { quantity: number; expiry_date: string | null }[]) {
    if (!l.expiry_date) continue;
    if (l.expiry_date < today) inv.expiredCount += 1;
    else if (l.expiry_date <= nearLimit) inv.nearExpiryCount += 1;
  }
  for (const m of movements as { direction: string; total_cost: number }[]) {
    inv.movementsCount += 1;
    if (m.direction === 'in') inv.movementsIn += m.total_cost;
    else inv.movementsOut += m.total_cost;
  }

  // Production
  const prod: ProductionReport = { batches: 0, completed: 0, inProgress: 0, outputQty: 0, consumptionCost: 0, wasteQty: 0, wasteValue: 0 };
  for (const b of batches as { status: string; actual_quantity: number }[]) {
    prod.batches += 1;
    if (b.status === 'completed') {
      prod.completed += 1;
      prod.outputQty += b.actual_quantity;
    }
    if (b.status === 'in_progress') prod.inProgress += 1;
  }
  for (const c of cons as { quantity: number; unit_cost: number }[]) prod.consumptionCost += c.quantity * c.unit_cost;
  for (const w of waste as { quantity: number; unit_cost: number }[]) {
    prod.wasteQty += w.quantity;
    prod.wasteValue += w.quantity * w.unit_cost;
  }

  // Expenses
  const exp: ExpensesReport = { count: 0, total: 0, approved: 0, paid: 0, outstandingAmount: 0, paymentsTotal: 0, byCategory: [] };
  const catMap = new Map<string, number>();
  for (const e of expenses as { amount: number; status: string; expense_categories: { category_name: string } | null }[]) {
    if (['cancelled', 'reversed', 'rejected'].includes(e.status)) continue;
    exp.count += 1;
    exp.total += e.amount;
    if (e.status === 'approved') exp.approved += 1;
    if (e.status === 'paid') exp.paid += 1;
    const name = e.expense_categories?.category_name ?? 'Uncategorised';
    catMap.set(name, (catMap.get(name) ?? 0) + e.amount);
  }
  exp.byCategory = [...catMap.entries()].map(([name, amount]) => ({ name, amount })).sort((a, b) => b.amount - a.amount);
  for (const p of expPay as { amount: number; status: string }[]) if (p.status === 'posted') exp.paymentsTotal += p.amount;
  exp.outstandingAmount = exp.total - exp.paymentsTotal;
  if (exp.outstandingAmount < 0) exp.outstandingAmount = 0;

  // Operations / workforce
  const ops: OperationsReport = {
    employees: empTotal,
    activeEmployees: empActive,
    attendance: {},
    deliveries: { total: 0, delivered: 0, failed: 0, inFlight: 0 },
    payroll: { runs: 0, gross: 0, net: 0 },
  };
  for (const a of attendance as { status: string }[]) ops.attendance[a.status] = (ops.attendance[a.status] ?? 0) + 1;
  for (const d of dels as { status: string }[]) {
    ops.deliveries.total += 1;
    if (d.status === 'delivered') ops.deliveries.delivered += 1;
    else if (d.status === 'failed') ops.deliveries.failed += 1;
    else if (['scheduled', 'assigned', 'dispatched', 'out_for_delivery'].includes(d.status)) ops.deliveries.inFlight += 1;
  }
  for (const r of runs as { period_year: number; period_month: number; status: string; total_gross: number; total_net: number }[]) {
    if (['cancelled', 'reversed'].includes(r.status)) continue;
    const mKey = `${r.period_year}-${String(r.period_month).padStart(2, '0')}`;
    if (mKey < range.from.slice(0, 7) || mKey > range.to.slice(0, 7)) continue;
    ops.payroll.runs += 1;
    ops.payroll.gross += r.total_gross;
    ops.payroll.net += r.total_net;
  }

  return { sales: salesR, purchasing: pur, inventory: inv, production: prod, expenses: exp, operations: ops };
}

export { monthStart, monthEnd };

// ---------- Distributor performance (reporting view only; awards stay authoritative in Phase 9) ----------

export type DistributorRow = {
  customerId: string;
  name: string;
  factories: string[];
  orderCount: number;
  gross: number;
  returnsValue: number;
  net: number;
  outstanding: number;
};

export async function fetchDistributorPerformance(
  factoryIds: string[],
  range: ReportsRange,
): Promise<DistributorRow[]> {
  const [sales, returns] = await Promise.all([
    (async () => {
      let q = supabase
        .from('sales_orders')
        .select('customer_id, total_amount, paid_amount, returned_amount, status, sale_date, factory_id, customers ( customer_name, customer_type ), factories ( name )');
      if (factoryIds.length) q = q.in('factory_id', factoryIds);
      const { data, error } = await q;
      if (error) throw toAppError(error, 'Could not load sales for distributor performance.');
      return (data ?? []) as unknown as {
        customer_id: string; total_amount: number; paid_amount: number; returned_amount: number;
        status: string; sale_date: string; factory_id: string;
        customers: { customer_name: string; customer_type: string } | null;
        factories: { name: string } | null;
      }[];
    })(),
    (async () => {
      let q = supabase
        .from('sales_returns')
        .select('quantity, unit_price, status, created_at, factory_id, sales_orders ( customer_id )')
        .eq('status', 'posted');
      if (factoryIds.length) q = q.in('factory_id', factoryIds);
      const { data, error } = await q;
      if (error) throw toAppError(error, 'Could not load sales returns for distributor performance.');
      return (data ?? []) as unknown as {
        quantity: number; unit_price: number; created_at: string; factory_id: string;
        sales_orders: { customer_id: string }[] | null;
      }[];
    })(),
  ]);

  const map = new Map<string, DistributorRow>();
  const row = (customerId: string, name: string) => {
    let r = map.get(customerId);
    if (!r) {
      r = { customerId, name, factories: [], orderCount: 0, gross: 0, returnsValue: 0, net: 0, outstanding: 0 };
      map.set(customerId, r);
    }
    return r;
  };

  for (const s of sales) {
    if (s.customers?.customer_type !== 'distributor') continue;
    if (['draft', 'cancelled', 'reversed'].includes(s.status)) continue;
    if (s.sale_date < range.from || s.sale_date > range.to) continue;
    const r = row(s.customer_id, s.customers?.customer_name ?? 'Unknown');
    r.orderCount += 1;
    r.gross += s.total_amount;
    const o = s.total_amount - s.paid_amount - s.returned_amount;
    if (o > 0) r.outstanding += o;
    const fn = s.factories?.name;
    if (fn && !r.factories.includes(fn)) r.factories.push(fn);
  }
  for (const r of returns) {
    const cid = r.sales_orders?.[0]?.customer_id;
    if (!cid) continue;
    const row0 = map.get(cid);
    if (!row0) continue;
    row0.returnsValue += r.quantity * r.unit_price;
  }
  const rows = [...map.values()];
  for (const r of rows) r.net = r.gross - r.returnsValue;
  return rows.filter((r) => r.orderCount > 0 || r.returnsValue > 0).sort((a, b) => b.net - a.net);
}
