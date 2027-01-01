# Whitelight Bakery — Android + Owner Desktop (Phase 1, simplified Phases 2–9)

Native Kotlin apps for bakery staff: an Android app for all six roles and an
owner-only Compose Desktop dashboard packaged for Windows. This replaces the
previous React/Vite web app; the old files remain recoverable from git history.

## Stack

- Kotlin 2.0.20, Android Gradle Plugin 8.6.1, Gradle 8.7 via wrapper, JDK 17
- Jetpack Compose + Material 3 (`minSdk 23`, `targetSdk 34`, `compileSdk 34`)
- Compose Multiplatform Desktop 1.7.0 (JVM); Windows `.exe` via `TargetFormat.Exe`
- Shared pure-Kotlin data layer (Ktor 2.3.x + kotlinx.serialization) used by both apps
- Supabase Postgres; configuration injected as `BuildConfig` (Android) / env (Desktop), never hardcoded

## Prerequisites

- JDK 17 (`java -version`)
- Android SDK Platform 34 + Build Tools, with `ANDROID_HOME` / `ANDROID_SDK_ROOT`
  set or `sdk.dir` in a local `local.properties`
- Network access on first build so the wrapper can download Gradle and dependencies

## Environment on the machine where this was scaffolded

- `java`/`javac` 17: **present**
- `gradle -v`: **not found** (a Gradle 8.7 wrapper is included instead)
- `ANDROID_HOME` / `ANDROID_SDK_ROOT`: **unset**; no SDK, `sdkmanager`, or `kotlinc` found
- `adb`: present; `curl`, `wget`, `unzip`, `node`, `npm`, `python3`, `git`: present

No compilation was attempted because the Android SDK is not installed here.

## Setup

```sh
export SUPABASE_URL='https://your-project-ref.supabase.co'
export SUPABASE_ANON_KEY='your-publishable-anon-key'
./gradlew :androidApp:assembleDebug
./gradlew :desktopApp:packageExe        # Windows installer in desktopApp/build/compose/binaries
```

Use `.env.example` as the reference for the two variables. Never put a
`service_role` key in the app or in source control.

Both apps now sign in through Supabase Auth. On Android the URL and anon key come
from `BuildConfig` at build time; on Desktop they are read at runtime from
`SUPABASE_URL` / `SUPABASE_ANON_KEY` (or JVM properties `whitelight.supabaseUrl` /
`whitelight.supabaseAnonKey`). The desktop dashboard accepts only a signed-in
`owner`; any other role is blocked with a message pointing to the Android app.

Apply all migrations with the Supabase CLI or SQL editor:

```sh
supabase link --project-ref <your-project-ref>
supabase db push   # 001 ... 026 (run 026 after 025)
```

After the first owner signs in, promote that account (see the bootstrap comment at
the end of the migration) and assign every other user to exactly one factory.

## Project layout

