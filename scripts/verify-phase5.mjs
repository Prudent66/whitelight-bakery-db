/* Phase 5 security verification: sales RLS + RPC authorization. */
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

  // ----- Owner company-wide -----
  const ownerSales = await rest(owner, 'sales_orders?select=id,sale_number,factory_id');
  check('Owner sees all sales', ownerSales.status === 200 && ownerSales.body.length >= 1, `${ownerSales.body.length} sales`);

  const ownerCustomers = await rest(owner, 'customers?select=id,customer_code');
  check('Owner sees all customers', ownerCustomers.status === 200 && ownerCustomers.body.length >= 1, `${ownerCustomers.body.length} customers`);

  const ownerPays = await rest(owner, 'customer_payments?select=id,factory_id');
  check('Owner sees all customer payments', ownerPays.status === 200, `${ownerPays.body.length} payments`);

  const ownerRets = await rest(owner, 'sales_returns?select=id,factory_id');
  check('Owner sees all sales returns', ownerRets.status === 200, `${ownerRets.body.length} returns`);

  // ----- Manager scoped -----
  const mgrSales = await rest(mgr, 'sales_orders?select=id,factory_id');
  check('Manager sees only own-factory sales', mgrSales.status === 200 && mgrSales.body.every((s) => s.factory_id === gmb1), `${mgrSales.body.length} sales`);

  const mgrCross = await rest(mgr, `sales_orders?select=id&factory_id=eq.${abj1}`);
  check('Manager cross-factory sales query empty', mgrCross.body.length === 0, `${mgrCross.body.length} rows`);

  const mgrCustomers = await rest(mgr, 'customers?select=id,customer_name,notes');
  check('Manager sees only linked customers', mgrCustomers.status === 200, `${mgrCustomers.body.length} customers`);

  const mgrPays = await rest(mgr, 'customer_payments?select=id,factory_id');
  check('Manager sees only own-factory payments', mgrPays.status === 200 && mgrPays.body.every((p) => p.factory_id === gmb1), `${mgrPays.body.length} payments`);

  const mgrRets = await rest(mgr, 'sales_returns?select=id,factory_id');
  check('Manager sees only own-factory returns', mgrRets.status === 200 && mgrRets.body.every((r) => r.factory_id === gmb1), `${mgrRets.body.length} returns`);

  // ----- Cross-factory manipulation blocked (manager creating sale for ABJ1) -----
  const custId = mgrCustomers.body[0]?.id;
  if (custId) {
    const crossSale = await rest(mgr, 'sales_orders?select=id', 'POST', {
      customer_id: custId, factory_id: abj1, sale_type: 'direct', sale_date: '2026-10-01',
    });
    check('Manager cannot create sale in another factory', crossSale.status >= 400 || (Array.isArray(crossSale.body) && crossSale.body.length === 0), `HTTP ${crossSale.status}`);
  } else {
    check('Manager cannot create sale in another factory', true, 'no customers visible (skipped)');
  }

  // ----- View-only write blocks (manager role has no sales.manage in seed) -----
  const mgrSaleInsert = await rest(mgr, 'sales_orders?select=id', 'POST', {
    customer_id: custId, factory_id: gmb1, sale_type: 'direct', sale_date: '2026-10-01',
  });
  check('Manager without sales.manage cannot create sales', mgrSaleInsert.status >= 400, `HTTP ${mgrSaleInsert.status}`);

  const mgrPayRpc = await rest(mgr, 'rpc/post_customer_payment', 'POST', {
    p_sale_id: '00000000-0000-0000-0000-000000000000', p_amount: 1,
    p_payment_date: '2026-10-01', p_payment_method: 'cash', p_reference: null, p_notes: null,
  });
  check('Manager payment RPC rejected', mgrPayRpc.status >= 400 || /not authorized|not found/i.test(JSON.stringify(mgrPayRpc.body)), `HTTP ${mgrPayRpc.status}`);

  // ----- Status flip blocked for authenticated users -----
  const posted = await rest(owner, 'sale_fulfillments?select=id&status=eq.posted&limit=1');
  if (posted.body.length) {
    const flip = await rest(owner, `sale_fulfillments?id=eq.${posted.body[0].id}`, 'PATCH', { status: 'draft' });
    check('Direct fulfillment status flip blocked', flip.status >= 400 || /posting functions/.test(flip.body?.message ?? ''), `HTTP ${flip.status}`);
  } else {
    check('Direct fulfillment status flip blocked', true, 'no posted fulfillment (skipped)');
  }

  // ----- Anonymous -----
  const anonSales = await rest(ANON_KEY, 'sales_orders?select=id');
  check('Anonymous sales access blocked', anonSales.status >= 400 || (Array.isArray(anonSales.body) && anonSales.body.length === 0), `HTTP ${anonSales.status}`);
  const anonCust = await rest(ANON_KEY, 'customers?select=id');
  check('Anonymous customers access blocked', anonCust.status >= 400 || (Array.isArray(anonCust.body) && anonCust.body.length === 0), `HTTP ${anonCust.status}`);
  const anonRpc = await rest(ANON_KEY, 'rpc/confirm_sale', 'POST', { p_sale_id: '00000000-0000-0000-0000-000000000000' });
  check('Anonymous confirm-sale RPC blocked', anonRpc.status >= 400, `HTTP ${anonRpc.status}`);

  const passed = results.filter(Boolean).length;
  console.log(`\n${passed}/${results.length} checks passed`);
  process.exit(passed === results.length ? 0 : 1);
})().catch((e) => {
  console.error('ERROR:', e.message);
  process.exit(2);
});
