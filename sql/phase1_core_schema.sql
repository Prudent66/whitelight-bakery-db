-- ============================================================
-- WHITELIGHT BAKERY DATABASE — PHASE 1 CORE SCHEMA
-- Company / Factories / Warehouses / Locations
-- Users / Roles / Permissions / Audit foundation
-- ============================================================

-- ---------- Companies ----------
create table if not exists public.companies (
  id uuid primary key default gen_random_uuid(),
  name text not null unique,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ---------- Factories ----------
create table if not exists public.factories (
  id uuid primary key default gen_random_uuid(),
  company_id uuid not null references public.companies(id) on delete cascade,
  code text not null unique,
  name text not null unique,
  city text,
  state text,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ---------- Warehouses ----------
create table if not exists public.warehouses (
  id uuid primary key default gen_random_uuid(),
  factory_id uuid not null references public.factories(id) on delete cascade,
  code text not null unique,
  name text not null,
  responsible_person text,
  location text,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (factory_id, name)
);

-- ---------- Warehouse Locations ----------
create table if not exists public.warehouse_locations (
  id uuid primary key default gen_random_uuid(),
  warehouse_id uuid not null references public.warehouses(id) on delete cascade,
  name text not null,
  status text not null default 'active' check (status in ('active', 'inactive')),
  created_at timestamptz not null default now(),
  unique (warehouse_id, name)
);

-- ---------- Roles ----------
create table if not exists public.roles (
  id uuid primary key default gen_random_uuid(),
  code text not null unique,
  name text not null,
  description text,
  is_system boolean not null default true,
  created_at timestamptz not null default now()
);

-- ---------- Permissions ----------
create table if not exists public.permissions (
  id uuid primary key default gen_random_uuid(),
  code text not null unique,
  module text not null,
  action text not null check (action in ('view', 'manage'))
);

create table if not exists public.role_permissions (
  role_id uuid not null references public.roles(id) on delete cascade,
  permission_id uuid not null references public.permissions(id) on delete cascade,
  primary key (role_id, permission_id)
);

-- ---------- User Profiles (extends auth.users) ----------
create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  email text,
  full_name text not null default '',
  phone text,
  role_id uuid references public.roles(id),
  factory_id uuid references public.factories(id),
  status text not null default 'inactive' check (status in ('active', 'inactive', 'suspended')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ---------- Factory access grants (multi-factory scope) ----------
create table if not exists public.user_factory_access (
  user_id uuid not null references public.profiles(id) on delete cascade,
  factory_id uuid not null references public.factories(id) on delete cascade,
  granted_by uuid references public.profiles(id),
  granted_at timestamptz not null default now(),
  primary key (user_id, factory_id)
);

-- ---------- Audit Logs ----------
create table if not exists public.audit_logs (
  id bigint generated always as identity primary key,
  user_id uuid,
  user_email text,
  user_role text,
  factory_id uuid,
  action text not null,
  module text,
  record_id text,
  previous_value jsonb,
  new_value jsonb,
  created_at timestamptz not null default now()
);

-- ---------- Indexes ----------
create index if not exists idx_factories_company on public.factories (company_id);
create index if not exists idx_warehouses_factory on public.warehouses (factory_id);
create index if not exists idx_warehouse_locations_warehouse on public.warehouse_locations (warehouse_id);
create index if not exists idx_profiles_role on public.profiles (role_id);
create index if not exists idx_profiles_factory on public.profiles (factory_id);
create index if not exists idx_ufa_factory on public.user_factory_access (factory_id);
create index if not exists idx_role_permissions_permission on public.role_permissions (permission_id);
create index if not exists idx_audit_logs_created on public.audit_logs (created_at desc);
create index if not exists idx_audit_logs_user on public.audit_logs (user_id);

-- ============================================================
-- SECURITY HELPER FUNCTIONS (security definer, fully qualified)
-- ============================================================

create or replace function public.current_profile()
returns public.profiles
language sql stable security definer set search_path = ''
as $$
  select p.* from public.profiles p where p.id = auth.uid();
$$;

create or replace function public.is_owner()
returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (
    select 1
    from public.profiles p
    join public.roles r on r.id = p.role_id
    where p.id = auth.uid()
      and r.code = 'owner'
      and p.status = 'active'
  );
$$;

-- Factory-level authorization. Enforced in the database, not the UI.
create or replace function public.can_access_factory(p_factory_id uuid)
returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (
    select 1
    from public.profiles p
    join public.roles r on r.id = p.role_id
    where p.id = auth.uid()
      and r.code = 'owner'
      and p.status = 'active'
  )
  or exists (
    select 1
    from public.profiles p
    where p.id = auth.uid()
      and p.status = 'active'
      and p.factory_id = p_factory_id
  )
  or exists (
    select 1
    from public.user_factory_access a
    join public.profiles p on p.id = a.user_id and p.status = 'active'
    where a.user_id = auth.uid()
      and a.factory_id = p_factory_id
  );
$$;

create or replace function public.has_permission(p_code text)
returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (
    select 1
    from public.profiles p
    join public.role_permissions rp on rp.role_id = p.role_id
    join public.permissions perm on perm.id = rp.permission_id
    where p.id = auth.uid()
      and p.status = 'active'
      and perm.code = p_code
  );
$$;

-- ---------- Function grants ----------
revoke execute on function public.current_profile() from public, anon;
revoke execute on function public.is_owner() from public, anon;
revoke execute on function public.can_access_factory(uuid) from public, anon;
revoke execute on function public.has_permission(text) from public, anon;
grant execute on function public.current_profile() to authenticated;
grant execute on function public.is_owner() to authenticated;
grant execute on function public.can_access_factory(uuid) to authenticated;
grant execute on function public.has_permission(text) to authenticated;

-- ============================================================
-- TRIGGERS
-- ============================================================

-- Auto-create an application profile for every new auth user.
-- New users start inactive with no role; the Owner activates them.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.profiles (id, email, full_name)
  values (
    new.id,
    new.email,
    coalesce(new.raw_user_meta_data ->> 'full_name', split_part(coalesce(new.email, ''), '@', 1))
  );
  insert into public.audit_logs (user_id, user_email, action, module, new_value)
  values (new.id, new.email, 'signup', 'auth', jsonb_build_object('email', new.email));
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- updated_at maintenance
create or replace function public.touch_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

drop trigger if exists touch_companies on public.companies;
create trigger touch_companies before update on public.companies
  for each row execute function public.touch_updated_at();
drop trigger if exists touch_factories on public.factories;
create trigger touch_factories before update on public.factories
  for each row execute function public.touch_updated_at();
drop trigger if exists touch_warehouses on public.warehouses;
create trigger touch_warehouses before update on public.warehouses
  for each row execute function public.touch_updated_at();
drop trigger if exists touch_profiles on public.profiles;
create trigger touch_profiles before update on public.profiles
  for each row execute function public.touch_updated_at();

-- Guard: only the Owner may change privilege columns on a profile.
create or replace function public.guard_profile_privileges()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not coalesce(public.is_owner(), false) then
    if new.role_id is distinct from old.role_id
       or new.factory_id is distinct from old.factory_id
       or new.status is distinct from old.status
       or new.email is distinct from old.email then
      raise exception 'Only the Owner can change role, factory assignment, or account status';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists guard_profiles on public.profiles;
create trigger guard_profiles before update on public.profiles
  for each row execute function public.guard_profile_privileges();

-- ============================================================
-- ROW LEVEL SECURITY
-- ============================================================

alter table public.companies enable row level security;
alter table public.factories enable row level security;
alter table public.warehouses enable row level security;
alter table public.warehouse_locations enable row level security;
alter table public.roles enable row level security;
alter table public.permissions enable row level security;
alter table public.role_permissions enable row level security;
alter table public.profiles enable row level security;
alter table public.user_factory_access enable row level security;
alter table public.audit_logs enable row level security;

-- companies
create policy companies_select_authenticated on public.companies
  for select to authenticated using (true);
create policy companies_owner_update on public.companies
  for update to authenticated using (public.is_owner()) with check (public.is_owner());

-- factories: factory-level restriction enforced here
create policy factories_select_accessible on public.factories
  for select to authenticated using (public.can_access_factory(id));
create policy factories_owner_insert on public.factories
  for insert to authenticated with check (public.is_owner());
create policy factories_owner_update on public.factories
  for update to authenticated using (public.is_owner()) with check (public.is_owner());
create policy factories_owner_delete on public.factories
  for delete to authenticated using (public.is_owner());

-- warehouses
create policy warehouses_select_accessible on public.warehouses
  for select to authenticated using (public.can_access_factory(factory_id));
create policy warehouses_owner_write on public.warehouses
  for all to authenticated using (public.is_owner()) with check (public.is_owner());

-- warehouse locations
create policy wlocations_select_accessible on public.warehouse_locations
  for select to authenticated using (
    exists (
      select 1 from public.warehouses w
      where w.id = warehouse_id and public.can_access_factory(w.factory_id)
    )
  );
create policy wlocations_owner_write on public.warehouse_locations
  for all to authenticated using (public.is_owner()) with check (public.is_owner());

-- roles / permissions readable by all authenticated users
create policy roles_select on public.roles
  for select to authenticated using (true);
create policy permissions_select on public.permissions
  for select to authenticated using (true);
create policy role_permissions_select on public.role_permissions
  for select to authenticated using (true);

-- profiles: own profile or Owner
create policy profiles_select_own_or_owner on public.profiles
  for select to authenticated using (id = (select auth.uid()) or public.is_owner());
create policy profiles_update_own_or_owner on public.profiles
  for update to authenticated
  using (id = (select auth.uid()) or public.is_owner())
  with check (id = (select auth.uid()) or public.is_owner());
-- profiles are only created by the signup trigger (server-side); no insert policy.

-- factory access grants
create policy ufa_select_own_or_owner on public.user_factory_access
  for select to authenticated using (user_id = (select auth.uid()) or public.is_owner());
create policy ufa_owner_write on public.user_factory_access
  for all to authenticated using (public.is_owner()) with check (public.is_owner());

-- audit logs: insert own actions; Owner-only read
create policy audit_insert_own on public.audit_logs
  for insert to authenticated with check (user_id = (select auth.uid()));
create policy audit_select_owner on public.audit_logs
  for select to authenticated using (public.is_owner());
