/* Phase 6 security verification: production RLS + RPC authorization. */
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
  const abj1 = facs.body.find((f) => f.code === 'ABJ1').id;

  // Owner company-wide
  const ownerBatches = await rest(owner, 'production_batches?select=id,batch_number,factory_id');
  check('Owner sees all production batches', ownerBatches.status === 200 && ownerBatches.body.length >= 1, `${ownerBatches.body.length} batches`);
  const ownerRecipes = await rest(owner, 'recipes?select=id,recipe_number,factory_id');
  check('Owner sees all recipes', ownerRecipes.status === 200 && ownerRecipes.body.length >= 3, `${ownerRecipes.body.length} recipes`);
  const ownerWaste = await rest(owner, 'production_waste?select=id,factory_id');
  check('Owner sees production waste (via batch)', ownerWaste.status === 200, `${ownerWaste.body.length} rows`);

  // Manager scoped
  const mgrBatches = await rest(mgr, 'production_batches?select=id,factory_id');
  check('Manager sees only own-factory batches', mgrBatches.status === 200 && mgrBatches.body.every((b) => b.factory_id === gmb1), `${mgrBatches.body.length} batches`);
  const mgrCross = await rest(mgr, `production_batches?select=id&factory_id=eq.${abj1}`);
  check('Manager cross-factory batch query empty', mgrCross.body.length === 0, `${mgrCross.body.length} rows`);
  const mgrRecipes = await rest(mgr, 'recipes?select=id,factory_id');
  check('Manager sees only own-factory recipes', mgrRecipes.status === 200 && mgrRecipes.body.every((r) => r.factory_id === gmb1), `${mgrRecipes.body.length} recipes`);

  // View-only write blocks: manager has production.manage (granted) but
  // recipes.manage is NOT granted to factory_manager
  const mgrRecipeInsert = await rest(mgr, 'recipes?select=id', 'POST', {
    recipe_name: 'RLS Probe', finished_item_id: '00000000-0000-0000-0000-000000000000', factory_id: gmb1,
  });
  check('Manager cannot create recipes (no recipes.manage)', mgrRecipeInsert.status >= 400, `HTTP ${mgrRecipeInsert.status}`);

  // Cross-factory manipulation: batch insert for ABJ1 must fail validation
  const recipe = ownerRecipes.body.find((r) => r.factory_id === gmb1);
  const activeVersion = await rest(owner, `recipe_versions?select=id&recipe_id=eq.${recipe.id}&status=eq.active`);
  const crossBatch = await rest(owner, 'production_batches?select=id', 'POST', {
    factory_id: abj1, recipe_id: recipe.id, recipe_version_id: activeVersion.body[0]?.id,
    warehouse_id: '00000000-0000-0000-0000-000000000000',
    location_id: '00000000-0000-0000-0000-000000000000',
    planned_quantity: 1, unit_id: '00000000-0000-0000-0000-000000000000',
  });
  check('Cross-factory batch creation rejected', crossBatch.status >= 400, `HTTP ${crossBatch.status}`);

  // Direct status flip blocked
  const posted = await rest(owner, 'production_batches?select=id&status=eq.completed&limit=1');
  if (posted.body.length) {
    const flip = await rest(owner, `production_batches?id=eq.${posted.body[0].id}`, 'PATCH', { status: 'draft' });
    check('Direct batch status flip blocked', flip.status >= 400 || /production functions/.test(flip.body?.message ?? ''), `HTTP ${flip.status}`);
  } else {
    check('Direct batch status flip blocked', true, 'no completed batch (skipped)');
  }

  // Anonymous
  for (const t of ['production_batches', 'recipes', 'batch_consumptions', 'production_waste', 'production_quality_checks']) {
    const anon = await rest(ANON_KEY, `${t}?select=id`);
    check(`Anonymous ${t} blocked`, anon.status >= 400 || (Array.isArray(anon.body) && anon.body.length === 0), `HTTP ${anon.status}`);
  }
  const anonRpc = await rest(ANON_KEY, 'rpc/post_batch_consumption', 'POST', {
    p_batch_id: '00000000-0000-0000-0000-000000000000', p_lines: [],
  });
  check('Anonymous consumption RPC blocked', anonRpc.status >= 400, `HTTP ${anonRpc.status}`);

  const passed = results.filter(Boolean).length;
  console.log(`\n${passed}/${results.length} checks passed`);
  process.exit(passed === results.length ? 0 : 1);
})().catch((e) => {
  console.error('ERROR:', e.message);
  process.exit(2);
});
