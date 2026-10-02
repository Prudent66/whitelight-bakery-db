import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  createWarehouseLocation,
  fetchFactories,
  fetchWarehouseLocations,
  fetchWarehouses,
  toAppError,
} from '../lib/api';
import { Card, EmptyState, ErrorBox, Field, Modal, SearchInput, Spinner, Badge } from '../components/ui';
import { Icon } from '../components/Icon';
import type { FactoryRow, Warehouse, WarehouseLocation } from '../types';

export function WarehousesScreen() {
  const { hasPermission, toast } = useApp();
  const canManage = hasPermission('warehouses.manage');
  const [warehouses, setWarehouses] = useState<Warehouse[]>([]);
  const [factories, setFactories] = useState<FactoryRow[]>([]);
  const [locations, setLocations] = useState<Record<string, WarehouseLocation[]>>({});
  const [open, setOpen] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [addFor, setAddFor] = useState<Warehouse | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [w, f] = await Promise.all([fetchWarehouses(), fetchFactories()]);
      setWarehouses(w);
      setFactories(f);
    } catch (err) {
      setError(toAppError(err, 'Could not load warehouses.').friendly);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function toggle(id: string) {
    if (open === id) {
      setOpen(null);
      return;
    }
    setOpen(id);
    if (!locations[id]) {
      try {
        const list = await fetchWarehouseLocations(id);
        setLocations((prev) => ({ ...prev, [id]: list }));
      } catch (err) {
        toast('error', toAppError(err, 'Could not load locations.').friendly);
      }
    }
  }

  const factoryName = (id: string) => factories.find((f) => f.id === id)?.name ?? '';
  const q = query.trim().toLowerCase();
  const filtered = warehouses.filter(
    (w) =>
      !q ||
      w.name.toLowerCase().includes(q) ||
      w.code.toLowerCase().includes(q) ||
      factoryName(w.factory_id).toLowerCase().includes(q),
  );

  return (
    <div className="screen">
      <SearchInput value={query} onChange={setQuery} placeholder="Search warehouses" />

      {loading ? (
        <Spinner label="Loading warehouses..." />
      ) : error ? (
        <ErrorBox text={error} onRetry={load} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="database" title="No warehouses found" />
      ) : (
        <ul className="row-list">
          {filtered.map((w) => (
            <li key={w.id} className="warehouse-block">
              <div className="warehouse-row">
                <button className="row-main" onClick={() => toggle(w.id)}>
                  <strong>{w.name}</strong>
                  <span>
                    {w.code} · {factoryName(w.factory_id)}
                    {w.location ? ` · ${w.location}` : ''}
                  </span>
                </button>
                <Badge text={w.status} tone={w.status === 'active' ? 'success' : 'muted'} />
                <button className="icon-btn" onClick={() => toggle(w.id)} aria-label="Toggle locations">
                  <Icon name="chevron" size={16} className={open === w.id ? 'rotate-90' : ''} />
                </button>
              </div>
              {open === w.id ? (
                <div className="location-list">
                  {(locations[w.id] ?? []).length === 0 ? (
                    <p className="card-note">No locations yet.</p>
                  ) : (
                    (locations[w.id] ?? []).map((l) => (
                      <div key={l.id} className="tree-leaf">
                        <Icon name="box" size={13} />
                        {l.name}
                        <Badge text={l.status} tone={l.status === 'active' ? 'success' : 'muted'} />
                      </div>
                    ))
                  )}
                  {canManage ? (
                    <button className="btn btn-sm" onClick={() => setAddFor(w)}>
                      Add Location
                    </button>
                  ) : null}
                </div>
              ) : null}
            </li>
          ))}
        </ul>
      )}

      <Card>
        <p className="card-note">
          Hierarchy: Factory → Warehouse → Location. Inventory balances and lots attach to
          these locations and are tracked in the Inventory module.
        </p>
      </Card>

      {addFor ? (
        <AddLocationModal
          warehouse={addFor}
          onClose={() => setAddFor(null)}
          onSaved={async () => {
            setAddFor(null);
            setLocations((prev) => {
              const next = { ...prev };
              delete next[addFor.id];
              return next;
            });
            setOpen(addFor.id);
            await load();
          }}
          toast={toast}
        />
      ) : null}
    </div>
  );
}

function AddLocationModal({
  warehouse,
  onClose,
  onSaved,
  toast,
}: {
  warehouse: Warehouse;
  onClose: () => void;
  onSaved: () => Promise<void> | void;
  toast: (kind: 'success' | 'error' | 'info', text: string) => void;
}) {
  const [name, setName] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function save() {
    setFormError(null);
    if (!name.trim()) { setFormError('Location name is required.'); return; }
    setSaving(true);
    try {
      await createWarehouseLocation(warehouse.id, name.trim());
      toast('success', 'Location created.');
      await onSaved();
    } catch (err) {
      setFormError(toAppError(err, 'Could not create the location.').friendly);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open title={`Add Location — ${warehouse.name}`} onClose={onClose}>
      {formError ? <div className="error-box">{formError}</div> : null}
      <Field label="Location Name *" hint="e.g. Packaging Section, Maintenance Section">
        <input value={name} onChange={(e) => setName(e.target.value)} />
      </Field>
      <div className="btn-row">
        <button className="btn" onClick={onClose} disabled={saving}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={saving}>
          {saving ? 'Saving...' : 'Create Location'}
        </button>
      </div>
    </Modal>
  );
}
