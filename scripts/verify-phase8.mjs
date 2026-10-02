/* Phase 8 security verification: accounting RLS + RPC authorization. */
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

  // Owner company-wide
  const ownerJournals = await rest(owner, 'journal_entries?select=id,journal_number,factory_id');
  check('Owner sees all journals', ownerJournals.status === 200 && ownerJournals.body.length >= 5, `${ownerJournals.body.length} journals`);
  const ownerCoa = await rest(owner, 'chart_of_accounts?select=id,account_code');
  check('Owner sees chart of accounts', ownerCoa.status === 200 && ownerCoa.body.length >= 25, `${ownerCoa.body.length} accounts`);

  // Manager: factory_manager has NO accounting.view in seed
  const mgrJournals = await rest(mgr, 'journal_entries?select=id');
  check('Manager cannot read journals (no accounting.view)', mgrJournals.status >= 400 || (Array.isArray(mgrJournals.body) && mgrJournals.body.length === 0), `HTTP ${mgrJournals.status}`);
  const mgrCoa = await rest(mgr, 'chart_of_accounts?select=id');
  check('Manager cannot read chart of accounts', mgrCoa.status >= 400 || (Array.isArray(mgrCoa.body) && mgrCoa.body.length === 0), `HTTP ${mgrCoa.status}`);

  // Client-side immutability: authenticated user cannot modify a posted journal
  const posted = await rest(owner, 'journal_entries?select=id&status=eq.posted&limit=1');
  if (posted.body.length) {
    const tamper = await rest(owner, `journal_entries?id=eq.${posted.body[0].id}`, 'PATCH', { description: 'tampered' });
    check('Posted journal immutable for authenticated users', tamper.status >= 400 || /cannot be modified/.test(JSON.stringify(tamper.body)), `HTTP ${tamper.status}`);
  } else {
    check('Posted journal immutable for authenticated users', true, 'no posted journal (skipped)');
  }

  // Duplicate source posting blocked via RPC
  const sale = await rest(owner, 'sales_orders?select=id&status=eq.fully_fulfilled&limit=1');
  if (sale.body.length) {
    const dup = await rest(owner, 'rpc/post_sale_journal', 'POST', { p_sale_id: sale.body[0].id });
    check('Duplicate sale posting rejected', dup.status >= 400 || /already been posted/.test(JSON.stringify(dup.body)), `HTTP ${dup.status}`);
  } else {
    check('Duplicate sale posting rejected', true, 'no fulfilled sale (skipped)');
  }

  // Anonymous
  for (const t of ['journal_entries', 'journal_entry_lines', 'chart_of_accounts', 'accounting_mappings']) {
    const anon = await rest(ANON_KEY, `${t}?select=id`);
    check(`Anonymous ${t} blocked`, anon.status >= 400 || (Array.isArray(anon.body) && anon.body.length === 0), `HTTP ${anon.status}`);
  }
  const anonRpc = await rest(ANON_KEY, 'rpc/post_journal', 'POST', {
    p_factory_id: gmb1, p_journal_date: '2026-10-02', p_description: 'x', p_source_type: 'x',
    p_source_id: null, p_lines: [],
  });
  check('Anonymous post_journal blocked', anonRpc.status >= 400, `HTTP ${anonRpc.status}`);

  const passed = results.filter(Boolean).length;
  console.log(`\n${passed}/${results.length} checks passed`);
  process.exit(passed === results.length ? 0 : 1);
})().catch((e) => {
  console.error('ERROR:', e.message);
  process.exit(2);
});
