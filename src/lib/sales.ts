import { supabase } from './supabase';
import { toAppError } from './api';
import type {
  Customer,
  CustomerBalance,
  CustomerPayment,
  CustomerPaymentRow,
  CustomerRow,
  Sale,
  SaleFulfillment,
  SaleFulfillmentLine,
  SaleFulfillmentLineRow,
  SaleFulfillmentRow,
  SaleLine,
  SaleRow,
  SalesReturn,
  SalesReturnRow,
  SalesSummary,
} from '../types';

// ---------- Customers ----------

export async function fetchCustomers(filters: {
  search?: string;
  customerType?: string;
  status?: string;
  creditEnabled?: boolean;
}): Promise<CustomerRow[]> {
  let q = supabase.from('customers').select('*').order('customer_name');
  const s = filters.search?.trim();
  if (s) {
    const pat = `%${s.replace(/[%,()]/g, '')}%`;
    q = q.or(`customer_name.ilike.${pat},customer_code.ilike.${pat},contact_person.ilike.${pat},phone.ilike.${pat}`);
  }
  if (filters.customerType) q = q.eq('customer_type', filters.customerType);
  if (filters.status) q = q.eq('status', filters.status);
  if (filters.creditEnabled !== undefined) q = q.eq('credit_enabled', filters.creditEnabled);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load customers.');
  return (data ?? []) as CustomerRow[];
}

export async function fetchCustomer(id: string): Promise<Customer | null> {
  const { data, error } = await supabase
    .from('customers')
    .select('*')
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the customer.');
  return (data ?? null) as Customer | null;
}

export async function fetchCustomerFactories(customerId: string): Promise<string[]> {
  const { data, error } = await supabase
    .from('customer_factories')
    .select('factory_id')
    .eq('customer_id', customerId);
  if (error) throw toAppError(error, 'Could not load the customer factories.');
  return ((data ?? []) as { factory_id: string }[]).map((r) => r.factory_id);
}

export async function createCustomer(payload: {
  customer_name: string;
  customer_type: string;
  contact_person: string | null;
  phone: string | null;
  email: string | null;
  address: string | null;
  city: string | null;
  state: string | null;
  credit_enabled: boolean;
  credit_limit: number;
  payment_terms: string | null;
  notes: string | null;
  factory_ids: string[];
}): Promise<Customer> {
  const { factory_ids, ...row } = payload;
  const { data, error } = await supabase.from('customers').insert(row).select().single();
  if (error) throw toAppError(error, 'Could not create the customer.');
  const customer = data as Customer;
  if (factory_ids.length) {
    const { error: cfErr } = await supabase
      .from('customer_factories')
      .insert(factory_ids.map((factory_id) => ({ customer_id: customer.id, factory_id })));
    if (cfErr) {
      await supabase.from('customers').delete().eq('id', customer.id);
      throw toAppError(cfErr, 'Could not link the customer to factories.');
    }
  }
  return customer;
}

export async function updateCustomer(
  id: string,
  changes: Partial<Omit<Customer, 'id' | 'customer_code' | 'created_at'>>,
): Promise<Customer> {
  const { data, error } = await supabase
    .from('customers')
    .update(changes)
    .eq('id', id)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not update the customer.');
  return data as Customer;
}

export async function setCustomerFactories(
  customerId: string,
  factoryIds: string[],
): Promise<void> {
  const { error: delErr } = await supabase
    .from('customer_factories')
    .delete()
    .eq('customer_id', customerId);
  if (delErr) throw toAppError(delErr, 'Could not update the customer factories.');
  if (!factoryIds.length) return;
  const { error: insErr } = await supabase
    .from('customer_factories')
    .insert(factoryIds.map((factory_id) => ({ customer_id: customerId, factory_id })));
  if (insErr) throw toAppError(insErr, 'Could not update the customer factories.');
}

// ---------- Customer balances ----------

