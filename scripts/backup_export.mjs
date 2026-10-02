// Chapter 10 Stage 1 — logical database backup via PostgREST (read-only).
// Exports every table exposed by the REST API using an authenticated Owner JWT
// so RLS grants full company-wide visibility. Writes one JSON file + manifest.
// Usage: SB_TOKEN=<access_token> node scripts/backup_export.mjs
import { writeFileSync, mkdirSync } from 'node:fs';
import { join } from 'node:path';

const BASE = 'https://supabase-api-prod.verdent.ai/p/p70b7d7f015d51d56ed12/rest/v1';
const ANON = 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJhdWQiOiJhdXRoZW50aWNhdGVkIiwiZXhwIjoyMTA2MjM3Mjk2LCJpYXQiOjE3OTA2MTgwOTYsImlzcyI6InN1cGFiYXNlIiwicHJvamVjdF9yZWYiOiJwNzBiN2Q3ZjAxNWQ1MWQ1NmVkMTIiLCJyb2xlIjoiYW5vbiJ9.v44OdX9ssTuA3CWrc8XiEJEBjKR05qNBGCQDTpGpYkI';
const TOKEN = process.env.SB_TOKEN;
if (!TOKEN) {
  console.error('SB_TOKEN not set');
  process.exit(1);
}
const H = { apikey: ANON, Authorization: `Bearer ${TOKEN}` };

// The REST root (OpenAPI spec) is blocked by the BaaS proxy, so the table list
// is derived from the sql/ migrations and probed per table.
const TABLES = [
  'accounting_mappings', 'attendance', 'audit_logs', 'batch_consumptions', 'chart_of_accounts',
  'companies', 'customer_factories', 'customer_payments', 'customers', 'deliveries', 'departments',
  'distributor_awards', 'employee_performance', 'employees', 'expense_categories', 'expense_payments',
  'expenses', 'factories', 'financial_periods', 'goods_receipt_lines', 'goods_receipts',
  'inventory_balances', 'inventory_lots', 'inventory_movements', 'items', 'journal_entries',
  'journal_entry_lines', 'leave_records', 'payroll_records', 'payroll_runs', 'permissions',
  'product_categories', 'production_batches', 'production_plans', 'production_quality_checks',
  'production_waste', 'profiles', 'purchase_order_items', 'purchase_orders', 'purchase_returns',
  'recipe_ingredients', 'recipe_versions', 'recipes', 'role_permissions', 'roles',
  'sale_fulfillment_lines', 'sale_fulfillments', 'sale_lines', 'sales_orders', 'sales_returns',
  'supplier_invoices', 'supplier_payments', 'suppliers', 'units_of_measure', 'user_factory_access',
  'warehouse_locations', 'warehouses',
];

const stamp = new Date().toISOString().replace(/[:.]/g, '-');
mkdirSync('backups', { recursive: true });
const backup = { generated_at: new Date().toISOString(), project_ref: 'p70b7d7f015d51d56ed12', tables: {} };
const manifest = { generated_at: backup.generated_at, project_ref: backup.project_ref, tables: {} };

for (const t of TABLES) {
  const rows = [];
  let offset = 0;
  const lim = 1000;
  let total = null;
  try {
    while (true) {
      const r = await fetch(`${BASE}/${t}?select=*`, {
        headers: { ...H, Range: `${offset}-${offset + lim - 1}`, Prefer: 'count=exact' },
      });
      if (!r.ok) {
        if (r.status === 404) throw Object.assign(new Error('not exposed via REST'), { skipped: true });
        throw new Error(`HTTP ${r.status}`);
      }
      const batch = await r.json();
      rows.push(...batch);
      const cr = r.headers.get('content-range');
      if (cr && cr.includes('/')) total = Number(cr.split('/')[1]);
      if (batch.length < lim || (total !== null && rows.length >= total)) break;
      offset += lim;
    }
    backup.tables[t] = rows;
    manifest.tables[t] = { rows: rows.length };
    console.log(`${t}: ${rows.length}`);
  } catch (e) {
    manifest.tables[t] = e.skipped ? { skipped: true } : { error: String(e.message) };
    console.log(`${t}: ${e.skipped ? 'SKIPPED (not exposed)' : `ERROR ${e.message}`}`);
  }
}

const backupFile = join('backups', `whitelight-data-backup-${stamp}.json`);
const manifestFile = join('backups', `whitelight-backup-manifest-${stamp}.json`);
writeFileSync(backupFile, JSON.stringify(backup));
writeFileSync(manifestFile, JSON.stringify(manifest, null, 2));
console.log(`WROTE ${backupFile}`);
console.log(`WROTE ${manifestFile}`);
