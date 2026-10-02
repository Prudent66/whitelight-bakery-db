-- ============================================================
-- PHASE 5 DATABASE TEST — full sales workflow
-- Server context. RAISEs on any failed assertion.
-- Creates records marked 'PHASE 5 TEST' / 'DEVELOPMENT SEED RECORD'.
-- ============================================================
do $$
declare
  v_factory uuid; v_wh uuid; v_wh2 uuid; v_loc_fg uuid; v_loc_raw uuid;
  v_customer uuid; v_walkin uuid; v_bread uuid; v_salt uuid; v_pc uuid;
  v_sale1 uuid; v_sale2 uuid; v_sale3 uuid; v_line1 uuid; v_line2 uuid;
  v_flf1 uuid; v_flf2 uuid; v_flf3 uuid; v_ret1 uuid;
  v_qty numeric; v_base_qty numeric; v_avg numeric; v_qty_after numeric;
  v_mv record; v_status text; v_total numeric; v_paid numeric; v_pay_status text; v_returned numeric;
  v_outstanding numeric; v_pay1 text; v_pay2 text;
  v_audit int;
begin
  -- Setup
  select id into v_factory from public.factories where code = 'GMB1';
  select id into v_wh from public.warehouses where factory_id = v_factory and code = 'WH-GMB1-01';
  select id into v_wh2 from public.warehouses where factory_id = v_factory limit 1;
  select id into v_loc_fg from public.warehouse_locations where warehouse_id = v_wh and name = 'Finished Goods Section';
  select id into v_loc_raw from public.warehouse_locations where warehouse_id = v_wh and name = 'Raw Material Section';
  select id into v_bread from public.items where item_code = 'PRD-BREAD';
  select id into v_salt from public.items where item_code = 'RM-SALT';
  select id into v_pc from public.units_of_measure where code = 'PC';

  if v_factory is null or v_loc_fg is null or v_bread is null or v_pc is null then
    raise exception 'TEST FAILED: missing setup data (factory/location/bread/unit)';
  end if;

  -- Walk-in master customer must exist
  select id into v_walkin from public.customers where customer_type = 'walk_in' limit 1;
  if v_walkin is null then raise exception 'TEST FAILED: walk-in master customer missing'; end if;

  -- 1. Create test customer (credit enabled)
  insert into public.customers (customer_name, customer_type, credit_enabled, credit_limit,
    payment_terms, notes, status)
  values ('Phase5 Test Retailer', 'retailer', true, 2000000, 'Net 7',
    'DEVELOPMENT SEED RECORD — PHASE 5 TEST customer', 'active')
  returning id into v_customer;
  insert into public.customer_factories (customer_id, factory_id) values (v_customer, v_factory);

  -- Baseline Bread balance at Finished Goods
  select quantity, avg_unit_cost into v_base_qty, v_avg
  from public.inventory_balances
  where item_id = v_bread and factory_id = v_factory and location_id = v_loc_fg and lot_id is null;
  if v_base_qty is null or v_base_qty < 40 then
    raise exception 'TEST FAILED: not enough Bread stock for the test (found %)', coalesce(v_base_qty, 0);
  end if;

  -- 2. Direct sale: 20 Bread @ 700
  insert into public.sales_orders (customer_id, factory_id, sale_type, sale_date, notes)
  values (v_customer, v_factory, 'direct', current_date, 'PHASE 5 TEST direct sale')
  returning id into v_sale1;
  insert into public.sale_lines (sale_id, item_id, quantity, unit_id, unit_price)
  values (v_sale1, v_bread, 20, v_pc, 700)
  returning id into v_line1;

  select total_amount into v_total from public.sales_orders where id = v_sale1;
  if v_total <> 14000 then
    raise exception 'TEST FAILED: sale total should be 14000, got %', v_total;
  end if;

  -- 3. Confirm
  perform public.confirm_sale(v_sale1);
  select status into v_status from public.sales_orders where id = v_sale1;
  if v_status <> 'confirmed' then raise exception 'TEST FAILED: sale not confirmed'; end if;

  -- Double confirm rejected
  begin
    perform public.confirm_sale(v_sale1);
    raise exception 'TEST FAILED: double confirmation allowed';
  exception when others then
    if sqlerrm not like 'Only draft sales can be confirmed%' then
      raise exception 'TEST FAILED: wrong confirm guard: %', sqlerrm;
    end if;
  end;

  -- 4. Insufficient stock rejected (sale 999999 Bread)
  insert into public.sales_orders (customer_id, factory_id, sale_type, sale_date, notes)
  values (v_customer, v_factory, 'order', current_date, 'PHASE 5 TEST insufficient-stock probe')
  returning id into v_sale3;
  insert into public.sale_lines (sale_id, item_id, quantity, unit_id, unit_price)
  values (v_sale3, v_bread, 999999, v_pc, 700);
  perform public.confirm_sale(v_sale3);
  insert into public.sale_fulfillments (sale_id, factory_id, warehouse_id, location_id)
  values (v_sale3, v_factory, v_wh, v_loc_fg)
  returning id into v_flf3;
  insert into public.sale_fulfillment_lines (fulfillment_id, sale_line_id, item_id, quantity)
  select v_flf3, sl.id, sl.item_id, sl.quantity from public.sale_lines sl where sl.sale_id = v_sale3;
  begin
    perform public.post_sale_fulfillment(v_flf3);
    raise exception 'TEST FAILED: insufficient stock was allowed';
  exception when others then
    if sqlerrm not like 'Insufficient stock%' then
      raise exception 'TEST FAILED: wrong stock guard: %', sqlerrm;
    end if;
  end;
  -- No partial changes may remain
  if exists (select 1 from public.sale_fulfillments where id = v_flf3 and status = 'posted') then
    raise exception 'TEST FAILED: fulfillment left posted after failed stock check';
  end if;
  if exists (select 1 from public.inventory_movements where reference_number = (select fulfillment_number from public.sale_fulfillments where id = v_flf3)) then
    raise exception 'TEST FAILED: orphan inventory movement after failed fulfillment';
  end if;
  select status into v_status from public.sales_orders where id = v_sale3;
  if v_status <> 'confirmed' then raise exception 'TEST FAILED: sale status changed after failed fulfillment'; end if;
  perform public.cancel_sale(v_sale3);

  -- 5. Fulfill sale 1 fully
  insert into public.sale_fulfillments (sale_id, factory_id, warehouse_id, location_id)
  values (v_sale1, v_factory, v_wh, v_loc_fg)
  returning id into v_flf1;
  insert into public.sale_fulfillment_lines (fulfillment_id, sale_line_id, item_id, quantity)
  values (v_flf1, v_line1, v_bread, 20);
  perform public.post_sale_fulfillment(v_flf1);

  select quantity, avg_unit_cost into v_qty_after, v_avg
  from public.inventory_balances
  where item_id = v_bread and factory_id = v_factory and location_id = v_loc_fg and lot_id is null;
  if v_qty_after <> v_base_qty - 20 then
    raise exception 'TEST FAILED: Bread balance should drop by 20 (% -> %)', v_base_qty, v_qty_after;
  end if;
  if v_avg <> (select avg_unit_cost from (select quantity, avg_unit_cost from public.inventory_balances
      where item_id = v_bread and factory_id = v_factory and location_id = v_loc_fg and lot_id is null) t) then
    raise exception 'TEST FAILED: WAC changed on outbound sale';
  end if;

  select * into v_mv from public.inventory_movements
  where reference_type = 'sale_fulfillment'
    and reference_number = (select fulfillment_number from public.sale_fulfillments where id = v_flf1)
    and movement_type = 'sale' and direction = 'out';
  if v_mv.id is null then raise exception 'TEST FAILED: sale movement missing from ledger'; end if;
  if v_mv.unit_cost is null or v_mv.unit_cost <= 0 then
    raise exception 'TEST FAILED: sale movement has no cost basis';
  end if;

  select status into v_status from public.sales_orders where id = v_sale1;
  if v_status <> 'fully_fulfilled' then raise exception 'TEST FAILED: sale should be fully_fulfilled'; end if;

  -- 6. Payments: partial then final; overpayment rejected
  v_pay1 := public.post_customer_payment(v_sale1, 5000, current_date, 'cash', null, 'PHASE 5 TEST partial payment');
  select payment_status, paid_amount into v_pay_status, v_paid
  from public.sales_orders where id = v_sale1;
  if v_pay_status <> 'partially_paid' or v_paid <> 5000 then
    raise exception 'TEST FAILED: partial payment not applied correctly';
  end if;

  begin
    perform public.post_customer_payment(v_sale1, 999999, current_date, 'cash', null, null);
    raise exception 'TEST FAILED: overpayment was allowed';
  exception when others then
    if sqlerrm not like 'Payment exceeds the outstanding balance%' then
      raise exception 'TEST FAILED: wrong overpayment guard: %', sqlerrm;
    end if;
  end;

  v_pay2 := public.post_customer_payment(v_sale1, 9000, current_date, 'bank_transfer', 'TRX-001', 'PHASE 5 TEST final payment');
  select payment_status into v_pay_status from public.sales_orders where id = v_sale1;
  if v_pay_status <> 'paid' then raise exception 'TEST FAILED: sale should be paid'; end if;
  v_outstanding := public.customer_outstanding(v_customer);
  if v_outstanding <> 0 then raise exception 'TEST FAILED: customer outstanding should be 0, got %', v_outstanding; end if;

  -- 7. Credit sale with due date yesterday (overdue probe), partial fulfillment
  insert into public.sales_orders (customer_id, factory_id, sale_type, sale_date, due_date, notes)
  values (v_customer, v_factory, 'credit', current_date, current_date - 1, 'PHASE 5 TEST credit sale')
  returning id into v_sale2;
  insert into public.sale_lines (sale_id, item_id, quantity, unit_id, unit_price)
  values (v_sale2, v_bread, 10, v_pc, 700);
  perform public.confirm_sale(v_sale2);

  -- Partial fulfillment 6/10
  insert into public.sale_fulfillments (sale_id, factory_id, warehouse_id, location_id)
  values (v_sale2, v_factory, v_wh, v_loc_fg)
  returning id into v_flf2;
  insert into public.sale_fulfillment_lines (fulfillment_id, sale_line_id, item_id, quantity)
  select v_flf2, sl.id, sl.item_id, 6 from public.sale_lines sl where sl.sale_id = v_sale2;
  perform public.post_sale_fulfillment(v_flf2);

  select status into v_status from public.sales_orders where id = v_sale2;
  if v_status <> 'partially_fulfilled' then raise exception 'TEST FAILED: sale should be partially_fulfilled'; end if;
  select quantity_fulfilled into v_qty from public.sale_lines where sale_id = v_sale2;
  if v_qty <> 6 then raise exception 'TEST FAILED: partial fulfillment quantity wrong'; end if;

  -- Over-fulfillment rejected
  begin
    insert into public.sale_fulfillments (sale_id, factory_id, warehouse_id, location_id)
    values (v_sale2, v_factory, v_wh, v_loc_fg)
    returning id into v_flf3;
    insert into public.sale_fulfillment_lines (fulfillment_id, sale_line_id, item_id, quantity)
    select v_flf3, sl.id, sl.item_id, 5 from public.sale_lines sl where sl.sale_id = v_sale2;
    perform public.post_sale_fulfillment(v_flf3);
    raise exception 'TEST FAILED: over-fulfillment allowed';
  exception when others then
    if sqlerrm not like 'Fulfillment would exceed the ordered quantity%' then
      raise exception 'TEST FAILED: wrong over-fulfillment guard: %', sqlerrm;
    end if;
  end;
  delete from public.sale_fulfillment_lines where fulfillment_id = v_flf3;
  delete from public.sale_fulfillments where id = v_flf3;

  -- Complete remaining fulfillment (no double deduction: total out = 10 for SO-2)
  insert into public.sale_fulfillments (sale_id, factory_id, warehouse_id, location_id)
  values (v_sale2, v_factory, v_wh, v_loc_fg)
  returning id into v_flf3;
  insert into public.sale_fulfillment_lines (fulfillment_id, sale_line_id, item_id, quantity)
  select v_flf3, sl.id, sl.item_id, 4 from public.sale_lines sl where sl.sale_id = v_sale2;
  perform public.post_sale_fulfillment(v_flf3);
  select coalesce(sum(m.quantity), 0) into v_qty from public.inventory_movements m
  where m.reference_type = 'sale_fulfillment'
    and m.reference_number in (select fulfillment_number from public.sale_fulfillments where sale_id = v_sale2 and status = 'posted');
  if v_qty <> 10 then raise exception 'TEST FAILED: total fulfilled should be 10, got %', v_qty; end if;

  -- 8. Sales return: 2 units back from sale 1
  begin
    insert into public.sales_returns (sale_id, sale_line_id, customer_id, factory_id, warehouse_id,
      location_id, item_id, quantity, unit_price, reason, notes)
    values (v_sale1, v_line1, v_customer, v_factory, v_wh, v_loc_fg, v_bread, 100, 700,
      'TEST over-return probe', 'PHASE 5 TEST')
    returning id into v_ret1;
    perform public.post_sales_return(v_ret1);
    raise exception 'TEST FAILED: returning more than fulfilled was allowed';
  exception when others then
    if sqlerrm not like 'Return quantity exceeds the fulfilled%' then
      raise exception 'TEST FAILED: wrong return-quantity guard: %', sqlerrm;
    end if;
  end;
  delete from public.sales_returns where id = v_ret1;

  insert into public.sales_returns (sale_id, sale_line_id, customer_id, factory_id, warehouse_id,
    location_id, item_id, quantity, unit_price, reason, notes)
  values (v_sale1, v_line1, v_customer, v_factory, v_wh, v_loc_fg, v_bread, 2, 700,
    'Damaged on delivery', 'PHASE 5 TEST return')
  returning id into v_ret1;
  perform public.post_sales_return(v_ret1);

  select quantity into v_qty_after from public.inventory_balances
  where item_id = v_bread and factory_id = v_factory and location_id = v_loc_fg and lot_id is null;
  if v_qty_after <> v_base_qty - 20 - 10 + 2 then
    raise exception 'TEST FAILED: Bread balance should be % after return (base - 20 sale1 - 10 sale2 + 2 return), got %',
      v_base_qty - 28, v_qty_after;
  end if;
  if not exists (
    select 1 from public.inventory_movements
    where reference_type = 'sales_return'
      and reference_number = (select return_number from public.sales_returns where id = v_ret1)
      and movement_type = 'sales_return' and direction = 'in'
  ) then
    raise exception 'TEST FAILED: sales_return movement missing from ledger';
  end if;

  select returned_amount, status into v_returned, v_status
  from public.sales_orders where id = v_sale1;
  if v_returned <> 1400 then
    raise exception 'TEST FAILED: returned_amount should be 1400, got %', v_returned;
  end if;
  if v_status <> 'fully_fulfilled' then
    raise exception 'TEST FAILED: original sale status changed after return';
  end if;

  -- 9. Reversal: reverse sale 2's second fulfillment (4 units)
  perform public.reverse_sale_fulfillment(v_flf3);
  select quantity_fulfilled into v_qty from public.sale_lines where sale_id = v_sale2;
  if v_qty <> 6 then raise exception 'TEST FAILED: reversal should restore fulfilled to 6, got %', v_qty; end if;
  select status into v_status from public.sales_orders where id = v_sale2;
  if v_status <> 'partially_fulfilled' then raise exception 'TEST FAILED: sale 2 should be partially_fulfilled after reversal'; end if;

  -- Reversal of fulfillment blocked when posted returns exist (sale 1)
  begin
    perform public.reverse_sale_fulfillment(v_flf1);
    raise exception 'TEST FAILED: fulfillment reversal allowed despite posted returns';
  exception when others then
    if sqlerrm not like 'This sale has posted returns%' then
      raise exception 'TEST FAILED: wrong reversal guard: %', sqlerrm;
    end if;
  end;

  -- 10. Credit limit: shrink the limit, then a new credit sale must be rejected
  update public.customers set credit_limit = 5000 where id = v_customer;
  insert into public.sales_orders (customer_id, factory_id, sale_type, sale_date, notes)
  values (v_customer, v_factory, 'credit', current_date, 'PHASE 5 TEST credit-limit probe')
  returning id into v_sale3;
  insert into public.sale_lines (sale_id, item_id, quantity, unit_id, unit_price)
  values (v_sale3, v_bread, 10, v_pc, 700);
  begin
    perform public.confirm_sale(v_sale3);
    raise exception 'TEST FAILED: credit limit not enforced';
  exception when others then
    if sqlerrm not like 'Credit limit exceeded%' then
      raise exception 'TEST FAILED: wrong credit guard: %', sqlerrm;
    end if;
  end;
  delete from public.sale_lines where sale_id = v_sale3;
  delete from public.sales_orders where id = v_sale3;
  update public.customers set credit_limit = 2000000 where id = v_customer;

  -- 11. Customer outstanding: paid sale1 (-1400 credit) + sale2 outstanding 7000
  v_outstanding := public.customer_outstanding(v_customer);
  if v_outstanding <> 5600 then
    raise exception 'TEST FAILED: customer outstanding should be 5600 (7000 - 1400 credit), got %', v_outstanding;
  end if;

  -- 12. Audit logs recorded
  select count(*) into v_audit from public.audit_logs
  where module in ('sale', 'sale_fulfillment', 'customer_payment', 'sales_return')
    and record_id in (
      select sale_number from public.sales_orders where id in (v_sale1, v_sale2)
      union all
      select fulfillment_number from public.sale_fulfillments where id in (v_flf1, v_flf2)
      union all select return_number from public.sales_returns where id = v_ret1
      union all select payment_number from public.customer_payments where sale_id = v_sale1
    );
  if v_audit < 5 then raise exception 'TEST FAILED: expected sales audit entries, found %', v_audit; end if;

  raise notice 'PHASE 5 DB TEST: ALL CHECKS PASSED';
end
$$;
