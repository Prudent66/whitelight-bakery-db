import { useEffect, useState } from 'react';
import { useApp } from '../context/AppContext';
import { Card, ErrorBox, SearchInput, Badge, EmptyState } from '../components/ui';
import { Icon } from '../components/Icon';
import type { FactoryRow } from '../types';

export function FactoriesScreen() {
  const { factories, navigate, loadingData } = useApp();
  const [query, setQuery] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    // factories are loaded with the account; surface any load failure once.
    if (!loadingData && factories.length === 0) {
      setError('No factories are visible to your account. Access is controlled by your role and factory assignment.');
    } else {
      setError(null);
    }
  }, [factories.length, loadingData]);

  const q = query.trim().toLowerCase();
  const filtered = factories.filter(
    (f: FactoryRow) =>
      !q ||
      f.name.toLowerCase().includes(q) ||
      f.code.toLowerCase().includes(q) ||
      (f.city ?? '').toLowerCase().includes(q) ||
      (f.state ?? '').toLowerCase().includes(q),
  );

  return (
    <div className="screen">
      <SearchInput value={query} onChange={setQuery} placeholder="Search factories by name, city or code" />

      {error ? (
        <ErrorBox text={error} />
      ) : filtered.length === 0 ? (
        <EmptyState icon="factory" title="No factories found" text="Try a different search term." />
      ) : (
        <ul className="factory-list">
          {filtered.map((f) => (
            <li key={f.id}>
              <button className="factory-card" onClick={() => navigate('/factories', f.id)}>
                <div className="factory-card-top">
                  <span className="factory-code">{f.code}</span>
                  <Badge text={f.status} tone={f.status === 'active' ? 'success' : 'muted'} />
                </div>
                <strong className="factory-name">{f.name}</strong>
                <span className="factory-meta">
                  {f.city ?? ''}
                  {f.city && f.state ? ', ' : ''}
                  {f.state ?? ''}
                </span>
                <div className="factory-card-foot">
                  <span>
                    {f.warehouses?.length ?? 0} warehouse {(f.warehouses?.length ?? 0) === 1 ? '' : 's'}
                  </span>
                  <span className="factory-view">
                    View details <Icon name="chevron" size={14} />
                  </span>
                </div>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