| Path | Purpose |
| --- | --- |
| `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties` | Gradle/plugin configuration |
| `gradle/wrapper/`, `gradlew`, `gradlew.bat` | Pinned Gradle 8.7 wrapper |
| `app/` (Gradle project `:androidApp`) | Existing Android app source, unchanged location |
| `app/build.gradle.kts` | Android app config, Compose dependencies, env injection |
| `app/src/main/AndroidManifest.xml` | Manifest, INTERNET permission, launcher activity |
| `app/src/main/java/com/whitelight/bakery/MainActivity.kt` | Android entry point |
| `app/src/main/java/com/whitelight/bakery/ui/` | Sign-in, awaiting-approval and removed gates, factory switcher, module-gated Staff / Attendance / Payroll, Stock / Ledger / Transfers, Purchasing, Production, Sales, Reports and owner Users / Compliance screens |
| `app/src/main/java/com/whitelight/bakery/state/` | Android UI state + coroutine actions |
| `app/src/main/java/com/whitelight/bakery/AndroidAccessPolicy.kt` | All six roles allowed on Android |
| `app/src/main/java/com/whitelight/bakery/theme/` | Blue/white palette and Material 3 theme |
| `app/src/main/java/com/whitelight/bakery/model/` | Phase 1 model classes (`Factory`, `Warehouse`, `UserProfile`, `UserRole`, `AuditLog`) |
| `shared/src/main/kotlin/com/whitelight/bakery/shared/` | Models, Supabase Auth/REST repository, role policy |
| `desktopApp/build.gradle.kts` | JVM + Compose Desktop module, Windows `.exe` packaging |
| `desktopApp/src/main/kotlin/com/whitelight/bakery/desktop/` | Sign-in, awaiting-approval and removed gates, owner gate, overview dashboard, Stock / Ledger / Transfers / Purchasing / Production / Sales / Reports / Users / Compliance tabs, blue-white desktop theme |
| `supabase/migrations/001_phase1_core_auth_rls.sql` | Factories, warehouses, profiles, audit logs, strict RLS, frozen seeds |
| `supabase/migrations/002_phase2_staff_attendance_payroll.sql` | Staff, attendance, payroll tables, guards and scoped RLS |
| `supabase/migrations/003_phase3_items_stock_transfers.sql` | Items, weighted-average balances, append-only ledger, owner-only transfer RPCs |
| `supabase/migrations/004_phase4_purchasing.sql` | Suppliers, POs, receipts, payments, atomic receiving and derived balances |
| `supabase/migrations/005_phase5_sales_deliveries.sql` | Customers/distributors, sales orders, payments, atomic deliveries, top-distributor summaries |
| `supabase/migrations/006_phase6_production_recipes.sql` | Recipes with required/optional ingredients, batches, consumption, finished output, waste and derived costs/yields |
| `supabase/migrations/007_phase7_reporting_audit.sql` | Read-only per-factory/company snapshots, capped low-stock alerts and audit trail RPCs |
| `supabase/migrations/008_phase8_owner_account_approval.sql` | Unapproved-by-default profiles, owner-only approval/role RPC, dynamic factory validation, profile listing, audit entries |
| `supabase/migrations/009_phase9_compliance_penalties_restrictions.sql` | SLA/deduction rules, penalty evaluation/waiver/payroll application, module restrictions with RLS enforcement, complete app removal |
| `supabase/migrations/010_phase10_registration_approval_hardening.sql` | Auto-confirms registration emails while keeping profiles pending, backfills existing accounts, and recreates the approval, delivery-dispatch and recipe RPCs with `btrim(text)` instead of the invalid `pg_catalog.trim(text)` |
| `supabase/migrations/014_phase14_user_recovery_and_access.sql` | One-tap restore clears `is_removed` and the `'all'` module block; `manageable_profiles()` exposes removed users; approved role/factory reassignment including all factories; owner-only `set_user_password()` bcrypt RPC; auto-generated recipe code/name |
| `supabase/migrations/023_phase23_store_production_stock_payment_refs_and_receipt_serials.sql` | Separate store vs production raw-material balances with issue/approval receipts, production-only batch consumption, automatic `REF-YYYYMM-000001` payment references and a unique receipt registry |
| `supabase/migrations/024_phase24_store_issue_linkage_transfers_and_account_approval.sql` | Link Stock/Ledger raw-material `Issue / stock out` to a pending Production Supervisor receipt (no double deduction; rejection restores store stock), restrict Transfers creation to owner/store keeper unless the stock module is explicitly granted, and confirm/unban approved accounts atomically so approved staff can sign in immediately |
| `supabase/migrations/025_fix_payment_rpc_signature.sql` | Default the optional `p_reference` / `p_notes` payment RPC arguments so PostgREST resolves `record_supplier_payment` and `record_sales_payment` when the clients omit them, while keeping `p_reference` ignored and `REF-YYYYMM-000001` auto-generated |
| `supabase/migrations/026_prevent_overpayment_and_prod_nav.sql` | Block supplier/sales payments (and owner payment corrections) when Total Paid would exceed Total Balance, and force-hide Stock / Ledger / Transfers from Production Supervisor in module permissions, transfer helpers and transfer RLS |
| `supabase/migrations/027_harden_raw_material_dispatch_permissions.sql` | Harden the store -> production raw-material helpers: only an approved, active, non-removed owner or store keeper assigned to that factory may dispatch, and only an approved, active, non-removed owner or production supervisor assigned to that factory may accept/reject. No stock math or RLS policy changes |
| `supabase/migrations/028_issue_raw_materials_without_production_module_gate.sql` | Remove the `production` module gate from `can_issue_production_materials(uuid)` so an approved, active, non-removed store keeper assigned to that factory (or the owner) can dispatch raw materials from the Stock module. `can_approve_production_materials` is untouched; no stock math or RLS policy changes |
| `supabase/migrations/029_production_to_sales_handoff.sql` | Production Supervisor (assigned factory) / owner -> Sales Manager (`sales_delivery_officer`, assigned factory) / owner finished-output handoff: `production_to_sales_issues` receipts (`SL-ISS-YYYYMM-000001` registered in the receipt registry), `production_to_sales_balances` approved output balance, issue/approve/read RPCs, and strict Sales Manager RLS isolation (no raw-material stock, ledgers, purchasing, payroll/staff, production batches or factory management) |
| `supabase/migrations/031_stock_movement_idempotency.sql` | Idempotent stock postings for client timeouts: optional `client_request_id` (unique where not null) on `stock_ledger` and `production_material_issues`; `apply_stock_movement` and `post_stock_movement` accept `p_client_request_id` and return the existing ledger row instead of posting or deducting twice. Stock math and existing 9-argument call sites are unchanged |