export async function fetchCustomerBalances(): Promise<Record<string, CustomerBalance>> {
  const { data: sales, error } = await supabase
    .from('sales_orders')
    .select('customer_id, total_amount, paid_amount, returned_amount, due_date, status, sale_date');
  if (error) throw toAppError(error, 'Could not calculate customer balances.');
  const map: Record<string, CustomerBalance> = {};
  const today = new Date().toISOString().slice(0, 10);
  for (const s of (sales ?? []) as {
    customer_id: string;
    total_amount: number;
    paid_amount: number;
    returned_amount: number;
    due_date: string | null;
    status: string;
    sale_date: string;
  }[]) {
    if (!['confirmed', 'partially_fulfilled', 'fully_fulfilled'].includes(s.status)) continue;
    const b = (map[s.customer_id] ??= {
      customer_id: s.customer_id,
      total_sales: 0,
      total_paid: 0,
      total_returns: 0,
      outstanding: 0,
      overdue_amount: 0,
      sale_count: 0,
      last_sale_date: null as string | null,
    });
    const outstanding = s.total_amount - s.paid_amount - s.returned_amount;
    b.total_sales += s.total_amount;
    b.total_paid += s.paid_amount;
    b.total_returns += s.returned_amount;
    b.outstanding += outstanding;
    b.sale_count += 1;
    if (!b.last_sale_date || s.sale_date > b.last_sale_date) b.last_sale_date = s.sale_date;
    if (s.due_date && s.due_date < today && outstanding > 0) {
      b.overdue_amount += outstanding;
    }
  }
  return map;
}

// ---------- Sales orders ----------

