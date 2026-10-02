/* Phase 1 acceptance verification: auth + RLS factory isolation. */
const BASE = 'https://supabase-api-prod.verdent.ai/p/p70b7d7f015d51d56ed12';
const KEY = 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJhdWQiOiJhdXRoZW50aWNhdGVkIiwiZXhwIjoyMTA2MjM3Mjk2LCJpYXQiOjE3OTA2MTgwOTYsImlzcyI6InN1cGFiYXNlIiwicHJvamVjdF9yZWYiOiJwNzBiN2Q3ZjAxNWQ1MWQ1NmVkMTIiLCJyb2xlIjoiYW5vbiJ9.v44OdX9ssTuA3CWrc8XiEJEBjKR05qNBGCQDTpGpYkI';
import fs from 'node:fs';

// Credentials are supplied via environment variables; never hard-coded.
const OWNER_PW = process.env.OWNER_PW ?? '';
const MANAGER_PW = process.env.MANAGER_PW ?? '';
if (!OWNER_PW || !MANAGER_PW) {
  console.error('Set OWNER_PW and MANAGER_PW environment variables before running.');
  process.exit(2);
}

async function signIn(email, password) {
  const r = await fetch(`${BASE}/auth/v1/token?grant_type=password`, {
    method: 'POST',
    headers: { apikey: KEY, 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });
  const j = await r.json();
  if (!j.access_token) throw new Error(`sign-in failed for ${email}: ${JSON.stringify(j)}`);
  return j.access_token;
}

async function rest(token, table, query) {
  const r = await fetch(`${BASE}/rest/v1/${table}?${query}`, {
    headers: { apikey: KEY, Authorization: `Bearer ${token}` },
  });
  const text = await r.text();
  let body;
  try { body = JSON.parse(text); } catch { body = text; }
  return { status: r.status, body };
}

(async () => {
  const ownerPw = OWNER_PW;
  const mgrPw = MANAGER_PW;
  const results = [];
  const check = (name, pass, detail) => {
    results.push({ name, pass, detail });
    console.log(`${pass ? 'PASS' : 'FAIL'} - ${name}${detail ? ` :: ${detail}` : ''}`);
  };

  // Test 2/3: Owner sign-in
  const ownerToken = await signIn('owner@whitelightbakery.com', ownerPw);
  check('Owner authentication', true, 'signed in');

  // Test 4: exactly 7 factories
  const facs = await rest(ownerToken, 'factories', 'select=code,name&order=code');
  const names = (facs.body ?? []).map((f) => f.name).join(', ');
  check(
    'Owner sees exactly 7 factories',
    facs.status === 200 && facs.body.length === 7 &&
      ['Gombe Factory 1','Gombe Factory 2','Kano Factory','Yola Factory','Abuja Factory 1','Abuja Factory 2','Maiduguri Factory'].every(n => names.includes(n)),
    names,
  );

  // Owner sees own profile + audit logs
  const ownerProfile = await rest(ownerToken, 'profiles', 'select=email,status');
  check('Owner can read profiles', ownerProfile.status === 200 && ownerProfile.body.length >= 2, `${ownerProfile.body.length} profiles`);
  const ownerAudit = await rest(ownerToken, 'audit_logs', 'select=id&limit=3');
  check('Owner can read audit log', ownerAudit.status === 200, `${ownerAudit.body.length} rows`);

  // Test 5: warehouses visible to owner
  const wh = await rest(ownerToken, 'warehouses', 'select=code,name&order=code');
  check('Owner sees 7 warehouses', wh.status === 200 && wh.body.length === 7, (wh.body ?? []).map((w) => w.code).join(', '));

  // Test 7: restricted factory user
  const mgrToken = await signIn('manager.gombe1@whitelightbakery.com', mgrPw);
  check('Factory Manager authentication', true, 'signed in');

  const mgrFacs = await rest(mgrToken, 'factories', 'select=code,name&order=code');
  check(
    'Manager sees ONLY Gombe Factory 1',
    mgrFacs.status === 200 && mgrFacs.body.length === 1 && mgrFacs.body[0].code === 'GMB1',
    JSON.stringify(mgrFacs.body),
  );

  // Manager cannot fetch another factory by id
  const abuja = await rest(mgrToken, 'factories', 'select=code&code=eq.ABJ1');
  check('Manager cannot read Abuja Factory 1 by query', abuja.status === 200 && abuja.body.length === 0, JSON.stringify(abuja.body));

  const mgrWh = await rest(mgrToken, 'warehouses', 'select=code&order=code');
  check(
    'Manager sees only own warehouse',
    mgrWh.status === 200 && mgrWh.body.length === 1 && mgrWh.body[0].code === 'WH-GMB1-01',
    JSON.stringify(mgrWh.body),
  );

  const mgrProfiles = await rest(mgrToken, 'profiles', 'select=email');
  check(
    'Manager cannot read other user profiles',
    mgrProfiles.status === 200 && mgrProfiles.body.length === 1 && mgrProfiles.body[0].email === 'manager.gombe1@whitelightbakery.com',
    JSON.stringify(mgrProfiles.body),
  );

  const mgrAudit = await rest(mgrToken, 'audit_logs', 'select=id');
  check('Manager cannot read audit log', mgrAudit.status === 200 && mgrAudit.body.length === 0, JSON.stringify(mgrAudit.body));

  // Manager cannot modify factory records
  const mgrUpdate = await fetch(`${BASE}/rest/v1/factories?code=eq.GMB1`, {
    method: 'PATCH',
    headers: { apikey: KEY, Authorization: `Bearer ${mgrToken}`, 'Content-Type': 'application/json', Prefer: 'return=representation' },
    body: JSON.stringify({ name: 'Hacked' }),
  });
  const mgrUpdateBody = await mgrUpdate.json();
  check(
    'Manager cannot modify factory records',
    mgrUpdate.status === 200 && mgrUpdateBody.length === 0,
    `PATCH returned ${mgrUpdateBody.length} rows`,
  );

  // Manager role permissions
  const mgrPerms = await rest(mgrToken, 'role_permissions', 'select=permissions(code)&role_id=not.is.null');
  check('Manager role permissions readable', mgrPerms.status === 200, `${mgrPerms.body.length} mapped`);

  // Unauthenticated access blocked (HTTP error, permission denial, or empty result)
  const anon = await rest(KEY, 'factories', 'select=code');
  const anonDenied =
    anon.status >= 400 ||
    (Array.isArray(anon.body) ? anon.body.length === 0 : Boolean(anon.body?.code));
  check(
    'Anonymous access blocked by RLS',
    anonDenied,
    anon.status >= 400 ? `HTTP ${anon.status}` : Array.isArray(anon.body) ? 'empty result' : `denied: ${anon.body?.code}`,
  );

  const failed = results.filter((r) => !r.pass);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  process.exit(failed.length ? 1 : 0);
})().catch((e) => {
  console.error('ERROR:', e.message);
  process.exit(2);
});
