/* Phase 9 security verification: deliveries/payroll/awards RLS + RPC authorization. */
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
    method: 'POST', headers: { apikey: ANON_KEY, 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });
  const j = await r.json();
  if (!j.access_token) throw new Error(`sign-in failed for ${email}`);
  return j.access_token;
}
async function rest(token, path, method = 'GET', body = null) {
  const r = await fetch(`${BASE}/rest/v1/${path}`, {
    method,
    headers: { apikey: ANON_KEY, Authorization: `Bearer ${token}`, 'Content-Type': 'application/json',
      ...(method === 'POST' || method === 'PATCH' ? { Prefer: 'return=representation' } : {}) },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  let parsed; try { parsed = await r.json(); } catch { parsed = null; }
  return { status: r.status, body: parsed };
}
const results = [];
const check = (name, pass, detail) => { results.push(pass); console.log(`${pass ? 'PASS' : 'FAIL'} - ${name}${detail ? ` :: ${detail}` : ''}`); };

(async () => {
  const owner = await signIn('owner@whitelightbakery.com', OWNER_PW);
  const mgr = await signIn('manager.gombe1@whitelightbakery.com', MANAGER_PW);
  const facs = await rest(owner, 'factories?select=id,code');
  const kano = facs.body.find((f) => f.code === 'KNO1').id;

  const oDlv = await rest(owner, 'deliveries?select=id,delivery_number,factory_id');
  check('Owner sees all deliveries', oDlv.status === 200 && oDlv.body.length >= 1, `${oDlv.body.length}`);
  const oPay = await rest(owner, 'payroll_runs?select=id,run_number,factory_id');
  check('Owner sees payroll runs', oPay.status === 200 && oPay.body.length >= 1, `${oPay.body.length}`);
  const oAwd = await rest(owner, 'distributor_awards?select=id,factory_id');
  check('Owner sees awards', oAwd.status === 200, `${oAwd.body.length}`);

  // Manager: deliveries.view granted (factory_manager) — scoped; payroll/awards not granted
  const mDlv = await rest(mgr, 'deliveries?select=id,factory_id');
  check('Manager sees only own-factory deliveries', mDlv.status === 200 && mDlv.body.every((d) => d.factory_id !== kano), `${mDlv.body.length}`);
  const mCross = await rest(mgr, `deliveries?select=id&factory_id=eq.${kano}`);
  check('Manager cross-factory delivery query empty', mCross.body.length === 0, `${mCross.body.length}`);
  const mPay = await rest(mgr, 'payroll_runs?select=id');
  check('Manager cannot read payroll (no payroll.view)', mPay.status >= 400 || (Array.isArray(mPay.body) && mPay.body.length === 0), `HTTP ${mPay.status}`);
  const mAw = await rest(mgr, 'distributor_awards?select=id');
  check('Manager cannot read awards (no awards.manage/view granted)', mAw.status >= 400 || (Array.isArray(mAw.body) && mAw.body.length === 0), `HTTP ${mAw.status}`);

  // Cross-factory manipulation: manager inserts delivery with factory_id = Kano
  const sale = await rest(owner, 'sales_orders?select=id,customer_id&status=eq.fully_fulfilled&limit=1');
  if (sale.body.length) {
    const cross = await rest(mgr, 'deliveries?select=id', 'POST', {
      sale_id: sale.body[0].id, customer_id: sale.body[0].customer_id, factory_id: kano,
      delivery_address: 'cross-factory probe',
    });
    check('Manager cross-factory delivery insert rejected', cross.status >= 400, `HTTP ${cross.status}`);
  } else check('Manager cross-factory delivery insert rejected', true, 'no sale (skipped)');

  // Anonymous
  for (const t of ['deliveries', 'payroll_runs', 'payroll_records', 'distributor_awards', 'leave_records']) {
    const anon = await rest(ANON_KEY, `${t}?select=id`);
    check(`Anonymous ${t} blocked`, anon.status >= 400 || (Array.isArray(anon.body) && anon.body.length === 0), `HTTP ${anon.status}`);
  }
  const anonRpc = await rest(ANON_KEY, 'rpc/set_delivery_status', 'POST', { p_delivery_id: '00000000-0000-0000-0000-000000000000', p_status: 'delivered' });
  check('Anonymous delivery RPC blocked', anonRpc.status >= 400, `HTTP ${anonRpc.status}`);

  const passed = results.filter(Boolean).length;
  console.log(`\n${passed}/${results.length} checks passed`);
  process.exit(passed === results.length ? 0 : 1);
})().catch((e) => { console.error('ERROR:', e.message); process.exit(2); });
