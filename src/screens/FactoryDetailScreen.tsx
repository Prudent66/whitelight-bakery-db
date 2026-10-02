import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchFactory,
  fetchWarehouses,
  fetchAllProfiles,
  toAppError,
} from '../lib/api';
import { Card, ErrorBox, Spinner, Badge, EmptyState, ConfirmDialog } from '../components/ui';
import { Icon } from '../components/Icon';
import type { Factory, ProfileRow, Warehouse } from '../types';

export function FactoryDetailScreen({ factoryId }: { factoryId: string }) {
  const { navigate, setScope, isOwner, toast } = useApp();
  const [factory, setFactory] = useState<Factory | null>(null);
  const [warehouses, setWarehouses] = useState<Warehouse[]>([]);
  const [staff, setStaff] = useState<ProfileRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [confirmSwitch, setConfirmSwitch] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const f = await fetchFactory(factoryId);
      if (!f) {
        setError('Factory not found or your account is not authorized to view it.');
        return;
      }
      setFactory(f);
      setWarehouses(await fetchWarehouses(factoryId));
      if (isOwner) {
        const all = await fetchAllProfiles();
        setStaff(all.filter((p) => p.factory_id === factoryId || p.factory_access.some((a) => a.factory_id === factoryId)));
      }
    } catch (err) {
      setError(toAppError(err, 'Could not load this factory.').friendly);
    } finally {
      setLoading(false);
    }
  }, [factoryId, isOwner]);

  useEffect(() => {
    void load();
  }, [load]);

  function switchScope() {
    if (!factory) return;
    setConfirmSwitch(false);
    setScope({ type: 'factory', factoryId: factory.id });
    toast('success', `Scope set to ${factory.name}`);
    navigate('/dashboard');
  }

  if (loading) return <Spinner label="Loading factory..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;
  if (!factory) return null;

  return (
    <div className="screen">
      <Card className="factory-hero">
        <div className="factory-hero-head">
          <span className="factory-code lg">{factory.code}</span>
          <Badge text={factory.status} tone={factory.status === 'active' ? 'success' : 'muted'} />
        </div>
        <h2>{factory.name}</h2>
        <p className="factory-hero-meta">
          {factory.city ?? ''}
          {factory.city && factory.state ? ', ' : ''}
          {factory.state ?? ''}
        </p>
        <div className="factory-hero-stats">
          <div>
            <strong>{warehouses.length}</strong>
            <span>Warehouses</span>
          </div>
          <div>
            <strong>{isOwner ? staff.length : '—'}</strong>
            <span>{isOwner ? 'Linked Accounts' : 'Accounts (Owner)'}</span>
          </div>
          <div>
            <strong>0</strong>
            <span>Employees (Phase 2)</span>
          </div>
        </div>
        {isOwner ? (
          <button className="btn btn-primary btn-block" onClick={() => setConfirmSwitch(true)}>
            Switch Dashboard To This Factory
          </button>
        ) : null}
      </Card>

      <Card title="Warehouses">
        {warehouses.length === 0 ? (
          <EmptyState icon="database" title="No warehouses" text="This factory has no warehouses yet." />
        ) : (
          <ul className="row-list">
            {warehouses.map((w) => (
              <li key={w.id} className="warehouse-row">
                <div className="row-main">
                  <strong>{w.name}</strong>
                  <span>
                    {w.code}
                    {w.location ? ` · ${w.location}` : ''}
                    {w.responsible_person ? ` · Keeper: ${w.responsible_person}` : ''}
                  </span>
                </div>
                <Badge text={w.status} tone={w.status === 'active' ? 'success' : 'muted'} />
              </li>
            ))}
          </ul>
        )}
        <p className="card-note">
          Inventory, lots and stock movements for these warehouses arrive in Phase 4.
        </p>
      </Card>

      {isOwner ? (
        <Card title="Linked User Accounts">
          {staff.length === 0 ? (
            <EmptyState
              icon="users"
              title="No user accounts linked"
              text="Accounts for this factory will appear here once staff are given login access."
            />
          ) : (
            <ul className="row-list">
              {staff.map((s) => (
                <li key={s.id} className="warehouse-row">
                  <div className="row-main">
                    <strong>{s.full_name || s.email}</strong>
                    <span>
                      {s.roles?.name ?? 'No role'}
                      {s.email ? ` · ${s.email}` : ''}
                    </span>
                  </div>
                  <Badge
                    text={s.status}
                    tone={s.status === 'active' ? 'success' : s.status === 'suspended' ? 'danger' : 'muted'}
                  />
                </li>
              ))}
            </ul>
          )}
        </Card>
      ) : null}

      <ConfirmDialog
        open={confirmSwitch}
        title="Switch Dashboard Scope"
        message={`Set the dashboard scope to ${factory.name}? You can switch back to all factories at any time.`}
        confirmLabel="Switch"
        onConfirm={switchScope}
        onCancel={() => setConfirmSwitch(false)}
      />

      <button className="btn btn-block" onClick={() => navigate('/factories')}>
        <Icon name="chevron" size={16} className="flip-h" />
        Back to Factories
      </button>
    </div>
  );
}
