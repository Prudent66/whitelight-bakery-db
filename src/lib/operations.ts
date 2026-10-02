import { supabase } from './supabase';
import { toAppError } from './api';
import type { Factory } from '../types';

export type Delivery = {
  id: string;
  delivery_number: string;
  sale_id: string;
  customer_id: string;
  factory_id: string;
  assigned_driver_id: string | null;
  delivery_address: string;
  requested_date: string | null;
  scheduled_date: string | null;
  vehicle_info: string | null;
  status: string;
  dispatched_at: string | null;
  delivered_at: string | null;
  proof_reference: string | null;
  notes: string | null;
};

export type DeliveryRow = Delivery & {
  sales_orders: Pick<{ sale_number: string; total_amount: number }, 'sale_number' | 'total_amount'> | null;
  customers: { customer_name: string } | null;
  factories: { name: string } | null;
  employees: { first_name: string; last_name: string } | null;
};

export async function fetchDeliveries(factoryIds: string[], status?: string): Promise<DeliveryRow[]> {
  let q = supabase
    .from('deliveries')
    .select('*, sales_orders ( sale_number, total_amount ), customers ( customer_name ), factories ( name ), employees ( first_name, last_name )')
    .order('created_at', { ascending: false })
    .limit(100);
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  if (status) q = q.eq('status', status);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load deliveries.');
  return (data ?? []) as unknown as DeliveryRow[];
}

export async function fetchDeliverableSales(factoryIds: string[]) {
  let q = supabase
    .from('sales_orders')
    .select('id, sale_number, customer_id, factory_id, total_amount, customers ( customer_name ), factories ( name )')
    .in('status', ['confirmed', 'partially_fulfilled', 'fully_fulfilled'])
    .order('created_at', { ascending: false })
    .limit(50);
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load sales for delivery.');
  return (data ?? []) as unknown as {
    id: string; sale_number: string; customer_id: string; factory_id: string; total_amount: number;
    customers: { customer_name: string } | null; factories: { name: string } | null;
  }[];
}

export async function fetchDrivers(factoryIds: string[]) {
  let q = supabase
    .from('employees')
    .select('id, first_name, last_name, employee_number, factory_id, position, employment_status')
    .eq('employment_status', 'active')
    .order('first_name');
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load employees.');
  // Drivers = delivery/logistics employees (Driver, Delivery Manager, etc.)
  return ((data ?? []) as { id: string; first_name: string; last_name: string; employee_number: string; factory_id: string; position: string }[])
    .filter((e) => /driver|delivery/i.test(e.position));
}

export async function createDelivery(payload: {
  sale_id: string; customer_id: string; factory_id: string;
  delivery_address: string; requested_date: string | null; scheduled_date: string | null;
  assigned_driver_id: string | null; vehicle_info: string | null; notes: string | null;
}): Promise<Delivery> {
  const { data, error } = await supabase.from('deliveries').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the delivery.');
  return data as Delivery;
}

export async function setDeliveryStatus(id: string, status: string): Promise<string> {
  const { data, error } = await supabase.rpc('set_delivery_status', { p_delivery_id: id, p_status: status });
  if (error) throw toAppError(error, 'Could not update the delivery.');
  return data as string;
}

export async function assignDriver(id: string, driverId: string | null, vehicleInfo: string | null, scheduledDate: string | null): Promise<void> {
  const { error } = await supabase
    .from('deliveries')
    .update({ assigned_driver_id: driverId, vehicle_info: vehicleInfo, scheduled_date: scheduledDate })
    .eq('id', id);
  if (error) throw toAppError(error, 'Could not assign the driver.');
}

// ---------- Payroll ----------

export type PayrollRunRow = {
  id: string;
  run_number: string;
  factory_id: string;
  period_year: number;
  period_month: number;
  status: string;
  total_gross: number;
  total_net: number;
  notes: string | null;
  factories: { name: string } | null;
};

export type PayrollRecordRow = {
  id: string;
  run_id: string;
  employee_id: string;
  basic_salary: number;
  allowances: number;
  deductions: number;
  gross_pay: number;
  net_pay: number;
  payment_status: string;
  employees: { first_name: string; last_name: string; employee_number: string } | null;
};

export async function fetchPayrollRuns(factoryIds: string[]): Promise<PayrollRunRow[]> {
  let q = supabase.from('payroll_runs').select('*, factories ( name )').order('created_at', { ascending: false }).limit(50);
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load payroll runs.');
  return (data ?? []) as unknown as PayrollRunRow[];
}

export async function fetchPayrollRecords(runId: string): Promise<PayrollRecordRow[]> {
  const { data, error } = await supabase
    .from('payroll_records')
    .select('*, employees ( first_name, last_name, employee_number )')
    .eq('run_id', runId);
  if (error) throw toAppError(error, 'Could not load payroll records.');
  return (data ?? []) as unknown as PayrollRecordRow[];
}

export async function createPayrollRun(payload: {
  factory_id: string; period_year: number; period_month: number; notes: string | null;
}): Promise<PayrollRunRow> {
  const { data, error } = await supabase.from('payroll_runs').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the payroll run.');
  return data as unknown as PayrollRunRow;
}

export async function savePayrollRecords(runId: string, records: {
  employee_id: string; basic_salary: number; allowances: number; deductions: number;
}[]): Promise<void> {
  const { error } = await supabase.from('payroll_records').upsert(
    records.map((r) => ({ ...r, run_id: runId })),
  );
  if (error) throw toAppError(error, 'Could not save payroll records.');
}

