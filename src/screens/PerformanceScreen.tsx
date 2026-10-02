import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  createPerformance,
  fetchEmployees,
  fetchPerformance,
  logAudit,
  toAppError,
} from '../lib/api';
import { Badge, EmptyState, ErrorBox, Field, Modal, Spinner } from '../components/ui';
import { PERFORMANCE_STATUSES, labelOf } from '../constants';
import type { EmployeeRow, PerformanceRecordRow } from '../types';

const PERF_TONES: Record<string, 'success' | 'warn' | 'danger' | 'muted'> = {
  excellent: 'success',
  good: 'success',
  satisfactory: 'muted',
  needs_improvement: 'warn',
  unsatisfactory: 'danger',
};

function currentPeriod(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export function PerformanceScreen() {
  const { hasPermission, toast, scope, factories } = useApp();
  const canManage = hasPermission('employee_performance.manage');

  const [rows, setRows] = useState<PerformanceRecordRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [addOpen, setAddOpen] = useState(false);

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
      setRows(await fetchPerformance());
    } catch (err) {
      setError(toAppError(err, 'Could not load performance records.').friendly);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  return (
    <div className="screen">
      {canManage ? (
        <button className="btn btn-primary btn-block" onClick={() => setAddOpen(true)}>
          Add Performance Review
        </button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading performance records..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : rows.length === 0 ? (
        <EmptyState
          icon="award"
          title="No performance reviews yet"
          text="Reviews recorded for employees in your scope will appear here."
        />
      ) : (
        <ul className="row-list">
          {rows.map((p) => (
            <li key={p.id} className="warehouse-row perf-row">
              <div className="row-main">
                <strong>
                  {p.employees?.first_name} {p.employees?.last_name}
                </strong>
                <span>
                  {p.employees?.employee_number} · {p.employees?.position} · Period{' '}
                  {p.review_period}
                  {p.reviewer ? ` · Reviewer: ${p.reviewer.full_name}` : ''}
                </span>
                {p.comments ? <span className="perf-comments">“{p.comments}”</span> : null}
              </div>
              <Badge
                text={labelOf(PERFORMANCE_STATUSES, p.performance_status)}
                tone={PERF_TONES[p.performance_status] ?? 'muted'}
              />
            </li>
          ))}
        </ul>
      )}

      {addOpen ? (
        <AddReviewModal
          factoryIds={factoryIds}
          onClose={() => setAddOpen(false)}
          onSaved={() => {
            setAddOpen(false);
            void load();
          }}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

function AddReviewModal({
  factoryIds,
  onClose,
  onSaved,
  toast,
}: {
  factoryIds: string[];
  onClose: () => void;
  onSaved: () => void;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const [employees, setEmployees] = useState<
    Pick<EmployeeRow, 'id' | 'employee_number' | 'first_name' | 'last_name' | 'position'>[]
  >([]);
  const [employeeId, setEmployeeId] = useState('');
  const [period, setPeriod] = useState(currentPeriod());
  const [status, setStatus] = useState('satisfactory');
  const [goals, setGoals] = useState('');
  const [comments, setComments] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    void (async () => {
      try {
        const { rows } = await fetchEmployees({ factoryIds, pageSize: 100 });
        setEmployees(rows);
      } catch {
        setEmployees([]);
      }
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [factoryIds.join(',')]);

  async function save() {
    setFormError(null);
    if (!employeeId) {
      setFormError('Select an employee for this review.');
      return;
    }
    if (!period.trim()) {
      setFormError('A review period is required (e.g. 2026-09 or 2026-Q4).');
      return;
    }
    setSaving(true);
    try {
      await createPerformance({
        employee_id: employeeId,
        review_period: period.trim(),
        performance_status: status,
        goals: goals.trim() || null,
        comments: comments.trim() || null,
        notes: null,
      });
      await logAudit({
        action: 'create',
        module: 'employee_performance',
        record_id: employeeId,
        new_value: { review_period: period.trim(), performance_status: status },
      });
      toast('success', 'Performance review recorded.');
      onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not save the review.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title="Add Performance Review" onClose={onClose} wide>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Employee">
        <select value={employeeId} onChange={(e) => setEmployeeId(e.target.value)}>
          <option value="">— Select employee —</option>
          {employees.map((e) => (
            <option key={e.id} value={e.id}>
              {e.first_name} {e.last_name} · {e.employee_number} · {e.position}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Review Period" hint="Month (2026-09) or quarter (2026-Q4).">
        <input value={period} onChange={(e) => setPeriod(e.target.value)} />
      </Field>
      <Field label="Performance Status">
        <select value={status} onChange={(e) => setStatus(e.target.value)}>
          {PERFORMANCE_STATUSES.map((s) => (
            <option key={s.value} value={s.value}>{s.label}</option>
          ))}
        </select>
      </Field>
      <Field label="Goals">
        <textarea value={goals} onChange={(e) => setGoals(e.target.value)} rows={2} />
      </Field>
      <Field label="Evaluation / Comments">
        <textarea value={comments} onChange={(e) => setComments(e.target.value)} rows={3} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Save Review'}
        </button>
      </div>
    </Modal>
  );
}
