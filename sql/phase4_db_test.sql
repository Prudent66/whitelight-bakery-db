-- ============================================================
-- PHASE 4 DATABASE TEST — full purchasing workflow
-- Server context. RAISEs on any failed assertion.
-- ============================================================
do $$
declare
  v_sup uuid; v_po uuid; v_po_status text; v_po_item_flour uuid; v_po_item_bread uuid;
  v_factory uuid; v_kano uuid; v_wh uuid; v_loc uuid;
  v_receipt1 uuid; v_receipt2 uuid; v_return_id uuid;
  v_invoice_id uuid; v_inv record;
  v_ret_before_qty numeric; v_ret_before_avg numeric; v_ret_after_qty numeric; v_before_qty numeric; v_before_avg numeric;
  v_flour_lot_qty numeric; v_flour_lot_cost numeric;
  v_grn text;
begin
  -- Setup
  select id into v_factory from public.factories where code = 'GMB1';
  select id into v_kano from public.factories where code = 'KNO1';
  select id into v_wh from public.warehouses where factory_id = v_factory and code = 'WH-GMB1-01';
  select id into v_loc from public.warehouse_locations where warehouse_id = v_wh and name = 'Raw Material Section';

  select id into v_sup from public.suppliers where supplier_code = 'SUP-DEV-001';
  if v_sup is null then raise exception 'TEST FAILED: dev supplier missing'; end if;

  -- Baseline Flour balance at GMB1
  select quantity, avg_unit_cost into v_before_qty, v_before_avg
  from public.inventory_balances
  where item_id = (select id from public.items where item_code = 'RM-FLOUR')
    and factory_id = v_factory and lot_id = (
      select id from public.inventory_lots
      where item_id = (select id from public.items where item_code = 'RM-FLOUR')
        and factory_id = v_factory and lot_number = 'FL-2026-001');

  -- 1. PO creation (draft)
  insert into public.purchase_orders (supplier_id, factory_id, order_date, notes)
  values (v_sup, v_factory, current_date, 'PHASE 4 TEST PO — marked for testing')
  returning id into v_po;

  insert into public.purchase_order_items (po_id, item_id, quantity, unit_id, unit_price)
  values (v_po, (select id from public.items where item_code = 'RM-FLOUR'), 10,
    (select id from public.units_of_measure where code = 'BAG'), 58000)
  returning id into v_po_item_flour;

  insert into public.purchase_order_items (po_id, item_id, quantity, unit_id, unit_price)
  values (v_po, (select id from public.items where item_code = 'PRD-BREAD'), 20,
    (select id from public.units_of_measure where code = 'PC'), 480)
  returning id into v_po_item_bread;

  -- Invalid quantity rejected
  begin
    insert into public.purchase_order_items (po_id, item_id, quantity, unit_id, unit_price)
    values (v_po, (select id from public.items where item_code = 'RM-SALT'), 0,
      (select id from public.units_of_measure where code = 'BAG'), 100);
    raise exception 'TEST FAILED: zero quantity was accepted';
  exception when check_violation then null; end;

  -- 2. Approval only from submitted
  begin
    update public.purchase_orders set status = 'approved' where id = v_po;
    raise exception 'TEST FAILED: approval bypassed submitted state';
  exception when others then
    if sqlerrm not like 'Invalid purchase order status change from draft to approved%' then
      raise exception 'TEST FAILED: wrong approval guard: %', sqlerrm;
    end if;
  end;

  update public.purchase_orders set status = 'submitted' where id = v_po;
  update public.purchase_orders set status = 'approved', approved_at = now() where id = v_po;

  -- 3. Commercial field change after approval rejected
  begin
    update public.purchase_orders set supplier_id = v_sup, order_date = current_date - 30 where id = v_po;
    -- order_date change should be rejected
    raise exception 'TEST FAILED: approved PO order_date was changed';
  exception when others then
    if sqlerrm not like 'Approved purchase orders cannot%' then
      raise exception 'TEST FAILED: wrong PO guard: %', sqlerrm;
    end if;
  end;

  -- 4. Posting a receipt against a draft PO is rejected
  insert into public.purchase_orders (supplier_id, factory_id, order_date, notes)
  values (v_sup, v_factory, current_date, 'PH4 TEST draft PO')
  returning id into v_receipt2;  -- reuse var temporarily as PO2 id

  insert into public.goods_receipts (po_id, supplier_id, factory_id, warehouse_id, location_id)
  values (v_receipt2, v_sup, v_factory, v_wh, v_loc)
  returning id into v_receipt1;

  begin
    perform public.post_goods_receipt(v_receipt1);
    raise exception 'TEST FAILED: posting against a draft PO was allowed';
  exception when others then
    if sqlerrm not like 'Goods can only be received against an approved purchase order%' then
      raise exception 'TEST FAILED: wrong draft-PO guard: %', sqlerrm;
    end if;
  end;
  delete from public.goods_receipts where id = v_receipt1;
  delete from public.purchase_orders where id = v_receipt2;
  v_receipt2 := null;

  -- 5. Partial receipt: 4 Flour @ 58000 (lot) + 10 Bread @ 480
  insert into public.goods_receipts (po_id, supplier_id, factory_id, warehouse_id, location_id)
  values (v_po, v_sup, v_factory, v_wh, v_loc)
  returning id, grn_number into v_receipt1, v_grn;

  insert into public.goods_receipt_lines (receipt_id, po_item_id, item_id, quantity_received, unit_cost, lot_number, expiry_date)
  values (v_receipt1, v_po_item_flour, (select id from public.items where item_code = 'RM-FLOUR'), 4, 58000, 'FL-2026-001', current_date + 170);

  insert into public.goods_receipt_lines (receipt_id, po_item_id, item_id, quantity_received, unit_cost)
  values (v_receipt1, v_po_item_bread, (select id from public.items where item_code = 'PRD-BREAD'), 10, 480);

  perform public.post_goods_receipt(v_receipt1);

  -- Verify PO became partially_received
  select status into v_po_status from public.purchase_orders where id = v_po;
  if v_po_status <> 'partially_received' then
    raise exception 'TEST FAILED: expected partially_received, got %', v_po_status;
  end if;

  -- Verify WAC: lot (v_before_qty@v_before_avg + 4@58000) blended
  select l.quantity, l.unit_cost into v_flour_lot_qty, v_flour_lot_cost
  from public.inventory_lots l
  where l.item_id = (select id from public.items where item_code = 'RM-FLOUR')
    and l.factory_id = v_factory and l.lot_number = 'FL-2026-001';
  if abs(v_flour_lot_qty - (v_before_qty + 4)) > 0.001 then
    raise exception 'TEST FAILED: lot qty % != %', v_flour_lot_qty, v_before_qty + 4;
  end if;
  if abs(v_flour_lot_cost - round(((v_before_qty * v_before_avg) + (4 * 58000)) / (v_before_qty + 4), 4)) > 0.01 then
    raise exception 'TEST FAILED: WAC % != expected', v_flour_lot_cost;
  end if;

  -- Inventory movement exists with purchase_receipt + GRN reference
  if not exists (
    select 1 from public.inventory_movements
    where reference_type = 'goods_receipt' and reference_number = v_grn
      and movement_type = 'purchase_receipt' and status = 'posted'
  ) then
    raise exception 'TEST FAILED: purchase_receipt movements missing for %', v_grn;
  end if;

  -- 6. Over-receipt rejected: try receiving 7 more flour (remaining is 6)
  insert into public.goods_receipts (po_id, supplier_id, factory_id, warehouse_id, location_id)
  values (v_po, v_sup, v_factory, v_wh, v_loc)
  returning id into v_receipt2;

  insert into public.goods_receipt_lines (receipt_id, po_item_id, item_id, quantity_received, unit_cost, lot_number)
  values (v_receipt2, v_po_item_flour, (select id from public.items where item_code = 'RM-FLOUR'), 7, 58000, 'FL-2026-001');

  begin
    perform public.post_goods_receipt(v_receipt2);
    raise exception 'TEST FAILED: over-receipt was allowed';
  exception when others then
    if sqlerrm not like 'Receipt would exceed the ordered quantity%' then
      raise exception 'TEST FAILED: wrong over-receipt guard: %', sqlerrm;
    end if;
  end;
  update public.goods_receipts set status = 'cancelled' where id = v_receipt2;

  -- 7. Full receipt: remaining 6 flour + 10 bread
  delete from public.goods_receipt_lines where receipt_id = v_receipt2;
  update public.goods_receipts set status = 'draft' where id = v_receipt2;

  insert into public.goods_receipt_lines (receipt_id, po_item_id, item_id, quantity_received, unit_cost, lot_number)
  values (v_receipt2, v_po_item_flour, (select id from public.items where item_code = 'RM-FLOUR'), 6, 58000, 'FL-2026-001');
  insert into public.goods_receipt_lines (receipt_id, po_item_id, item_id, quantity_received, unit_cost)
  values (v_receipt2, v_po_item_bread, (select id from public.items where item_code = 'PRD-BREAD'), 10, 480);

  perform public.post_goods_receipt(v_receipt2);

  select status into v_po_status from public.purchase_orders where id = v_po;
  if v_po_status <> 'fully_received' then
    raise exception 'TEST FAILED: expected fully_received, got %', v_po_status;
  end if;

  -- 8. Supplier invoice + partial payment + full payment
  insert into public.supplier_invoices (supplier_id, factory_id, po_id, invoice_number, invoice_date, due_date, subtotal, other_charges, notes)
  values (v_sup, v_factory, v_po, 'PH4-TEST-INV-001', current_date, current_date + 30,
    (10 * 58000) + (20 * 480), 500, 'PHASE 4 TEST INVOICE — marked for testing')
  returning id into v_invoice_id;

  -- overpayment rejected
  begin
    perform public.post_supplier_payment(v_invoice_id, 999999999, current_date, 'cash', null);
    raise exception 'TEST FAILED: overpayment allowed';
  exception when others then
    if sqlerrm not like 'Payment exceeds the outstanding balance%' then
      raise exception 'TEST FAILED: wrong payment guard: %', sqlerrm;
    end if;
  end;

  perform public.post_supplier_payment(v_invoice_id, 300000, current_date, 'bank_transfer', 'PH4 test partial payment');

  select * into v_inv from public.supplier_invoices where id = v_invoice_id;
  if v_inv.status <> 'partially_paid' then
    raise exception 'TEST FAILED: expected partially_paid, got %', v_inv.status;
  end if;
  if abs(v_inv.paid_amount - 300000) > 0.001 then
    raise exception 'TEST FAILED: paid_amount % != 300000', v_inv.paid_amount;
  end if;

  perform public.post_supplier_payment(v_invoice_id, v_inv.total_amount - 300000, current_date, 'cash', 'PH4 test final payment');

  select status, paid_amount into v_inv.status, v_inv.paid_amount from public.supplier_invoices where id = v_invoice_id;
  if v_inv.status <> 'paid' then
    raise exception 'TEST FAILED: expected paid, got %', v_inv.status;
  end if;

  -- 9. Purchase return: 2 flour back to supplier → stock reduced at avg cost
  select quantity, avg_unit_cost into v_ret_before_qty, v_ret_before_avg
  from public.inventory_balances
  where item_id = (select id from public.items where item_code = 'RM-FLOUR')
    and factory_id = v_factory and lot_id = (
      select id from public.inventory_lots
      where item_id = (select id from public.items where item_code = 'RM-FLOUR')
        and factory_id = v_factory and lot_number = 'FL-2026-001');

  insert into public.purchase_returns (supplier_id, factory_id, warehouse_id, location_id,
    item_id, quantity, unit_cost, lot_number, reason, notes)
  values (v_sup, v_factory, v_wh, v_loc,
    (select id from public.items where item_code = 'RM-FLOUR'), 2, v_ret_before_avg, 'FL-2026-001',
    'PHASE 4 TEST: damaged bags returned', 'DEVELOPMENT TEST RECORD')
  returning id into v_return_id;

  perform public.post_purchase_return(v_return_id);

  select quantity into v_ret_after_qty
  from public.inventory_balances
  where item_id = (select id from public.items where item_code = 'RM-FLOUR')
    and factory_id = v_factory and lot_id = (
      select id from public.inventory_lots
      where item_id = (select id from public.items where item_code = 'RM-FLOUR')
        and factory_id = v_factory and lot_number = 'FL-2026-001');
  if v_ret_after_qty <> v_ret_before_qty - 2 then
    raise exception 'TEST FAILED: return did not reduce stock correctly, qty=% expected=%', v_ret_after_qty, v_ret_before_qty - 2;
  end if;

  if not exists (
    select 1 from public.inventory_movements
    where movement_type = 'purchase_return' and direction = 'out' and status = 'posted'
      and reference_number = (select return_number from public.purchase_returns where id = v_return_id)
  ) then
    raise exception 'TEST FAILED: purchase_return movement not found';
  end if;

  -- 10. Receipt reversal: reverse receipt 2 → PO back to partially_received, stock restored
  perform public.reverse_goods_receipt(v_receipt2);

  select status into v_po_status from public.purchase_orders where id = v_po;
  if v_po_status <> 'partially_received' then
    raise exception 'TEST FAILED: after reversal expected partially_received, got %', v_po_status;
  end if;

  if exists (
    select 1 from public.inventory_movements
    where reference_type = 'goods_receipt' and reference_number =
      (select grn_number from public.goods_receipts where id = v_receipt2)
      and status = 'posted'
  ) then
    raise exception 'TEST FAILED: reversed receipt still has posted movements';
  end if;

  if (select status from public.goods_receipts where id = v_receipt2) <> 'reversed' then
    raise exception 'TEST FAILED: receipt not marked reversed';
  end if;

  raise notice 'PHASE 4 DB TESTS: ALL PASSED (PO workflow, over-receipt guard, WAC, invoice, payments, return, reversal)';
end $$;
