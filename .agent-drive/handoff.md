# Whitelight Bakery - Agent Handoff

- Last updated: 2026-12-17
- Branch: `main`
- Baseline before this work: `fba2be7`
- Main feature commit: `021ba7fbb8a2bf63ec07bffac9f00c8bd489709c`
- Security hardening commit: `23234c8d3ab45c89493d31067f72513d24e8c122`
- Phase 24 feature commit: `318b77d87d7f096a1215fcd40c77a03fd309877a`
- Phase 24 follow-up fix commit (Compose typing): `858cb4356f6c6ff9ad1a7659b972d5495673058f`
- Phase 25 feature commit: `360b5e1ec7c4de75038f61f07f412b1d9ecafc00`
- Handoff commit: the commit that updates this file; use `git log -1 --format=%H -- .agent-drive/handoff.md`

## Completed in the feature commit

1. **Separate store vs production raw-material balances (Android + Windows Desktop)**
   - New store -> production issue flow: Owner/Store Keeper initiates; Production Supervisor/Owner approves.
   - Pending issues do not reserve or deduct store stock. Approval deducts the store warehouse balance and credits the production balance.
   - Production batches now check and deduct only `production_material_balances`, with an append-only `production_material_ledger`.
   - Production Supervisors cannot read `inventory_balances` or `stock_ledger`; RLS and the stock helper RPCs return no store stock to them.
   - `factory_snapshots` zeroes stock value/low-stock counts and `low_stock_alerts` returns no rows for Production Supervisors.
   - Store Keeper and Production Supervisor share one receipt view: serial number, item, whole physical quantity, factory, date, issuer and approver.
   - `Raw Materials` tab added under Production on Android and Desktop.

2. **Database-generated payment references**
   - Manual reference inputs removed from the Android/Desktop supplier and sales payment forms.
   - `reference_code` added to `supplier_payments` and `sales_payments`, backfilled and unique.
   - Format: `REF-YYYYMM-000001`, generated from `payment_reference_seq`.
   - Owner correction screens show the reference read-only; correction RPCs ignore the legacy `p_reference` argument.

3. **Unique receipt serial registry**
   - `receipt_registry` primary key plus triggers on goods receipts, deliveries and production material issues.
   - Existing goods receipt and delivery numbers backfilled.
   - New `production_issue_seq` and `payment_reference_seq`; existing receipt/payment sequences retained.

4. **Role/navigation cleanup**
   - Production Supervisor no longer manages store stock; store stock stays with Store Keeper, Factory Manager and Owner.
   - Quick actions added for Owner, Store Keeper and Production Supervisor.

## Completed in Phase 24 (`318b77d` + `858cb43`)

1. **Store `Issue / stock out` linked to Production Supervisor approval and shared receipt**
   - Posting a raw-material `Issue / stock out` from Stock/Ledger now auto-creates a `pending_approval` production material issue with the same shared `PR-ISS-YYYYMM-NNNNNN` serial receipt visible to both Store Keeper and Production Supervisor.
   - The stock movement is recorded against that issue, store stock is deducted immediately, and the issue is marked `stock_deducted=true`.
   - Approving it only credits the exact whole-unit received quantity to `production_material_balances` (no double deduction); rejecting it restores the same quantity and cost to the store warehouse.
   - The existing Production -> Raw Materials issue form keeps its previous behavior (`stock_deducted=false`, store stock deducted on approval) and produces the same shared receipt.
   - Raw-material issues are restricted to Owner/Store Keeper, whole physical units only, validated in both Android and Desktop clients and in the database.
   - No Store Keeper dashboard buttons or layout clutter were added; only the Transfers overview card visibility is conditional.

2. **Transfers restricted to Owner and Store Keeper**
   - New `can_manage_transfers()` guard plus updated `create_inter_factory_transfer` RPC and transfer insert RLS limit Transfers creation to Owner/Store Keeper unless the stock module is explicitly granted to that user.
   - Production Supervisor and Factory Manager no longer get Transfers in Android bottom navigation, drawer and Factory Manager quick actions by default; Transfers data loads only when the transfer gate allows it; `TransfersScreen` has a matching route guard.
   - Production Supervisor still has no Stock/Ledger access or store warehouse balance reads (RLS and client role gates). Desktop remains Owner-only and its role flags were aligned.

