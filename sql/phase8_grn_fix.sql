-- ============================================================
-- PHASE 8 FIX: goods receipts use grn_number (Phase 4 column).
-- Recreate post_purchase_receipt_journal accordingly.
-- ============================================================

create or replace function public.post_purchase_receipt_journal(p_receipt_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_rec record;
  v_value numeric(16, 4);
  v_rm uuid; v_ap uuid;
begin
  select * into v_rec from public.goods_receipts where id = p_receipt_id;
  if v_rec.grn_number is null then
    raise exception 'Goods receipt not found';
  end if;
  if v_rec.status <> 'posted' then
    raise exception 'Only posted goods receipts can be posted to accounting';
  end if;

  select coalesce(sum(m.quantity * m.unit_cost), 0) into v_value
  from public.inventory_movements m
  where m.reference_type = 'goods_receipt'
    and m.reference_number = v_rec.grn_number
    and m.status = 'posted';
  if v_value = 0 then
    raise exception 'No posted inventory value found for this receipt';
  end if;

  select id into v_rm from public.chart_of_accounts where account_code = '1401';
  select id into v_ap from public.chart_of_accounts where account_code = '2100';
  return public.post_journal(v_rec.factory_id, v_rec.receipt_date,
    'Goods receipt ' || v_rec.grn_number,
    'purchase_receipt', p_receipt_id,
    jsonb_build_array(
      jsonb_build_object('account_id', v_rm, 'debit', v_value, 'description', 'Raw Materials Inventory'),
      jsonb_build_object('account_id', v_ap, 'credit', v_value, 'description', 'Accounts Payable')
    ));
end;
$$;

revoke execute on function public.post_purchase_receipt_journal(uuid) from public, anon;
grant execute on function public.post_purchase_receipt_journal(uuid) to authenticated;
