import { supabase } from './supabase';
import { toAppError } from './api';
import type {
  Account,
  AgingRow,
  JournalEntryRow,
  JournalLine,
  TrialBalanceRow,
} from '../types';

// ---------- Chart of accounts ----------

export async function fetchAccounts(): Promise<Account[]> {
  const { data, error } = await supabase
    .from('chart_of_accounts')
    .select('*')
    .order('account_code');
  if (error) throw toAppError(error, 'Could not load the chart of accounts.');
  return (data ?? []) as Account[];
}

export async function createAccount(payload: {
  account_code: string;
  account_name: string;
  account_type: string;
  normal_balance: string;
  parent_account_id: string | null;
  description: string | null;
}): Promise<Account> {
  const { data, error } = await supabase.from('chart_of_accounts').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the account.');
  return data as Account;
}

export async function updateAccount(
  id: string,
  changes: Partial<Pick<Account, 'is_active' | 'description' | 'account_name'>>,
): Promise<Account> {
  const { data, error } = await supabase
    .from('chart_of_accounts')
    .update(changes)
    .eq('id', id)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not update the account.');
  return data as Account;
}

// ---------- Journals ----------

export async function fetchJournals(filters: {
  factoryIds: string[];
  sourceType?: string;
  status?: string;
}): Promise<JournalEntryRow[]> {
  let q = supabase
    .from('journal_entries')
    .select('*, factories ( id, code, name )')
    .order('created_at', { ascending: false })
    .limit(200);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.sourceType) q = q.eq('source_type', filters.sourceType);
  if (filters.status) q = q.eq('status', filters.status);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load journals.');
  return (data ?? []) as JournalEntryRow[];
}

export async function fetchJournalLines(journalId: string): Promise<JournalLine[]> {
  const { data, error } = await supabase
    .from('journal_entry_lines')
    .select('*, chart_of_accounts ( id, account_code, account_name )')
    .eq('journal_entry_id', journalId);
  if (error) throw toAppError(error, 'Could not load journal lines.');
  return (data ?? []) as JournalLine[];
}

// ---------- Posting wrappers ----------

type Poster = { rpc: string; id: string };

export const POST_SOURCES: { key: string; label: string; rpc: string; table: string; statusFilter?: string }[] = [
  { key: 'sale', label: 'Sale (revenue)', rpc: 'post_sale_journal', table: 'sales_orders', statusFilter: 'confirmed,partially_fulfilled,fully_fulfilled' },
  { key: 'sale_cogs', label: 'Sale COGS', rpc: 'post_sale_cogs_journal', table: 'sales_orders', statusFilter: 'partially_fulfilled,fully_fulfilled' },
  { key: 'customer_payment', label: 'Customer payment', rpc: 'post_customer_payment_journal', table: 'customer_payments' },
  { key: 'sales_return', label: 'Sales return', rpc: 'post_sales_return_journal', table: 'sales_returns', statusFilter: 'posted' },
  { key: 'purchase_receipt', label: 'Goods receipt', rpc: 'post_purchase_receipt_journal', table: 'goods_receipts', statusFilter: 'posted' },
  { key: 'supplier_payment', label: 'Supplier payment', rpc: 'post_supplier_payment_journal', table: 'supplier_payments' },
  { key: 'purchase_return', label: 'Purchase return', rpc: 'post_purchase_return_journal', table: 'purchase_returns', statusFilter: 'posted' },
  { key: 'production_batch', label: 'Production batch', rpc: 'post_production_batch_journal', table: 'production_batches', statusFilter: 'completed' },
  { key: 'expense', label: 'Expense', rpc: 'post_expense_journal', table: 'expenses', statusFilter: 'approved,paid' },
  { key: 'expense_payment', label: 'Expense payment', rpc: 'post_expense_payment_journal', table: 'expense_payments', statusFilter: 'posted' },
];