## Roles and platform access

`owner`, `factory_manager`, `production_supervisor`, `store_keeper`,
`sales_delivery_officer`, `accounts_payroll_officer` (the `public.user_role` enum and
the Kotlin `UserRole` enum are kept in sync).

| Role | Android app | Staff / Attendance / Payroll | Stock / Ledger / Transfers | Purchasing | Production | Sales | Reports | Desktop dashboard |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `owner` | allowed (all tabs) | yes; "All Factories" switcher | yes; issues to production and approves/dispatches/receives transfers | yes; full access | yes; full control across all factories | yes; full access + top distributors | company + all factories + audit | allowed (all tabs) |
| `factory_manager` | allowed | yes; own factory only | Stock / Ledger only; no Transfers by default | yes; creates/approves POs | yes; recipes and batches in own factory | yes; confirms orders, dispatches deliveries | own factory summary | blocked — use Android app |
| `production_supervisor` | allowed | no | forced hidden — Stock / Ledger / Transfers are never shown even if a per-user module override exists; uses Production Raw Materials and Finished Goods only | no | yes; approves store raw-material issues into production and runs recipes/batches in own factory | no | own factory stock + production | blocked — use Android app |
| `store_keeper` | allowed | no | yes; issues raw materials to production and creates transfers | yes; creates POs and posts receipts | reads recipes/batches; issues raw materials to production | no | own factory stock + purchasing | blocked — use Android app |
| `sales_delivery_officer` | allowed | no | no | no | no | yes; creates orders, dispatches/completes deliveries, records payments | own factory sales summary | blocked — use Android app |
| `accounts_payroll_officer` | allowed | yes; own factory only | no | yes; records supplier payments | no | yes; records customer payments | own factory payroll + payables/receivables | blocked — use Android app |

The desktop gate is `OwnerAccessGate` in `desktopApp`; a non-owner or failed
sign-in is blocked. Android remains open to all six roles **after owner approval**.
New registrations are unapproved/inactive and see "Awaiting Owner Approval" instead
of operational data on both apps. Registration does not require email confirmation:
Phase 10 auto-confirms the auth email while keeping the profile pending, so the
owner-only Users tab (Android and Desktop) is the single approval gate. Migration
024 confirms/unbans the GoTrue account atomically when a profile is approved, so
approved staff can sign in immediately. Approval assigns one of the six roles and
selects any factory from `public.factories`; owner accounts are never pinned to a
factory.

## Frozen factories and warehouses

| Factory | Factory code | Warehouse |
| --- | --- | --- |
| Gombe Factory 1 | `GMB1` | `WH-GMB1-01` |
| Gombe Factory 2 | `GMB2` | `WH-GMB2-01` |
| Kano Factory | `KNO1` | `WH-KNO1-01` |
| Yola Factory | `YLA1` | `WH-YLA1-01` |
| Abuja Factory 1 | `ABJ1` | `WH-ABJ1-01` |
| Abuja Factory 2 | `ABJ2` | `WH-ABJ2-01` |
| Maiduguri Factory | `MDG1` | `WH-MDG1-01` |

## Phase 1 / Phase 2 / Phase 3 / Phase 4 / Phase 5 / Phase 6 / Phase 7 / Phase 8 / Phase 9 / Phase 10 guarantees

- `owner` can access all seven factories; every other role is restricted through
  `public.can_access_factory(factory_id)` to its assigned `factory_id`.
- `anon` has no grants on the core or Phase 2 tables.
- `audit_logs` and `attendance_records` are append-only (select + insert only;
  attendance also has a trigger rejecting update/delete).
- Payroll runs start as `draft`; only `draft -> approved` is allowed from clients.
  `paid` requires the explicit `public.mark_payroll_paid(uuid)` RPC, which audits
  the transition. No code path auto-marks a run paid.
- Stock balances are per warehouse with weighted-average unit cost; all movements
  post through `post_stock_movement()`, and `stock_ledger` is append-only.
- Inter-factory transfers require a different destination factory and matching
  warehouses; only the owner can approve/dispatch/receive via RPCs. The two
  ledger legs post atomically and a unique ledger index prevents double-posting.
- Goods receipts are posted atomically by `receive_goods()`: each line checks the
  outstanding quantity, creates a `goods_receipts` row and posts a `receipt`
  movement through Phase 3 with the PO unit cost. Over-receiving and duplicate
  postings are rejected by the RPC, table constraints and unique ledger index.
- Purchase orders move `draft → approved → partially_received → received` (or
  `cancelled`) only via RPCs. Goods receipts are immutable and derive stock from
  the ledger, never from a stored total.
- Supplier balances are derived as received value minus recorded payments via
  `supplier_balances()`. No invoice is ever auto-marked paid; only explicit
  `supplier_payments` rows reduce the outstanding balance.
