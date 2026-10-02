import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchAllProfiles,
  fetchRoles,
  logAudit,
  setFactoryAccess,
  updateProfile,
  toAppError,
} from '../lib/api';
import { Card, EmptyState, ErrorBox, Modal, SearchInput, Spinner, Badge, Field } from '../components/ui';
import type { ProfileRow, ProfileStatus } from '../types';

export function UsersRolesScreen() {
  const { toast, refreshAccount } = useApp();
  const [users, setUsers] = useState<ProfileRow[]>([]);
  const [roles, setRoles] = useState<{ id: string; code: string; name: string }[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [editing, setEditing] = useState<ProfileRow | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [u, r] = await Promise.all([fetchAllProfiles(), fetchRoles()]);
      setUsers(u);
      setRoles(r.map((x) => ({ id: x.id, code: x.code, name: x.name })));
    } catch (err) {
      setError(toAppError(err, 'Could not load users.').friendly);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const q = query.trim().toLowerCase();
  const filtered = users.filter(
    (u) =>
      !q ||
      (u.email ?? '').toLowerCase().includes(q) ||
      u.full_name.toLowerCase().includes(q) ||
      (u.roles?.name ?? '').toLowerCase().includes(q),
  );

  return (
    <div className="screen">
      <SearchInput value={query} onChange={setQuery} placeholder="Search users by email, name or role" />

      {loading ? (
        <Spinner label="Loading users..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="users" title="No user accounts" text="New sign-ups appear here for activation." />
      ) : (
        <ul className="row-list">
          {filtered.map((u) => (
            <li key={u.id}>
              <button className="row" onClick={() => setEditing(u)}>
                <div className="avatar">{(u.full_name || u.email || 'U').charAt(0).toUpperCase()}</div>
                <div className="row-main">
                  <strong>{u.full_name || u.email}</strong>
                  <span>
                    {u.roles?.name ?? 'No role'}
                    {u.home_factory ? ` · ${u.home_factory.name}` : ''}
                    {u.factory_access.length ? ` · +${u.factory_access.length} factories` : ''}
                  </span>
                </div>
                <Badge
                  text={u.status}
                  tone={u.status === 'active' ? 'success' : u.status === 'suspended' ? 'danger' : 'warn'}
                />
              </button>
            </li>
          ))}
        </ul>
      )}

      <Card title="Roles">
        <ul className="chip-list">
          {roles.map((r) => (
            <li key={r.id} className="chip">
              {r.name}
            </li>
          ))}
        </ul>
        <p className="card-note">
          Role permissions are enforced in the database. Manage each user's role, factory
          assignment and status by tapping their row.
        </p>
      </Card>

      {editing ? (
        <EditUserModal
          user={editing}
          roles={roles}
          onClose={() => setEditing(null)}
          onSaved={async () => {
            setEditing(null);
            await load();
            await refreshAccount();
          }}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

function EditUserModal({
  user,
  roles,
  onClose,
  onSaved,
  toast,
}: {
  user: ProfileRow;
  roles: { id: string; code: string; name: string }[];
  onClose: () => void;
  onSaved: () => Promise<void>;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const { factories } = useApp();
  const [roleId, setRoleId] = useState(user.role_id ?? '');
  const [factoryId, setFactoryId] = useState(user.factory_id ?? '');
  const [status, setStatus] = useState<ProfileStatus>(user.status);
  const [access, setAccess] = useState<Set<string>>(
    new Set(user.factory_access.map((a) => a.factory_id)),
  );
  const [saving, setSaving] = useState(false);

  async function save() {
    setSaving(true);
    try {
      const previous = {
        role: user.roles?.name ?? null,
        factory: user.home_factory?.name ?? null,
        status: user.status,
      };
      await updateProfile(user.id, {
        role_id: roleId || null,
        factory_id: factoryId || null,
        status,
      });
      await setFactoryAccess(user.id, [...access]);
      await logAudit({
        action: 'update',
        module: 'users_roles',
        record_id: user.id,
        previous_value: previous,
        new_value: {
          email: user.email,
          status,
          factory_access_count: access.size,
        },
      });
      toast('success', 'Account updated.');
      await onSaved();
    } catch (err) {
      toast('error', toAppError(err, 'Could not save the account.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title={`Edit ${user.full_name || user.email}`} onClose={onClose} wide>
      <Field label="Role">
        <select value={roleId} onChange={(e) => setRoleId(e.target.value)}>
          <option value="">— No role —</option>
          {roles.map((r) => (
            <option key={r.id} value={r.id}>
              {r.name}
            </option>
          ))}
        </select>
      </Field>

      <Field label="Home Factory">
        <select value={factoryId} onChange={(e) => setFactoryId(e.target.value)}>
          <option value="">— None —</option>
          {factories.map((f) => (
            <option key={f.id} value={f.id}>
              {f.name}
            </option>
          ))}
        </select>
      </Field>

      <Field label="Account Status" hint="Users cannot sign in productively until active.">
        <select value={status} onChange={(e) => setStatus(e.target.value as ProfileStatus)}>
          <option value="active">Active</option>
          <option value="inactive">Inactive</option>
          <option value="suspended">Suspended</option>
        </select>
      </Field>

      <Field label="Factory Access" hint="Grants access to additional factories beyond the home factory.">
        <div className="check-list">
          {factories.map((f) => (
            <label key={f.id} className="check-row">
              <input
                type="checkbox"
                checked={access.has(f.id)}
                onChange={(e) => {
                  const next = new Set(access);
                  if (e.target.checked) next.add(f.id);
                  else next.delete(f.id);
                  setAccess(next);
                }}
              />
              <span>{f.name}</span>
            </label>
          ))}
        </div>
      </Field>

      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>
          Cancel
        </button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Save Changes'}
        </button>
      </div>
    </Modal>
  );
}
