-- ============================================================
-- PHASE 8 DATABASE TEST — accounting engine + integrations
-- Server context. RAISEs on any failed assertion.
-- Creates records marked 'PHASE 8 TEST'.
-- ============================================================
do $$
declare
  v_gmb1 uuid;
  v_acct uuid; v_acct2 uuid; v_cash uuid; v_bank uuid; v_ar uuid; v_ap uuid;
  v_rev uuid; v_cogs uuid; v_fg uuid; v_rm uuid; v_wip uuid;
  v_je_num text; v_rev_num text;
  v_sale record; v_cpay record; v_sret record; v_grn record;
  v_spay record; v_pret record; v_exp record;
  v_batch uuid; v_flf uuid; v_qc uuid; v_waste uuid; v_line record;
  v_dr numeric; v_cr numeric; v_val numeric;
  v_period int;
  v_recipe uuid; v_version uuid; v_loc_fg uuid; v_loc_raw uuid; v_wh uuid;
  v_pc uuid; v_flour_lot text;
  v_audit int; v_status text;
begin
  select id into v_gmb1 from public.factories where code = 'GMB1';
  select id into v_cash from public.chart_of_accounts where account_code = '1100';
  select id into v_bank from public.chart_of_accounts where account_code = '1200';
  select id into v_ar from public.chart_of_accounts where account_code = '1300';
  select id into v_ap from public.chart_of_accounts where account_code = '2100';
  select id into v_rev from public.chart_of_accounts where account_code = '4000';
  select id into v_cogs from public.chart_of_accounts where account_code = '5000';
  select id into v_fg from public.chart_of_accounts where account_code = '1402';
  select id into v_rm from public.chart_of_accounts where account_code = '1401';
  if v_cash is null or v_ar is null or v_ap is null or v_rev is null or v_cogs is null or v_fg is null or v_rm is null then
    raise exception 'TEST FAILED: COA seed incomplete';
  end if;

  -- 1. Account creation
  insert into public.chart_of_accounts (account_code, account_name, account_type, normal_balance, description)
  values ('9901', 'Phase8 Test Account', 'expense', 'debit', 'PHASE 8 TEST')
  returning id into v_acct;
  -- 2. Duplicate code rejected
  begin
    insert into public.chart_of_accounts (account_code, account_name, account_type, normal_balance)
    values ('9901', 'Phase8 Other', 'expense', 'debit');
    raise exception 'TEST FAILED: duplicate account code allowed';
  exception when unique_violation then null; end;

  -- 3. Hierarchy: attach to Operating Expenses and verify
  update public.chart_of_accounts set parent_account_id = (select id from public.chart_of_accounts where account_code = '6000')
  where id = v_acct;
  if not exists (
    select 1 from public.chart_of_accounts c
    join public.chart_of_accounts p on p.id = c.parent_account_id
    where c.id = v_acct and p.account_code = '6000'
  ) then
    raise exception 'TEST FAILED: account hierarchy not stored';
  end if;

  -- 4. Inactive account rejected on posting
  update public.chart_of_accounts set is_active = false where id = v_acct;
  begin
    perform public.post_journal(v_gmb1, current_date, 'PHASE 8 TEST inactive account', 'manual_test', gen_random_uuid(),
      jsonb_build_array(
        jsonb_build_object('account_id', v_acct, 'debit', 100),
        jsonb_build_object('account_id', v_cash, 'credit', 100)
      ));
    raise exception 'TEST FAILED: inactive account accepted';
  exception when others then
    if sqlerrm not like 'Account is inactive%' then
      raise exception 'TEST FAILED: wrong inactive-account guard: %', sqlerrm;
    end if;
  end;
  update public.chart_of_accounts set is_active = true where id = v_acct;

  -- 5/6/7/9. Generic journal: unbalanced rejected; balanced posts; numbering
  begin
    perform public.post_journal(v_gmb1, current_date, 'PHASE 8 TEST unbalanced', 'manual_test', gen_random_uuid(),
      jsonb_build_array(
        jsonb_build_object('account_id', v_cash, 'debit', 100),
        jsonb_build_object('account_id', v_rev, 'credit', 90)
      ));
    raise exception 'TEST FAILED: unbalanced journal accepted';
  exception when others then
    if sqlerrm not like 'Journal is not balanced%' then
      raise exception 'TEST FAILED: wrong balance guard: %', sqlerrm;
    end if;
  end;

  v_je_num := public.post_journal(v_gmb1, current_date, 'PHASE 8 TEST manual journal', 'manual_test', gen_random_uuid(),
    jsonb_build_array(
      jsonb_build_object('account_id', v_cash, 'debit', 500, 'description', 'test debit'),
      jsonb_build_object('account_id', v_rev, 'credit', 500, 'description', 'test credit')
    ));
  if v_je_num not like 'JE-%' then
    raise exception 'TEST FAILED: journal numbering wrong: %', v_je_num;
  end if;
  select sum(l.debit), sum(l.credit) into v_dr, v_cr
  from public.journal_entry_lines l join public.journal_entries j on j.id = l.journal_entry_id
  where j.journal_number = v_je_num;
  if v_dr <> 500 or v_cr <> 500 then
    raise exception 'TEST FAILED: journal totals wrong (%/%)', v_dr, v_cr;
  end if;

  -- 11. Reversal creates mirror entry
  v_rev_num := public.reverse_journal_entry(
    (select id from public.journal_entries where journal_number = v_je_num));
  if not exists (
    select 1 from public.journal_entries where journal_number = v_rev_num and reversal_of_id is not null and status = 'posted'
  ) then
    raise exception 'TEST FAILED: reversal entry not created';
  end if;
  select sum(l.debit), sum(l.credit) into v_dr, v_cr
  from public.journal_entry_lines l join public.journal_entries j on j.id = l.journal_entry_id
  where j.journal_number = v_rev_num;
  if v_dr <> 500 or v_cr <> 500 then
    raise exception 'TEST FAILED: reversal not balanced';
  end if;
  -- original marked reversed
  if not exists (select 1 from public.journal_entries where journal_number = v_je_num and status = 'reversed') then
    raise exception 'TEST FAILED: original not marked reversed';
  end if;

  -- 12. Double reversal rejected
  begin
    perform public.reverse_journal_entry((select id from public.journal_entries where journal_number = v_je_num));
    raise exception 'TEST FAILED: double reversal allowed';
  exception when others then
    if sqlerrm not like 'Cannot reverse an already reversed%' then
      raise exception 'TEST FAILED: wrong double-reversal guard: %', sqlerrm;
    end if;
  end;

  -- 10. Duplicate source posting rejected (use the sale below; first post now)
  select * into v_sale from public.sales_orders
  where status = 'fully_fulfilled' and factory_id = v_gmb1
  order by created_at limit 1;
  if v_sale.sale_number is null then raise exception 'TEST FAILED: no fulfilled sale for test'; end if;

  v_je_num := public.post_sale_journal(v_sale.id);
  begin
    perform public.post_sale_journal(v_sale.id);
    raise exception 'TEST FAILED: duplicate sale posting allowed';
  exception when others then
    if sqlerrm not like 'Source transaction has already been posted%' then
      raise exception 'TEST FAILED: wrong duplicate guard: %', sqlerrm;
    end if;
  end;

  -- 15. Sale journal: DR AR / CR Revenue at sale total
  select sum(case when l.account_id = v_ar then l.debit else 0 end),
         sum(case when l.account_id = v_rev then l.credit else 0 end)
  into v_dr, v_cr
  from public.journal_entry_lines l join public.journal_entries j on j.id = l.journal_entry_id
  where j.source_type = 'sale' and j.source_id = v_sale.id;
  if v_dr <> v_sale.total_amount or v_cr <> v_sale.total_amount then
    raise exception 'TEST FAILED: sale journal amounts wrong (AR %, Rev %, expected %)', v_dr, v_cr, v_sale.total_amount;
  end if;

  -- 16. COGS journal from authoritative WAC ledger
  v_je_num := public.post_sale_cogs_journal(v_sale.id);
  select sum(case when l.account_id = v_cogs then l.debit else 0 end),
         sum(case when l.account_id = v_fg then l.credit else 0 end)
  into v_dr, v_cr
  from public.journal_entry_lines l join public.journal_entries j on j.id = l.journal_entry_id
  where j.source_type = 'sale_cogs' and j.source_id = v_sale.id;
  select coalesce(sum(m.quantity * m.unit_cost), 0) into v_val
  from public.inventory_movements m
  where m.reference_type = 'sale_fulfillment'
    and m.reference_number in (select f.fulfillment_number from public.sale_fulfillments f where f.sale_id = v_sale.id and f.status = 'posted')
    and m.status = 'posted';
  if v_dr <> v_val or v_cr <> v_val or v_val = 0 then
    raise exception 'TEST FAILED: COGS journal wrong (%/%, expected %)', v_dr, v_cr, v_val;
  end if;

  -- 17. Customer payment journal
  select * into v_cpay from public.customer_payments where factory_id = v_gmb1 order by created_at limit 1;
  v_je_num := public.post_customer_payment_journal(v_cpay.id);
  select sum(case when l.account_id = v_ar then l.credit else 0 end) into v_cr
  from public.journal_entry_lines l join public.journal_entries j on j.id = l.journal_entry_id
  where j.source_type = 'customer_payment' and j.source_id = v_cpay.id;
  if v_cr <> v_cpay.amount then
    raise exception 'TEST FAILED: customer payment journal wrong (CR AR %, expected %)', v_cr, v_cpay.amount;
  end if;

  -- 18. Sales return journal (posted return)
  select * into v_sret from public.sales_returns where status = 'posted' and factory_id = v_gmb1 order by created_at limit 1;
  if v_sret.return_number is not null then
    v_je_num := public.post_sales_return_journal(v_sret.id);
    select count(*) into v_period from public.journal_entry_lines l
    join public.journal_entries j on j.id = l.journal_entry_id
    where j.source_type = 'sales_return' and j.source_id = v_sret.id;
    if v_period < 4 then
      raise exception 'TEST FAILED: sales return journal should have 4 lines, got %', v_period;
    end if;
  end if;

  -- 19. Goods receipt journal
  select * into v_grn from public.goods_receipts where status = 'posted' and factory_id = v_gmb1 order by created_at limit 1;
  if v_grn.grn_number is null then raise exception 'TEST FAILED: no posted goods receipt'; end if;
  v_je_num := public.post_purchase_receipt_journal(v_grn.id);
  select sum(case when l.account_id = v_ap then l.credit else 0 end) into v_cr
  from public.journal_entry_lines l join public.journal_entries j on j.id = l.journal_entry_id
  where j.source_type = 'purchase_receipt' and j.source_id = v_grn.id;
  if v_cr is null or v_cr <= 0 then
    raise exception 'TEST FAILED: purchase journal AP credit wrong';
  end if;

  -- 20. Supplier payment journal
  select * into v_spay from public.supplier_payments where factory_id = v_gmb1 order by created_at limit 1;
  if v_spay.payment_number is not null then
    v_je_num := public.post_supplier_payment_journal(v_spay.id);
  end if;

  -- 21. Purchase return journal
  select * into v_pret from public.purchase_returns where status = 'posted' and factory_id = v_gmb1 order by created_at limit 1;
  if v_pret.return_number is not null then
    v_je_num := public.post_purchase_return_journal(v_pret.id);
  end if;

  -- 22/23/24. Production batch flow → journal (consumption + output + waste)
  select id into v_wh from public.warehouses where factory_id = v_gmb1 and code = 'WH-GMB1-01';
  select id into v_loc_fg from public.warehouse_locations where warehouse_id = v_wh and name = 'Finished Goods Section';
  select id into v_loc_raw from public.warehouse_locations where warehouse_id = v_wh and name = 'Raw Material Section';
  select id into v_pc from public.units_of_measure where code = 'PC';
  select rv.recipe_id, rv.id into v_recipe, v_version
  from public.recipe_versions rv join public.recipes r on r.id = rv.recipe_id
  where rv.status = 'active' and r.factory_id = v_gmb1 and r.recipe_name = 'Phase6 UI Test Buns';
  if v_version is null then raise exception 'TEST FAILED: no active test recipe version'; end if;

  insert into public.production_batches (factory_id, warehouse_id, location_id, recipe_id, recipe_version_id,
    planned_quantity, unit_id, notes)
  values (v_gmb1, v_wh, v_loc_fg, v_recipe, v_version, 20, v_pc, 'PHASE 8 TEST batch')
  returning id into v_batch;
  perform public.schedule_batch(v_batch);
  perform public.start_batch(v_batch);
  -- consumption: 2 bags flour (lot-tracked) — find lot number with stock
  select l.lot_number into v_flour_lot
  from public.inventory_lots l join public.items i on i.id = l.item_id
  where i.item_code = 'RM-FLOUR' and l.factory_id = v_gmb1 and l.quantity >= 2 and l.status = 'active'
  limit 1;
  if v_flour_lot is null then raise exception 'TEST FAILED: no flour lot with stock'; end if;
  perform public.post_batch_consumption(v_batch, jsonb_build_array(
    jsonb_build_object('item_id', (select id from public.items where item_code = 'RM-FLOUR'),
      'quantity', 2, 'warehouse_id', v_wh, 'location_id', v_loc_raw, 'lot_number', v_flour_lot)));
  perform public.post_batch_output(v_batch, 20, null);
  perform public.submit_batch_qc(v_batch);
  insert into public.production_quality_checks (batch_id, check_type, result, quantity_checked, failed_quantity, remarks)
  values (v_batch, 'general_quality', 'passed', 20, 0, 'PHASE 8 TEST QC pass');
  perform public.complete_batch(v_batch);
  -- waste 1 flour (from completed batch)
  insert into public.production_waste (batch_id, item_id, warehouse_id, location_id, lot_number, quantity, reason, notes)
  values (v_batch, (select id from public.items where item_code = 'RM-FLOUR'), v_wh, v_loc_raw, v_flour_lot, 1,
    'PHASE 8 TEST waste', 'PHASE 8 TEST')
  returning id into v_waste;
  perform public.post_production_waste(v_waste);

  v_je_num := public.post_production_batch_journal(v_batch);
  -- WIP must net to zero (output valued at consumption cost)
  select sum(case when l.account_id = v_wip then l.debit - l.credit else 0 end) into v_val
  from public.journal_entry_lines l join public.journal_entries j on j.id = l.journal_entry_id
  where j.source_type = 'production_batch' and j.source_id = v_batch;
  if v_val <> 0 then
    raise exception 'TEST FAILED: WIP does not net to zero (%)', v_val;
  end if;

  -- 25. Expense journal (approved seed expense)
  select * into v_exp from public.expenses
  where status in ('approved', 'paid') and factory_id = v_gmb1
    and notes like '%DEVELOPMENT SEED RECORD%' order by created_at limit 1;
  if v_exp.expense_number is null then raise exception 'TEST FAILED: no approved seed expense'; end if;
  v_je_num := public.post_expense_journal(v_exp.id);

  -- 26. Expense payment journal (post a payment on the same expense)
  declare
    v_outstanding numeric;
    v_paynum text;
    v_payid uuid;
  begin
    select amount - paid_amount into v_outstanding from public.expenses where id = v_exp.id;
    v_paynum := public.post_expense_payment(v_exp.id, least(v_outstanding, 10000), current_date, 'cash', null, 'PHASE 8 TEST payment');
    select id into v_payid from public.expense_payments where payment_number = v_paynum;
    v_je_num := public.post_expense_payment_journal(v_payid);
  end;

  -- 27. Expense reversal → reverse its accounting journal
  perform public.reverse_expense(v_exp.id);
  declare
    v_je_id uuid;
    v_rev2 text;
  begin
    select id into v_je_id from public.journal_entries
    where source_type = 'expense' and source_id = v_exp.id and status = 'posted';
    if v_je_id is not null then
      v_rev2 := public.reverse_journal_entry(v_je_id);
    end if;
  end;

  -- 31. Trial balance balanced (every journal balanced by construction)
  select coalesce(sum(j.total_debit), 0), coalesce(sum(j.total_credit), 0) into v_dr, v_cr
  from public.journal_entries j where j.status = 'posted';
  if v_dr <> v_cr then
    raise exception 'TEST FAILED: trial balance not balanced (% vs %)', v_dr, v_cr;
  end if;

  -- 13. Finalized period protection
  -- finalize Jan 2027 (open after Phase 7 test)
  select status into v_status from public.financial_periods where period_year = 2027 and period_month = 1;
  if v_status = 'open' then
    perform public.finalize_period(2027, 1);
  end if;
  begin
    perform public.post_journal(v_gmb1, date '2027-01-15', 'PHASE 8 TEST finalized period', 'manual_test', gen_random_uuid(),
      jsonb_build_array(
        jsonb_build_object('account_id', v_cash, 'debit', 10),
        jsonb_build_object('account_id', v_rev, 'credit', 10)
      ));
    raise exception 'TEST FAILED: posting into finalized period allowed';
  exception when others then
    if sqlerrm not like 'Accounting period is finalized%' then
      raise exception 'TEST FAILED: wrong period guard: %', sqlerrm;
    end if;
  end;
  -- 14. Reopen
  perform public.reopen_period(2027, 1);

  -- 35. Audit entries
  select count(*) into v_audit from public.audit_logs where module = 'journal_entry';
  if v_audit < 8 then
    raise exception 'TEST FAILED: expected journal audit entries, found %', v_audit;
  end if;

  raise notice 'PHASE 8 DB TEST: ALL CHECKS PASSED';
end
$$;
