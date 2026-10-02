import { useApp } from '../context/AppContext';
import { findModule } from '../modules';
import { Icon } from '../components/Icon';

export function PlaceholderScreen({ path }: { path: string }) {
  const { navigate } = useApp();
  const module = findModule(path);

  return (
    <div className="screen">
      <div className="placeholder-card">
        <div className="placeholder-icon">
          <Icon name={module?.icon ?? 'grid'} size={30} />
        </div>
        <h2>{module?.title ?? 'Module'}</h2>
        <span className="phase-chip">Planned for Phase {module?.phase ?? '?'}</span>
        <p>
          This module is part of the agreed development roadmap and is not implemented yet.
          It has been intentionally left unconnected so that no fake or hard-coded data is
          displayed. It will be delivered against the same centralized database in its own
          phase.
        </p>
        <button className="btn btn-primary" onClick={() => navigate('/dashboard')}>
          Back to Dashboard
        </button>
      </div>
    </div>
  );
}
