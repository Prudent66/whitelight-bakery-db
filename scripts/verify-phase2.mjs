/* Phase 2 acceptance verification: RLS factory scoping on employees/attendance/performance. */
import fs from 'node:fs';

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
  if (!j.access_token) throw new Error(`sign-in failed for ${email}: ${JSON.stringify(j)}`);
  return j.access_token;
}

async function rest(token, table, query, method = 'GET', body = null, extraHeaders = {}) {
  const r = await fetch(`${BASE}/rest/v1/${table}?${query}`, {
    method,
    headers: {
      apikey: ANON_KEY,
      Authorization: `Bearer ${token}`,
      ...(body ? { 'Content-Type': 'application/json', Prefer: 'return=representation' } : {}),
      ...extraHeaders,
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  const text = await r.text();
  let parsed;
  try { parsed = JSON.parse(text); } catch { parsed = text; }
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

  const facs = await rest(owner, 'factories', 'select=id,code');
  const byCode = Object.fromEntries(facs.body.map((f) => [f.code, f.id]));
  const gmb1 = byCode.GMB1;
  const abj1 = byCode.ABJ1;

  // Owner company-wide visibility
  const ownerEmps = await rest(owner, 'employees', 'select=id,employee_number,factory_id');
  check('Owner sees all employees company-wide', ownerEmps.status === 200 && ownerEmps.body.length >= 24, `${ownerEmps.body.length} employees`);

  // Factory scoping
  const mgrEmps = await rest(mgr, 'employees', 'select=id,employee_number,factory_id');
  const allGmb1 = mgrEmps.body.every((e) => e.factory_id === gmb1);
  check(
    'Manager sees only own-factory employees',
    mgrEmps.status === 200 && mgrEmps.body.length > 0 && allGmb1,
    `${mgrEmps.body.length} employees, all GMB1: ${allGmb1}`,
  );

  const mgrCross = await rest(mgr, 'employees', `select=id&factory_id=eq.${abj1}`);
  check('Manager cannot query another factory’s employees', mgrCross.body.length === 0, `${mgrCross.body.length} rows`);

  // Manager insert into another factory must be rejected
  const mgrCrossInsert = await rest(mgr, 'employees', 'select=id', 'POST', {
    factory_id: abj1, first_name: 'RLS', last_name: 'Probe', position: 'Worker',
  });
  check(
    'Manager cannot create an employee in another factory',
    mgrCrossInsert.status >= 400,
    `HTTP ${mgrCrossInsert.status}`,
  );

  // Manager insert into own factory: has employees.manage? No (view only) → rejected
  const mgrOwnInsert = await rest(mgr, 'employees', 'select=id', 'POST', {
    factory_id: gmb1, first_name: 'RLS', last_name: 'Probe2', position: 'Worker',
  });
  check(
    'Manager (view-only) cannot create employees at all',
    mgrOwnInsert.status >= 400,
    `HTTP ${mgrOwnInsert.status}`,
  );

  // Manager attendance scoping
  const mgrAtt = await rest(mgr, 'attendance', 'select=id,factory_id&work_date=gte.2026-09-25');
  const attOk = mgrAtt.body.every((a) => a.factory_id === gmb1);
  check(
    'Manager sees only own-factory attendance',
    mgrAtt.status === 200 && mgrAtt.body.length > 0 && attOk,
    `${mgrAtt.body.length} rows, all GMB1: ${attOk}`,
  );

  // Manager has no attendance.manage → insert rejected
  const gmb1Emp = mgrEmps.body[0];
  const mgrAttInsert = await rest(mgr, 'attendance', 'select=id', 'POST', {
    employee_id: gmb1Emp.id, work_date: '2026-09-01', status: 'present',
  });
  check(
    'Manager (no attendance.manage) cannot write attendance',
    mgrAttInsert.status >= 400,
    `HTTP ${mgrAttInsert.status}`,
  );

  // Owner can record attendance (foundation write path, idempotent upsert)
  const yesterday = new Date(Date.now() - 86400000).toISOString().slice(0, 10);
  const ownerAttUpsert = await rest(
    owner,
    'attendance',
    'select=id,work_date',
    'POST',
    {
      employee_id: gmb1Emp.id, work_date: yesterday, status: 'off_day', is_correction: false,
    },
    { Prefer: 'resolution=merge-duplicates,return=representation' },
  );
  check(
    'Owner can record attendance',
    [200, 201].includes(ownerAttUpsert.status) && ownerAttUpsert.body.length === 1,
    `HTTP ${ownerAttUpsert.status}`,
  );

  // Performance scoping: manager sees only GMB1 reviews
  const mgrPerf = await rest(mgr, 'employee_performance', 'select=id,factory_id');
  const perfOk = mgrPerf.body.every((p) => p.factory_id === gmb1);
  check(
    'Manager sees only own-factory performance records',
    mgrPerf.status === 200 && perfOk,
    `${mgrPerf.body.length} rows, all GMB1: ${perfOk}`,
  );

  // Departments visible to manager (has employees.view)
  const mgrDepts = await rest(mgr, 'departments', 'select=id,name');
  check('Manager can read departments', mgrDepts.status === 200 && mgrDepts.body.length >= 10, `${mgrDepts.body.length} departments`);

  // Anonymous blocked
  const anon = await rest(ANON_KEY, 'employees', 'select=id');
  check('Anonymous access to employees blocked', anon.status >= 400 || (Array.isArray(anon.body) && anon.body.length === 0), `HTTP ${anon.status}`);

  const passed = results.filter(Boolean).length;
  console.log(`\n${passed}/${results.length} checks passed`);
  process.exit(passed === results.length ? 0 : 1);
})().catch((e) => {
  console.error('ERROR:', e.message);
  process.exit(2);
});
