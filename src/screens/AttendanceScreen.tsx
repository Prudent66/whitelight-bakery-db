import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchAttendanceByDate,
  fetchEmployees,
  logAudit,
  toAppError,
  upsertAttendance,
} from '../lib/api';
import { Badge, EmptyState, ErrorBox, Modal, Spinner, Field } from '../components/ui';
import { ATTENDANCE_STATUSES, labelOf } from '../constants';
import type { AttendanceRecordRow, EmployeeRow } from '../types';

const STATUS_TONES: Record<string, 'success' | 'warn' | 'danger' | 'muted'> = {
  present: 'success',
  late: 'warn',
  absent: 'danger',
  on_leave: 'muted',
  excused: 'muted',
  off_day: 'muted',
};

function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function AttendanceScreen() {
  const { scope, factories, hasPermission, toast } = useApp();
  const canManage = hasPermission('attendance.manage');

  const [date, setDate] = useState(todayIso());
  const [records, setRecords] = useState<AttendanceRecordRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [marking, setMarking] = useState<{
    employee: Pick<EmployeeRow, 'id' | 'employee_number' | 'first_name' | 'last_name' | 'position' | 'factory_id'>;
    existing: AttendanceRecordRow | null;
  } | null>(null);
  const [saving, setSaving] = useState(false);

  const factoryIds =
    scope.type === 'all'
      ? factories.map((f) => f.id)
      : scope.type === 'factory'
        ? [scope.factoryId]
        : scope.factoryIds;

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRecords(await fetchAttendanceByDate(date, factoryIds));
    } catch (err) {
      setError(toAppError(err, 'Could not load attendance.').friendly);
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [date, factoryIds.join(',')]);

  useEffect(() => {
    void load();
  }, [load]);

  async function saveMarking(status: string, checkIn: string, checkOut: string, notes: string) {
    if (!marking) return;
    setSaving(true);
    try {
      const existing = marking.existing;
      await upsertAttendance({
        employee_id: marking.employee.id,
        work_date: date,
        status,
        check_in: checkIn || null,
        check_out: checkOut || null,
        notes: notes || null,
        is_correction: Boolean(existing),
      });
      await logAudit({
        action: existing ? 'update' : 'create',
        module: 'attendance',
        record_id: marking.employee.id,
        previous_value: existing
          ? {
              work_date: date,
              status: existing.status,
              check_in: existing.check_in,
              check_out: existing.check_out,
              notes: existing.notes,
            }
          : null,
        new_value: {
          employee: `${marking.employee.first_name} ${marking.employee.last_name}`,
          work_date: date,
          status,
          check_in: checkIn || null,
          check_out: checkOut || null,
          correction: Boolean(existing),
        },
      });
      toast('success', existing ? 'Attendance corrected.' : 'Attendance recorded.');
      setMarking(null);
      await load();
    } catch (err) {
      toast('error', toAppError(err, 'Could not save attendance.').friendly);
    } finally {
      setSaving(false);
    }
  }

  const counts: Record<string, number> = {};
  for (const r of records) counts[r.status] = (counts[r.status] ?? 0) + 1;

  const byFactory = new Map<string, AttendanceRecordRow[]>();
  for (const r of records) {
    const list = byFactory.get(r.factory_id) ?? [];
    list.push(r);
    byFactory.set(r.factory_id, list);
  }

  return (
    <div className="screen">
      <div className="filter-bar">
        <input
          type="date"
          value={date}
          max={todayIso()}
          onChange={(e) => setDate(e.target.value)}
          className="date-input"
        />
      </div>

      <div className="summary-chips">
        {ATTENDANCE_STATUSES.filter((s) => counts[s.value]).map((s) => (
          <span key={s.value} className={`chip chip-${s.value}`}>
            {s.label}: {counts[s.value]}
          </span>
        ))}
        <span className="chip">Records: {records.length}</span>
      </div>

      {canManage ? (
        <MarkForRoster
          date={date}
          factoryIds={factoryIds}
          records={records}
          onPick={(employee, existing) => setMarking({ employee, existing })}
        />
      ) : null}

      {loading && records.length === 0 ? (
        <Spinner label="Loading attendance..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : records.length === 0 ? (
        <EmptyState
          icon="clipboard"
          title="No attendance records for this date"
          text={canManage ? 'Use the roster above to record attendance.' : undefined}
        />
      ) : (
        [...byFactory.entries()].map(([factoryId, list]) => (
          <div key={factoryId} className="attendance-group">
            <span className="drawer-section-label">
              {factories.find((f) => f.id === factoryId)?.name ?? 'Factory'}
            </span>
            <ul className="row-list">
              {list.map((r) => (
                <li key={r.id} className="warehouse-row">
                  <div className="row-main">
                    <strong>
                      {r.employees?.first_name} {r.employees?.last_name}
                    </strong>
                    <span>
                      {r.employees?.employee_number} · {r.employees?.position}
                      {r.check_in ? ` · In ${r.check_in.slice(0, 5)}` : ''}
                      {r.check_out ? ` · Out ${r.check_out.slice(0, 5)}` : ''}
                      {r.is_correction ? ' · corrected' : ''}
                    </span>
                  </div>
                  <Badge text={labelOf(ATTENDANCE_STATUSES, r.status)} tone={STATUS_TONES[r.status] ?? 'muted'} />
                  {canManage ? (
                    <button
                      className="btn btn-sm"
                      onClick={() =>
                        setMarking({ employee: r.employees!, existing: r })
                      }
                    >
                      Correct
                    </button>
                  ) : null}
                </li>
              ))}
            </ul>
          </div>
        ))
      )}

      {marking ? (
        <MarkAttendanceModal
          employee={marking.employee}
          existing={marking.existing}
          saving={saving}
          onClose={() => setMarking(null)}
          onSave={saveMarking}
        />
      ) : null}
    </div>
  );
}