export async function setPayrollStatus(id: string, status: string): Promise<string> {
  const { data, error } = await supabase.rpc('set_payroll_status', { p_run_id: id, p_status: status });
  if (error) throw toAppError(error, 'Could not update the payroll run.');
  return data as string;
}

export async function postPayrollJournal(id: string): Promise<string> {
  const { data, error } = await supabase.rpc('post_payroll_journal', { p_run_id: id });
  if (error) throw toAppError(error, 'Could not post the payroll journal.');
  return data as string;
}

// ---------- Distributor awards ----------

export type AwardRow = {
  id: string;
  factory_id: string;
  period_year: number;
  period_month: number;
  customer_id: string | null;
  qualifying_sales: number;
  returns_amount: number;
  final_amount: number;
  gift_description: string | null;
  status: string;
  customers: { customer_name: string } | null;
  factories: { name: string } | null;
};

export async function fetchAwards(factoryIds: string[]): Promise<AwardRow[]> {
  let q = supabase
    .from('distributor_awards')
    .select('*, customers ( customer_name ), factories ( name )')
    .order('period_year', { ascending: false })
    .order('period_month', { ascending: false });
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load distributor awards.');
  return (data ?? []) as unknown as AwardRow[];
}

export async function saveAward(factoryId: string, year: number, month: number, gift: string): Promise<string> {
  const { data, error } = await supabase.rpc('save_distributor_award', {
    p_factory_id: factoryId, p_year: year, p_month: month, p_gift_description: gift || null,
  });
  if (error) throw toAppError(error, 'Could not save the award.');
  return data as string;
}

export async function setAwardStatus(id: string, status: string): Promise<string> {
  const { data, error } = await supabase.rpc('set_award_status', { p_award_id: id, p_status: status });
  if (error) throw toAppError(error, 'Could not update the award.');
  return data as string;
}

// ---------- Notifications (computed; scope-aware; no duplicates) ----------

export type NotificationItem = {
  key: string;
  severity: 'danger' | 'warn' | 'info';
  title: string;
  detail: string;
  count: number;
};

export async function fetchNotifications(factoryIds: string[]): Promise<NotificationItem[]> {
  const inScope = <T extends { factory_id: string }>(rows: T[] | null) =>
    (rows ?? []).filter((r) => !factoryIds.length || factoryIds.includes(r.factory_id));
  const out: NotificationItem[] = [];
  const push = (key: string, severity: NotificationItem['severity'], title: string, detail: string, count: number) => {
    if (count > 0) out.push({ key, severity, title, detail, count });
  };

  const [inv, exp, prod, sales, deliv] = await Promise.all([
    supabase.from('inventory_balances').select('quantity, factory_id, items ( name, reorder_level )').then((r) => r.data),
    supabase.from('expenses').select('id, factory_id, status').in('status', ['pending_approval']).then((r) => r.data),
    supabase.from('production_batches').select('id, factory_id, status').in('status', ['pending_qc']).then((r) => r.data),
    supabase.from('sales_orders').select('id, factory_id, total_amount, paid_amount, returned_amount, due_date, status').in('status', ['confirmed', 'partially_fulfilled', 'fully_fulfilled']).then((r) => r.data),
    supabase.from('deliveries').select('id, factory_id, status').in('status', ['failed']).then((r) => r.data),
  ]);

  let lowCount = 0;
  let criticalCount = 0;
  for (const b of inScope(inv as unknown as { quantity: number; factory_id: string; items: { name: string; reorder_level: number }[] | null }[])) {
    const it = Array.isArray(b.items) ? b.items[0] : b.items;
    const rl = it?.reorder_level ?? 0;
    if (rl > 0 && b.quantity < rl) lowCount += 1;
    if (rl > 0 && b.quantity < rl * 0.5) criticalCount += 1;
  }
  push('critical_stock', 'danger', 'Critical low stock', 'Items below half their reorder level', criticalCount);
  push('low_stock', 'warn', 'Low stock', 'Items below their reorder level', lowCount - criticalCount > 0 ? lowCount - criticalCount : 0);
  push('expense_approvals', 'warn', 'Expense approvals pending', 'Expenses waiting for approval', inScope(exp as { id: string; factory_id: string; status: string }[]).length);
  push('pending_qc', 'warn', 'Production QC pending', 'Batches waiting for quality checks', inScope(prod as { id: string; factory_id: string; status: string }[]).length);
  const today = new Date().toISOString().slice(0, 10);
  let overdueCount = 0;
  let overdueAmt = 0;
  for (const s of inScope(sales as { id: string; factory_id: string; total_amount: number; paid_amount: number; returned_amount: number; due_date: string | null; status: string }[])) {
    const out = s.total_amount - s.paid_amount - s.returned_amount;
    if (out > 0 && s.due_date && s.due_date < today) { overdueCount += 1; overdueAmt += out; }
  }
  push('overdue_customers', 'danger', 'Overdue customer balances', `Overdue receivables of ${overdueAmt.toLocaleString(undefined, { maximumFractionDigits: 0 })}`, overdueCount);
  push('failed_deliveries', 'danger', 'Failed deliveries', 'Deliveries that failed and need action', inScope(deliv as { id: string; factory_id: string; status: string }[]).length);
  return out;
}
