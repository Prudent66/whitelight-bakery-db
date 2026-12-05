-- Phase 10: registration/approval hardening.
--
-- 1. New registrations must land in the owner's pending queue without an email
--    confirmation loop. The profile trigger marks the auth user's email as
--    confirmed, while the profile stays unapproved/inactive until the owner
--    approves it in the in-app Users module.
-- 2. PostgreSQL has no pg_catalog.trim(text). The owner approval RPC is recreated
--    with btrim(text) so "Approve & assign" no longer fails with
--    "function pg_catalog.trim(text) does not exist".
-- 3. Existing accounts that were created before this migration are backfilled so
--    they are not left blocked on "Email not confirmed".

-- ---------------------------------------------------------------------------
-- New registrations: pending approval, but never blocked by email confirmation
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

    -- Owner approval is the only gate. Confirming the email here keeps a pending
    -- account able to sign in and see "Awaiting Owner Approval" even when the
    -- Supabase project has "Confirm email" enabled.
    update auth.users
    set email_confirmed_at = coalesce(email_confirmed_at, now())
    where id = new.id
      and email_confirmed_at is null;

    return new;
end
$$;

-- Never leave previously created accounts stuck behind email confirmation.
update auth.users u
set email_confirmed_at = coalesce(u.email_confirmed_at, now())
where u.email_confirmed_at is null
  and exists (
      select 1 from public.profiles p where p.id = u.id
  );

-- ---------------------------------------------------------------------------
-- Owner-only approval / role assignment without pg_catalog.trim(text)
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
        full_name = coalesce(nullif(btrim(p_full_name), ''), pr.full_name),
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
            'full_name', coalesce(nullif(btrim(p_full_name), ''), v_profile.full_name)
        )
    );
end
$$;

grant execute on function public.approve_user_account(uuid, text, uuid, text) to authenticated;
revoke all on function public.approve_user_account(uuid, text, uuid, text) from anon;

-- ---------------------------------------------------------------------------
-- Re-apply the other two RPCs that used the non-existent pg_catalog.trim()
-- ---------------------------------------------------------------------------
create or replace function public.dispatch_delivery(
    p_delivery_id uuid,
    p_driver_name text
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_delivery public.deliveries%rowtype;
begin
    select d.* into v_delivery
    from public.deliveries d where d.id = p_delivery_id for update;
    if not found then
        raise exception 'delivery not found';
    end if;
    if not public.can_create_sales_order(v_delivery.factory_id) then
        raise exception 'not allowed to dispatch deliveries in this factory';
    end if;
    if v_delivery.status <> 'scheduled' then
        raise exception 'only scheduled deliveries can be dispatched';
    end if;
    if p_driver_name is null or pg_catalog.length(btrim(p_driver_name)) = 0 then
        raise exception 'a driver name is required to dispatch';
    end if;

    update public.deliveries d
    set status = 'dispatched', driver_name = btrim(p_driver_name)
    where d.delivery_number = v_delivery.delivery_number and d.status = 'scheduled';
end
$$;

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
    v_line record;
    v_sort integer := 0;
begin
    if p_factory_id is null or not public.can_manage_production(p_factory_id) then
        raise exception 'not allowed to create recipes in this factory';
    end if;
    if p_code is null or btrim(p_code) = '' or p_name is null or btrim(p_name) = '' then
        raise exception 'recipe code and name are required';
    end if;
    if coalesce(p_output_quantity, 0) <= 0 then
        raise exception 'standard output quantity must be positive';
    end if;

    select i.kind into v_kind from public.items i where i.id = p_output_item_id and i.is_active;
    if coalesce(v_kind, '') <> 'finished_product' then
        raise exception 'recipe output must be an active finished product';
    end if;
    if p_ingredients is null or pg_catalog.jsonb_array_length(p_ingredients) = 0 then
        raise exception 'a recipe needs at least one ingredient';
    end if;

    insert into public.recipes
        (factory_id, code, name, description, output_item_id, output_quantity)
    values
        (p_factory_id, btrim(p_code), btrim(p_name),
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
