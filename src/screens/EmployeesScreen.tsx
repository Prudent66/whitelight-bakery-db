import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchDepartments,
  fetchEmployees,
  toAppError,
} from '../lib/api';
import { Badge, EmptyState, ErrorBox, SearchInput, Spinner } from '../components/ui';
import { EmployeeFormModal } from '../components/EmployeeForm';
import { EMPLOYMENT_STATUSES, JOB_POSITIONS, labelOf } from '../constants';
import type { EmployeeRow } from '../types';

const STATUS_TONES: Record<string, 'success' | 'warn' | 'danger' | 'muted'> = {
  active: 'success',
  on_leave: 'warn',
  suspended: 'danger',
  resigned: 'muted',
  terminated: 'danger',
  retired: 'muted',
};

export function EmployeesScreen() {
  const { scope, factories, hasPermission, navigate, toast } = useApp();
  const canManage = hasPermission('employees.manage');

  const [rows, setRows] = useState<EmployeeRow[]>([]);
  const [departments, setDepartments] = useState<{ id: string; name: string }[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [deptFilter, setDeptFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [positionFilter, setPositionFilter] = useState('');
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<EmployeeRow | null>(null);

  const factoryIds =
    scope.type === 'all'
      ? factories.map((f) => f.id)
      : scope.type === 'factory'
        ? [scope.factoryId]
        : scope.factoryIds;

  const load = useCallback(
    async (nextPage: number, append: boolean) => {
      setLoading(true);
      setError(null);
      try {
        const { rows: data, hasMore: more } = await fetchEmployees({
          factoryIds,
          departmentId: deptFilter || undefined,
          status: statusFilter || undefined,
          position: positionFilter || undefined,
          search: search || undefined,
          page: nextPage,
        });
        setRows((prev) => (append ? [...prev, ...data] : data));
        setHasMore(more);
        setPage(nextPage);
      } catch (err) {
        setError(toAppError(err, 'Could not load employees.').friendly);
      } finally {
        setLoading(false);
      }
    },
    [factoryIds.join(','), deptFilter, statusFilter, positionFilter, search],
  );

  useEffect(() => {
    void load(0, false);
  }, [load]);

  useEffect(() => {
    void (async () => {
      try {
        const depts = await fetchDepartments();
        setDepartments(depts.map((d) => ({ id: d.id, name: d.name })));
      } catch {
        // filter dropdown stays empty; list still works
      }
    })();
  }, []);

  async function handleSaved() {
    setFormOpen(false);
    setEditing(null);
    await load(0, false);
  }

  const activeFilters =
    [deptFilter, statusFilter, positionFilter, search].filter(Boolean).length;

  return (
    <div className="screen">
      <SearchInput value={search} onChange={setSearch} placeholder="Search name, number, phone or email" />

      <div className="filter-bar">
        {scope.type === 'all' || scope.type === 'multi' ? (
          <select value={''} onChange={() => undefined} disabled className="filter-static">
            <option>All Factories</option>
          </select>
        ) : null}
        <select value={deptFilter} onChange={(e) => setDeptFilter(e.target.value)}>
          <option value="">All Departments</option>
          {departments.map((d) => (
            <option key={d.id} value={d.id}>{d.name}</option>
          ))}
        </select>
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
          <option value="">All Statuses</option>
          {EMPLOYMENT_STATUSES.map((s) => (
            <option key={s.value} value={s.value}>{s.label}</option>
          ))}
        </select>
        <select value={positionFilter} onChange={(e) => setPositionFilter(e.target.value)}>
          <option value="">All Positions</option>
          {JOB_POSITIONS.map((p) => (
            <option key={p} value={p}>{p}</option>
          ))}
        </select>
        {activeFilters > 0 ? (
          <button
            className="btn btn-sm"
            onClick={() => {
              setDeptFilter('');
              setStatusFilter('');
              setPositionFilter('');
              setSearch('');
            }}
          >
            Clear ({activeFilters})
          </button>
        ) : null}
      </div>

      {canManage ? (
        <button
          className="btn btn-primary btn-block"
          onClick={() => {
            setEditing(null);
            setFormOpen(true);
          }}
        >
          Add Employee
        </button>
      ) : null}

      {loading && rows.length === 0 ? (
        <Spinner label="Loading employees..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={() => load(0, false)} />
      ) : rows.length === 0 ? (
        <EmptyState
          icon="users"
          title="No employees found"
          text={
            activeFilters
              ? 'Try clearing filters or a different search term.'
              : 'No employee records are visible for your scope yet.'
          }
        />
      ) : (
        <ul className="row-list">
          {rows.map((e) => (
            <li key={e.id}>
              <button className="row" onClick={() => navigate('/employees', e.id)}>
                <div className="avatar">{e.first_name.charAt(0)}{e.last_name.charAt(0)}</div>
                <div className="row-main">
                  <strong>{e.first_name} {e.last_name}</strong>
                  <span>
                    {e.employee_number} · {e.position}
                    {e.departments ? ` · ${e.departments.name}` : ''}
                    {e.factories && (scope.type === 'all' || scope.type === 'multi')
                      ? ` · ${e.factories.name}`
                      : ''}
                  </span>
                </div>
                <Badge
                  text={labelOf(EMPLOYMENT_STATUSES, e.employment_status)}
                  tone={STATUS_TONES[e.employment_status] ?? 'muted'}
                />
              </button>
            </li>
          ))}
        </ul>
      )}

      {hasMore && !loading ? (
        <button className="btn btn-block" onClick={() => load(page + 1, true)}>
          Load More
        </button>
      ) : null}
      {loading && rows.length > 0 ? <Spinner /> : null}

      {formOpen ? (
        <EmployeeFormModal
          open
          editing={editing}
          defaultFactoryId={factoryIds.length === 1 ? factoryIds[0] : null}
          canChooseFactory={factoryIds.length !== 1}
          onClose={() => {
            setFormOpen(false);
            setEditing(null);
          }}
          onSaved={handleSaved}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

export { STATUS_TONES };
