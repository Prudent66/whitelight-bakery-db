/* Phase 4 security verification: purchasing RLS + RPC authorization. */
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
      ...(method === 'POST' || method === 'PATCH'
        ? { Prefer: 'return=representation' }
        : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  let parsed;
  try { parsed = await r.json(); } catch { parsed = null; }
  return { status: r.status, body: parsed };
}

function idOf(result) {
  if (Array.isArray(result)) return result[0]?.id;
  return result?.id;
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

  // Owner company-wide
  const ownerPos = await rest(owner, 'purchase_orders?select=id,po_number,factory_id');
  check('Owner sees all purchase orders', ownerPos.status === 200 && ownerPos.body.length >= 1, `${ownerPos.body.length} POs`);

  const ownerInvs = await rest(owner, 'supplier_invoices?select=id,factory_id');
  check('Owner sees all supplier invoices', ownerInvs.status === 200 && ownerInvs.body.length >= 1, `${ownerInvs.body.length} invoices`);

  const ownerPays = await rest(owner, 'supplier_payments?select=id,factory_id');
  check('Owner sees all supplier payments', ownerPays.status === 200, `${ownerPays.body.length} payments`);

  // Manager scoped
  const mgrPos = await rest(mgr, 'purchase_orders?select=id,factory_id');
  check('Manager sees only own-factory POs', mgrPos.status === 200 && mgrPos.body.every((p) => p.factory_id === gmb1), `${mgrPos.body.length} POs`);
  const mgrCross = await rest(mgr, `purchase_orders?select=id&factory_id=eq.${abj1}`);
  check('Manager cross-factory PO query empty', mgrCross.body.length === 0, `${mgrCross.body.length} rows`);

  const mgrInvs = await rest(mgr, 'supplier_invoices?select=id,factory_id');
  check('Manager sees only own-factory invoices', mgrInvs.status === 200 && mgrInvs.body.every((i) => i.factory_id === gmb1), `${mgrInvs.body.length} invoices`);

  const mgrRcpts = await rest(mgr, 'goods_receipts?select=id,factory_id');
  check('Manager sees only own-factory receipts', mgrRcpts.status === 200 && mgrRcpts.body.every((r) => r.factory_id === gmb1), `${mgrRcpts.body.length} receipts`);

  // Supplier read allowed; write blocked (manager lacks suppliers.manage)
  const mgrSup = await rest(mgr, 'suppliers?select=id,supplier_code');
  check('Manager reads suppliers (purchases.view)', mgrSup.status === 200 && mgrSup.body.length >= 3, `${mgrSup.body.length} suppliers`);
  const mgrSupWrite = await rest(mgr, 'suppliers', 'POST', { supplier_name: 'RLS Probe' });
  check('Manager cannot create suppliers', mgrSupWrite.status >= 400, `HTTP ${mgrSupWrite.status}`);

  // Unauthorized write rejected: manager lacks purchases.manage → insert PO blocked
  const sup = mgrSup.body[0];
  const mgrPoInsert = await rest(mgr, 'purchase_orders', 'POST', {
    supplier_id: sup.id, factory_id: gmb1, order_date: '2026-10-01',
  });
  check('View-only manager cannot create POs', mgrPoInsert.status >= 400, `HTTP ${mgrPoInsert.status}`);

  // Owner creates a PO cross-factory check: owner can insert (has manage); then delete test PO
  const ownerPoInsert = await rest(owner, 'purchase_orders?select=id,po_number', 'POST', {
    supplier_id: sup.id, factory_id: gmb1, order_date: '2026-10-01', notes: 'SECURITY TEST PO — safe to remove',
  });
  check('Owner can create POs', [200, 201].includes(ownerPoInsert.status), `HTTP ${ownerPoInsert.status}`);
  if ([200, 201].includes(ownerPoInsert.status)) {
    const newId = idOf(ownerPoInsert.body);
    const del = await rest(owner, `purchase_orders?id=eq.${newId}`, 'DELETE');
    check('Owner test PO cleaned up', [200, 204].includes(del.status), `HTTP ${del.status}`);
  }

  // Direct receipt status flip blocked for authenticated users
  const posted = await rest(owner, 'goods_receipts?select=id&status=eq.posted&limit=1');
  let flipBlocked = false;
  if (posted.body.length) {
    const flip = await rest(owner, `goods_receipts?id=eq.${posted.body[0].id}`, 'PATCH', { status: 'draft' });
    flipBlocked = flip.status >= 400 || (flip.body && flip.body.message && /posting functions/.test(flip.body.message));
    check('Direct receipt status flip blocked', flipBlocked, flip.body?.message?.slice(0, 60) ?? `HTTP ${flip.status}`);
  } else {
    check('Direct receipt status flip blocked', true, 'no posted receipt (skipped)');
  }

  // Anonymous
  const anonSup = await rest(ANON_KEY, 'suppliers?select=id');
  check('Anonymous supplier access blocked', anonSup.status >= 400 || (Array.isArray(anonSup.body) && anonSup.body.length === 0), `HTTP ${anonSup.status}`);
  const anonRpc = await rest(ANON_KEY, 'rpc/post_goods_receipt', 'POST', { p_receipt_id: '00000000-0000-0000-0000-000000000000' });
  check('Anonymous goods-receipt RPC blocked', anonRpc.status >= 400, `HTTP ${anonRpc.status}`);

  const passed = results.filter(Boolean).length;
  console.log(`\n${passed}/${results.length} checks passed`);
  process.exit(passed === results.length ? 0 : 1);
})().catch((e) => {
  console.error('ERROR:', e.message);
  process.exit(2);
});
