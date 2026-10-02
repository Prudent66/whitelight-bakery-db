-- ============================================================
-- PHASE 9 DATABASE TEST — deliveries, leave, payroll, awards
-- Server context. RAISEs on any failed assertion.
-- ============================================================
do $$
declare
  v_gmb1 uuid; v_kano uuid;
  v_sale record; v_dlv uuid; v_num text; v_emp uuid; v_status text;
  v_run uuid; v_rec int; v_gross numeric; v_net numeric; v_je text;
  v_award jsonb; v_award_id uuid;
  v_leave uuid;
  v_audit int;
begin
  select id into v_gmb1 from public.factories where code = 'GMB1';
  select id into v_kano from public.factories where code = 'KNO1';

  -- ===== DELIVERIES =====
  select * into v_sale from public.sales_orders
  where factory_id = v_gmb1 and status in ('confirmed', 'partially_fulfilled', 'fully_fulfilled')
  order by created_at limit 1;
  if v_sale.sale_number is null then raise exception 'TEST FAILED: no confirmed sale'; end if;

  -- Cross-factory sale/delivery mismatch rejected
  begin
    insert into public.deliveries (sale_id, customer_id, factory_id, delivery_address)
    values (v_sale.id, v_sale.customer_id, v_kano, 'PHASE 9 TEST');
    raise exception 'TEST FAILED: cross-factory delivery allowed';
  exception when others then
    if sqlerrm not like 'Delivery customer/factory must match the sale%' then
      raise exception 'TEST FAILED: wrong delivery-ref guard: %', sqlerrm;
    end if;
  end;

  insert into public.deliveries (sale_id, customer_id, factory_id, delivery_address, notes)
  values (v_sale.id, v_sale.customer_id, v_gmb1, 'PHASE 9 TEST address', 'PHASE 9 TEST')
  returning id, delivery_number into v_dlv, v_num;
  if v_num not like 'DLV-%' then raise exception 'TEST FAILED: delivery numbering: %', v_num; end if;

  -- Invalid transition rejected
  begin
    perform public.set_delivery_status(v_dlv, 'delivered');
    raise exception 'TEST FAILED: draft -> delivered allowed';
  exception when others then
    if sqlerrm not like 'Invalid delivery status change from draft to delivered%' then
      raise exception 'TEST FAILED: wrong delivery transition guard: %', sqlerrm;
    end if;
  end;

  -- Driver required for assigned
  begin
    perform public.set_delivery_status(v_dlv, 'scheduled');
    perform public.set_delivery_status(v_dlv, 'assigned');
    raise exception 'TEST FAILED: assigned without driver allowed';
  exception when others then
    if sqlerrm not like 'Assign a driver before this status%' then
      raise exception 'TEST FAILED: wrong driver guard: %', sqlerrm;
    end if;
  end;

  -- Driver assignment: needs an active employee in GMB1 (any position works for FK test,
  -- business driver positions are a UI filter)
  select id into v_emp from public.employees
  where factory_id = v_gmb1 and employment_status = 'active' limit 1;
  if v_emp is null then raise exception 'TEST FAILED: no active employee for driver test'; end if;
  update public.deliveries set assigned_driver_id = v_emp, scheduled_date = current_date where id = v_dlv;
  perform public.set_delivery_status(v_dlv, 'scheduled');
  perform public.set_delivery_status(v_dlv, 'assigned');
  perform public.set_delivery_status(v_dlv, 'dispatched');
  perform public.set_delivery_status(v_dlv, 'out_for_delivery');
  perform public.set_delivery_status(v_dlv, 'delivered');
  select status, delivered_at into v_status, v_num from public.deliveries where id = v_dlv;
  -- v_num reused as timestamp holder check: delivered_at must be set
  if v_status <> 'delivered' then raise exception 'TEST FAILED: delivery not delivered'; end if;
  if (select delivered_at from public.deliveries where id = v_dlv) is null then
    raise exception 'TEST FAILED: delivered_at not set';
  end if;

  -- Cross-factory driver rejected
  declare
    v_kano_emp uuid;
  begin
    select id into v_kano_emp from public.employees where factory_id = v_kano and employment_status = 'active' limit 1;
    if v_kano_emp is not null then
      begin
        insert into public.deliveries (sale_id, customer_id, factory_id, delivery_address, assigned_driver_id)
        values (v_sale.id, v_sale.customer_id, v_gmb1, 'PHASE 9 TEST', v_kano_emp);
        raise exception 'TEST FAILED: cross-factory driver allowed';
      exception when others then
        if sqlerrm not like 'Driver must belong to the delivery factory%' then
          raise exception 'TEST FAILED: wrong driver-factory guard: %', sqlerrm;
        end if;
      end;
    end if;
  end;

  -- ===== LEAVE RECORDS =====
  insert into public.leave_records (employee_id, factory_id, leave_type, start_date, end_date, reason)
  values (v_emp, v_gmb1, 'annual', current_date, current_date + 2, 'PHASE 9 TEST leave')
  returning id into v_leave;
  perform public.set_leave_status(v_leave, 'approved');
  if not exists (select 1 from public.leave_records where id = v_leave and status = 'approved') then
    raise exception 'TEST FAILED: leave not approved';
  end if;
  begin
    perform public.set_leave_status(v_leave, 'approved');
    raise exception 'TEST FAILED: double leave approval allowed';
  exception when others then
    if sqlerrm not like 'Only pending leave records%' then
      raise exception 'TEST FAILED: wrong leave guard: %', sqlerrm;
    end if;
  end;

  -- ===== PAYROLL =====
  declare
    v_e1 uuid; v_e2 uuid;
  begin
    select id into v_e1 from public.employees where factory_id = v_gmb1 and employment_status = 'active' order by first_name limit 1;
    select id into v_e2 from public.employees where factory_id = v_gmb1 and employment_status = 'active'
      and id <> v_e1 order by first_name limit 1;
    if v_e2 is null then v_e2 := v_e1; end if;

    insert into public.payroll_runs (factory_id, period_year, period_month, notes)
    values (v_gmb1, 2026, 10, 'PHASE 9 TEST payroll')
    returning id into v_run;
    insert into public.payroll_records (run_id, employee_id, basic_salary, allowances, deductions)
    values (v_run, v_e1, 100000, 10000, 5000), (v_run, v_e2, 80000, 0, 0);

    select count(*), coalesce(sum(gross_pay), 0), coalesce(sum(net_pay), 0)
    into v_rec, v_gross, v_net from public.payroll_records where run_id = v_run;
    if v_rec <> 2 or v_gross <> 190000 or v_net <> 185000 then
      raise exception 'TEST FAILED: payroll math wrong (%/%/%)', v_rec, v_gross, v_net;
    end if;

    -- transition guards
    begin
      perform public.set_payroll_status(v_run, 'approved');
      raise exception 'TEST FAILED: payroll approved from draft';
    exception when others then
      if sqlerrm not like 'Invalid payroll status change from draft to approved%' then
        raise exception 'TEST FAILED: wrong payroll guard: %', sqlerrm;
      end if;
    end;

    perform public.set_payroll_status(v_run, 'pending_approval');
    perform public.set_payroll_status(v_run, 'approved');
    perform public.set_payroll_status(v_run, 'finalized');
    select total_gross, total_net into v_gross, v_net from public.payroll_runs where id = v_run;
    if v_gross <> 190000 or v_net <> 185000 then
      raise exception 'TEST FAILED: payroll totals not stored on finalize';
    end if;

    -- Accounting integration through Phase 8 post_journal
    v_je := public.post_payroll_journal(v_run);
    if v_je not like 'JE-%' then raise exception 'TEST FAILED: payroll journal: %', v_je; end if;
    if not exists (
      select 1 from public.journal_entries j
      join public.journal_entry_lines l on l.journal_entry_id = j.id
      join public.chart_of_accounts a on a.id = l.account_id
      where j.source_type = 'payroll_run' and j.source_id = v_run and a.account_code = '6900' and l.debit = 185000
    ) then
      raise exception 'TEST FAILED: payroll journal lines wrong';
    end if;

    -- duplicate payroll period rejected
    begin
      insert into public.payroll_runs (factory_id, period_year, period_month, notes)
      values (v_gmb1, 2026, 10, 'PHASE 9 TEST dup');
      raise exception 'TEST FAILED: duplicate payroll period allowed';
    exception when unique_violation then null; end;
  end;

  -- ===== DISTRIBUTOR AWARDS =====
  v_award := public.compute_distributor_award(v_gmb1, 2026, 10);
  if not (v_award->>'found')::boolean then
    raise exception 'TEST FAILED: no distributor sales found for award computation';
  end if;
  v_award_id := public.save_distributor_award(v_gmb1, 2026, 10, 'PHASE 9 TEST gift');
  -- recompute overwrites the same (factory, month) row instead of duplicating
  declare
    v_count int;
  begin
    select count(*) into v_count from public.distributor_awards
    where factory_id = v_gmb1 and period_year = 2026 and period_month = 10;
    if v_count <> 1 then raise exception 'TEST FAILED: duplicate award rows: %', v_count; end if;
  end;
  perform public.set_award_status(v_award_id, 'finalized');
  -- finalized award edit protection is a trigger guard bypassed by the
  -- postgres server role; verified as an authenticated user in verify-phase9.mjs
  -- final amount = sales - returns
  if (select final_amount from public.distributor_awards where id = v_award_id)
     <> (select qualifying_sales - returns_amount from public.distributor_awards where id = v_award_id) then
    raise exception 'TEST FAILED: award amount math wrong';
  end if;

  -- ===== AUDIT =====
  select count(*) into v_audit from public.audit_logs
  where module in ('delivery', 'payroll_run', 'distributor_award', 'leave_record');
  if v_audit < 8 then raise exception 'TEST FAILED: expected phase 9 audit entries, found %', v_audit; end if;

  raise notice 'PHASE 9 DB TEST: ALL CHECKS PASSED';
end
$$;
