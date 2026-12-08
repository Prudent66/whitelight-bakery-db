-- Phase 14: access recovery, approved role/factory editing, password reset and
-- automatic customer/recipe codes. Requires 001-013.
--
-- Fixes:
--   1. A user removed with remove_user_from_app() sets is_removed = true and
--      writes a user_module_restrictions('all', is_blocked = true) row. The old
--      approve_user_account() never cleared either one, so re-approving a
--      removed account still showed "Access Removed". approve_user_account() is
--      recreated here to clear is_removed and the 'all' restriction, which makes
--      both re-approval and one-tap restore work.
--   2. manageable_profiles() now returns is_removed, so the owner can see
--      removed accounts in a dedicated Removed Users section.
--   3. An approved, active, non-owner account with factory_id = null means
--      "all factories". can_access_factory() honours that, so the owner can
--      assign a user to every factory from Users.
--   4. set_user_password() is an owner-only security-definer RPC that writes a
--      bcrypt hash to auth.users.encrypted_password. This is the alternative to
--      a service-role key / Edge Function; GoTrue verifies bcrypt on sign-in.
--   5. create_recipe() auto-generates a code and a name when the client sends
--      blank values, so the recipe form no longer asks for either.
--
-- All user-entered text is normalised with btrim(); unqualified trim() is never
-- used because PostgreSQL has no pg_catalog.trim(text).

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------------
-- 1. Factory scope: null factory for an approved non-owner means all factories
-- ---------------------------------------------------------------------------
create or replace function public.can_access_factory(p_factory_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.is_owner() or exists (
        select 1
        from public.profiles p
        where p.id = auth.uid()
          and p.is_active
          and p.is_approved
          and not p.is_removed
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

-- ---------------------------------------------------------------------------
-- 1b. Role helpers: an approved staff member with factory_id = null is scoped
--     to every factory, matching can_access_factory() above.
-- ---------------------------------------------------------------------------
create or replace function public.can_manage_staff(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role = 'factory_manager'
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_payroll(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role = 'accounts_payroll_officer'
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_stock(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role in ('factory_manager', 'production_supervisor', 'store_keeper')
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_create_purchase_order(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role in ('factory_manager', 'store_keeper')
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_purchasing(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role = 'factory_manager'
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_post_goods_receipt(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role in ('factory_manager', 'store_keeper')
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_supplier_payments(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role = 'accounts_payroll_officer'
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_sales(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role = 'factory_manager'
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_create_sales_order(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role in ('factory_manager', 'sales_delivery_officer')
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_record_sales_payment(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role in ('accounts_payroll_officer', 'sales_delivery_officer')
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_production(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role in ('factory_manager', 'production_supervisor')
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

create or replace function public.can_manage_customers(p_factory_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
    select public.is_owner() or exists (
        select 1 from public.profiles p
        where p.id = auth.uid() and p.is_active
          and p.role in ('factory_manager', 'sales_delivery_officer')
          and (p.factory_id is null or p.factory_id = p_factory_id)
    )
$$;

-- ---------------------------------------------------------------------------
-- 2. Owner-only approval / role & factory assignment / restore
--    Keeping the original 4-argument signature avoids overload ambiguity.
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
    elsif p_factory_id is null then
        -- Explicit "All factories" assignment for an approved staff account.
        v_factory_id := null;
    else
        -- Factory rules come from public.factories, so newly added factories work.
        if not exists (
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
        full_name = coalesce(nullif(btrim(p_full_name), ''), pr.full_name),
        is_approved = true,
        is_active = true,
        is_removed = false,
        approved_at = now(),
        approved_by = auth.uid(),
        updated_at = now()
    where pr.id = p_user_id;

    -- remove_user_from_app() blocks the synthetic 'all' module. Restoring or
    -- re-approving must lift that block or module_allowed() stays false.
    delete from public.user_module_restrictions
    where user_id = p_user_id and module = 'all';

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
            'all_factories', v_role <> 'owner' and v_factory_id is null,
            'full_name', coalesce(nullif(btrim(p_full_name), ''), v_profile.full_name),
            'restored', v_profile.is_removed
        )
    );
end
$$;

grant execute on function public.approve_user_account(uuid, text, uuid, text) to authenticated;
revoke all on function public.approve_user_account(uuid, text, uuid, text) from anon;

-- ---------------------------------------------------------------------------
-- 3. Owner-only password reset (bcrypt hash written straight to GoTrue's table)
-- ---------------------------------------------------------------------------
create or replace function public.set_user_password(
    p_user_id uuid,
    p_password text
)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
    if not public.is_owner() then
        raise exception 'only the owner can reset passwords';
    end if;

    if p_user_id is null then
        raise exception 'a user is required';
    end if;
    if p_password is null or pg_catalog.length(p_password) < 6 then
        raise exception 'password must be at least 6 characters';
    end if;

    if not exists (select 1 from auth.users u where u.id = p_user_id) then
        raise exception 'user account not found';
    end if;

    -- pgcrypto installs into the extensions schema on Supabase and into public
    -- on a vanilla PostgreSQL cluster; both are on this function's search_path.
    update auth.users u
    set encrypted_password = crypt(p_password, gen_salt('bf', 10)),
        email_confirmed_at = coalesce(u.email_confirmed_at, now()),
        updated_at = now()
    where u.id = p_user_id;

    insert into public.audit_logs
        (actor_id, action, entity_type, entity_id, details)
    values (
        auth.uid(),
        'set_user_password',
        'profile',
        p_user_id::text,
        pg_catalog.jsonb_build_object('via', 'owner_rpc')
    );
end
$$;

grant execute on function public.set_user_password(uuid, text) to authenticated;
revoke all on function public.set_user_password(uuid, text) from anon;

-- ---------------------------------------------------------------------------
-- 4. Owner-only profile listing, now including the removal flag
--    The return type changes, so the old function has to be dropped first.
-- ---------------------------------------------------------------------------
drop function if exists public.manageable_profiles();

create function public.manageable_profiles()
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
    is_removed boolean,
    all_factories boolean,
    created_at timestamptz,
    approved_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
    select p.id, u.email, p.full_name, p.role, p.factory_id,
        f.code, f.name, p.is_approved, p.is_active, p.is_removed,
        (p.role <> 'owner' and p.factory_id is null
            and (p.is_approved or p.is_removed)) as all_factories,
        p.created_at, p.approved_at
    from public.profiles p
    left join auth.users u on u.id = p.id
    left join public.factories f on f.id = p.factory_id
    where public.is_owner()
    order by p.is_removed, p.is_approved, p.created_at desc
$$;

grant execute on function public.manageable_profiles() to authenticated;
revoke all on function public.manageable_profiles() from anon;

-- ---------------------------------------------------------------------------
-- 5. Recipes: auto-generate code/name when the form leaves them blank
-- ---------------------------------------------------------------------------
create or replace function public.create_recipe(
    p_factory_id uuid,
    p_code text,
    p_name text,
    p_description text,
    p_output_item_id uuid,
    p_output_quantity numeric,
    p_ingredients jsonb
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_recipe_id uuid;
    v_kind text;
    v_item_code text;
    v_item_name text;
    v_code text;
    v_name text;
    v_line record;
    v_sort integer := 0;
begin
    if p_factory_id is null or not public.can_manage_production(p_factory_id) then
        raise exception 'not allowed to create recipes in this factory';
    end if;
    if coalesce(p_output_quantity, 0) <= 0 then
        raise exception 'standard output quantity must be positive';
    end if;

    select i.kind, i.code, i.name
    into v_kind, v_item_code, v_item_name
    from public.items i
    where i.id = p_output_item_id and i.is_active;
    if coalesce(v_kind, '') <> 'finished_product' then
        raise exception 'recipe output must be an active finished product';
    end if;

    -- The recipe form no longer asks for a code or name. Generate both from the
    -- output product and a microsecond stamp; still accept explicit values from
    -- older clients.
    if p_code is null or btrim(p_code) = '' then
        v_code := 'RCP-' || coalesce(nullif(btrim(v_item_code), ''), 'GEN') || '-' ||
            pg_catalog.to_char(pg_catalog.clock_timestamp(), 'YYYYMMDDHH24MISSUS');
    else
        v_code := btrim(p_code);
    end if;
    if p_name is null or btrim(p_name) = '' then
        v_name := coalesce(nullif(btrim(v_item_name), ''), 'Recipe') || ' recipe';
    else
        v_name := btrim(p_name);
    end if;

    if p_ingredients is null or pg_catalog.jsonb_array_length(p_ingredients) = 0 then
        raise exception 'a recipe needs at least one ingredient';
    end if;

    insert into public.recipes
        (factory_id, code, name, description, output_item_id, output_quantity)
    values
        (p_factory_id, v_code, v_name,
         p_description, p_output_item_id, p_output_quantity)
    returning id into v_recipe_id;

    for v_line in
        select x.item_id, x.quantity, coalesce(x.is_optional, false) as is_optional
        from pg_catalog.jsonb_to_recordset(p_ingredients)
            as x(item_id uuid, quantity numeric, is_optional boolean)
    loop
        select i.kind into v_kind from public.items i where i.id = v_line.item_id and i.is_active;
        if coalesce(v_kind, '') <> 'raw_material' then
            raise exception 'ingredients must be active raw materials';
        end if;
        if coalesce(v_line.quantity, 0) <= 0 then
            raise exception 'ingredient quantity must be positive';
        end if;

        v_sort := v_sort + 1;
        insert into public.recipe_ingredients
            (recipe_id, factory_id, item_id, quantity, is_optional, sort_order)
        values
            (v_recipe_id, p_factory_id, v_line.item_id, v_line.quantity,
             v_line.is_optional, v_sort);
    end loop;

    return v_recipe_id;
end
$$;

grant execute on function public.create_recipe(uuid, text, text, text, uuid, numeric, jsonb) to authenticated;
revoke all on function public.create_recipe(uuid, text, text, text, uuid, numeric, jsonb) from anon;

notify pgrst, 'reload schema';
