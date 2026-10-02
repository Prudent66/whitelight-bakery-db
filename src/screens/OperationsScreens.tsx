import { useCallback, useEffect, useMemo, useState } from 'react';
import { useApp } from '../context/AppContext';
import { logAudit, toAppError } from '../lib/api';
import {
  assignDriver,
  createDelivery,
  createPayrollRun,
  fetchDeliverableSales,
  fetchDeliveries,
  fetchDrivers,
  fetchAwards,
  fetchNotifications,
  fetchPayrollRecords,
  fetchPayrollRuns,
  postPayrollJournal,
  saveAward,
  savePayrollRecords,
  setAwardStatus,
  setDeliveryStatus,
  setPayrollStatus,
  type AwardRow,
  type DeliveryRow,
  type NotificationItem,
  type PayrollRecordRow,
  type PayrollRunRow,
} from '../lib/operations';
import { Badge, Card, EmptyState, ErrorBox, Field, Modal, Spinner } from '../components/ui';
import { formatMoney } from '../constants';

const DLV_STATUS_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  draft: 'muted', scheduled: 'muted', assigned: 'warn', dispatched: 'warn',
  out_for_delivery: 'warn', delivered: 'success', failed: 'danger', cancelled: 'muted', returned: 'danger',
};

function statusLabel(s: string): string {
  return s.replace(/_/g, ' ');
}

// ============================================================
// Deliveries
// ============================================================

const DLV_NEXT: Record<string, string[]> = {
  draft: ['scheduled', 'cancelled'],
  scheduled: ['assigned', 'cancelled'],
  assigned: ['dispatched', 'cancelled'],
  dispatched: ['out_for_delivery', 'failed'],
  out_for_delivery: ['delivered', 'failed', 'returned'],
  failed: ['scheduled'],
};