3. **Approved staff sign-in fixed**
   - `approve_user_account` now atomically updates all profile approval/active/role/factory/removal flags, clears the `'all'` restriction from removal, repairs a missing profile if needed, and confirms the GoTrue email and clears `banned_until` on `auth.users`.
   - Migration 024 also recreates the registration email-confirmation trigger, backfills existing unconfirmed accounts, clears bans on already-approved profiles, and adds a `profiles` trigger that confirms/unbans the auth account whenever a profile becomes approved/active/non-removed.
   - Approved staff can sign in immediately; no more stuck "Waiting for Owner Approval" state.

## Completed in Phase 25 (`360b5e1`)

1. **Save payment RPC signature mismatch fixed (Android + Windows Desktop)**
   - Migration `025_fix_payment_rpc_signature.sql` recreates `public.record_supplier_payment` and `public.record_sales_payment` with `p_reference text default null` and `p_notes text default null` so PostgREST resolves the clients' named calls when optional arguments are omitted.
   - `p_reference` remains ignored and the insert passes `reference = null`, so the existing trigger always generates `REF-YYYYMM-000001`.
   - Both functions keep `security definer`, empty `search_path`, `authenticated`-only execute grants, `public`/`anon` revokes, and end with `notify pgrst, 'reload schema';`.
   - The shared `BakeryRepository` is used by both Android and Desktop; no client payload change was needed. There is no `record_customer_payment` RPC (sales payments use `record_sales_payment`) and no payment RPC accepts `p_purchase_order_id`.

2. **Production Supervisor nav/dashboard cleanup (Android + Windows Desktop)**
   - Shared `canUseStockTools(role)` no longer includes `PRODUCTION_SUPERVISOR`; added shared `canUseTransfers(role)` for Owner/Store Keeper. Both Android and Desktop state use these helpers.
   - Android navigation hides `Transfers`, `Stock` and `Ledger` for Production Supervisors by default; `Factories` is shown for them only when multiple factories are visible. The Home Transfers card and `TransfersScreen` guard use the module-aware helper, and warehouse balances/ledger/transfers are not loaded for Production Supervisors unless the stock module is accessible.
   - Desktop sidebar and dashboard quick entries are role/module-aware through `canAccessDestination()`; a Production Supervisor default view is Overview (Home), Factories only if multi-factory, Production and Reports, never Transfers or warehouse Stock/Ledger. `OwnerAccessGate` remains Owner-only.
   - An explicit per-user non-blocked `stock` module override still surfaces Stock/Ledger/Transfers visibility; blocked modules always win. `README.md` updated for migration 025 and role behavior.

## Database migrations to run in Supabase (Run without RLS)

Run in order in the Supabase SQL Editor with **"Run without RLS"**:

- `supabase/migrations/023_phase23_store_production_stock_payment_refs_and_receipt_serials.sql` (if not already applied)
- `supabase/migrations/024_phase24_store_issue_linkage_transfers_and_account_approval.sql` (if not already applied)
- `supabase/migrations/025_fix_payment_rpc_signature.sql` **apply now, after 024**

All are additive/idempotent and end with `notify pgrst, 'reload schema';`. Do not remove or rewrite migrations `001`-`024`; `025` is additive.

> Apply `023` before signing in with the phase 23 clients (payment lists select `reference_code`), apply `024` before using phase 24 features, and apply `025` before using Save payment with these phase 25 builds.

## Verification

- GitHub Actions jobs: `Android debug APK` and `Windows desktop EXE` on push to `main`.
- Phase 25 CI run `50033908535` on `360b5e1ec7c4de75038f61f07f412b1d9ecafc00`: **both `Android debug APK` and `Windows desktop EXE` passed**.
- Final Phase 24 CI run `49875466003` on `858cb4356f6c6ff9ad1a7659b972d5495673058f`: both `Android debug APK` and `Windows desktop EXE` passed.
- Both jobs must pass before this handoff is considered complete.

## Next role

**Sales Manager is next.** Build the Sales Manager role and features on top of Phase 25 (`360b5e1`) after applying migrations `024` and `025`.

## Constraints preserved

- Whole physical units only in the issue UI (bags, Gallons, litre, pcs); no decimal/kg entry, `Quantity × Unit price = Total`, and `50kg`/`100kg` labels remain intact.
- Payment references stay auto-generated as `REF-YYYYMM-000001`, receipt serials stay unique, and the shared Store Keeper/Production Supervisor receipt shows serial, item, whole quantity, factory, date, issuer and approver.
- Prior supplier card two-column layout, single-scroll/header/IME fixes, in-place reconciliation, grant expiry/revocation and per-user module restrictions remain intact.
- Transfers can still be explicitly overridden for a user only through the Owner's per-user module restrictions; blocked modules always win.
- Desktop remains owner-only.
