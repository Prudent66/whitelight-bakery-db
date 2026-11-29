# Whitelight Bakery — Android + desktop foundation (Phase 0 & Phase 1)

Native Kotlin apps for bakery staff: an Android app for all six roles and an
owner-only Compose Desktop dashboard packaged for Windows. This replaces the
previous React/Vite web app; the old files remain recoverable from git history
(the deletions are currently unstaged and uncommitted).

## Stack

- Kotlin 2.0.20, Android Gradle Plugin 8.6.1, Gradle 8.7 via wrapper, JDK 17
- Jetpack Compose + Material 3 (`minSdk 23`, `targetSdk 34`, `compileSdk 34`)
- Compose Multiplatform Desktop 1.7.0 (JVM); Windows `.exe` via `TargetFormat.Exe`
- Supabase Postgres; configuration injected as `BuildConfig` fields from the environment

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

Desktop role is supplied for now via `WHITELIGHT_ROLE=owner` (environment) or
`-Dwhitelight.role=owner` (JVM argument); with no role set, desktop access is
denied. The Supabase desktop client will replace this in a later phase.

Apply the database foundation with the Supabase CLI or SQL editor:

```sh
supabase link --project-ref <your-project-ref>
supabase db push            # applies supabase/migrations/001_phase1_core_auth_rls.sql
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
| `app/src/main/java/com/whitelight/bakery/MainActivity.kt` | Minimal Compose entry screen |
| `app/src/main/java/com/whitelight/bakery/AndroidAccessPolicy.kt` | All six roles allowed on Android |
| `app/src/main/java/com/whitelight/bakery/theme/` | Blue/white palette and Material 3 theme |
| `app/src/main/java/com/whitelight/bakery/model/` | `Factory`, `Warehouse`, `UserProfile`, `UserRole`, `AuditLog` |
| `desktopApp/build.gradle.kts` | JVM + Compose Desktop module, Windows `.exe` packaging |
| `desktopApp/src/main/kotlin/com/whitelight/bakery/desktop/` | `Main`, owner gate, dashboard, desktop theme |
| `supabase/migrations/001_phase1_core_auth_rls.sql` | Tables, seeds, helpers, strict RLS |

## Roles and platform access

`owner`, `factory_manager`, `production_supervisor`, `store_keeper`,
`sales_delivery_officer`, `accounts_payroll_officer` (the `public.user_role` enum and
the Kotlin `UserRole` enum are kept in sync).

| Role | Android app | Desktop dashboard |
| --- | --- | --- |
| `owner` | allowed | allowed |
| `factory_manager` | allowed | blocked — message directs to Android app |
| `production_supervisor` | allowed | blocked — message directs to Android app |
| `store_keeper` | allowed | blocked — message directs to Android app |
| `sales_delivery_officer` | allowed | blocked — message directs to Android app |
| `accounts_payroll_officer` | allowed | blocked — message directs to Android app |

The desktop gate is `OwnerAccessGate` in `desktopApp`; an unknown/unset role is
also blocked. The Android app has no equivalent restriction.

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

## Phase 1 guarantees

- `owner` can access all seven factories; every other role is restricted through
  `public.can_access_factory(factory_id)` to its assigned `factory_id`.
- `anon` has no grants on the four core tables.
- `audit_logs` is append-only (select + insert policies only).
- Helper functions are `SECURITY DEFINER` with `set search_path = ''` and fully
  qualified names.

## Not in this foundation (later phases)

Sign-in UI, Supabase Kotlin client, navigation, stock ledger / weighted-average
costing, purchasing, sales, production, finance, accounting, operations, tests.

No commit or push has been made.
