-- ============================================================
-- PHASE 6 FIX: QC resolution tie-breaking. Rows inserted in the
-- same transaction share now(); a passed/conditional check of the
-- same type recorded at the same time resolves an earlier failure.
-- ============================================================

create or replace function public.complete_batch(p_batch_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_batch public.production_batches;
  v_consumption int;
  v_failed_qc int;
  v_valid_qc int;
begin
  if v_uid is not null then
    if not coalesce(public.has_permission('production.manage'), false) then
      raise exception 'You are not authorized to complete production batches';
    end if;
  end if;
  select * into v_batch from public.production_batches where id = p_batch_id for update;
  if v_batch.id is null then
    raise exception 'Batch not found';
  end if;
  if v_uid is not null and not coalesce(public.can_access_factory(v_batch.factory_id), false) then
    raise exception 'You are not authorized for this factory';
  end if;
  if v_batch.status <> 'pending_qc' then
    raise exception 'Only batches pending QC can be completed';
  end if;

  select count(*) into v_consumption from public.batch_consumptions where batch_id = v_batch.id;
  if v_consumption = 0 then
    raise exception 'A batch cannot complete without posted material consumption';
  end if;
  if v_batch.output_movement_id is null or v_batch.actual_quantity <= 0 then
    raise exception 'A batch cannot complete without posted output';
  end if;

  -- QC rules: a check_type is unresolved when its failed check has no
  -- later (or same-instant) passed/conditional recheck of that type
  select count(*) into v_failed_qc
  from public.production_quality_checks q
  where q.batch_id = v_batch.id
    and q.result = 'failed'
    and not exists (
      select 1 from public.production_quality_checks q2
      where q2.batch_id = q.batch_id
        and q2.check_type = q.check_type
        and q2.result in ('passed', 'conditional')
        and (q2.created_at > q.created_at
             or (q2.created_at = q.created_at and q2.id <> q.id))
    );
  if v_failed_qc > 0 then
    raise exception 'Batch has a failed quality check; resolve QC before completing';
  end if;
  select count(*) into v_valid_qc
  from public.production_quality_checks q
  where q.batch_id = v_batch.id and q.result in ('passed', 'conditional');
  if v_valid_qc = 0 then
    raise exception 'A batch cannot complete without a passed quality check';
  end if;

  update public.production_batches
  set status = 'completed', completed_by = v_uid, completed_at = now(), updated_at = now()
  where id = v_batch.id;

  insert into public.audit_logs (user_id, user_email, action, module, record_id, new_value)
  values (v_uid, (select email from public.profiles where id = v_uid),
    'complete', 'production_batch', v_batch.batch_number,
    jsonb_build_object('output', v_batch.actual_quantity));

  return v_batch.batch_number;
end;
$$;