export async function postSource(rpc: string, id: string): Promise<string> {
  const map: Record<string, string> = {
    post_sale_journal: 'p_sale_id',
    post_sale_cogs_journal: 'p_sale_id',
    post_customer_payment_journal: 'p_payment_id',
    post_sales_return_journal: 'p_return_id',
    post_purchase_receipt_journal: 'p_receipt_id',
    post_supplier_payment_journal: 'p_payment_id',
    post_purchase_return_journal: 'p_return_id',
    post_production_batch_journal: 'p_batch_id',
    post_expense_journal: 'p_expense_id',
    post_expense_payment_journal: 'p_payment_id',
  };
  const { data, error } = await supabase.rpc(rpc, { [map[rpc]]: id });
  if (error) throw toAppError(error, 'Could not post the journal.');
  return data as string;
}

export async function reverseJournal(journalId: string): Promise<string> {
  const { data, error } = await supabase.rpc('reverse_journal_entry', { p_journal_id: journalId });
  if (error) throw toAppError(error, 'Could not reverse the journal.');
  return data as string;
}

export async function postOpeningBalance(payload: {
  factory_id: string;
  journal_date: string;
  description: string;
  lines: { account_id: string; debit: number; credit: number }[];
}): Promise<string> {
  const { data, error } = await supabase.rpc('post_opening_balance', {
    p_factory_id: payload.factory_id,
    p_journal_date: payload.journal_date,
    p_lines: payload.lines,
    p_description: payload.description,
  });
  if (error) throw toAppError(error, 'Could not post the opening balance.');
  return data as string;
}

// ---------- General Ledger ----------

export type LedgerLine = JournalLine & {
  journal_entries: {
    id: string;
    journal_number: string;
    journal_date: string;
    description: string;
    source_type: string;
    status: string;
  } | null;
};

export async function fetchLedgerLines(filters: {
  factoryIds: string[];
  accountId?: string;
  fromDate?: string;
  toDate?: string;
  limit?: number;
}): Promise<LedgerLine[]> {
  let je = supabase
    .from('journal_entries')
    .select('id, journal_number, journal_date, description, source_type, status, factory_id')
    .eq('status', 'posted')
    .order('journal_date', { ascending: true })
    .limit(filters.limit ?? 500);
  if (filters.factoryIds.length) je = je.in('factory_id', filters.factoryIds);
  if (filters.fromDate) je = je.gte('journal_date', filters.fromDate);
  if (filters.toDate) je = je.lte('journal_date', filters.toDate);
  const { data: entries, error } = await je;
  if (error) throw toAppError(error, 'Could not load the general ledger.');
  const ids = ((entries ?? []) as { id: string }[]).map((e) => e.id);
  if (ids.length === 0) return [];
  let lines = supabase
    .from('journal_entry_lines')
    .select('*, chart_of_accounts ( id, account_code, account_name )')
    .in('journal_entry_id', ids);
  if (filters.accountId) lines = lines.eq('account_id', filters.accountId);
  const { data: lineRows, error: lErr } = await lines;
  if (lErr) throw toAppError(lErr, 'Could not load ledger lines.');
  const entryMap = new Map(((entries ?? []) as unknown as Record<string, unknown>[]).map((e) => [e.id as string, e]));
  return ((lineRows ?? []) as unknown as Record<string, unknown>[]).map((l) => ({
    ...(l as unknown as JournalLine),
    journal_entries: entryMap.get(l.journal_entry_id as string) ?? null,
  })) as LedgerLine[];
}

// ---------- Trial balance / P&L / Balance sheet ----------

