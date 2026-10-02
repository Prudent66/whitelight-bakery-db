import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import {
  fetchFactories,
  fetchWarehouseLocations,
  fetchWarehouses,
  toAppError,
} from '../lib/api';
import { Card, EmptyState, ErrorBox, Spinner } from '../components/ui';
import { Icon } from '../components/Icon';
import type { FactoryRow, Warehouse, WarehouseLocation } from '../types';

export function DatabaseOverviewScreen() {
  const { navigate } = useApp();
  const [factories, setFactories] = useState<FactoryRow[]>([]);
  const [locations, setLocations] = useState<Record<string, WarehouseLocation[]>>({});
  const [openWarehouse, setOpenWarehouse] = useState<string | null>(null);
  const [warehouses, setWarehouses] = useState<Warehouse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const facs = await fetchFactories();
      setFactories(facs);
      setWarehouses(await fetchWarehouses());
    } catch (err) {
      setError(toAppError(err, 'Could not load the database overview.').friendly);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function toggleWarehouse(id: string) {
    if (openWarehouse === id) {
      setOpenWarehouse(null);
      return;
    }
    setOpenWarehouse(id);
    if (!locations[id]) {
      try {
        const locs = await fetchWarehouseLocations(id);
        setLocations((prev) => ({ ...prev, [id]: locs }));
      } catch (err) {
        setError(toAppError(err, 'Could not load warehouse locations.').friendly);
      }
    }
  }

  const totalWarehouses = warehouses.length;
  const totalLocations = Object.values(locations).reduce((n, ls) => n + ls.length, 0);

  if (loading) return <Spinner label="Loading database overview..." />;
  if (error) return <ErrorBox text={error} onRetry={load} />;

  return (
    <div className="screen">
      <Card title="Company Totals">
        <div className="overview-grid">
          <div className="overview-cell">
            <strong>{factories.length}</strong>
            <span>Factories</span>
          </div>
          <div className="overview-cell">
            <strong>{totalWarehouses}</strong>
            <span>Warehouses</span>
          </div>
          <div className="overview-cell">
            <strong>{totalLocations || '—'}</strong>
            <span>Locations (loaded)</span>
          </div>
          <div className="overview-cell">
            <strong>0</strong>
            <span>Products · Phase 3</span>
          </div>
          <div className="overview-cell">
            <strong>0</strong>
            <span>Raw Materials · Phase 3</span>
          </div>
          <div className="overview-cell">
            <strong>—</strong>
            <span>Inventory Value · Phase 4</span>
          </div>
          <div className="overview-cell">
            <strong>0</strong>
            <span>Customers · Phase 7</span>
          </div>
          <div className="overview-cell">
            <strong>0</strong>
            <span>Suppliers · Phase 5</span>
          </div>
          <div className="overview-cell">
            <strong>0</strong>
            <span>Sales · Phase 7</span>
          </div>
          <div className="overview-cell">
            <strong>0</strong>
            <span>Production Batches · Phase 6</span>
          </div>
          <div className="overview-cell danger">
            <strong>—</strong>
            <span>Outstanding Balances · Phase 7</span>
          </div>
        </div>
        <p className="card-note">
          Counts show real records only. Zero means the module has not recorded data yet;
          a dash means the module is delivered in a later phase.
        </p>
      </Card>

      <Card title="Drill-down">
        <p className="card-note">Company → Factory → Warehouse → Locations</p>
        {factories.length === 0 ? (
          <EmptyState icon="database" title="No factories visible" />
        ) : (
          <ul className="tree-list">
            {factories.map((f) => (
              <li key={f.id}>
                <button className="tree-item" onClick={() => navigate('/factories', f.id)}>
                  <Icon name="factory" size={16} />
                  <strong>{f.name}</strong>
                  <span className="tree-count">
                    {warehouses.filter((w) => w.factory_id === f.id).length} WH
                  </span>
                  <Icon name="chevron" size={14} className="row-chevron" />
                </button>
                <ul>
                  {warehouses
                    .filter((w) => w.factory_id === f.id)
                    .map((w) => (
                      <li key={w.id}>
                        <button className="tree-item sub" onClick={() => toggleWarehouse(w.id)}>
                          <Icon name="database" size={15} />
                          <span>{w.name}</span>
                          <span className="tree-count">
                            {locations[w.id]?.length ?? (openWarehouse === w.id ? '...' : '')}
                          </span>
                        </button>
                        {openWarehouse === w.id && locations[w.id] ? (
                          <ul>
                            {locations[w.id].length === 0 ? (
                              <li className="tree-leaf empty">No locations</li>
                            ) : (
                              locations[w.id].map((l) => (
                                <li key={l.id} className="tree-leaf">
                                  <Icon name="box" size={13} />
                                  {l.name}
                                </li>
                              ))
                            )}
                          </ul>
                        ) : null}
                      </li>
                    ))}
                </ul>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
}
