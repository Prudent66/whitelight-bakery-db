import { supabase } from './supabase';
import { toAppError } from './api';
import type {
  GoodsReceipt,
  GoodsReceiptLineRow,
  GoodsReceiptRow,
  POStatus,
  PurchaseOrder,
  PurchaseOrderItemRow,
  PurchaseOrderRow,
  PurchaseReturnRow,
  PurchaseReturn,
  PurchasingSummary,
  Supplier,
  SupplierBalance,
  SupplierInvoice,
  SupplierInvoiceRow,
  SupplierPaymentRow,
} from '../types';

function refNumber(prefix: string): string {
  const d = new Date();
  const ymd = `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
  const rand = Math.floor(Math.random() * 900000 + 100000);
  return `${prefix}-${ymd}-${rand}`;
}

// ---------- Suppliers ----------

export async function fetchSuppliers(search?: string): Promise<Supplier[]> {
  let q = supabase.from('suppliers').select('*').order('supplier_name');
  const s = search?.trim();
  if (s) {
    const pat = `%${s.replace(/[%,()]/g, '')}%`;
    q = q.or(`supplier_name.ilike.${pat},supplier_code.ilike.${pat},contact_person.ilike.${pat}`);
  }
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load suppliers.');
  return (data ?? []) as Supplier[];
}

export async function fetchSupplier(id: string): Promise<Supplier | null> {
  const { data, error } = await supabase
    .from('suppliers')
    .select('*')
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the supplier.');
  return (data ?? null) as Supplier | null;
}

export async function createSupplier(payload: {
  supplier_name: string;
  contact_person: string | null;
  phone: string | null;
  email: string | null;
  address: string | null;
  city: string | null;
  state: string | null;
  payment_terms: string | null;
  notes: string | null;
}): Promise<Supplier> {
  const { data, error } = await supabase.from('suppliers').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the supplier.');
  return data as Supplier;
}

export async function updateSupplier(
  id: string,
  changes: Partial<Omit<Supplier, 'id' | 'supplier_code' | 'created_at'>>,
): Promise<Supplier> {
  const { data, error } = await supabase
    .from('suppliers')
    .update(changes)
    .eq('id', id)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not update the supplier.');
  return data as Supplier;
}

export async function fetchSupplierBalances(): Promise<Record<string, SupplierBalance>> {
  const { data: invoices, error: e1 } = await supabase
    .from('supplier_invoices')
    .select('supplier_id, total_amount, paid_amount, due_date, status');
  if (e1) throw toAppError(e1, 'Could not calculate supplier balances.');
  const map: Record<string, SupplierBalance> = {};
  const today = new Date().toISOString().slice(0, 10);
  for (const inv of (invoices ?? []) as {
    supplier_id: string;
    total_amount: number;
    paid_amount: number;
    due_date: string | null;
    status: string;
  }[]) {
    if (inv.status === 'cancelled') continue;
    const b = (map[inv.supplier_id] ??= {
      supplier_id: inv.supplier_id,
      total_invoiced: 0,
      total_paid: 0,
      outstanding: 0,
      overdue_amount: 0,
    });
    b.total_invoiced += inv.total_amount;
    b.total_paid += inv.paid_amount;
    b.outstanding += inv.total_amount - inv.paid_amount;
    if (inv.due_date && inv.due_date < today && inv.total_amount - inv.paid_amount > 0) {
      b.overdue_amount += inv.total_amount - inv.paid_amount;
    }
  }
  return map;
}

// ---------- Purchase Orders ----------

export async function fetchPurchaseOrders(filters: {
  factoryIds: string[];
  status?: string;
  supplierId?: string;
}): Promise<PurchaseOrderRow[]> {
  let q = supabase
    .from('purchase_orders')
    .select(
      '*, suppliers ( id, supplier_code, supplier_name ), factories ( id, code, name ), creator:profiles!purchase_orders_created_by_fkey ( id, full_name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.status) q = q.eq('status', filters.status);
  if (filters.supplierId) q = q.eq('supplier_id', filters.supplierId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load purchase orders.');
  return (data ?? []) as PurchaseOrderRow[];
}

export async function fetchPurchaseOrder(id: string): Promise<PurchaseOrderRow | null> {
  const { data, error } = await supabase
    .from('purchase_orders')
    .select(
      '*, suppliers ( id, supplier_code, supplier_name ), factories ( id, code, name ), creator:profiles!purchase_orders_created_by_fkey ( id, full_name )',
    )
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the purchase order.');
  return (data ?? null) as PurchaseOrderRow | null;
}

export async function fetchPurchaseOrderItems(poId: string): Promise<PurchaseOrderItemRow[]> {
  const { data, error } = await supabase
    .from('purchase_order_items')
    .select('*, items ( id, item_code, name, requires_lot ), units_of_measure ( id, code, name )')
    .eq('po_id', poId);
  if (error) throw toAppError(error, 'Could not load the PO lines.');
  return (data ?? []) as PurchaseOrderItemRow[];
}

export async function createPurchaseOrder(payload: {
  supplier_id: string;
  factory_id: string;
  order_date: string;
  expected_date: string | null;
  notes: string | null;
  items: { item_id: string; quantity: number; unit_id: string; unit_price: number }[];
}): Promise<PurchaseOrder> {
  const { data: po, error: poErr } = await supabase
    .from('purchase_orders')
    .insert({
      supplier_id: payload.supplier_id,
      factory_id: payload.factory_id,
      order_date: payload.order_date,
      expected_date: payload.expected_date,
      notes: payload.notes,
    })
    .select()
    .single();
  if (poErr) throw toAppError(poErr, 'Could not create the purchase order.');
  const typedPo = po as PurchaseOrder;
  const { error: linesErr } = await supabase.from('purchase_order_items').insert(
    payload.items.map((l) => ({
      po_id: typedPo.id,
      item_id: l.item_id,
      quantity: l.quantity,
      unit_id: l.unit_id,
      unit_price: l.unit_price,
    })),
  );
  if (linesErr) {
    // roll back the empty header to avoid an orphaned PO
    await supabase.from('purchase_orders').delete().eq('id', typedPo.id);
    throw toAppError(linesErr, 'Could not create the PO lines.');
  }
  return typedPo;
}

export async function setPurchaseOrderStatus(
  poId: string,
  status: POStatus,
  current: { status: POStatus },
): Promise<void> {
  const changes: Record<string, unknown> = { status };
  if (status === 'approved') {
    if (current.status !== 'submitted') {
      throw toAppError(new Error('Only submitted POs can be approved.'), 'Only submitted POs can be approved.');
    }
    changes.approved_at = new Date().toISOString();
  }
  if (status === 'cancelled') {
    if (current.status === 'fully_received' || current.status === 'cancelled') {
      throw toAppError(new Error('This PO can no longer be cancelled.'), 'This PO can no longer be cancelled.');
    }
  }
  const { error } = await supabase.from('purchase_orders').update(changes).eq('id', poId);
  if (error) throw toAppError(error, 'Could not update the purchase order.');
}

// ---------- Goods Receipts ----------

export async function fetchReceipts(filters: {
  factoryIds: string[];
  poId?: string;
}): Promise<GoodsReceiptRow[]> {
  let q = supabase
    .from('goods_receipts')
    .select(
      '*, purchase_orders ( id, po_number ), suppliers ( id, supplier_code, supplier_name ), factories ( id, code, name ), warehouses ( id, name ), warehouse_locations ( id, name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.poId) q = q.eq('po_id', filters.poId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load goods receipts.');
  return (data ?? []) as GoodsReceiptRow[];
}

export async function fetchReceipt(id: string): Promise<GoodsReceiptRow | null> {
  const { data, error } = await supabase
    .from('goods_receipts')
    .select(
      '*, purchase_orders ( id, po_number ), suppliers ( id, supplier_code, supplier_name ), factories ( id, code, name ), warehouses ( id, name ), warehouse_locations ( id, name )',
    )
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the receipt.');
  return (data ?? null) as GoodsReceiptRow | null;
}

export async function fetchReceiptLines(receiptId: string): Promise<GoodsReceiptLineRow[]> {
  const { data, error } = await supabase
    .from('goods_receipt_lines')
    .select('*, items ( id, item_code, name ), units_of_measure ( id, code )')
    .eq('receipt_id', receiptId);
  if (error) throw toAppError(error, 'Could not load the receipt lines.');
  return (data ?? []) as GoodsReceiptLineRow[];
}

export async function createReceiptWithLines(payload: {
  po_id: string;
  supplier_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  receipt_date: string;
  notes: string | null;
  lines: {
    po_item_id: string;
    item_id: string;
    quantity_received: number;
    quantity_rejected: number;
    unit_cost: number;
    lot_number: string | null;
    expiry_date: string | null;
  }[];
}): Promise<GoodsReceipt> {
  const { data: receipt, error: rErr } = await supabase
    .from('goods_receipts')
    .insert({
      po_id: payload.po_id,
      supplier_id: payload.supplier_id,
      factory_id: payload.factory_id,
      warehouse_id: payload.warehouse_id,
      location_id: payload.location_id,
      receipt_date: payload.receipt_date,
      notes: payload.notes,
    })
    .select()
    .single();
  if (rErr) throw toAppError(rErr, 'Could not create the receipt.');
  const typed = receipt as GoodsReceipt;
  const { error: lErr } = await supabase
    .from('goods_receipt_lines')
    .insert(payload.lines.map((l) => ({ ...l, receipt_id: typed.id })));
  if (lErr) {
    await supabase.from('goods_receipts').delete().eq('id', typed.id);
    throw toAppError(lErr, 'Could not create the receipt lines.');
  }
  return typed;
}

export async function postReceipt(receiptId: string): Promise<{ movements: number; total_value: number }> {
  const { data, error } = await supabase.rpc('post_goods_receipt', { p_receipt_id: receiptId });
  if (error) throw toAppError(error, 'Could not post the goods receipt.');
  return data as { movements: number; total_value: number };
}

export async function reverseReceipt(receiptId: string): Promise<{ reversed_movements: number }> {
  const { data, error } = await supabase.rpc('reverse_goods_receipt', { p_receipt_id: receiptId });
  if (error) throw toAppError(error, 'Could not reverse the receipt.');
  return data as { reversed_movements: number };
}

// ---------- Supplier Invoices ----------

export async function fetchInvoices(filters: {
  factoryIds: string[];
  supplierId?: string;
  status?: string;
}): Promise<SupplierInvoiceRow[]> {
  let q = supabase
    .from('supplier_invoices')
    .select(
      '*, suppliers ( id, supplier_code, supplier_name ), factories ( id, code, name ), purchase_orders ( id, po_number )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.supplierId) q = q.eq('supplier_id', filters.supplierId);
  if (filters.status) q = q.eq('status', filters.status);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load supplier invoices.');
  return (data ?? []) as SupplierInvoiceRow[];
}

export async function createInvoice(payload: {
  supplier_id: string;
  factory_id: string;
  po_id: string | null;
  invoice_number: string;
  invoice_date: string;
  due_date: string | null;
  subtotal: number;
  other_charges: number;
  notes: string | null;
}): Promise<SupplierInvoice> {
  const { data, error } = await supabase
    .from('supplier_invoices')
    .insert(payload)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not create the invoice.');
  return data as SupplierInvoice;
}

export async function postPayment(payload: {
  invoice_id: string;
  amount: number;
  payment_date: string;
  payment_method: string;
  notes: string | null;
}): Promise<string> {
  const { data, error } = await supabase.rpc('post_supplier_payment', {
    p_invoice_id: payload.invoice_id,
    p_amount: payload.amount,
    p_payment_date: payload.payment_date,
    p_payment_method: payload.payment_method,
    p_notes: payload.notes,
  });
  if (error) throw toAppError(error, 'Could not record the payment.');
  return data as string;
}

export async function fetchPayments(filters: {
  factoryIds: string[];
  supplierId?: string;
}): Promise<SupplierPaymentRow[]> {
  let q = supabase
    .from('supplier_payments')
    .select(
      '*, suppliers ( id, supplier_code, supplier_name ), supplier_invoices ( id, invoice_number ), factories ( id, code, name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.supplierId) q = q.eq('supplier_id', filters.supplierId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load supplier payments.');
  return (data ?? []) as SupplierPaymentRow[];
}

// ---------- Purchase Returns ----------

export async function fetchReturns(filters: {
  factoryIds: string[];
  supplierId?: string;
}): Promise<PurchaseReturnRow[]> {
  let q = supabase
    .from('purchase_returns')
    .select(
      '*, suppliers ( id, supplier_code, supplier_name ), items ( id, item_code, name ), factories ( id, code, name ), warehouses ( id, name ), warehouse_locations ( id, name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.supplierId) q = q.eq('supplier_id', filters.supplierId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load purchase returns.');
  return (data ?? []) as PurchaseReturnRow[];
}

export async function createReturn(payload: {
  supplier_id: string;
  grn_id: string | null;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  item_id: string;
  quantity: number;
  unit_cost: number;
  lot_number: string | null;
  reason: string;
  notes: string | null;
}): Promise<PurchaseReturn> {
  const { data, error } = await supabase.from('purchase_returns').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the purchase return.');
  return data as PurchaseReturn;
}

export async function postReturn(returnId: string): Promise<string> {
  const { data, error } = await supabase.rpc('post_purchase_return', { p_return_id: returnId });
  if (error) throw toAppError(error, 'Could not post the purchase return.');
  return data as string;
}

// ---------- Purchasing summary ----------

export async function fetchPurchasingSummary(
  factoryIds: string[],
): Promise<PurchasingSummary> {
  const monthStart = new Date();
  monthStart.setDate(1);
  const monthStartIso = monthStart.toISOString().slice(0, 10);
  const today = new Date().toISOString().slice(0, 10);

  let sq = supabase.from('suppliers').select('id', { count: 'exact', head: true }).eq('status', 'active');
  const { count: activeSuppliers } = await sq;

  let poq = supabase.from('purchase_orders').select('status, factory_id');
  if (factoryIds.length) poq = poq.in('factory_id', factoryIds);
  const { data: pos } = await poq;
  const poRows = (pos ?? []) as { status: string; factory_id: string }[];

  let invq = supabase
    .from('supplier_invoices')
    .select('total_amount, paid_amount, status, due_date, invoice_date, factory_id');
  if (factoryIds.length) invq = invq.in('factory_id', factoryIds);
  const { data: invs } = await invq;
  const invRows = (invs ?? []) as {
    total_amount: number;
    paid_amount: number;
    status: string;
    due_date: string | null;
    invoice_date: string;
    factory_id: string;
  }[];

  let unpaidAmount = 0;
  let overdueAmount = 0;
  let unpaidInvoices = 0;
  let purchasesThisMonth = 0;
  for (const inv of invRows) {
    if (inv.status === 'cancelled') continue;
    const outstanding = inv.total_amount - inv.paid_amount;
    if (outstanding > 0 && inv.status !== 'paid') {
      unpaidInvoices += 1;
      unpaidAmount += outstanding;
      if (inv.due_date && inv.due_date < today) overdueAmount += outstanding;
    }
    if (inv.invoice_date >= monthStartIso) purchasesThisMonth += inv.total_amount;
  }

  return {
    activeSuppliers: activeSuppliers ?? 0,
    posAwaitingApproval: poRows.filter((p) => p.status === 'submitted').length,
    partiallyReceived: poRows.filter((p) => p.status === 'partially_received').length,
    purchasesThisMonth,
    unpaidInvoices,
    unpaidAmount,
    overdueAmount,
  };
}

export { refNumber };
