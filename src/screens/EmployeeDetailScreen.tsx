import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchEmployee,
  fetchEmployeeAttendance,
  fetchPerformance,
  toAppError,
} from '../lib/api';
import { Badge, Card, ErrorBox, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import { EmployeeFormModal } from '../components/EmployeeForm';
import {
  ATTENDANCE_STATUSES,
  EMPLOYMENT_STATUSES,
  GENDERS,
  PERFORMANCE_STATUSES,
  labelOf,
} from '../constants';
import type { AttendanceRecord, EmployeeRow, PerformanceRecordRow } from '../types';

const STATUS_TONES: Record<string, 'success' | 'warn' | 'danger' | 'muted'> = {
  active: 'success',
  on_leave: 'warn',
  suspended: 'danger',
  resigned: 'muted',
  terminated: 'danger',
  retired: 'muted',
};

const PERF_TONES: Record<string, 'success' | 'warn' | 'danger' | 'muted'> = {
  excellent: 'success',
  good: 'success',
  satisfactory: 'muted',
  needs_improvement: 'warn',
  unsatisfactory: 'danger',
};

export function EmployeeDetailScreen({ employeeId }: { employeeId: string }) {
  const { hasPermission, navigate, toast, profile } = useApp();
  const canManage = hasPermission('employees.manage');

  const [employee, setEmployee] = useState<EmployeeRow | null>(null);
  const [attendance, setAttendance] = useState<AttendanceRecord[]>([]);
  const [performance, setPerformance] = useState<PerformanceRecordRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [editOpen, setEditOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const emp = await fetchEmployee(employeeId);
      if (!emp) {
        setError('Employee not found or your account is not authorized to view this record.');
        return;
      }
      setEmployee(emp);
      const since = new Date(Date.now() - 30 * 86400000).toISOString().slice(0, 10);
      const [att, perf] = await Promise.all([
        fetchEmployeeAttendance(employeeId, since),
        fetchPerformance(employeeId),
      ]);
      setAttendance(att);
      setPerformance(perf);
    } catch (err) {
      setError(toAppError(err, 'Could not load the employee.').friendly);
    } finally {
      setLoading(false);
    }
  }, [employeeId]);

  useEffect(() => {
    void load();
  }, [load]);

  if (loading) return <Spinner label="Loading employee..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!employee) return null;

  const attCounts: Record<string, number> = {};
  for (const a of attendance) attCounts[a.status] = (attCounts[a.status] ?? 0) + 1;

  return (
    <div className="screen">
      <Card className="employee-hero">
        <div className="employee-hero-head">
          <div className="avatar lg">
            {employee.first_name.charAt(0)}
            {employee.last_name.charAt(0)}
          </div>
          <Badge
            text={labelOf(EMPLOYMENT_STATUSES, employee.employment_status)}
            tone={STATUS_TONES[employee.employment_status] ?? 'muted'}
          />
        </div>
        <h2>{employee.first_name} {employee.last_name}</h2>
        <p className="employee-hero-meta">
          {employee.employee_number} · {employee.position}
          {employee.departments ? ` · ${employee.departments.name}` : ''}
        </p>
        <p className="employee-hero-meta">
          {employee.factories ? employee.factories.name : ''}
        </p>
        {canManage ? (
          <button className="btn btn-primary btn-block" onClick={() => setEditOpen(true)}>
            Edit Employee
          </button>
        ) : null}
      </Card>

      <Card title="Employment Information">
        <ul className="detail-list">
          <li><span>Employee Number</span><strong>{employee.employee_number}</strong></li>
          <li><span>Factory</span><strong>{employee.factories?.name ?? '—'}</strong></li>
          <li><span>Department</span><strong>{employee.departments?.name ?? 'Not assigned'}</strong></li>
          <li><span>Position</span><strong>{employee.position}</strong></li>
          <li>
            <span>Supervisor</span>
            <strong>
              {employee.supervisor
                ? `${employee.supervisor.first_name} ${employee.supervisor.last_name}`
                : 'None'}
            </strong>
          </li>
          <li><span>Date Joined</span><strong>{employee.date_joined ?? '—'}</strong></li>
          <li><span>Status</span><strong>{labelOf(EMPLOYMENT_STATUSES, employee.employment_status)}</strong></li>
        </ul>
      </Card>

      <Card title="Personal Information">
        <ul className="detail-list">
          <li><span>Gender</span><strong>{employee.gender ? labelOf(GENDERS, employee.gender) : '—'}</strong></li>
          <li><span>Date of Birth</span><strong>{employee.date_of_birth ?? '—'}</strong></li>
          <li><span>Phone</span><strong>{employee.phone ?? '—'}</strong></li>
          <li><span>Email</span><strong>{employee.email ?? '—'}</strong></li>
          <li><span>Address</span><strong>{employee.address ?? '—'}</strong></li>
          <li><span>Emergency Contact</span><strong>{employee.emergency_contact ?? '—'}</strong></li>
        </ul>
      </Card>

      <Card title="Attendance — Last 30 Days">
        {attendance.length === 0 ? (
          <p className="card-note">No attendance records in the last 30 days.</p>
        ) : (
          <>
            <div className="summary-chips">
              {ATTENDANCE_STATUSES.filter((s) => attCounts[s.value]).map((s) => (
                <span key={s.value} className={`chip chip-${s.value}`}>
                  {s.label}: {attCounts[s.value]}
                </span>
              ))}
            </div>
            <ul className="mini-list">
              {attendance.slice(0, 8).map((a) => (
                <li key={a.id}>
                  <span>{a.work_date}</span>
                  <strong>{labelOf(ATTENDANCE_STATUSES, a.status)}</strong>
                  {a.is_correction ? <em className="correction-tag">corrected</em> : null}
                </li>
              ))}
            </ul>
          </>
        )}
      </Card>

      <Card title="Performance Reviews">
        {performance.length === 0 ? (
          <p className="card-note">No performance reviews recorded yet.</p>
        ) : (
          <ul className="mini-list">
            {performance.map((p) => (
              <li key={p.id}>
                <span>{p.review_period}</span>
                <Badge
                  text={labelOf(PERFORMANCE_STATUSES, p.performance_status)}
                  tone={PERF_TONES[p.performance_status] ?? 'muted'}
                />
              </li>
            ))}
          </ul>
        )}
      </Card>

      {hasPermission('users_roles.view') ? (
        <Card title="Application Account">
          <p className="card-note">
            {employee.user_id
              ? 'This employee is linked to an application login account.'
              : 'This employee does not have an application login account. Employee records and user accounts are separate.'}
          </p>
        </Card>
      ) : null}

      <button className="btn btn-block" onClick={() => navigate('/employees')}>
        <Icon name="chevron" size={16} className="flip-h" />
        Back to Employees
      </button>

      {editOpen ? (
        <EmployeeFormModal
          open
          editing={employee}
          defaultFactoryId={employee.factory_id}
          canChooseFactory={false}
          onClose={() => setEditOpen(false)}
          onSaved={() => {
            setEditOpen(false);
            void load();
            toast('info', `Saved by ${profile?.full_name ?? 'you'}`);
          }}
          toast={toast}
        />
      ) : null}
    </div>
  );
}
