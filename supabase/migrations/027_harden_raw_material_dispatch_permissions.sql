-- ---------------------------------------------------------------------------
-- Migration 027: harden store -> production raw-material dispatch/acceptance
-- role checks.
-- ---------------------------------------------------------------------------
-- Additive and idempotent. Requires 026. Run this file after 026 in the
-- Supabase SQL editor ("Run without RLS").
-- ---------------------------------------------------------------------------
-- Scope: ONLY the two store -> production raw-material permission helpers.
-- No table, RLS policy, stock math, ledger posting or production-batch
-- formula is changed.
--
-- Rules enforced here:
--   * can_issue_production_materials(factory_id): the owner, or an approved,
--     active, non-removed store_keeper assigned to exactly that factory.
--     Every other role (factory_manager, production_supervisor,
--     sales_delivery_officer, accounts_payroll_officer) stays blocked.
--   * can_approve_production_materials(factory_id): the owner, or an approved,
--     active, non-removed production_supervisor assigned to exactly that
--     factory. Every other role stays blocked.
--   * Both still require the production module to be allowed for the user.
-- ---------------------------------------------------------------------------

create or replace function public.can_issue_production_materials(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.module_allowed('production')
        and (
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
        )
$$;

create or replace function public.can_approve_production_materials(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        public.module_allowed('production')
        and (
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
                      and p.role = 'production_supervisor'
                      and p.factory_id = p_factory_id
                )
            )
        )
$$;

grant execute on function public.can_issue_production_materials(uuid) to authenticated;
grant execute on function public.can_approve_production_materials(uuid) to authenticated;
revoke all on function public.can_issue_production_materials(uuid) from public, anon;
revoke all on function public.can_approve_production_materials(uuid) from public, anon;

notify pgrst, 'reload schema';
