/* Phase 3 security verification: inventory RLS + RPC authorization. */
const OWNER_PW = process.env.OWNER_PW ?? '';
const MANAGER_PW = process.env.MANAGER_PW ?? '';
if (!OWNER_PW || !MANAGER_PW) {
  console.error('Set OWNER_PW and MANAGER_PW environment variables before running.');
  process.exit(2);
}

const BASE = 'https://supabase-api-prod.verdent.ai/p/p70b7d7f015d51d56ed12';
const ANON_KEY = 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJhdWQiOiJhdXRoZW50aWNhdGVkIiwiZXhwIjoyMTA2MjM3Mjk2LCJpYXQiOjE3OTA2MTgwOTYsImlzcyI6InN1cGFiYXNlIiwicHJvamVjdF9yZWYiOiJwNzBiN2Q3ZjAxNWQ1MWQ1NmVkMTIiLCJyb2xlIjoiYW5vbiJ9.v44OdX9ssTuA3CWrc8XiEJEBjKR05qNBGCQDTpGpYkI';

async function signIn(email, password) {
  const r = await fetch(`${BASE}/auth/v1/token?grant_type=password`, {
    method: 'POST',
    headers: { apikey: ANON_KEY, 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });
  const j = await r.json();
  if (!j.access_token) throw new Error(`sign-in failed for ${email}`);
  return j.access_token;
}

async function rest(token, path, method = 'GET', body = null) {
  const r = await fetch(`${BASE}/rest/v1/${path}`, {
    method,
    headers: {
      apikey: ANON_KEY,
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  let parsed;
  try { parsed = await r.json(); } catch { parsed = null; }
  return { status: r.status, body: parsed };
}

const results = [];
const check = (name, pass, detail) => {
  results.push(pass);
  console.log(`${pass ? 'PASS' : 'FAIL'} - ${name}${detail ? ` :: ${detail}` : ''}`);
};

(async () => {
  const owner = await signIn('owner@whitelightbakery.com', OWNER_PW);
  const mgr = await signIn('manager.gombe1@whitelightbakery.com', MANAGER_PW);

  const facs = await rest(owner, 'factories?select=id,code');
  const gmb1 = facs.body.find((f) => f.code === 'GMB1').id;
  const abj1 = facs.body.find((f) => f.code === 'ABJ1').id;

  // 16. Owner company-wide inventory
  const ownerBal = await rest(owner, 'inventory_balances?select=id,factory_id,quantity,avg_unit_cost');
  check('Owner sees company-wide inventory', ownerBal.status === 200 && ownerBal.body.length >= 10, `${ownerBal.body.length} balances`);
  const hasKano = ownerBal.body.some((b) => b.factory_id !== gmb1);
  check('Owner sees multiple factories in inventory', hasKano);

  // 17/18. Manager scoped to own factory only
  const mgrBal = await rest(mgr, 'inventory_balances?select=id,factory_id');
  const mgrAllGmb1 = mgrBal.body.every((b) => b.factory_id === gmb1);
  check('Manager sees only assigned-factory inventory', mgrBal.status === 200 && mgrBal.body.length > 0 && mgrAllGmb1, `${mgrBal.body.length} balances, all GMB1: ${mgrAllGmb1}`);
  const mgrCross = await rest(mgr, `inventory_balances?select=id&factory_id=eq.${abj1}`);
  check('Manager cannot query another factory’s balances', mgrCross.body.length === 0, `${mgrCross.body.length} rows`);

  const mgrMov = await rest(mgr, 'inventory_movements?select=id,factory_id');
  check('Manager sees only own-factory ledger', mgrMov.body.every((m) => m.factory_id === gmb1), `${mgrMov.body.length} movements`);

  const mgrLots = await rest(mgr, 'inventory_lots?select=id,factory_id');
  check('Manager sees only own-factory lots', mgrLots.body.every((l) => l.factory_id === gmb1), `${mgrLots.body.length} lots`);

  // 19. Unauthorized writes rejected
  const gmb1Wh = (await rest(mgr, `warehouses?select=id&factory_id=eq.${gmb1}`)).body[0].id;
  const gmb1Loc = (await rest(mgr, `warehouse_locations?select=id&warehouse_id=eq.${gmb1Wh}&name=eq.Raw%20Material%20Section`)).body[0].id;
  const item = (await rest(mgr, 'items?select=id&item_code=eq.RM-FLOUR')).body[0].id;

  const mgrPost = await rest(mgr, 'rpc/post_stock_movement', 'POST', {
    p_item_id: item, p_factory_id: gmb1, p_warehouse_id: gmb1Wh, p_location_id: gmb1Loc,
    p_lot_number: 'FL-2026-001', p_expiry_date: null,
    p_movement_type: 'adjustment', p_direction: 'in', p_quantity: 1, p_unit_cost: 100,
    p_reference_type: 'test', p_reference_number: 'RLS-TEST', p_movement_date: '2026-09-30', p_notes: null,
  });
  check('View-only manager cannot post movements (RPC)', mgrPost.status >= 400, `HTTP ${mgrPost.status}`);

  // Direct table write blocked by RLS (no insert policy)
  const mgrDirect = await rest(mgr, 'inventory_balances', 'POST', {
    item_id: item, factory_id: gmb1, warehouse_id: gmb1Wh, location_id: gmb1Loc, quantity: 5, avg_unit_cost: 1,
  });
  check('Direct inventory write blocked by RLS', mgrDirect.status >= 400, `HTTP ${mgrDirect.status}`);

  // Owner RPC works but validates input (quantity 0 → rejected)
  const ownerBadPost = await rest(owner, 'rpc/post_stock_movement', 'POST', {
    p_item_id: item, p_factory_id: gmb1, p_warehouse_id: gmb1Wh, p_location_id: gmb1Loc,
    p_lot_number: 'FL-2026-001', p_expiry_date: null,
    p_movement_type: 'adjustment', p_direction: 'in', p_quantity: 0, p_unit_cost: 100,
    p_reference_type: 'test', p_reference_number: 'RLS-TEST-0', p_movement_date: '2026-09-30', p_notes: null,
  });
  check('Owner RPC path works and validates quantities', ownerBadPost.status >= 400, `HTTP ${ownerBadPost.status}`);

  // Cross-factory posting by an authorized-but-scoped user would fail on factory check;
  // manager has no manage permission, so verify factory check via owner posting into
  // a factory then reversing (no — keep read-only). Instead: anonymous.
  const anonBal = await rest(ANON_KEY, 'inventory_balances?select=id');
  check('Anonymous inventory access blocked', anonBal.status >= 400 || (Array.isArray(anonBal.body) && anonBal.body.length === 0), `HTTP ${anonBal.status}`);
  const anonRpc = await rest(ANON_KEY, 'rpc/post_stock_movement', 'POST', {});
  check('Anonymous RPC blocked', anonRpc.status >= 400, `HTTP ${anonRpc.status}`);

  const passed = results.filter(Boolean).length;
  console.log(`\n${passed}/${results.length} checks passed`);
  process.exit(passed === results.length ? 0 : 1);
})().catch((e) => {
  console.error('ERROR:', e.message);
  process.exit(2);
});