export async function fetchSales(filters: {
  factoryIds: string[];
  status?: string;
  paymentStatus?: string;
  customerId?: string;
  saleType?: string;
}): Promise<SaleRow[]> {
  let q = supabase
    .from('sales_orders')
    .select(
      '*, customers ( id, customer_code, customer_name, customer_type ), factories ( id, code, name ), creator:profiles!sales_orders_created_by_fkey ( id, full_name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.status) q = q.eq('status', filters.status);
  if (filters.paymentStatus) q = q.eq('payment_status', filters.paymentStatus);
  if (filters.customerId) q = q.eq('customer_id', filters.customerId);
  if (filters.saleType) q = q.eq('sale_type', filters.saleType);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load sales.');
  return (data ?? []) as SaleRow[];
}

export async function fetchSale(id: string): Promise<SaleRow | null> {
  const { data, error } = await supabase
    .from('sales_orders')
    .select(
      '*, customers ( id, customer_code, customer_name, customer_type, phone, credit_enabled, credit_limit ), factories ( id, code, name ), creator:profiles!sales_orders_created_by_fkey ( id, full_name )',
    )
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the sale.');
  return (data ?? null) as SaleRow | null;
}

export async function fetchSaleLines(saleId: string): Promise<SaleLine[]> {
  const { data, error } = await supabase
    .from('sale_lines')
    .select('*, items ( id, item_code, name, requires_lot ), units_of_measure ( id, code, name )')
    .eq('sale_id', saleId);
  if (error) throw toAppError(error, 'Could not load the sale lines.');
  return (data ?? []) as SaleLine[];
}

export async function createSale(payload: {
  customer_id: string;
  factory_id: string;
  sale_type: string;
  sale_date: string;
  due_date: string | null;
  requested_delivery_date: string | null;
  discount_amount: number;
  notes: string | null;
  lines: { item_id: string; quantity: number; unit_id: string; unit_price: number; line_discount: number }[];
}): Promise<Sale> {
  const { data: sale, error: saleErr } = await supabase
    .from('sales_orders')
    .insert({
      customer_id: payload.customer_id,
      factory_id: payload.factory_id,
      sale_type: payload.sale_type,
      sale_date: payload.sale_date,
      due_date: payload.due_date,
      requested_delivery_date: payload.requested_delivery_date,
      discount_amount: payload.discount_amount,
      notes: payload.notes,
    })
    .select()
    .single();
  if (saleErr) throw toAppError(saleErr, 'Could not create the sale.');
  const typedSale = sale as Sale;
  const { error: linesErr } = await supabase.from('sale_lines').insert(
    payload.lines.map((l) => ({
      sale_id: typedSale.id,
      item_id: l.item_id,
      quantity: l.quantity,
      unit_id: l.unit_id,
      unit_price: l.unit_price,
      line_discount: l.line_discount,
    })),
  );
  if (linesErr) {
    // roll back the empty header to avoid an orphaned sale
    await supabase.from('sales_orders').delete().eq('id', typedSale.id);
    throw toAppError(linesErr, 'Could not create the sale lines.');
  }
  return typedSale;
}

export async function confirmSale(saleId: string): Promise<string> {
  const { data, error } = await supabase.rpc('confirm_sale', { p_sale_id: saleId });
  if (error) throw toAppError(error, 'Could not confirm the sale.');
  return data as string;
}

export async function cancelSale(saleId: string): Promise<string> {
  const { data, error } = await supabase.rpc('cancel_sale', { p_sale_id: saleId });
  if (error) throw toAppError(error, 'Could not cancel the sale.');
  return data as string;
}

// ---------- Fulfillment ----------

export async function fetchFulfillments(saleId: string): Promise<SaleFulfillmentRow[]> {
  const { data, error } = await supabase
    .from('sale_fulfillments')
    .select(
      '*, sales_orders ( id, sale_number ), factories ( id, code, name ), warehouses ( id, name ), warehouse_locations ( id, name )',
    )
    .eq('sale_id', saleId)
    .order('created_at', { ascending: false });
  if (error) throw toAppError(error, 'Could not load fulfillments.');
  return (data ?? []) as SaleFulfillmentRow[];
}

export async function fetchFulfillmentLines(fulfillmentId: string): Promise<SaleFulfillmentLineRow[]> {
  const { data, error } = await supabase
    .from('sale_fulfillment_lines')
    .select('*, items ( id, item_code, name )')
    .eq('fulfillment_id', fulfillmentId);
  if (error) throw toAppError(error, 'Could not load the fulfillment lines.');
  return (data ?? []) as SaleFulfillmentLineRow[];
}

export async function createFulfillment(payload: {
  sale_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  fulfillment_date: string;
  notes: string | null;
  lines: { sale_line_id: string; item_id: string; quantity: number; lot_number: string | null }[];
}): Promise<SaleFulfillment> {
  const { data: flf, error: fErr } = await supabase
    .from('sale_fulfillments')
    .insert({
      sale_id: payload.sale_id,
      factory_id: payload.factory_id,
      warehouse_id: payload.warehouse_id,
      location_id: payload.location_id,
      fulfillment_date: payload.fulfillment_date,
      notes: payload.notes,
    })
    .select()
    .single();
  if (fErr) throw toAppError(fErr, 'Could not create the fulfillment.');
  const typed = flf as SaleFulfillment;
  const { error: lErr } = await supabase
    .from('sale_fulfillment_lines')
    .insert(payload.lines.map((l) => ({ ...l, fulfillment_id: typed.id })));
  if (lErr) {
    await supabase.from('sale_fulfillments').delete().eq('id', typed.id);
    throw toAppError(lErr, 'Could not create the fulfillment lines.');
  }
  return typed;
}

export async function postFulfillment(fulfillmentId: string): Promise<{ movements: number }> {
  const { data, error } = await supabase.rpc('post_sale_fulfillment', { p_fulfillment_id: fulfillmentId });
  if (error) throw toAppError(error, 'Could not post the fulfillment.');
  return data as { movements: number };
}

export async function reverseFulfillment(fulfillmentId: string): Promise<{ reversed_movements: number }> {
  const { data, error } = await supabase.rpc('reverse_sale_fulfillment', { p_fulfillment_id: fulfillmentId });
  if (error) throw toAppError(error, 'Could not reverse the fulfillment.');
  return data as { reversed_movements: number };
}

// ---------- Customer payments ----------

export async function fetchCustomerPayments(filters: {
  factoryIds: string[];
  customerId?: string;
}): Promise<CustomerPaymentRow[]> {
  let q = supabase
    .from('customer_payments')
    .select(
      '*, customers ( id, customer_code, customer_name ), sales_orders ( id, sale_number ), factories ( id, code, name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.customerId) q = q.eq('customer_id', filters.customerId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load customer payments.');
  return (data ?? []) as CustomerPaymentRow[];
}

export async function postCustomerPayment(payload: {
  sale_id: string;
  amount: number;
  payment_date: string;
  payment_method: string;
  reference: string | null;
  notes: string | null;
}): Promise<string> {
  const { data, error } = await supabase.rpc('post_customer_payment', {
    p_sale_id: payload.sale_id,
    p_amount: payload.amount,
    p_payment_date: payload.payment_date,
    p_payment_method: payload.payment_method,
    p_reference: payload.reference,
    p_notes: payload.notes,
  });
  if (error) throw toAppError(error, 'Could not record the payment.');
  return data as string;
}

// ---------- Sales returns ----------

export async function fetchSalesReturns(filters: {
  factoryIds: string[];
  customerId?: string;
  saleId?: string;
}): Promise<SalesReturnRow[]> {
  let q = supabase
    .from('sales_returns')
    .select(
      '*, sales_orders ( id, sale_number ), customers ( id, customer_code, customer_name ), items ( id, item_code, name ), factories ( id, code, name ), warehouses ( id, name ), warehouse_locations ( id, name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.customerId) q = q.eq('customer_id', filters.customerId);
  if (filters.saleId) q = q.eq('sale_id', filters.saleId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load sales returns.');
  return (data ?? []) as SalesReturnRow[];
}

export async function createSalesReturn(payload: {
  sale_id: string;
  sale_line_id: string;
  customer_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  item_id: string;
  quantity: number;
  unit_price: number;
  lot_number: string | null;
  reason: string;
  notes: string | null;
}): Promise<SalesReturn> {
  const { data, error } = await supabase.from('sales_returns').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the sales return.');
  return data as SalesReturn;
}

export async function postSalesReturn(returnId: string): Promise<string> {
  const { data, error } = await supabase.rpc('post_sales_return', { p_return_id: returnId });
  if (error) throw toAppError(error, 'Could not post the sales return.');
  return data as string;
}

export async function reverseSalesReturn(returnId: string): Promise<{ reversed_movements: number }> {
  const { data, error } = await supabase.rpc('reverse_sales_return', { p_return_id: returnId });
  if (error) throw toAppError(error, 'Could not reverse the sales return.');
  return data as { reversed_movements: number };
}

// ---------- Sales summary (dashboard) ----------

export async function fetchSalesSummary(factoryIds: string[]): Promise<SalesSummary> {
  const monthStart = new Date();
  monthStart.setDate(1);
  const monthStartIso = monthStart.toISOString().slice(0, 10);
  const today = new Date().toISOString().slice(0, 10);

  let sq = supabase
    .from('sales_orders')
    .select('sale_number, total_amount, paid_amount, returned_amount, due_date, sale_date, status, payment_status, factory_id');
  if (factoryIds.length) sq = sq.in('factory_id', factoryIds);
  const { data: sales, error: e1 } = await sq;
  if (e1) throw toAppError(e1, 'Could not load sales summary.');

  let rq = supabase.from('sales_returns').select('quantity, unit_price, status, factory_id, created_at');
  if (factoryIds.length) rq = rq.in('factory_id', factoryIds);
  const { data: returns, error: e2 } = await rq;
  if (e2) throw toAppError(e2, 'Could not load sales returns summary.');

  const summary: SalesSummary = {
    salesToday: 0,
    salesThisMonth: 0,
    salesCount: 0,
    unpaidSales: 0,
    partiallyPaidSales: 0,
    outstandingAmount: 0,
    overdueAmount: 0,
    returnsThisMonth: 0,
    returnsCount: 0,
  };

  for (const s of (sales ?? []) as {
    total_amount: number;
    paid_amount: number;
    returned_amount: number;
    due_date: string | null;
    sale_date: string;
    status: string;
    payment_status: string;
  }[]) {
    if (['draft', 'cancelled', 'reversed'].includes(s.status)) continue;
    const outstanding = s.total_amount - s.paid_amount - s.returned_amount;
    summary.salesCount += 1;
    if (s.sale_date === today) summary.salesToday += s.total_amount;
    if (s.sale_date >= monthStartIso) summary.salesThisMonth += s.total_amount;
    if (outstanding > 0) {
      summary.outstandingAmount += outstanding;
      if (s.due_date && s.due_date < today) summary.overdueAmount += outstanding;
      if (s.payment_status === 'unpaid') summary.unpaidSales += 1;
      if (s.payment_status === 'partially_paid') summary.partiallyPaidSales += 1;
    }
  }

  for (const r of (returns ?? []) as { quantity: number; unit_price: number; status: string; created_at: string }[]) {
    if (r.status !== 'posted') continue;
    const created = r.created_at.slice(0, 10);
    if (created >= monthStartIso) {
      summary.returnsThisMonth += r.quantity * r.unit_price;
      summary.returnsCount += 1;
    }
  }

  return summary;
}