- Sales order creation checks Phase 3 `available_stock()`; delivery scheduling
  checks stock again. Assigning a driver only dispatches — `complete_delivery()`
  issues stock via Phase 3 and marks the delivery delivered atomically, with a
  unique ledger index preventing double-posting.
- Customer balances and `top_distributor_sales()` are derived from delivered value
  minus recorded `sales_payments`; no order or delivery is auto-marked paid, and
  distributor ranking is scoped by RLS.
- Recipes carry a factory `id` from the dynamic `factories` table; no factory code
  or id is hardcoded in Phase 6. Adding factories requires no schema change.
- Required ingredients block batch creation/start when stock is short; optional
  ingredients are marked `skipped` instead of failing. `start_production_batch()`
  issues them via Phase 3 `production_out`; `complete_production_batch()` receives
  good output (`production_in`) and posts waste (`waste`) in one transaction.
- Unique ledger indexes on `production_consumption`, `production_output` and
  `production_waste` references block double-posting; only planned batches can be
  cancelled, so already-consumed materials are never silently reversed.
- `production_batch_summaries()` derives material cost, waste, yield percentage and
  cost per unit from posted sub-ledger rows rather than stored flags.
- All Phase 7 reporting functions are read-only (`STABLE`), `SECURITY DEFINER`
  with `set search_path = ''`, and filter through `public.can_access_factory`.
  `company_snapshot()` additionally requires `public.is_owner()`; no factory code
  or id is hardcoded, so newly added factories appear automatically.
- Low-stock alerts are capped at 100 rows and recent audit entries at 200 rows;
  audit rows are never writable from clients and actor labels come from profiles.
- Android report sections follow the role's existing domain flags, and the audit
  tab is owner-only; the Desktop reports tab is owner-only with company-wide cards
  plus per-factory cards using `#1E3A8A` / `#FFFFFF` / `#DBEAFE` / `#F8FAFC`.
- New profiles default to `is_approved = false` and `is_active = false`;
  `is_owner()`, `current_factory_id()` and `can_access_factory()` all require
  approval, so unapproved users cannot read factory data under RLS. Existing
  active accounts are backfilled as approved by the migration.
- `approve_user_account()` is owner-only, validates the role against the six
  allowed values, requires an active factory from `public.factories` for a
  non-owner role **or accepts no factory to mean all factories**, forces
  `factory_id = null` for owners, and writes an audit entry. It also clears
  `is_removed` and the synthetic `'all'` module block, so re-approving a removed
  account restores access. `manageable_profiles()` is also owner-only; both are
  `SECURITY DEFINER` with a pinned search path and are revoked from `anon`.
- The Users tab (Android and Desktop) has All / Pending / Approved / Removed
  filters. Removed staff stay visible and get a one-tap "Restore / re-approve"
  action that reuses their stored role/factory; approved staff can have their
  role and factory changed in place, including an explicit All factories option.
- A non-owner with `factory_id = null` is treated as all-factories staff by
  `can_access_factory()` and every role helper, so both RLS reads and RPC writes
  work across every factory.
- Password resets use the owner-only `public.set_user_password(uuid, text)` RPC.
  It writes a bcrypt hash directly to `auth.users.encrypted_password` and needs
  the `pgcrypto` extension (created by migration 014); no service-role key,
  Admin API key or Edge Function is required.
- Customer, supplier and recipe forms no longer ask for a code: the clients and
  `create_recipe()` generate one. Recipe names are generated from the output
  product, so the manual Name field is gone.
- Android and Desktop show a dedicated "Awaiting Owner Approval" screen and skip
  all operational loading until approval; factory lists for role assignment are
  read dynamically from `factories`.
- Penalty rules are owner-only per role, module and optional factory (from
  `public.factories`). SLA hours and deduction amounts can be changed at any time
  and every rule change, evaluation, adjustment, waiver and payroll application is
  audited. Penalties only touch `draft` payroll runs; approved/paid runs are never
  modified.
- Module restrictions are enforced in RLS on every operational table and through
  `public.my_module_permissions()`; restricted tabs are hidden and their data is
  not loaded on Android. `remove_user_from_app()` clears approval/active status,
  sets `is_removed`, blocks every module, and audits the removal.
- Removed users see a dedicated "Access Removed" screen on both apps and cannot
  reach any operational screen.
- Helper functions are `SECURITY DEFINER` with `set search_path = ''` and fully
  qualified names.
- Supabase Auth sign-in/out uses the anon key only; user JWTs drive RLS. No
  `service_role` key exists in source or configuration.

## Not included yet (later phases)

Finance, accounting, operations, automated tests. Build
verification is pending: the Gradle wrapper distribution and Android SDK are not
available in this environment.
