-- Phase 19: Optional, explicitly guarded clean-slate reset for test data.
--
-- This file is safe to keep in the migrations folder: applying it normally does
-- nothing. To run the reset deliberately, set a session-local confirmation in
-- the SQL editor before applying/running this block:
--
--     set whitelight.confirm_clean_slate = 'YES';
--
-- The guard is intentionally not a table or app flag. The Android/Windows app
-- never sets it, so starting the app or applying migrations can never wipe data.
--
-- Preserved: factories (ABJ1-YLA1), warehouses, catalog items, profiles/roles,
-- suppliers, customers, recipes/recipe ingredients, penalty rules, module
-- restrictions, employees and every table/function/policy definition.
-- Cleared: test transactions, balances, production history, deliveries,
-- payments, attendance, payroll runs, penalties, edit grants and audit history.

do $$
begin
    if upper(btrim(coalesce(current_setting('whitelight.confirm_clean_slate', true), ''))) <> 'YES' then
        raise notice 'Clean-slate reset skipped. Set whitelight.confirm_clean_slate = ''YES'' to run it deliberately.';
        return;
    end if;

    -- Children first, then their parents. These are all transactional rows.
    delete from public.production_waste;
    delete from public.production_outputs;
    delete from public.production_consumptions;
    delete from public.production_batches;

    delete from public.deliveries;
    delete from public.sales_payments;
    delete from public.sales_order_items;
    delete from public.sales_orders;

    delete from public.goods_receipts;
    delete from public.supplier_payments;
    delete from public.purchase_order_items;
    delete from public.purchase_orders;

    delete from public.inter_factory_transfers;
    delete from public.stock_ledger;

    delete from public.compliance_penalties;
    delete from public.payroll_items;
    delete from public.payroll_runs;
    delete from public.attendance_records;

    delete from public.record_edit_grants;
    delete from public.audit_logs;

    -- Keep the warehouse/item balance rows so the catalog and site setup remain
    -- intact, but zero every physical stock count and its average cost.
    update public.inventory_balances
    set quantity = 0,
        weighted_avg_cost = 0,
        updated_at = now();

    insert into public.audit_logs (actor_id, action, entity_type, details)
    values (
        auth.uid(),
        'clean_slate_reset',
        'system',
        jsonb_build_object(
            'preserved', jsonb_build_array(
                'factories', 'warehouses', 'items', 'profiles', 'suppliers',
                'customers', 'recipes', 'recipe_ingredients', 'employees',
                'compliance_penalty_rules', 'user_module_restrictions'
            ),
            'cleared', jsonb_build_array(
                'stock_ledger', 'inventory_balances_quantities',
                'production_history', 'sales_history', 'purchasing_history',
                'deliveries', 'payments', 'attendance', 'payroll', 'penalties',
                'record_edit_grants', 'audit_logs'
            )
        )
    );

    raise notice 'Clean-slate reset completed. Catalog, factories, users, suppliers, customers and recipes were preserved.';
end
$$;

notify pgrst, 'reload schema';
