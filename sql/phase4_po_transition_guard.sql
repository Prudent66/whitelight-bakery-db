-- ============================================================
-- PHASE 4 FIX: enforce valid purchase order status transitions
-- draft → submitted → approved → partially_received → fully_received
-- (approved ⇄ partially_received for receipt reversal)
-- Cancellation allowed until fully_received.
-- ============================================================

create or replace function public.guard_po_header()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if old.status in ('approved', 'partially_received', 'fully_received') then
    if new.supplier_id is distinct from old.supplier_id
       or new.factory_id is distinct from old.factory_id
       or new.order_date is distinct from old.order_date then
      raise exception 'Approved purchase orders cannot be re-assigned to a different supplier or factory';
    end if;
  end if;

  if new.status <> old.status then
    if not (
      (old.status = 'draft' and new.status in ('submitted', 'cancelled'))
      or (old.status = 'submitted' and new.status in ('approved', 'cancelled'))
      or (old.status = 'approved' and new.status in ('partially_received', 'fully_received', 'cancelled'))
      or (old.status = 'partially_received' and new.status in ('fully_received', 'approved'))
      or (old.status = 'fully_received' and new.status in ('partially_received', 'approved'))
    ) then
      raise exception 'Invalid purchase order status change from % to %', old.status, new.status;
    end if;
  end if;
  return new;
end;
$$;