export async function fetchTrialBalance(filters: {
  factoryIds: string[];
  fromDate?: string;
  toDate?: string;
}): Promise<{ rows: TrialBalanceRow[]; totalDebit: number; totalCredit: number }> {
  const [accounts, lines] = await Promise.all([
    fetchAccounts(),
    fetchLedgerLines({ factoryIds: filters.factoryIds, fromDate: filters.fromDate, toDate: filters.toDate, limit: 2000 }),
  ]);
  const byAccount = new Map<string, { debit: number; credit: number }>();
  for (const l of lines) {
    if (!l) continue;
    const cur = byAccount.get(l.account_id) ?? { debit: 0, credit: 0 };
    cur.debit += l.debit;
    cur.credit += l.credit;
    byAccount.set(l.account_id, cur);
  }
  const rows: TrialBalanceRow[] = [];
  let totalDebit = 0;
  let totalCredit = 0;
  for (const a of accounts) {
    const agg = byAccount.get(a.id);
    if (!agg || (agg.debit === 0 && agg.credit === 0)) continue;
    const net = agg.debit - agg.credit;
    const debit = net > 0 ? net : 0;
    const credit = net < 0 ? -net : 0;
    rows.push({ account: a, debit, credit });
    totalDebit += debit;
    totalCredit += credit;
  }
  return { rows, totalDebit, totalCredit };
}

export async function fetchProfitLoss(factoryIds: string[], fromDate?: string, toDate?: string) {
  const { rows } = await fetchTrialBalance({ factoryIds, fromDate, toDate });
  const sum = (types: string[]) =>
    rows.filter((r) => types.includes(r.account.account_type))
      .reduce((s, r) => s + (r.account.normal_balance === 'credit' ? r.credit - r.debit : r.debit - r.credit), 0);
  const revenue = sum(['revenue']);
  const cogs = sum(['cogs']);
  const expenses = sum(['expense']);
  return { revenue, cogs, grossProfit: revenue - cogs, expenses, netResult: revenue - cogs - expenses, rows };
}

export function computeBalanceSheet(tb: TrialBalanceRow[]) {
  const sum = (types: string[]) =>
    tb.filter((r) => types.includes(r.account.account_type))
      .reduce((s, r) => s + (r.account.normal_balance === 'credit' ? r.credit - r.debit : r.debit - r.credit), 0);
  const assets = sum(['asset']);
  const liabilities = sum(['liability']);
  const equity = sum(['equity']);
  // Current period result (revenue - cogs - expenses) belongs to equity
  const revenue = sum(['revenue']);
  const cogs = sum(['cogs']);
  const expenses = sum(['expense']);
  const result = revenue - cogs - expenses;
  return { assets, liabilities, equity, currentResult: result, difference: assets - (liabilities + equity + result) };
}

// ---------- AR / AP aging (operational data is authoritative) ----------

export async function fetchArAging(factoryIds: string[]): Promise<AgingRow[]> {
  const { data: sales, error } = await supabase
    .from('sales_orders')
    .select('id, customer_id, factory_id, total_amount, paid_amount, returned_amount, due_date, status, customers ( customer_name ), factories ( name )');
  if (error) throw toAppError(error, 'Could not load AR data.');
  const today = new Date().toISOString().slice(0, 10);
  const map = new Map<string, AgingRow>();
  for (const s of (sales ?? []) as unknown as {
    id: string; customer_id: string; factory_id: string; total_amount: number; paid_amount: number;
    returned_amount: number; due_date: string | null; status: string;
    customers: { customer_name: string } | null; factories: { name: string } | null;
  }[]) {
    if (!['confirmed', 'partially_fulfilled', 'fully_fulfilled'].includes(s.status)) continue;
    if (factoryIds.length && !factoryIds.includes(s.factory_id)) continue;
    const outstanding = s.total_amount - s.paid_amount - s.returned_amount;
    if (outstanding <= 0) continue;
    const row = map.get(s.customer_id) ?? {
      party_id: s.customer_id,
      party_name: s.customers?.customer_name ?? 'Unknown',
      factory_name: s.factories?.name ?? '',
      outstanding: 0,
      overdue: 0,
      buckets: { current: 0, d1_30: 0, d31_60: 0, d61_90: 0, d90plus: 0 },
      oldest_due: null as string | null,
    };
    row.outstanding += outstanding;
    if (s.due_date) {
      const days = Math.floor((Date.parse(today) - Date.parse(s.due_date)) / 86400000);
      if (days > 0) {
        row.overdue += outstanding;
        if (!row.oldest_due || s.due_date < row.oldest_due) row.oldest_due = s.due_date;
        if (days <= 30) row.buckets.d1_30 += outstanding;
        else if (days <= 60) row.buckets.d31_60 += outstanding;
        else if (days <= 90) row.buckets.d61_90 += outstanding;
        else row.buckets.d90plus += outstanding;
      } else {
        row.buckets.current += outstanding;
      }
    } else {
      row.buckets.current += outstanding;
    }
    map.set(s.customer_id, row);
  }
  return [...map.values()].sort((a, b) => b.outstanding - a.outstanding);
}

