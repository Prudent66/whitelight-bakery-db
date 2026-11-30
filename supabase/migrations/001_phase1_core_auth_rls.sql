-- Phase 1 foundation: factories, warehouses, profiles, audit logs + strict RLS.
-- Apply with the Supabase CLI (`supabase db push`) or in the Supabase SQL editor.
--
-- Access model:
--   * owner                 -> full access to all 7 factories
--   * every other role      -> only rows whose factory_id matches their profile's factory_id
--   * unauthenticated (anon) -> no access at all
-- New users are created with role 'store_keeper' and a NULL factory_id, so they see
-- nothing until an owner assigns them to one of the frozen factories below.

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------------
-- Role enum
-- ---------------------------------------------------------------------------
do $$
begin
    if not exists (
        select 1
        from pg_type
        where typname = 'user_role' and typnamespace = 'public'::regnamespace
    ) then
        create type public.user_role as enum (
            'owner',
            'factory_manager',
            'production_supervisor',
            'store_keeper',
            'sales_delivery_officer',
            'accounts_payroll_officer'
        );
    end if;
end
$$;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------
create table if not exists public.factories (
    id         uuid primary key default gen_random_uuid(),
    code       text not null unique,
    name       text not null,
    is_active  boolean not null default true,
    created_at timestamptz not null default now()
);

create table if not exists public.warehouses (
    id         uuid primary key default gen_random_uuid(),
    factory_id uuid not null references public.factories (id) on delete restrict,
    code       text not null unique,
    name       text not null,
    is_main    boolean not null default false,
    created_at timestamptz not null default now()
);

create table if not exists public.profiles (
    id         uuid primary key references auth.users (id) on delete cascade,
    full_name  text,
    role       public.user_role not null default 'store_keeper',
    factory_id uuid references public.factories (id) on delete restrict,
    is_active  boolean not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.audit_logs (
    id          bigint generated always as identity primary key,
    actor_id    uuid references auth.users (id) on delete set null,
    action      text not null,
    entity_type text not null,
    entity_id   text,
    factory_id  uuid references public.factories (id) on delete restrict,
    details     jsonb not null default '{}'::jsonb,
    created_at  timestamptz not null default now()
);

create index if not exists warehouses_factory_id_idx on public.warehouses (factory_id);
create index if not exists profiles_factory_id_idx on public.profiles (factory_id);
create index if not exists audit_logs_factory_id_idx on public.audit_logs (factory_id);

-- ---------------------------------------------------------------------------
-- Security-definer helpers (search_path pinned to empty; all names qualified)
-- ---------------------------------------------------------------------------
create or replace function public.current_profile()
returns public.profiles
language sql
stable
security definer
set search_path = ''
as $$
    select p.*
    from public.profiles p
    where p.id = auth.uid()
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
    where p.id = auth.uid() and p.is_active
$$;

create or replace function public.is_owner()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.profiles p
        where p.id = auth.uid()
          and p.role = 'owner'
          and p.is_active
    )
$$;

-- The single scope check used by every factory-scoped table and policy.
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
                select 1
                from public.profiles p
                where p.id = auth.uid()
                  and p.is_active
                  and p.factory_id = p_factory_id
            )
        )
$$;

create or replace function public.set_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    new.updated_at := now();
    return new;
end
$$;

drop trigger if exists profiles_set_updated_at on public.profiles;
create trigger profiles_set_updated_at
before update on public.profiles
for each row execute function public.set_updated_at();

-- Give every newly signed-in user a profile; an owner assigns the factory later.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.profiles (id, full_name, role, factory_id, is_active)
    values (
        new.id,
        nullif(new.raw_user_meta_data ->> 'full_name', ''),
        'store_keeper',
        null,
        true
    )
    on conflict (id) do nothing;
    return new;
end
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
after insert on auth.users
for each row execute function public.handle_new_user();

-- ---------------------------------------------------------------------------
-- Row Level Security
-- ---------------------------------------------------------------------------
alter table public.factories  enable row level security;
alter table public.warehouses enable row level security;
alter table public.profiles   enable row level security;
alter table public.audit_logs enable row level security;

-- factories: everyone sees only their own factory; only owner may write.
drop policy if exists "factories_select_scoped" on public.factories;
create policy "factories_select_scoped" on public.factories
for select to authenticated
using (public.can_access_factory(id));

drop policy if exists "factories_owner_write" on public.factories;
create policy "factories_owner_write" on public.factories
for all to authenticated
using (public.is_owner())
with check (public.is_owner());

-- warehouses: same scope as their factory.
drop policy if exists "warehouses_select_scoped" on public.warehouses;
create policy "warehouses_select_scoped" on public.warehouses
for select to authenticated
using (public.can_access_factory(factory_id));

