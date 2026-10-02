import { useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  createEmployee,
  fetchDepartments,
  fetchEmployees,
  fetchFactory,
  toAppError,
  updateEmployee,
} from '../lib/api';
import { Field, Modal } from './ui';
import { EMPLOYMENT_STATUSES, GENDERS, JOB_POSITIONS } from '../constants';
import type { Employee, EmployeeRow } from '../types';

export type EmployeeFormValues = Omit<
  Employee,
  'id' | 'employee_number' | 'created_at' | 'updated_at' | 'factory_id'
> & { factory_id: string | null };

function emptyValues(defaultFactoryId: string | null): EmployeeFormValues {
  return {
    factory_id: defaultFactoryId,
    department_id: null,
    supervisor_id: null,
    user_id: null,
    first_name: '',
    last_name: '',
    gender: null,
    date_of_birth: null,
    phone: null,
    email: null,
    address: null,
    date_joined: new Date().toISOString().slice(0, 10),
    position: 'Worker',
    employment_status: 'active',
    emergency_contact: null,
    notes: null,
  };
}

export function EmployeeFormModal({
  open,
  editing,
  defaultFactoryId,
  canChooseFactory,
  onClose,
  onSaved,
  toast,
}: {
  open: boolean;
  editing: Employee | null;
  defaultFactoryId: string | null;
  canChooseFactory: boolean;
  onClose: () => void;
  onSaved: () => void;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const { factories } = useApp();
  const [departments, setDepartments] = useState<{ id: string; name: string }[]>([]);
  const [supervisors, setSupervisors] = useState<
    Pick<EmployeeRow, 'id' | 'first_name' | 'last_name' | 'factory_id'>[]
  >([]);
  const [factoryName, setFactoryName] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [values, setValues] = useState<EmployeeFormValues>(() => emptyValues(defaultFactoryId));

  useEffect(() => {
    if (!open) return;
    setValues(
      editing
        ? {
            factory_id: editing.factory_id,
            department_id: editing.department_id,
            supervisor_id: editing.supervisor_id,
            user_id: editing.user_id,
            first_name: editing.first_name,
            last_name: editing.last_name,
            gender: editing.gender,
            date_of_birth: editing.date_of_birth,
            phone: editing.phone,
            email: editing.email,
            address: editing.address,
            date_joined: editing.date_joined,
            position: editing.position,
            employment_status: editing.employment_status,
            emergency_contact: editing.emergency_contact,
            notes: editing.notes,
          }
        : emptyValues(defaultFactoryId),
    );
    setFormError(null);
    void (async () => {
      try {
        const [depts, emps] = await Promise.all([
          fetchDepartments(),
          fetchEmployees({ factoryIds: [], pageSize: 100 }),
        ]);
        setDepartments(depts.map((d) => ({ id: d.id, name: d.name })));
        setSupervisors(emps.rows);
      } catch (err) {
        toast('error', toAppError(err, 'Could not load form options.').friendly);
      }
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, editing]);

  useEffect(() => {
    let active = true;
    if (canChooseFactory && values.factory_id) {
      const cached = factories.find((f) => f.id === values.factory_id);
      if (cached) {
        setFactoryName(cached.name);
      } else {
        void fetchFactory(values.factory_id).then((f) => {
          if (active) setFactoryName(f?.name ?? '');
        });
      }
    }
    return () => {
      active = false;
    };
  }, [values.factory_id, canChooseFactory, factories]);

  function set<K extends keyof EmployeeFormValues>(key: K, v: EmployeeFormValues[K]) {
    setValues((prev) => ({ ...prev, [key]: v }));
  }

  async function save() {
    setFormError(null);
    if (!values.first_name.trim() || !values.last_name.trim()) {
      setFormError('First name and last name are required.');
      return;
    }
    if (!values.factory_id) {
      setFormError('A factory assignment is required.');
      return;
    }
    setSaving(true);
    try {
      const payload = {
        ...values,
        factory_id: values.factory_id!, // validated non-null above
        first_name: values.first_name.trim(),
        last_name: values.last_name.trim(),
        email: values.email?.trim() || null,
        phone: values.phone?.trim() || null,
      };
      if (editing) await updateEmployee(editing.id, payload);
      else await createEmployee(payload);
      toast('success', editing ? 'Employee updated.' : 'Employee created.');
      onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not save the employee.').friendly);
    } finally {
      setSaving(false);
    }
  }

  const factorySupervisors = supervisors.filter(
    (s) => s.factory_id === values.factory_id && s.id !== editing?.id,
  );

  return (
    <Modal
      open={open}
      title={editing ? `Edit ${editing.first_name} ${editing.last_name}` : 'Add Employee'}
      onClose={onClose}
      wide
    >
      {formError ? <div className="error-box">{formError}</div> : null}

      <div className="form-grid">
        <Field label="First Name *">
          <input value={values.first_name} onChange={(e) => set('first_name', e.target.value)} />
        </Field>
        <Field label="Last Name *">
          <input value={values.last_name} onChange={(e) => set('last_name', e.target.value)} />
        </Field>
        <Field label="Factory *">
          {canChooseFactory ? (
            <select
              value={values.factory_id ?? ''}
              onChange={(e) => set('factory_id', e.target.value || null)}
            >
              <option value="">— Select factory —</option>
              {factories.map((f) => (
                <option key={f.id} value={f.id}>{f.name}</option>
              ))}
            </select>
          ) : (
            <input value={factoryName} readOnly disabled />
          )}
        </Field>
        <Field label="Department">
          <select
            value={values.department_id ?? ''}
            onChange={(e) => set('department_id', e.target.value || null)}
          >
            <option value="">— Not assigned —</option>
            {departments.map((d) => (
              <option key={d.id} value={d.id}>{d.name}</option>
            ))}
          </select>
        </Field>
        <Field label="Job Position">
          <select value={values.position} onChange={(e) => set('position', e.target.value)}>
            {JOB_POSITIONS.map((p) => (
              <option key={p} value={p}>{p}</option>
            ))}
          </select>
        </Field>
        <Field label="Employment Status">
          <select
            value={values.employment_status}
            onChange={(e) =>
              set('employment_status', e.target.value as EmployeeFormValues['employment_status'])
            }
          >
            {EMPLOYMENT_STATUSES.map((s) => (
              <option key={s.value} value={s.value}>{s.label}</option>
            ))}
          </select>
        </Field>
        <Field label="Supervisor">
          <select
            value={values.supervisor_id ?? ''}
            onChange={(e) => set('supervisor_id', e.target.value || null)}
          >
            <option value="">— None —</option>
            {factorySupervisors.map((s) => (
              <option key={s.id} value={s.id}>
                {s.first_name} {s.last_name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Gender">
          <select value={values.gender ?? ''} onChange={(e) => set('gender', e.target.value || null)}>
            <option value="">— Not specified —</option>
            {GENDERS.map((g) => (
              <option key={g.value} value={g.value}>{g.label}</option>
            ))}
          </select>
        </Field>
        <Field label="Date of Birth">
          <input
            type="date"
            value={values.date_of_birth ?? ''}
            onChange={(e) => set('date_of_birth', e.target.value || null)}
          />
        </Field>
        <Field label="Date Joined">
          <input
            type="date"
            value={values.date_joined ?? ''}
            onChange={(e) => set('date_joined', e.target.value || null)}
          />
        </Field>
        <Field label="Phone">
          <input value={values.phone ?? ''} onChange={(e) => set('phone', e.target.value)} inputMode="tel" />
        </Field>
        <Field label="Email">
          <input value={values.email ?? ''} onChange={(e) => set('email', e.target.value)} inputMode="email" />
        </Field>
      </div>

      <Field label="Residential Address">
        <input value={values.address ?? ''} onChange={(e) => set('address', e.target.value)} />
      </Field>
      <Field label="Emergency Contact">
        <input
          value={values.emergency_contact ?? ''}
          onChange={(e) => set('emergency_contact', e.target.value)}
          placeholder="Name and phone number"
        />
      </Field>
      <Field label="Notes">
        <textarea value={values.notes ?? ''} onChange={(e) => set('notes', e.target.value)} rows={2} />
      </Field>

      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : editing ? 'Save Changes' : 'Create Employee'}
        </button>
      </div>
    </Modal>
  );
}