export async function fetchApAging(factoryIds: string[]): Promise<AgingRow[]> {
  const { data: invoices, error } = await supabase
    .from('supplier_invoices')
    .select('id, supplier_id, factory_id, total_amount, paid_amount, status, due_date, suppliers ( supplier_name ), factories ( name )');
  if (error) throw toAppError(error, 'Could not load AP data.');
  const today = new Date().toISOString().slice(0, 10);
  const map = new Map<string, AgingRow>();
  for (const i of (invoices ?? []) as unknown as {
    id: string; supplier_id: string; factory_id: string; total_amount: number; paid_amount: number;
    status: string; due_date: string | null;
    suppliers: { supplier_name: string } | null; factories: { name: string } | null;
  }[]) {
    if (i.status === 'cancelled') continue;
    if (factoryIds.length && !factoryIds.includes(i.factory_id)) continue;
    const outstanding = i.total_amount - i.paid_amount;
    if (outstanding <= 0) continue;
    const row = map.get(i.supplier_id) ?? {
      party_id: i.supplier_id,
      party_name: i.suppliers?.supplier_name ?? 'Unknown',
      factory_name: i.factories?.name ?? '',
      outstanding: 0,
      overdue: 0,
      buckets: { current: 0, d1_30: 0, d31_60: 0, d61_90: 0, d90plus: 0 },
      oldest_due: null as string | null,
    };
    row.outstanding += outstanding;
    if (i.due_date) {
      const days = Math.floor((Date.parse(today) - Date.parse(i.due_date)) / 86400000);
      if (days > 0) {
        row.overdue += outstanding;
        if (!row.oldest_due || i.due_date < row.oldest_due) row.oldest_due = i.due_date;
        if (days <= 30) row.buckets.d1_30 += outstanding;
        else if (days <= 60) row.buckets.d31_60 += outstanding;
        else if (days <= 90) row.buckets.d61_90 += outstanding;
        else row.buckets.d90plus += outstanding;
      } else {
        row.buckets.current += outstanding;
      }
    } else {
      row.buckets.current += outstanding;
    }
    map.set(i.supplier_id, row);
  }
  return [...map.values()].sort((a, b) => b.outstanding - a.outstanding);
}

// ---------- Reconciliation (accounting vs operational) ----------

