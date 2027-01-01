-- ---------------------------------------------------------------------------
-- Migration 028: allow store -> production raw-material dispatch without the
-- production module flag.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Requires 027. Run this file after 027 in the
-- Supabase SQL editor ("Run without RLS").
-- ---------------------------------------------------------------------------
-- Scope: ONLY public.can_issue_production_materials(uuid).
-- No table, RLS policy, stock math, ledger posting or production-batch
-- formula is changed. can_approve_production_materials() is untouched.
--
-- Rule enforced here:
--   * The owner, or an approved, active, non-removed store_keeper assigned to
--     exactly that factory, may issue raw materials to production even when
--     the `production` module is blocked for that user: the store keeper
--     dispatches from the Stock module, not the Production module.
--   * Every other role (factory_manager, production_supervisor,
--     sales_delivery_officer, accounts_payroll_officer) stays blocked.
-- ---------------------------------------------------------------------------

create or replace function public.can_issue_production_materials(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.is_owner()
        or (
            p_factory_id is not null
            and exists (
                select 1
                from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.is_approved
                  and not p.is_removed
                  and p.role = 'store_keeper'
                  and p.factory_id = p_factory_id
            )
        )
$$;

grant execute on function public.can_issue_production_materials(uuid) to authenticated;
revoke all on function public.can_issue_production_materials(uuid) from public, anon;

notify pgrst, 'reload schema';