export function DeliveriesScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('deliveries.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<DeliveryRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [assigning, setAssigning] = useState<DeliveryRow | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchDeliveries(factoryIds));
    } catch (err) {
      setError(toAppError(err, 'Could not load deliveries.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Delivery</button>
      ) : null}
      {loading && rows.length === 0 ? (
        <Spinner label="Loading deliveries..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="trending" title="No deliveries" text="Deliveries are planned against confirmed sales." />
      ) : (
        <ul className="row-list">
          {rows.map((d) => (
            <li key={d.id} className="warehouse-row">
              <div className="row-main">
                <strong>{d.delivery_number}</strong>
                <span>
                  SO {d.sales_orders?.sale_number} · {d.customers?.customer_name} · {d.factories?.name}
                  {d.employees ? ` · Driver ${d.employees.first_name} ${d.employees.last_name}` : ''}
                  {d.scheduled_date ? ` · ${d.scheduled_date}` : ''}
                </span>
              </div>
              <Badge text={statusLabel(d.status)} tone={DLV_STATUS_TONE[d.status] ?? 'muted'} />
              {canManage ? (
                <div className="item-actions">
                  {d.status === 'draft' ? (
                    <button className="btn btn-sm" onClick={() => setAssigning(d)}>Assign</button>
                  ) : null}
                  {(DLV_NEXT[d.status] ?? []).map((s) => (
                    <button
                      key={s}
                      className="btn btn-sm"
                      onClick={async () => {
                        try {
                          await setDeliveryStatus(d.id, s);
                          await logAudit({ action: s, module: 'delivery', record_id: d.delivery_number });
                          toast('success', `${d.delivery_number} → ${statusLabel(s)}.`);
                          await load();
                        } catch (err) {
                          toast('error', toAppError(err, 'Could not update the delivery.').friendly);
                        }
                      }}
                    >
                      {statusLabel(s)}
                    </button>
                  ))}
                </div>
              ) : null}
            </li>
          ))}
        </ul>
      )}
      <p className="card-note">Deliveries reference existing sales; inventory deduction stays with the existing fulfillment system.</p>

      {createOpen ? (
        <CreateDeliveryModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); toast('success', 'Delivery created.'); await load(); }}
        />
      ) : null}
      {assigning ? (
        <AssignDriverModal
          delivery={assigning}
          factoryIds={factoryIds}
          onClose={() => setAssigning(null)}
          onSaved={async () => { setAssigning(null); toast('success', 'Driver assigned.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreateDeliveryModal({
  factoryIds,
  onClose,
  onSaved,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { factories } = useApp();
  const [sales, setSales] = useState<Awaited<ReturnType<typeof fetchDeliverableSales>>>([]);
  const [saleId, setSaleId] = useState('');
  const [address, setAddress] = useState('');
  const [requested, setRequested] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchDeliverableSales(factoryIds).then(setSales).catch(() => setSales([]));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const selected = sales.find((s) => s.id === saleId);

  async function save() {
    setFormError(null);
    if (!saleId) { setFormError('Select a sale.'); return; }
    if (!address.trim()) { setFormError('A delivery address is required.'); return; }
    setSaving(true);
    try {
      await createDelivery({
        sale_id: saleId,
        customer_id: selected!.customer_id,
        factory_id: selected!.factory_id,
        delivery_address: address.trim(),
        requested_date: requested || null,
        scheduled_date: null,
        assigned_driver_id: null,
        vehicle_info: null,
        notes: null,
      });
      await logAudit({ action: 'create', module: 'delivery', record_id: selected!.sale_number });
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the delivery.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="New Delivery" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Sale *">
        <select value={saleId} onChange={(e) => setSaleId(e.target.value)}>
          <option value="">— Select confirmed sale —</option>
          {sales.map((s) => (
            <option key={s.id} value={s.id}>
              {s.sale_number} — {s.customers?.customer_name} ({s.factories?.name})
            </option>
          ))}
        </select>
      </Field>
      <Field label="Delivery Address *">
        <textarea value={address} onChange={(e) => setAddress(e.target.value)} rows={2} />
      </Field>
      <Field label="Requested Delivery Date">
        <input type="date" value={requested} onChange={(e) => setRequested(e.target.value)} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Delivery'}
        </button>
      </div>
    </Modal>
  );
}

function AssignDriverModal({
  delivery,
  factoryIds,
  onClose,
  onSaved,
}: {
  delivery: DeliveryRow;
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const [drivers, setDrivers] = useState<Awaited<ReturnType<typeof fetchDrivers>>>([]);
  const [driverId, setDriverId] = useState('');
  const [vehicle, setVehicle] = useState(delivery.vehicle_info ?? '');
  const [date, setDate] = useState(delivery.scheduled_date ?? '');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void fetchDrivers([delivery.factory_id]).then(setDrivers).catch(() => setDrivers([]));
  }, [delivery.factory_id]);

  async function save() {
    setFormError(null);
    if (!driverId) { setFormError('Select a driver.'); return; }
    setSaving(true);
    try {
      await assignDriver(delivery.id, driverId, vehicle.trim() || null, date || null);
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not assign the driver.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title={`Assign Driver — ${delivery.delivery_number}`} onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      {drivers.length === 0 ? (
        <p className="modal-hint">
          No active Driver/Delivery employees exist in this factory yet. Add an employee with a
          Driver or Delivery position in the Employees module first.
        </p>
      ) : (
        <>
          <Field label="Driver *">
            <select value={driverId} onChange={(e) => setDriverId(e.target.value)}>
              <option value="">— Select driver —</option>
              {drivers.map((d) => (
                <option key={d.id} value={d.id}>{d.first_name} {d.last_name} ({d.position})</option>
              ))}
            </select>
          </Field>
          <Field label="Vehicle / Reference">
            <input value={vehicle} onChange={(e) => setVehicle(e.target.value)} />
          </Field>
          <Field label="Scheduled Date">
            <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
          </Field>
        </>
      )}
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        {drivers.length > 0 ? (
          <button className="btn btn-primary" onClick={save} disabled={saving}>
            {saving ? 'Saving...' : 'Assign & Schedule'}
          </button>
        ) : null}
      </div>
    </Modal>
  );
}

// ============================================================
// Payroll
// ============================================================

const PAY_STATUS_TONE: Record<string, 'danger' | 'success' | 'warn' | 'muted'> = {
  draft: 'muted', pending_approval: 'warn', approved: 'warn', finalized: 'success',
  cancelled: 'muted', reversed: 'danger',
};

export function PayrollScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('payroll.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [runs, setRuns] = useState<PayrollRunRow[]>([]);
  const [records, setRecords] = useState<PayrollRecordRow[]>([]);
  const [expanded, setExpanded] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRuns(await fetchPayrollRuns(factoryIds));
    } catch (err) {
      setError(toAppError(err, 'Could not load payroll.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  async function toggle(runId: string) {
    if (expanded === runId) { setExpanded(null); return; }
    setExpanded(runId);
    try {
      setRecords(await fetchPayrollRecords(runId));
    } catch (err) {
      toast('error', toAppError(err, 'Could not load payroll records.').friendly);
    }
  }

  return (
    <div className="screen">
      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>New Payroll Run</button>
      ) : null}
      {loading && runs.length === 0 ? (
        <Spinner label="Loading payroll..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : runs.length === 0 ? (
        <EmptyState icon="dollar" title="No payroll runs" text="Payroll runs are created per factory and month." />
      ) : (
        <ul className="row-list">
          {runs.map((r) => (
            <li key={r.id}>
              <div className="warehouse-row">
                <button className="row-main" onClick={() => void toggle(r.id)}>
                  <strong>{r.run_number}</strong>
                  <span>
                    {r.factories?.name} · {r.period_year}-{String(r.period_month).padStart(2, '0')} ·
                    {' '}{formatMoney(r.total_net)} net
                  </span>
                </button>
                <Badge text={r.status} tone={PAY_STATUS_TONE[r.status] ?? 'muted'} />
                {canManage ? (
                  <div className="item-actions">
                    {r.status === 'draft' ? (
                      <button className="btn btn-sm" onClick={async () => {
                        try { await setPayrollStatus(r.id, 'pending_approval'); toast('success', 'Submitted for approval.'); await load(); }
                        catch (err) { toast('error', toAppError(err, 'Failed.').friendly); }
                      }}>Submit</button>
                    ) : null}
                    {r.status === 'pending_approval' ? (
                      <button className="btn btn-sm" onClick={async () => {
                        try { await setPayrollStatus(r.id, 'approved'); toast('success', 'Payroll approved.'); await load(); }
                        catch (err) { toast('error', toAppError(err, 'Failed.').friendly); }
                      }}>Approve</button>
                    ) : null}
                    {r.status === 'approved' ? (
                      <button className="btn btn-sm" onClick={async () => {
                        try { await setPayrollStatus(r.id, 'finalized'); toast('success', 'Payroll finalized.'); await load(); }
                        catch (err) { toast('error', toAppError(err, 'Failed.').friendly); }
                      }}>Finalize</button>
                    ) : null}
                    {r.status === 'finalized' ? (
                      <>
                        <button className="btn btn-sm" onClick={async () => {
                          try {
                            const num = await postPayrollJournal(r.id);
                            await logAudit({ action: 'post', module: 'payroll_accounting', record_id: num, new_value: { run: r.run_number } });
                            toast('success', `Posted ${num}.`);
                            await load();
                          } catch (err) { toast('error', toAppError(err, 'Failed.').friendly); }
                        }}>Post Journal</button>
                        <button className="btn btn-sm" onClick={async () => {
                          try { await setPayrollStatus(r.id, 'reversed'); toast('info', 'Payroll reversed.'); await load(); }
                          catch (err) { toast('error', toAppError(err, 'Failed.').friendly); }
                        }}>Reverse</button>
                      </>
                    ) : null}
                  </div>
                ) : null}
              </div>
              {expanded === r.id ? (
                records.length === 0 ? (
                  <p className="card-note">No employee records on this run yet.</p>
                ) : (
                  <ul className="row-list">
                    {records.map((rec) => (
                      <li key={rec.id} className="warehouse-row">
                        <div className="row-main">
                          <strong>{rec.employees?.first_name} {rec.employees?.last_name}</strong>
                          <span>
                            Basic {formatMoney(rec.basic_salary)} + Allow {formatMoney(rec.allowances)} −
                            {' '}Ded {formatMoney(rec.deductions)} = {formatMoney(rec.net_pay)} net
                          </span>
                        </div>
                        <Badge text={rec.payment_status} tone={rec.payment_status === 'paid' ? 'success' : 'muted'} />
                      </li>
                    ))}
                  </ul>
                )
              ) : null}
            </li>
          ))}
        </ul>
      )}
      <p className="card-note">
        Salaries are entered per run — nothing is auto-invented. Posting creates a balanced journal
        (Staff Salaries expense / Salaries Payable) through the Phase 8 accounting engine.
      </p>

      {createOpen ? (
        <CreatePayrollModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); toast('success', 'Payroll run created.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreatePayrollModal({
  factoryIds,
  onClose,
  onSaved,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { factories, toast } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [year, setYear] = useState(new Date().getFullYear());
  const [month, setMonth] = useState(new Date().getMonth() + 1);
  const [employees, setEmployees] = useState<{ id: string; name: string; employee_number: string; salary: string; allowances: string; deductions: string }[]>([]);
  const [loadingEmp, setLoadingEmp] = useState(false);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    setEmployees([]);
    if (!factoryId) return;
    setLoadingEmp(true);
    void (async () => {
      try {
        const { supabase } = await import('../lib/supabase');
        const { data, error } = await supabase
          .from('employees')
          .select('id, first_name, last_name, employee_number')
          .eq('factory_id', factoryId)
          .eq('employment_status', 'active')
          .order('first_name');
        if (error) throw error;
        setEmployees(((data ?? []) as { id: string; first_name: string; last_name: string; employee_number: string }[])
          .map((e) => ({ id: e.id, name: `${e.first_name} ${e.last_name}`, employee_number: e.employee_number, salary: '', allowances: '0', deductions: '0' })));
      } catch {
        setEmployees([]);
      } finally {
        setLoadingEmp(false);
      }
    })();
  }, [factoryId]);

  async function save() {
    setFormError(null);
    if (!factoryId) { setFormError('Select a factory.'); return; }
    const filled = employees.filter((e) => Number(e.salary) > 0);
    if (filled.length === 0) { setFormError('Enter a basic salary for at least one active employee.'); return; }
    setSaving(true);
    try {
      const run = await createPayrollRun({
        factory_id: factoryId,
        period_year: year,
        period_month: month,
        notes: null,
      });
      await savePayrollRecords(run.id, filled.map((e) => ({
        employee_id: e.id,
        basic_salary: Number(e.salary),
        allowances: Number(e.allowances) || 0,
        deductions: Number(e.deductions) || 0,
      })));
      toast('success', `Payroll run ${run.run_number} created with ${filled.length} records.`);
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the payroll run.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="New Payroll Run" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Factory *">
          <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)} disabled={scopeFactories.length === 1}>
            <option value="">— Select factory —</option>
            {scopeFactories.map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
          </select>
        </Field>
        <Field label="Year *">
          <input type="number" value={year} onChange={(e) => setYear(Number(e.target.value))} />
        </Field>
        <Field label="Month *">
          <select value={month} onChange={(e) => setMonth(Number(e.target.value))}>
            {Array.from({ length: 12 }, (_, i) => <option key={i + 1} value={i + 1}>{i + 1}</option>)}
          </select>
        </Field>
      </div>
      {loadingEmp ? <Spinner label="Loading employees..." /> : null}
      {employees.map((e, idx) => (
        <div key={e.id} className="filter-bar" style={{ alignItems: 'flex-end' }}>
          <Field label={`${e.name} (${e.employee_number})`}>
            <input value={`Basic salary (₦)`} disabled />
          </Field>
          <Field label="Basic *">
            <input
              type="number" min="0" step="0.01" value={e.salary}
              onChange={(ev) => setEmployees((prev) => prev.map((p, i) => (i === idx ? { ...p, salary: ev.target.value } : p)))}
            />
          </Field>
          <Field label="Allowances">
            <input
              type="number" min="0" step="0.01" value={e.allowances}
              onChange={(ev) => setEmployees((prev) => prev.map((p, i) => (i === idx ? { ...p, allowances: ev.target.value } : p)))}
            />
          </Field>
          <Field label="Deductions">
            <input
              type="number" min="0" step="0.01" value={e.deductions}
              onChange={(ev) => setEmployees((prev) => prev.map((p, i) => (i === idx ? { ...p, deductions: ev.target.value } : p)))}
            />
          </Field>
        </div>
      ))}
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Creating...' : 'Create Payroll Run'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Distributor awards
// ============================================================

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

export function DistributorAwardsScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('awards.manage');
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [rows, setRows] = useState<AwardRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRows(await fetchAwards(factoryIds));
    } catch (err) {
      setError(toAppError(err, 'Could not load awards.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  return (
    <div className="screen">
      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setCreateOpen(true)}>Compute Monthly Award</button>
      ) : null}
      {loading && rows.length === 0 ? (
        <Spinner label="Loading awards..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState icon="award" title="No distributor awards" text="Monthly awards are computed from real posted distributor sales." />
      ) : (
        <ul className="row-list">
          {rows.map((a) => (
            <li key={a.id} className="warehouse-row">
              <div className="row-main">
                <strong>{MONTHS[a.period_month - 1]} {a.period_year} · {a.factories?.name}</strong>
                <span>
                  {a.customers?.customer_name ?? '—'} · Sales {formatMoney(a.qualifying_sales)} −
                  {' '}Returns {formatMoney(a.returns_amount)} = <strong>{formatMoney(a.final_amount)}</strong>
                  {a.gift_description ? ` · ${a.gift_description}` : ''}
                </span>
              </div>
              <Badge text={a.status} tone={a.status === 'finalized' ? 'success' : a.status === 'reversed' ? 'danger' : 'muted'} />
              {canManage && a.status === 'draft' ? (
                <div className="item-actions">
                  <button className="btn btn-sm" onClick={async () => {
                    try {
                      await setAwardStatus(a.id, 'finalized');
                      await logAudit({ action: 'finalize', module: 'distributor_award', record_id: a.id });
                      toast('success', 'Award finalized.');
                      await load();
                    } catch (err) { toast('error', toAppError(err, 'Failed.').friendly); }
                  }}>Finalize</button>
                  <button className="btn btn-sm" onClick={async () => {
                    try { await setAwardStatus(a.id, 'reversed'); toast('info', 'Award reversed.'); await load(); }
                    catch (err) { toast('error', toAppError(err, 'Failed.').friendly); }
                  }}>Reverse</button>
                </div>
              ) : null}
            </li>
          ))}
        </ul>
      )}
      <p className="card-note">
        Winners are computed from the authoritative Phase 5 sales (distributor customers only,
        returns deducted). One award per factory per month; duplicates are prevented by the database.
      </p>

      {createOpen ? (
        <CreateAwardModal
          factoryIds={factoryIds}
          onClose={() => setCreateOpen(false)}
          onSaved={async () => { setCreateOpen(false); toast('success', 'Award computed and saved as draft.'); await load(); }}
        />
      ) : null}
    </div>
  );
}

function CreateAwardModal({
  factoryIds,
  onClose,
  onSaved,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const { factories } = useApp();
  const scopeFactories = factories.filter((f) => factoryIds.includes(f.id));
  const [factoryId, setFactoryId] = useState(scopeFactories.length === 1 ? scopeFactories[0].id : '');
  const [year, setYear] = useState(new Date().getFullYear());
  const [month, setMonth] = useState(new Date().getMonth() + 1);
  const [gift, setGift] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (!factoryId) { setFormError('Select a factory.'); return; }
    setSaving(true);
    try {
      await saveAward(factoryId, year, month, gift.trim());
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not compute the award.').friendly);
      setSaving(false);
      return;
    }
  }

  return (
    <Modal open title="Compute Monthly Distributor Award" onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <div className="form-grid">
        <Field label="Factory *">
          <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)} disabled={scopeFactories.length === 1}>
            <option value="">— Select factory —</option>
            {scopeFactories.map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
          </select>
        </Field>
        <Field label="Year *">
          <input type="number" value={year} onChange={(e) => setYear(Number(e.target.value))} />
        </Field>
        <Field label="Month *">
          <select value={month} onChange={(e) => setMonth(Number(e.target.value))}>
            {MONTHS.map((m, i) => <option key={i + 1} value={i + 1}>{m}</option>)}
          </select>
        </Field>
      </div>
      <Field label="Gift / Award Description">
        <input value={gift} onChange={(e) => setGift(e.target.value)} placeholder="e.g. Free 10 crates of bread" />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Computing...' : 'Compute & Save'}
        </button>
      </div>
    </Modal>
  );
}

// ============================================================
// Notifications (computed, scope-aware)
// ============================================================

export function NotificationsScreen() {
  const { scope, factories } = useApp();
  const factoryIds = useMemo(
    () => (scope.type === 'all' ? factories.map((f) => f.id) : scope.type === 'factory' ? [scope.factoryId] : scope.factoryIds),
    [scope, factories],
  );
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setItems(await fetchNotifications(factoryIds));
    } catch (err) {
      setError(toAppError(err, 'Could not load notifications.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryIds]);

  useEffect(() => { void load(); }, [load]);

  if (loading && items.length === 0) return <Spinner label="Checking alerts..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;

  return (
    <div className="screen">
      {items.length === 0 ? (
        <EmptyState icon="bell" title="No active alerts" text="Everything in your scope looks healthy." />
      ) : (
        <ul className="row-list">
          {items.map((n) => (
            <li key={n.key} className="warehouse-row">
              <div className="row-main">
                <strong>{n.title}</strong>
                <span>{n.detail}</span>
              </div>
              <Badge text={String(n.count)} tone={n.severity === 'danger' ? 'danger' : n.severity === 'warn' ? 'warn' : 'muted'} />
            </li>
          ))}
        </ul>
      )}
      <p className="card-note">Alerts are computed live from the authoritative data in your factory scope — no stored duplicates.</p>
    </div>
  );
}