export async function fetchReconciliation(factoryIds: string[]) {
  const [arOp, apOp, tb] = await Promise.all([
    fetchArAging(factoryIds),
    fetchApAging(factoryIds),
    fetchTrialBalance({ factoryIds }),
  ]);
  const arAccounting = tb.rows
    .filter((r) => r.account.account_code === '1300')
    .reduce((s, r) => s + r.debit - r.credit, 0);
  const apAccounting = tb.rows
    .filter((r) => r.account.account_code === '2100')
    .reduce((s, r) => s + r.credit - r.debit, 0);
  const arOperational = arOp.reduce((s, r) => s + r.outstanding, 0);
  const apOperational = apOp.reduce((s, r) => s + r.outstanding, 0);
  // Revenue accounting vs operational sales
  const revenueAccounting = tb.rows
    .filter((r) => r.account.account_code === '4000')
    .reduce((s, r) => s + r.credit - r.debit, 0);
  let salesOp = 0;
  {
    let q = supabase.from('sales_orders').select('total_amount, status, factory_id');
    if (factoryIds.length) q = q.in('factory_id', factoryIds);
    const { data } = await q;
    for (const s of (data ?? []) as { total_amount: number; status: string; factory_id: string }[]) {
      if (['draft', 'cancelled', 'reversed'].includes(s.status)) continue;
      salesOp += s.total_amount;
    }
  }
  return {
    ar: { accounting: arAccounting, operational: arOperational, difference: arAccounting - arOperational },
    ap: { accounting: apAccounting, operational: apOperational, difference: apAccounting - apOperational },
    revenue: { accounting: revenueAccounting, operational: salesOp, difference: revenueAccounting - salesOp },
    trialBalance: tb,
  };
}

// ---------- Accounting dashboard metrics ----------

export async function fetchAccountingSummary(factoryIds: string[]) {
  const tb = await fetchTrialBalance({ factoryIds });
  const bal = (code: string) =>
    tb.rows.filter((r) => r.account.account_code === code)
      .reduce((s, r) => s + (r.account.normal_balance === 'debit' ? r.debit - r.credit : r.credit - r.debit), 0);
  const revenue = tb.rows.filter((r) => r.account.account_type === 'revenue').reduce((s, r) => s + r.credit - r.debit, 0);
  const cogs = tb.rows.filter((r) => r.account.account_type === 'cogs').reduce((s, r) => s + r.debit - r.credit, 0);
  const expenses = tb.rows.filter((r) => r.account.account_type === 'expense').reduce((s, r) => s + r.debit - r.credit, 0);
  let unposted = 0;
  {
    // count posted operational docs missing accounting postings (approximate: posted sources in scope)
    let q = supabase.from('journal_entries').select('source_type, source_id, factory_id').eq('status', 'posted');
    if (factoryIds.length) q = q.in('factory_id', factoryIds);
    const { data } = await q;
    const posted = new Set(((data ?? []) as { source_type: string; source_id: string | null }[]).map((d) => `${d.source_type}:${d.source_id}`));
    const checks: { key: string; table: string; statusFilter?: string }[] = [
      { key: 'sale', table: 'sales_orders', statusFilter: 'confirmed,partially_fulfilled,fully_fulfilled' },
      { key: 'customer_payment', table: 'customer_payments' },
      { key: 'purchase_receipt', table: 'goods_receipts', statusFilter: 'posted' },
      { key: 'supplier_payment', table: 'supplier_payments' },
      { key: 'expense', table: 'expenses', statusFilter: 'approved,paid' },
      { key: 'expense_payment', table: 'expense_payments', statusFilter: 'posted' },
      { key: 'production_batch', table: 'production_batches', statusFilter: 'completed' },
    ];
    for (const c of checks) {
      let tq = supabase.from(c.table).select('id, factory_id');
      if (c.statusFilter) tq = tq.in('status', c.statusFilter.split(','));
      if (factoryIds.length) tq = tq.in('factory_id', factoryIds);
      const { data: rows } = await tq;
      for (const r of (rows ?? []) as { id: string; factory_id: string }[]) {
        if (!posted.has(`${c.key}:${r.id}`)) unposted += 1;
      }
    }
  }
  return {
    revenue,
    cogs,
    grossProfit: revenue - cogs,
    expenses,
    netResult: revenue - cogs - expenses,
    ar: bal('1300'),
    ap: bal('2100'),
    cash: bal('1100'),
    bank: bal('1200'),
    inventoryRm: bal('1401'),
    inventoryFg: bal('1402'),
    totalDebit: tb.totalDebit,
    totalCredit: tb.totalCredit,
    unposted,
  };
}

