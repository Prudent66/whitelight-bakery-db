import { supabase } from './supabase';
import { toAppError } from './api';
import type {
  Expense,
  ExpenseCategory,
  ExpensePaymentRow,
  ExpenseRow,
  ExpenseSummary,
  FinancialPeriod,
  FinancialSummary,
} from '../types';

function monthStartIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-01`;
}

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

// ---------- Categories ----------

export async function fetchCategories(): Promise<ExpenseCategory[]> {
  const { data, error } = await supabase
    .from('expense_categories')
    .select('*')
    .order('category_name');
  if (error) throw toAppError(error, 'Could not load expense categories.');
  return (data ?? []) as ExpenseCategory[];
}

export async function createCategory(payload: {
  category_code: string;
  category_name: string;
  description: string | null;
}): Promise<ExpenseCategory> {
  const { data, error } = await supabase.from('expense_categories').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the expense category.');
  return data as ExpenseCategory;
}

export async function updateCategory(
  id: string,
  changes: Partial<Omit<ExpenseCategory, 'id' | 'created_at'>>,
): Promise<ExpenseCategory> {
  const { data, error } = await supabase
    .from('expense_categories')
    .update(changes)
    .eq('id', id)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not update the expense category.');
  return data as ExpenseCategory;
}

// ---------- Expenses ----------

export async function fetchExpenses(filters: {
  factoryIds: string[];
  status?: string;
  categoryId?: string;
}): Promise<ExpenseRow[]> {
  let q = supabase
    .from('expenses')
    .select('*, factories ( id, code, name ), expense_categories ( id, category_code, category_name )')
    .order('created_at', { ascending: false })
    .limit(200);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.status) q = q.eq('status', filters.status);
  if (filters.categoryId) q = q.eq('category_id', filters.categoryId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load expenses.');
  return (data ?? []) as ExpenseRow[];
}

export async function fetchExpense(id: string): Promise<ExpenseRow | null> {
  const { data, error } = await supabase
    .from('expenses')
    .select('*, factories ( id, code, name ), expense_categories ( id, category_code, category_name )')
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the expense.');
  return (data ?? null) as ExpenseRow | null;
}

export async function createExpense(payload: {
  factory_id: string;
  category_id: string;
  expense_date: string;
  description: string;
  amount: number;
  payee: string | null;
  payment_method: string | null;
  reference: string | null;
  notes: string | null;
}): Promise<Expense> {
  const { data, error } = await supabase.from('expenses').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the expense.');
  return data as Expense;
}

export async function updateExpense(
  id: string,
  changes: Partial<Pick<Expense, 'description' | 'category_id' | 'amount' | 'expense_date' | 'payee' | 'payment_method' | 'reference' | 'notes'>>,
): Promise<Expense> {
  const { data, error } = await supabase.from('expenses').update(changes).eq('id', id).select().single();
  if (error) throw toAppError(error, 'Could not update the expense.');
  return data as Expense;
}

export async function submitExpense(id: string): Promise<string> {
  const { data, error } = await supabase.rpc('submit_expense', { p_expense_id: id });
  if (error) throw toAppError(error, 'Could not submit the expense.');
  return data as string;
}

export async function approveExpense(id: string): Promise<string> {
  const { data, error } = await supabase.rpc('approve_expense', { p_expense_id: id });
  if (error) throw toAppError(error, 'Could not approve the expense.');
  return data as string;
}

export async function rejectExpense(id: string, reason: string): Promise<string> {
  const { data, error } = await supabase.rpc('reject_expense', { p_expense_id: id, p_reason: reason });
  if (error) throw toAppError(error, 'Could not reject the expense.');
  return data as string;
}

export async function cancelExpense(id: string): Promise<string> {
  const { data, error } = await supabase.rpc('cancel_expense', { p_expense_id: id });
  if (error) throw toAppError(error, 'Could not cancel the expense.');
  return data as string;
}

export async function reverseExpense(id: string): Promise<{ reversed_payments: number }> {
  const { data, error } = await supabase.rpc('reverse_expense', { p_expense_id: id });
  if (error) throw toAppError(error, 'Could not reverse the expense.');
  return data as { reversed_payments: number };
}

// ---------- Payments ----------

export async function fetchExpensePayments(filters: {
  factoryIds: string[];
}): Promise<ExpensePaymentRow[]> {
  let q = supabase
    .from('expense_payments')
    .select('*, expenses ( id, expense_number, description ), factories ( id, code, name )')
    .order('created_at', { ascending: false })
    .limit(200);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load expense payments.');
  return (data ?? []) as ExpensePaymentRow[];
}

export async function fetchExpensePaymentsFor(expenseId: string): Promise<ExpensePaymentRow[]> {
  const { data, error } = await supabase
    .from('expense_payments')
    .select('*, expenses ( id, expense_number, description ), factories ( id, code, name )')
    .eq('expense_id', expenseId)
    .order('created_at', { ascending: false });
  if (error) throw toAppError(error, 'Could not load the expense payments.');
  return (data ?? []) as ExpensePaymentRow[];
}

export async function postExpensePayment(payload: {
  expense_id: string;
  amount: number;
  payment_date: string;
  payment_method: string;
  reference: string | null;
  notes: string | null;
}): Promise<string> {
  const { data, error } = await supabase.rpc('post_expense_payment', {
    p_expense_id: payload.expense_id,
    p_amount: payload.amount,
    p_payment_date: payload.payment_date,
    p_payment_method: payload.payment_method,
    p_reference: payload.reference,
    p_notes: payload.notes,
  });
  if (error) throw toAppError(error, 'Could not record the expense payment.');
  return data as string;
}

export async function reverseExpensePayment(paymentId: string): Promise<{ payment_number: string; amount: number }> {
  const { data, error } = await supabase.rpc('reverse_expense_payment', { p_payment_id: paymentId });
  if (error) throw toAppError(error, 'Could not reverse the payment.');
  return data as { payment_number: string; amount: number };
}

// ---------- Financial periods ----------

export async function fetchPeriods(): Promise<FinancialPeriod[]> {
  const { data, error } = await supabase
    .from('financial_periods')
    .select('*')
    .order('period_year', { ascending: false })
    .order('period_month', { ascending: false });
  if (error) throw toAppError(error, 'Could not load financial periods.');
  return (data ?? []) as FinancialPeriod[];
}

export async function finalizePeriod(year: number, month: number): Promise<string> {
  const { data, error } = await supabase.rpc('finalize_period', { p_year: year, p_month: month });
  if (error) throw toAppError(error, 'Could not finalize the period.');
  return data as string;
}

export async function reopenPeriod(year: number, month: number): Promise<string> {
  const { data, error } = await supabase.rpc('reopen_period', { p_year: year, p_month: month });
  if (error) throw toAppError(error, 'Could not reopen the period.');
  return data as string;
}

// ---------- Summaries ----------

export async function fetchExpenseSummary(factoryIds: string[]): Promise<ExpenseSummary> {
  let q = supabase
    .from('expenses')
    .select('amount, status, expense_date, factory_id');
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load expense summary.');
  const monthStart = monthStartIso();
  const today = todayIso();
  const summary: ExpenseSummary = {
    expensesToday: 0,
    expensesThisMonth: 0,
    pendingApproval: 0,
    approvedUnpaid: 0,
    paidExpenses: 0,
    outstandingAmount: 0,
  };
  for (const e of (data ?? []) as { amount: number; status: string; expense_date: string }[]) {
    if (e.expense_date >= monthStart && !['cancelled', 'reversed', 'rejected'].includes(e.status)) {
      summary.expensesThisMonth += e.amount;
      if (e.expense_date === today) summary.expensesToday += e.amount;
    }
    if (e.status === 'pending_approval') summary.pendingApproval += 1;
    if (e.status === 'approved') {
      summary.approvedUnpaid += 1;
      summary.outstandingAmount += e.amount;
    }
    if (e.status === 'paid') summary.paidExpenses += 1;
  }
  return summary;
}

export type MonthlyFinancialRow = {
  month: string; // YYYY-MM
  sales: number;
  purchases: number;
  productionMaterialCost: number;
  expenses: number;
};

export async function fetchMonthlyReport(factoryIds: string[], year: number): Promise<MonthlyFinancialRow[]> {
  const yearStart = `${year}-01-01`;
  const yearEnd = `${year}-12-31`;

  const [sales, inv, pay, sinv, spay, cons, waste, exp] = await Promise.all([
    supabase.from('sales_orders').select('total_amount, sale_date, status').gte('sale_date', yearStart).lte('sale_date', yearEnd).then(r => r.error ? [] : r.data ?? []),
    supabase.from('customer_payments').select('amount, payment_date, factory_id').gte('payment_date', yearStart).lte('payment_date', yearEnd).then(r => r.error ? [] : r.data ?? []),
    supabase.from('sales_returns').select('quantity, unit_price, status, created_at, factory_id').then(r => r.error ? [] : r.data ?? []),
    supabase.from('supplier_invoices').select('total_amount, invoice_date, factory_id').gte('invoice_date', yearStart).lte('invoice_date', yearEnd).then(r => r.error ? [] : r.data ?? []),
    supabase.from('supplier_payments').select('amount, payment_date, factory_id').gte('payment_date', yearStart).lte('payment_date', yearEnd).then(r => r.error ? [] : r.data ?? []),
    supabase.from('batch_consumptions').select('quantity, unit_cost, consumed_at, production_batches!inner ( factory_id )').then(r => r.error ? [] : r.data ?? []),
    supabase.from('production_waste').select('quantity, unit_cost, status, created_at, production_batches!inner ( factory_id )').then(r => r.error ? [] : r.data ?? []),
    supabase.from('expenses').select('amount, expense_date, status, factory_id').gte('expense_date', yearStart).lte('expense_date', yearEnd).then(r => r.error ? [] : r.data ?? []),
  ]);

  const fids = new Set(factoryIds);
  const inScope = (fid: string | null | undefined) => !factoryIds.length || (fid ? fids.has(fid) : true);
  const rows = new Map<string, MonthlyFinancialRow>();
  const row = (dateStr: string) => {
    const m = dateStr.slice(0, 7);
    if (!rows.has(m)) rows.set(m, { month: m, sales: 0, purchases: 0, productionMaterialCost: 0, expenses: 0 });
    return rows.get(m)!;
  };

  for (const s of sales as { total_amount: number; sale_date: string; status: string; factory_id: string }[]) {
    if (!['draft', 'cancelled', 'reversed'].includes(s.status) && inScope(s.factory_id)) row(s.sale_date).sales += s.total_amount;
  }
  for (const i of sinv as { total_amount: number; invoice_date: string; factory_id: string }[]) {
    if (inScope(i.factory_id)) row(i.invoice_date).purchases += i.total_amount;
  }
  for (const c of cons as { quantity: number; unit_cost: number; consumed_at: string; production_batches: { factory_id: string }[] }[]) {
    if (inScope(c.production_batches?.[0]?.factory_id)) row(c.consumed_at).productionMaterialCost += c.quantity * c.unit_cost;
  }
  for (const e of exp as { amount: number; expense_date: string; status: string; factory_id: string }[]) {
    if (!['cancelled', 'reversed', 'rejected'].includes(e.status) && inScope(e.factory_id)) row(e.expense_date).expenses += e.amount;
  }

  return [...rows.values()].sort((a, b) => a.month.localeCompare(b.month));
}

export async function fetchFinancialSummary(factoryIds: string[]): Promise<FinancialSummary> {
  const monthStart = monthStartIso();
  const today = todayIso();
  const fids = new Set(factoryIds);
  const inScope = (fid: string | null | undefined) => !factoryIds.length || (fid ? fids.has(fid) : true);

  const [sales, cpay, sinv, spay, cons, waste, exp, expay] = await Promise.all([
    supabase.from('sales_orders').select('total_amount, paid_amount, returned_amount, status, sale_date, factory_id').then(r => r.error ? [] : r.data ?? []),
    supabase.from('customer_payments').select('amount, payment_date, factory_id').gte('payment_date', monthStart).then(r => r.error ? [] : r.data ?? []),
    supabase.from('supplier_invoices').select('total_amount, paid_amount, status, invoice_date, factory_id').gte('invoice_date', monthStart).then(r => r.error ? [] : r.data ?? []),
    supabase.from('supplier_payments').select('amount, payment_date, factory_id').gte('payment_date', monthStart).then(r => r.error ? [] : r.data ?? []),
    supabase.from('batch_consumptions').select('quantity, unit_cost, consumed_at, production_batches!inner ( factory_id )').then(r => r.error ? [] : r.data ?? []),
    supabase.from('production_waste').select('quantity, unit_cost, status, created_at, production_batches!inner ( factory_id )').then(r => r.error ? [] : r.data ?? []),
    supabase.from('expenses').select('amount, paid_amount, expense_date, status, factory_id').gte('expense_date', monthStart).then(r => r.error ? [] : r.data ?? []),
    supabase.from('expense_payments').select('amount, payment_date, factory_id, status').gte('payment_date', monthStart).then(r => r.error ? [] : r.data ?? []),
  ]);

  const s: FinancialSummary = {
    salesThisMonth: 0,
    customerPaymentsThisMonth: 0,
    customerOutstanding: 0,
    purchasesThisMonth: 0,
    supplierPaymentsThisMonth: 0,
    supplierOutstanding: 0,
    productionMaterialCost: 0,
    wasteCost: 0,
    expensesThisMonth: 0,
    expensePaymentsThisMonth: 0,
  };

  for (const x of sales as { total_amount: number; paid_amount: number; returned_amount: number; status: string; sale_date: string; factory_id: string }[]) {
    if (['draft', 'cancelled', 'reversed'].includes(x.status) || !inScope(x.factory_id)) continue;
    if (x.sale_date >= monthStart) s.salesThisMonth += x.total_amount;
    s.customerOutstanding += x.total_amount - x.paid_amount - x.returned_amount;
  }
  for (const p of cpay as { amount: number; payment_date: string; factory_id: string }[]) {
    if (inScope(p.factory_id)) s.customerPaymentsThisMonth += p.amount;
  }
  for (const i of sinv as { total_amount: number; paid_amount: number; status: string; invoice_date: string; factory_id: string }[]) {
    if (i.status === 'cancelled' || !inScope(i.factory_id)) continue;
    s.purchasesThisMonth += i.total_amount;
    s.supplierOutstanding += i.total_amount - i.paid_amount;
  }
  for (const p of spay as { amount: number; payment_date: string; factory_id: string }[]) {
    if (inScope(p.factory_id)) s.supplierPaymentsThisMonth += p.amount;
  }
  for (const c of cons as { quantity: number; unit_cost: number; consumed_at: string; production_batches: { factory_id: string }[] }[]) {
    if (c.consumed_at.slice(0, 10) >= monthStart && inScope(c.production_batches?.[0]?.factory_id)) {
      s.productionMaterialCost += c.quantity * c.unit_cost;
    }
  }
  for (const w of waste as { quantity: number; unit_cost: number; status: string; created_at: string; production_batches: { factory_id: string }[] }[]) {
    if (w.status === 'posted' && w.created_at.slice(0, 10) >= monthStart && inScope(w.production_batches?.[0]?.factory_id)) {
      s.wasteCost += w.quantity * w.unit_cost;
    }
  }
  for (const e of exp as { amount: number; paid_amount: number; expense_date: string; status: string; factory_id: string }[]) {
    if (['cancelled', 'reversed', 'rejected'].includes(e.status) || !inScope(e.factory_id)) continue;
    s.expensesThisMonth += e.amount;
  }
  for (const p of expay as { amount: number; payment_date: string; factory_id: string; status: string }[]) {
    if (p.status === 'posted' && inScope(p.factory_id)) s.expensePaymentsThisMonth += p.amount;
  }

  return s;
}
