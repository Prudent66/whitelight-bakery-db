/* Phase 7 security verification: expense RLS + RPC authorization. */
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
      ...(method === 'POST' || method === 'PATCH' ? { Prefer: 'return=representation' } : {}),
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
  const kano = facs.body.find((f) => f.code === 'KNO1').id;

  // ----- Owner company-wide -----
  const ownerExp = await rest(owner, 'expenses?select=id,expense_number,factory_id');
  check('Owner sees all expenses', ownerExp.status === 200 && ownerExp.body.length >= 1, `${ownerExp.body.length} expenses`);
  const ownerPays = await rest(owner, 'expense_payments?select=id,factory_id');
  check('Owner sees all expense payments', ownerPays.status === 200, `${ownerPays.body.length} payments`);
  const ownerPeriods = await rest(owner, 'financial_periods?select=id,period_year,status');
  check('Owner sees financial periods', ownerPeriods.status === 200, `${ownerPeriods.body.length} periods`);

  // ----- Manager scoped -----
  const mgrExp = await rest(mgr, 'expenses?select=id,factory_id');
  check('Manager sees only own-factory expenses', mgrExp.status === 200 && mgrExp.body.every((e) => e.factory_id === gmb1), `${mgrExp.body.length} expenses`);
  const mgrCross = await rest(mgr, `expenses?select=id&factory_id=eq.${kano}`);
  check('Manager cross-factory expense query empty', mgrCross.body.length === 0, `${mgrCross.body.length} rows`);

  // ----- Manager cannot create expenses (expenses.manage NOT granted to factory_manager) -----
  const cats = await rest(owner, 'expense_categories?select=id&category_code=eq.ELEC');
  const mgrInsert = await rest(mgr, 'expenses?select=id', 'POST', {
    factory_id: gmb1, category_id: cats.body[0]?.id, expense_date: '2026-10-02',
    description: 'RLS probe', amount: 100,
  });
  check('Manager cannot create expenses (view-only)', mgrInsert.status >= 400, `HTTP ${mgrInsert.status}`);

  // ----- Cross-factory manipulation: manager inserts with factory_id = Kano -----
  const crossInsert = await rest(mgr, 'expenses?select=id', 'POST', {
    factory_id: kano, category_id: cats.body[0]?.id, expense_date: '2026-10-02',
    description: 'Cross-factory probe', amount: 100,
  });
  check('Manager cross-factory expense insert rejected', crossInsert.status >= 400, `HTTP ${crossInsert.status}`);

  // ----- Client-side status flip blocked (trigger, authenticated user) -----
  const approved = await rest(owner, 'expenses?select=id&status=eq.approved&limit=1');
  if (approved.body.length) {
    const flip = await rest(owner, `expenses?id=eq.${approved.body[0].id}`, 'PATCH', { status: 'draft' });
    check('Client expense status flip blocked', flip.status >= 400 || /expense functions/.test(flip.body?.message ?? ''), `HTTP ${flip.status}`);
  } else {
    check('Client expense status flip blocked', true, 'no approved expense (skipped)');
  }

  // ----- Manager RPC approve rejected (no expenses.approve) -----
  const anyExp = await rest(owner, 'expenses?select=id&status=eq.pending_approval&limit=1');
  if (anyExp.body.length) {
    const mgrApprove = await rest(mgr, 'rpc/approve_expense', 'POST', { p_expense_id: anyExp.body[0].id });
    check('Manager approve RPC rejected (no expenses.approve)', mgrApprove.status >= 400 || /not have permission/.test(JSON.stringify(mgrApprove.body)), `HTTP ${mgrApprove.status}`);
  } else {
    check('Manager approve RPC rejected (no expenses.approve)', true, 'no pending expense (skipped)');
  }

  // ----- Anonymous -----
  for (const t of ['expenses', 'expense_payments', 'expense_categories', 'financial_periods']) {
    const anon = await rest(ANON_KEY, `${t}?select=id`);
    check(`Anonymous ${t} blocked`, anon.status >= 400 || (Array.isArray(anon.body) && anon.body.length === 0), `HTTP ${anon.status}`);
  }
  const anonRpc = await rest(ANON_KEY, 'rpc/approve_expense', 'POST', { p_expense_id: '00000000-0000-0000-0000-000000000000' });
  check('Anonymous approve RPC blocked', anonRpc.status >= 400, `HTTP ${anonRpc.status}`);
  const anonPayRpc = await rest(ANON_KEY, 'rpc/post_expense_payment', 'POST', {
    p_expense_id: '00000000-0000-0000-0000-000000000000', p_amount: 1,
    p_payment_date: '2026-10-02', p_payment_method: 'cash', p_reference: null, p_notes: null,
  });
  check('Anonymous payment RPC blocked', anonPayRpc.status >= 400, `HTTP ${anonPayRpc.status}`);

  const passed = results.filter(Boolean).length;
  console.log(`\n${passed}/${results.length} checks passed`);
  process.exit(passed === results.length ? 0 : 1);
})().catch((e) => {
  console.error('ERROR:', e.message);
  process.exit(2);
});
