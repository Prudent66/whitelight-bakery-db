import { useState, type ReactNode } from 'react';
import { useApp } from '../context/AppContext';
import { findModule, MODULES } from '../modules';
import { Icon } from './Icon';
import { scopeLabelText } from './scopeLabel';

const SECTION_LABELS: Record<string, string> = {
  overview: 'Overview',
  operations: 'Operations',
  business: 'Business',
  admin: 'Administration',
};

function Drawer({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { profile, hasPermission, navigate, route } = useApp();
  const sections = ['overview', 'operations', 'business', 'admin'];

  return (
    <div className={`drawer-backdrop ${open ? 'open' : ''}`} onClick={onClose}>
      <nav className={`drawer ${open ? 'open' : ''}`} onClick={(e) => e.stopPropagation()} aria-label="Main navigation">
        <div className="drawer-head">
          <div className="drawer-logo">WB</div>
          <div>
            <strong>Whitelight Bakery</strong>
            <span>Database</span>
          </div>
          <button className="icon-btn" onClick={onClose} aria-label="Close menu">
            <Icon name="x" size={18} />
          </button>
        </div>
        {profile ? (
          <div className="drawer-user">
            <span className="drawer-user-name">{profile.full_name || profile.email}</span>
            <span className="drawer-user-role">
              {profile.roles?.name ?? 'No role assigned'}
            </span>
          </div>
        ) : null}

        {sections.map((section) => {
          const mods = MODULES.filter(
            (m) => m.section === section && hasPermission(m.permission),
          );
          if (!mods.length) return null;
          return (
            <div key={section} className="drawer-section">
              <span className="drawer-section-label">{SECTION_LABELS[section]}</span>
              {mods.map((m) => {
                const active = route.path === m.path;
                return (
                  <button
                    key={m.path}
                    className={`drawer-item ${active ? 'active' : ''}`}
                    onClick={() => {
                      navigate(m.path);
                      onClose();
                    }}
                  >
                    <Icon name={m.icon} size={18} />
                    <span>{m.title}</span>
                    {!m.implemented ? <em className="drawer-phase">Phase {m.phase}</em> : null}
                    <Icon name="chevron" size={14} className="drawer-chevron" />
                  </button>
                );
              })}
            </div>
          );
        })}
      </nav>
    </div>
  );
}

export function Shell({ children }: { children: ReactNode }) {
  const { route, navigate, hasPermission, isOwner, profile, scope, factories } = useApp();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const module = findModule(route.path);
  const title = route.path === '/factories' && route.param ? 'Factory Details' : module?.title ?? 'Whitelight Bakery';

  const bottomNav = [
    { path: '/dashboard', title: 'Home', icon: 'grid', perm: 'dashboard.view' },
    { path: '/factories', title: 'Factories', icon: 'factory', perm: 'factories.view' },
    isOwner
      ? { path: '/database', title: 'Database', icon: 'database', perm: 'database_overview.view' }
      : { path: '/warehouses', title: 'Warehouses', icon: 'database', perm: 'warehouses.view' },
    { path: '/settings', title: 'Settings', icon: 'gear', perm: 'settings.view' },
  ].filter((i) => hasPermission(i.perm));

  return (
    <div className="shell">
      <Drawer open={drawerOpen} onClose={() => setDrawerOpen(false)} />

      <header className="app-header">
        <button className="icon-btn" onClick={() => setDrawerOpen(true)} aria-label="Open menu">
          <Icon name="menu" size={20} />
        </button>
        <div className="app-header-title">
          <h1>{title}</h1>
          {route.path === '/dashboard' ? (
            <span className="scope-chip">{scopeLabelText(scope, factories)}</span>
          ) : null}
        </div>
        <button
          className="icon-btn avatar-btn"
          onClick={() => navigate('/settings')}
          aria-label="Account"
        >
          {(profile?.full_name || profile?.email || 'U').charAt(0).toUpperCase()}
        </button>
      </header>

      <main className="app-main">{children}</main>

      <nav className="bottom-nav" aria-label="Primary">
        {bottomNav.map((item) => (
          <button
            key={item.path}
            className={`bottom-nav-item ${route.path === item.path ? 'active' : ''}`}
            onClick={() => navigate(item.path)}
          >
            <Icon name={item.icon} size={20} />
            <span>{item.title}</span>
          </button>
        ))}
      </nav>
    </div>
  );
}