function MarkForRoster({
  date,
  factoryIds,
  records,
  onPick,
}: {
  date: string;
  factoryIds: string[];
  records: AttendanceRecordRow[];
  onPick: (
    employee: Pick<EmployeeRow, 'id' | 'employee_number' | 'first_name' | 'last_name' | 'position' | 'factory_id'>,
    existing: AttendanceRecordRow | null,
  ) => void;
}) {
  const [roster, setRoster] = useState<
    Pick<EmployeeRow, 'id' | 'employee_number' | 'first_name' | 'last_name' | 'position' | 'factory_id'>[]
  >([]);
  const [open, setOpen] = useState(false);

  useEffect(() => {
    if (!open) return;
    void (async () => {
      try {
        const { rows } = await fetchEmployees({
          factoryIds,
          pageSize: 100,
        });
        setRoster(rows.filter((e) => e.employment_status === 'active' || e.employment_status === 'on_leave'));
      } catch {
        setRoster([]);
      }
    })();
  }, [open, factoryIds.join(','), date, records.length]);

  const marked = new Set(records.map((r) => r.employee_id));

  return (
    <>
      <button className="btn btn-primary btn-block" onClick={() => setOpen(true)}>
        Record / Correct Attendance
      </button>
      <Modal open={open} title={`Select Employee — ${date}`} onClose={() => setOpen(false)} wide>
        <div className="check-list">
          {roster.length === 0 ? <p className="card-note">No active employees found in scope.</p> : null}
          {roster.map((e) => (
            <button
              key={e.id}
              className="check-row"
              onClick={() => {
                onPick(e, records.find((r) => r.employee_id === e.id) ?? null);
                setOpen(false);
              }}
            >
              <span>
                {e.first_name} {e.last_name} · {e.employee_number} · {e.position}
                {marked.has(e.id) ? ' ✓' : ''}
              </span>
            </button>
          ))}
        </div>
      </Modal>
    </>
  );
}

function MarkAttendanceModal({
  employee,
  existing,
  saving,
  onClose,
  onSave,
}: {
  employee: Pick<EmployeeRow, 'id' | 'employee_number' | 'first_name' | 'last_name' | 'position'>;
  existing: AttendanceRecordRow | null;
  saving: boolean;
  onClose: () => void;
  onSave: (status: string, checkIn: string, checkOut: string, notes: string) => void;
}) {
  const [status, setStatus] = useState(existing?.status ?? 'present');
  const [checkIn, setCheckIn] = useState(existing?.check_in?.slice(0, 5) ?? '');
  const [checkOut, setCheckOut] = useState(existing?.check_out?.slice(0, 5) ?? '');
  const [notes, setNotes] = useState(existing?.notes ?? '');

  return (
    <Modal
      open
      title={existing ? `Correct — ${employee.first_name} ${employee.last_name}` : `Record — ${employee.first_name} ${employee.last_name}`}
      onClose={onClose}
    >
      {existing ? (
        <p className="modal-hint">
          Current record: {labelOf(ATTENDANCE_STATUSES, existing.status)}
          {existing.check_in ? `, in ${existing.check_in.slice(0, 5)}` : ''}
          {existing.check_out ? `, out ${existing.check_out.slice(0, 5)}` : ''}. Saving keeps an
          audit trail of the previous values.
        </p>
      ) : null}

      <Field label="Attendance Status">
        <select value={status} onChange={(e) => setStatus(e.target.value as typeof status)}>
          {ATTENDANCE_STATUSES.map((s) => (
            <option key={s.value} value={s.value}>{s.label}</option>
          ))}
        </select>
      </Field>
      <Field label="Check-in Time">
        <input type="time" value={checkIn} onChange={(e) => setCheckIn(e.target.value)} />
      </Field>
      <Field label="Check-out Time">
        <input type="time" value={checkOut} onChange={(e) => setCheckOut(e.target.value)} />
      </Field>
      <Field label="Notes">
        <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
      </Field>

      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={() => onSave(status, checkIn, checkOut, notes)} disabled={saving}>
          {saving ? 'Saving...' : existing ? 'Save Correction' : 'Save Record'}
        </button>
      </div>
    </Modal>
  );
}
