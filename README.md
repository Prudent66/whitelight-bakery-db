# Whitelight Bakery — Android + Owner Desktop (Phase 1, simplified Phase 2 & Phase 3)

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

Apply both migrations with the Supabase CLI or SQL editor:

```sh
supabase link --project-ref <your-project-ref>
supabase db push   # 001 + 002 + 003_phase3_items_stock_transfers.sql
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
| `app/src/main/java/com/whitelight/bakery/ui/` | Sign-in, factory switcher, Staff / Attendance / Payroll, Stock / Ledger / Transfers screens |
| `app/src/main/java/com/whitelight/bakery/state/` | Android UI state + coroutine actions |
| `app/src/main/java/com/whitelight/bakery/AndroidAccessPolicy.kt` | All six roles allowed on Android |
| `app/src/main/java/com/whitelight/bakery/theme/` | Blue/white palette and Material 3 theme |
| `app/src/main/java/com/whitelight/bakery/model/` | Phase 1 model classes (`Factory`, `Warehouse`, `UserProfile`, `UserRole`, `AuditLog`) |
| `shared/src/main/kotlin/com/whitelight/bakery/shared/` | Models, Supabase Auth/REST repository, role policy |
| `desktopApp/build.gradle.kts` | JVM + Compose Desktop module, Windows `.exe` packaging |
| `desktopApp/src/main/kotlin/com/whitelight/bakery/desktop/` | Sign-in, owner gate, overview dashboard, Stock / Ledger / Transfers tabs, desktop theme |
| `supabase/migrations/001_phase1_core_auth_rls.sql` | Factories, warehouses, profiles, audit logs, strict RLS, frozen seeds |
| `supabase/migrations/002_phase2_staff_attendance_payroll.sql` | Staff, attendance, payroll tables, guards and scoped RLS |
| `supabase/migrations/003_phase3_items_stock_transfers.sql` | Items, weighted-average balances, append-only ledger, owner-only transfer RPCs |

## Roles and platform access

`owner`, `factory_manager`, `production_supervisor`, `store_keeper`,
`sales_delivery_officer`, `accounts_payroll_officer` (the `public.user_role` enum and
the Kotlin `UserRole` enum are kept in sync).

| Role | Android app | Staff / Attendance / Payroll | Stock / Ledger / Transfers | Desktop dashboard |
| --- | --- | --- | --- | --- |
| `owner` | allowed (all tabs) | yes; "All Factories" switcher | yes; approves/dispatch/receives transfers | allowed (all tabs) |
| `factory_manager` | allowed | yes; own factory only | yes; raises transfer requests | blocked — use Android app |
| `production_supervisor` | allowed | no | yes; raises transfer requests | blocked — use Android app |
| `store_keeper` | allowed | no | yes; raises transfer requests | blocked — use Android app |
| `sales_delivery_officer` | allowed | no | no | blocked — use Android app |
| `accounts_payroll_officer` | allowed | yes; own factory only | no | blocked — use Android app |

The desktop gate is `OwnerAccessGate` in `desktopApp`; a non-owner or failed
sign-in is blocked. Android remains open to all six roles.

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

## Phase 1 / Phase 2 / Phase 3 guarantees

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
- Helper functions are `SECURITY DEFINER` with `set search_path = ''` and fully
  qualified names.
- Supabase Auth sign-in/out uses the anon key only; user JWTs drive RLS. No
  `service_role` key exists in source or configuration.

## Not included yet (later phases)

Purchasing, sales, production runs, finance, accounting, operations, automated
tests. Build verification is pending: the Gradle wrapper distribution and Android
SDK are not available in this environment.