// Operational documents not yet posted to accounting (per source type)
export async function fetchUnpostedItems(factoryIds: string[]): Promise<{
  key: string;
  label: string;
  rpc: string;
  items: { id: string; label: string; factory_id: string }[];
}[]> {
  const { data: postedRows } = await supabase
    .from('journal_entries')
    .select('source_type, source_id')
    .eq('status', 'posted');
  const posted = new Set(
    ((postedRows ?? []) as { source_type: string; source_id: string | null }[]).map((d) => `${d.source_type}:${d.source_id}`),
  );

  const configs: { key: string; label: string; rpc: string; table: string; statusFilter?: string; select: string; labelFn: (r: Record<string, unknown>) => string }[] = [
    { key: 'sale', label: 'Sales (revenue)', rpc: 'post_sale_journal', table: 'sales_orders', statusFilter: 'confirmed,partially_fulfilled,fully_fulfilled', select: 'id, sale_number, total_amount, factory_id', labelFn: (r) => `${r.sale_number} — ${formatNum(r.total_amount)}` },
    { key: 'sale_cogs', label: 'Sales COGS', rpc: 'post_sale_cogs_journal', table: 'sales_orders', statusFilter: 'partially_fulfilled,fully_fulfilled', select: 'id, sale_number, factory_id', labelFn: (r) => String(r.sale_number) },
    { key: 'customer_payment', label: 'Customer payments', rpc: 'post_customer_payment_journal', table: 'customer_payments', select: 'id, payment_number, amount, factory_id', labelFn: (r) => `${r.payment_number} — ${formatNum(r.amount)}` },
    { key: 'purchase_receipt', label: 'Goods receipts', rpc: 'post_purchase_receipt_journal', table: 'goods_receipts', statusFilter: 'posted', select: 'id, receipt_number, factory_id', labelFn: (r) => String(r.receipt_number) },
    { key: 'supplier_payment', label: 'Supplier payments', rpc: 'post_supplier_payment_journal', table: 'supplier_payments', select: 'id, payment_number, amount, factory_id', labelFn: (r) => `${r.payment_number} — ${formatNum(r.amount)}` },
    { key: 'expense', label: 'Expenses', rpc: 'post_expense_journal', table: 'expenses', statusFilter: 'approved,paid', select: 'id, expense_number, amount, factory_id', labelFn: (r) => `${r.expense_number} — ${formatNum(r.amount)}` },
    { key: 'expense_payment', label: 'Expense payments', rpc: 'post_expense_payment_journal', table: 'expense_payments', statusFilter: 'posted', select: 'id, payment_number, amount, factory_id', labelFn: (r) => `${r.payment_number} — ${formatNum(r.amount)}` },
    { key: 'production_batch', label: 'Production batches', rpc: 'post_production_batch_journal', table: 'production_batches', statusFilter: 'completed', select: 'id, batch_number, factory_id', labelFn: (r) => String(r.batch_number) },
  ];

  const out: { key: string; label: string; rpc: string; items: { id: string; label: string; factory_id: string }[] }[] = [];
  for (const c of configs) {
    let q = supabase.from(c.table).select(c.select);
    if (c.statusFilter) q = q.in('status', c.statusFilter.split(','));
    if (factoryIds.length) q = q.in('factory_id', factoryIds);
    const { data } = await q;
    const items = ((data ?? []) as unknown as Record<string, unknown>[])
      .filter((r) => !posted.has(`${c.key}:${r.id}`))
      .map((r) => ({ id: r.id as string, label: c.labelFn(r), factory_id: r.factory_id as string }));
    if (items.length) out.push({ key: c.key, label: c.label, rpc: c.rpc, items });
  }
  return out;
}

function formatNum(v: unknown): string {
  return Number(v ?? 0).toLocaleString(undefined, { maximumFractionDigits: 2 });
}