drop policy if exists "warehouses_owner_write" on public.warehouses;
create policy "warehouses_owner_write" on public.warehouses
for all to authenticated
using (public.is_owner())
with check (public.is_owner());

-- profiles: own profile, owner, or same-factory colleagues are readable;
-- only the owner may create/update/deactivate profiles.
drop policy if exists "profiles_select_scoped" on public.profiles;
create policy "profiles_select_scoped" on public.profiles
for select to authenticated
using (
    public.is_owner()
    or id = auth.uid()
    or (
        factory_id is not null
        and factory_id = public.current_factory_id()
    )
);

drop policy if exists "profiles_owner_write" on public.profiles;
create policy "profiles_owner_write" on public.profiles
for all to authenticated
using (public.is_owner())
with check (public.is_owner());

-- audit_logs: append-only; readable within scope, insertable by the actor.
drop policy if exists "audit_logs_select_scoped" on public.audit_logs;
create policy "audit_logs_select_scoped" on public.audit_logs
for select to authenticated
using (
    public.is_owner()
    or (
        factory_id is not null
        and public.can_access_factory(factory_id)
    )
);

drop policy if exists "audit_logs_insert_own" on public.audit_logs;
create policy "audit_logs_insert_own" on public.audit_logs
for insert to authenticated
with check (
    actor_id = auth.uid()
    and (
        public.is_owner()
        or (
            factory_id is not null
            and public.can_access_factory(factory_id)
        )
    )
);
-- Deliberately no update/delete policy: audit entries cannot be edited.

-- Explicit grants; RLS above still applies to authenticated users.
grant usage on schema public to authenticated;
grant select, insert, update, delete on public.factories, public.warehouses, public.profiles to authenticated;
grant select, insert on public.audit_logs to authenticated;
grant usage, select on all sequences in schema public to authenticated;
revoke all on public.factories, public.warehouses, public.profiles, public.audit_logs from anon;

-- ---------------------------------------------------------------------------
-- Frozen factory/warehouse seeds (idempotent)
-- ---------------------------------------------------------------------------
insert into public.factories (id, code, name, is_active)
values
    ('00000000-0000-4000-8000-000000000001', 'GMB1', 'Gombe Factory 1',  true),
    ('00000000-0000-4000-8000-000000000002', 'GMB2', 'Gombe Factory 2',  true),
    ('00000000-0000-4000-8000-000000000003', 'KNO1', 'Kano Factory',     true),
    ('00000000-0000-4000-8000-000000000004', 'YLA1', 'Yola Factory',     true),
    ('00000000-0000-4000-8000-000000000005', 'ABJ1', 'Abuja Factory 1',  true),
    ('00000000-0000-4000-8000-000000000006', 'ABJ2', 'Abuja Factory 2',  true),
    ('00000000-0000-4000-8000-000000000007', 'MDG1', 'Maiduguri Factory', true)
on conflict (code) do update
set name = excluded.name, is_active = true;

insert into public.warehouses (id, factory_id, code, name, is_main)
values
    ('10000000-0000-4000-8000-000000000001', '00000000-0000-4000-8000-000000000001', 'WH-GMB1-01', 'Main Warehouse', true),
    ('10000000-0000-4000-8000-000000000002', '00000000-0000-4000-8000-000000000002', 'WH-GMB2-01', 'Main Warehouse', true),
    ('10000000-0000-4000-8000-000000000003', '00000000-0000-4000-8000-000000000003', 'WH-KNO1-01', 'Main Warehouse', true),
    ('10000000-0000-4000-8000-000000000004', '00000000-0000-4000-8000-000000000004', 'WH-YLA1-01', 'Main Warehouse', true),
    ('10000000-0000-4000-8000-000000000005', '00000000-0000-4000-8000-000000000005', 'WH-ABJ1-01', 'Main Warehouse', true),
    ('10000000-0000-4000-8000-000000000006', '00000000-0000-4000-8000-000000000006', 'WH-ABJ2-01', 'Main Warehouse', true),
    ('10000000-0000-4000-8000-000000000007', '00000000-0000-4000-8000-000000000007', 'WH-MDG1-01', 'Main Warehouse', true)
on conflict (code) do update
set factory_id = excluded.factory_id, name = excluded.name, is_main = true;

-- ---------------------------------------------------------------------------
-- Bootstrap (run manually in the SQL editor after the first owner signs in):
-- update public.profiles
-- set role = 'owner', factory_id = null
-- where id = (select id from auth.users where email = 'whitelightbakerynigeria@gmail.com');
--
-- Then assign each non-owner to exactly one factory, e.g.:
-- update public.profiles set factory_id = '00000000-0000-4000-8000-000000000001'
-- where id = (select id from auth.users where email = 'manager.gmb1@whitelightbakery.example');
-- ---------------------------------------------------------------------------
