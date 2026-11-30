-- Phase 8: owner-approved registration and role assignment.
-- Requires 001-007. Supports any number of factories from public.factories.
--
-- Newly registered users get a profile with is_approved = false and is_active = false,
-- so every existing scope check (can_access_factory / current_factory_id / is_owner)
-- denies operational data until an owner explicitly approves and assigns a role.
-- Existing active profiles are backfilled as approved so this migration cannot lock
-- out an already working deployment.

-- ---------------------------------------------------------------------------
-- Profile approval columns and safe defaults
-- ---------------------------------------------------------------------------
alter table public.profiles add column if not exists is_approved boolean not null default false;
alter table public.profiles add column if not exists approved_at timestamptz;
alter table public.profiles add column if not exists approved_by uuid references auth.users (id) on delete set null;

-- Preserve already active accounts (including an owner promoted via the 001 bootstrap).
update public.profiles p
set is_approved = true,
    approved_at = coalesce(p.approved_at, p.updated_at)
where p.is_active and not p.is_approved;

-- All future registrations start inactive and unapproved.
alter table public.profiles alter column is_active set default false;
alter table public.profiles alter column role set default 'store_keeper';

create index if not exists profiles_approval_idx on public.profiles (is_approved, is_active);

-- ---------------------------------------------------------------------------
-- Harden scope checks so approval is required in addition to is_active
-- ---------------------------------------------------------------------------
create or replace function public.is_owner()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1 from public.profiles p
        where p.id = auth.uid()
          and p.role = 'owner'
          and p.is_active
          and p.is_approved
    )
$$;

create or replace function public.current_factory_id()
returns uuid
language sql
stable
security definer
set search_path = ''
as $$
    select p.factory_id
    from public.profiles p
    where p.id = auth.uid() and p.is_active and p.is_approved
$$;

create or replace function public.can_access_factory(p_factory_id uuid)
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
                select 1 from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.is_approved
                  and p.factory_id = p_factory_id
            )
        )
$$;

-- ---------------------------------------------------------------------------
-- New registrations: inactive until an owner approves
-- ---------------------------------------------------------------------------
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.profiles
        (id, full_name, role, factory_id, is_approved, is_active)
    values (
        new.id,
        nullif(new.raw_user_meta_data ->> 'full_name', ''),
        'store_keeper',
        null,
        false,
        false
    )
    on conflict (id) do nothing;
    return new;
end
$$;

-- ---------------------------------------------------------------------------
-- Owner-only approval / role assignment (atomic)
-- ---------------------------------------------------------------------------
create or replace function public.approve_user_account(
    p_user_id uuid,
    p_role text,
    p_factory_id uuid default null,
    p_full_name text default null
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_role public.user_role;
    v_factory_id uuid;
    v_profile public.profiles%rowtype;
begin
    if not public.is_owner() then
        raise exception 'only the owner can approve accounts or assign roles';
    end if;

    if p_user_id is null or p_role is null then
        raise exception 'a user and role are required';
    end if;
    if p_role <> all (array[
        'owner', 'factory_manager', 'production_supervisor',
        'store_keeper', 'sales_delivery_officer', 'accounts_payroll_officer'
    ]) then
        raise exception 'invalid role %', p_role;
    end if;
    v_role := p_role::public.user_role;

    if not exists (select 1 from auth.users u where u.id = p_user_id) then
        raise exception 'user account not found';
    end if;
    select pr.* into v_profile from public.profiles pr where pr.id = p_user_id for update;
    if not found then
        raise exception 'staff profile not found';
    end if;

    -- Owner sees every factory and must not be pinned to one.
    if v_role = 'owner' then
        if p_factory_id is not null then
            raise exception 'owner accounts must not be assigned a factory';
        end if;
        v_factory_id := null;
    else
        -- Factory rules come from the factories table, so newly added factories work.
        if p_factory_id is null or not exists (
            select 1 from public.factories f
            where f.id = p_factory_id and f.is_active
        ) then
            raise exception 'an active factory from public.factories is required for this role';
        end if;
        v_factory_id := p_factory_id;
    end if;

    update public.profiles pr
    set role = v_role,
        factory_id = v_factory_id,
        full_name = coalesce(nullif(pg_catalog.trim(p_full_name), ''), pr.full_name),
        is_approved = true,
        is_active = true,
        approved_at = now(),
        approved_by = auth.uid(),
        updated_at = now()
    where pr.id = p_user_id;

    insert into public.audit_logs
        (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(),
        'approve_user_account',
        'profile',
        p_user_id::text,
        v_factory_id,
        pg_catalog.jsonb_build_object(
            'role', p_role,
            'factory_id', v_factory_id,
            'full_name', coalesce(nullif(pg_catalog.trim(p_full_name), ''), v_profile.full_name)
        )
    );
end
$$;

-- Optional deactivation keeps the audit trail consistent with approval actions.
create or replace function public.set_user_account_active(
    p_user_id uuid,
    p_is_active boolean
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_profile public.profiles%rowtype;
begin
    if not public.is_owner() then
        raise exception 'only the owner can activate or deactivate accounts';
    end if;
    if p_user_id = auth.uid() then
        raise exception 'the owner cannot deactivate their own account';
    end if;

    select pr.* into v_profile from public.profiles pr where pr.id = p_user_id for update;
    if not found then
        raise exception 'staff profile not found';
    end if;
    if not v_profile.is_approved then
        raise exception 'approve this account before changing its active status';
    end if;

    update public.profiles pr
    set is_active = coalesce(p_is_active, false), updated_at = now()
    where pr.id = p_user_id;

    insert into public.audit_logs
        (actor_id, action, entity_type, entity_id, factory_id, details)
    values (
        auth.uid(),
        case when p_is_active then 'activate_user_account' else 'deactivate_user_account' end,
        'profile', p_user_id::text, v_profile.factory_id,
        pg_catalog.jsonb_build_object('is_active', coalesce(p_is_active, false))
    );
end
$$;

-- ---------------------------------------------------------------------------
-- Owner-only profile listing for approval and role management
-- ---------------------------------------------------------------------------
create or replace function public.manageable_profiles()
returns table (
    id uuid,
    email text,
    full_name text,
    role public.user_role,
    factory_id uuid,
    factory_code text,
    factory_name text,
    is_approved boolean,
    is_active boolean,
    created_at timestamptz,
    approved_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
    select p.id, u.email, p.full_name, p.role, p.factory_id,
        f.code, f.name, p.is_approved, p.is_active, p.created_at, p.approved_at
    from public.profiles p
    left join auth.users u on u.id = p.id
    left join public.factories f on f.id = p.factory_id
    where public.is_owner()
    order by p.is_approved, p.created_at desc
$$;

-- ---------------------------------------------------------------------------
-- Grants: anon gets nothing; only owner-executable RPCs
-- ---------------------------------------------------------------------------
grant execute on function public.approve_user_account(uuid, text, uuid, text) to authenticated;
grant execute on function public.set_user_account_active(uuid, boolean) to authenticated;
grant execute on function public.manageable_profiles() to authenticated;

revoke all on function public.approve_user_account(uuid, text, uuid, text),
    public.set_user_account_active(uuid, boolean),
    public.manageable_profiles() from anon;

-- No factory codes/ids are hardcoded here: every factory comes from public.factories.
