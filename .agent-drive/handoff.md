# Whitelight Bakery - Agent Handoff

- Last updated: 2026-12-16
- Branch: `main`
- Baseline before this work: `fba2be7`
- Main feature commit: `021ba7fbb8a2bf63ec07bffac9f00c8bd489709c`
- Security hardening commit: `23234c8d3ab45c89493d31067f72513d24e8c122`
- Handoff commit: the commit that adds this file; use `git log -1 --format=%H -- .agent-drive/handoff.md`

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

## Database migration to run in Supabase (after `022`)

Run this single migration in the Supabase SQL Editor with **"Run without RLS"**:

- `supabase/migrations/023_phase23_store_production_stock_payment_refs_and_receipt_serials.sql`

`023` is additive/idempotent and ends with `notify pgrst, 'reload schema';`. Do not remove or rewrite migrations `001`-`022`.

> Apply `023` before signing in with the new client builds: payment lists now select `reference_code`.

## Verification

- GitHub Actions jobs: `Android debug APK` and `Windows desktop EXE` on push to `main`.
- Both jobs must pass before this handoff is considered complete.

## Next role

**Sales Manager is next.** Build the Sales Manager role and features on top of this handoff.

## Constraints preserved

- Whole physical units only in the issue UI (bags, Gallons, litre, pcs); no decimal/kg entry.
- Prior supplier card two-column layout, single-scroll/header/IME fixes, in-place reconciliation, grant expiry/revocation and per-user module restrictions remain intact.
- Desktop remains owner-only.
