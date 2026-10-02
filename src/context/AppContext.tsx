import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import type { Session } from '@supabase/supabase-js';
import { supabase } from '../lib/supabase';
import {
  fetchFactories,
  fetchOwnProfile,
  fetchPermissionCodes,
  logAudit,
  toAppError,
} from '../lib/api';
import type { FactoryRow, ProfileRow, Scope } from '../types';

export type Route = { path: string; param: string | null };

export type Toast = { id: number; kind: 'success' | 'error' | 'info'; text: string };

type AppState = {
  session: Session | null;
  profile: ProfileRow | null;
  factories: FactoryRow[];
  permissionCodes: Set<string>;
  scope: Scope;
  route: Route;
  initializing: boolean;
  isOwner: boolean;
  loadingData: boolean;
  refreshAccount: () => Promise<void>;
  setScope: (s: Scope) => void;
  navigate: (path: string, param?: string | null) => void;
  toast: (kind: Toast['kind'], text: string) => void;
  toasts: Toast[];
  dismissToast: (id: number) => void;
  hasPermission: (code: string) => boolean;
};

const AppContext = createContext<AppState | null>(null);

function parseHash(): Route {
  const raw = window.location.hash.replace(/^#/, '') || '/dashboard';
  const segments = raw.split('/').filter(Boolean);
  if (segments.length === 0) return { path: '/dashboard', param: null };
  return { path: `/${segments[0]}`, param: segments[1] ?? null };
}

export function AppProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null);
  const [profile, setProfile] = useState<ProfileRow | null>(null);
  const [factories, setFactories] = useState<FactoryRow[]>([]);
  const [permissionCodes, setPermissionCodes] = useState<Set<string>>(new Set());
  const [scope, setScope] = useState<Scope>({ type: 'all' });
  const [route, setRoute] = useState<Route>(parseHash());
  const [initializing, setInitializing] = useState(true);
  const [loadingData, setLoadingData] = useState(false);
  const [toasts, setToasts] = useState<Toast[]>([]);

  const toast = useCallback((kind: Toast['kind'], text: string) => {
    const id = Date.now() + Math.random();
    setToasts((t) => [...t, { id, kind, text }]);
    window.setTimeout(() => setToasts((t) => t.filter((x) => x.id !== id)), 4000);
  }, []);

  const dismissToast = useCallback((id: number) => {
    setToasts((t) => t.filter((x) => x.id !== id));
  }, []);

  const navigate = useCallback((path: string, param: string | null = null) => {
    window.location.hash = param ? `${path}/${param}` : path;
    setRoute({ path, param });
  }, []);

  useEffect(() => {
    const onHash = () => setRoute(parseHash());
    window.addEventListener('hashchange', onHash);
    return () => window.removeEventListener('hashchange', onHash);
  }, []);

  const refreshAccount = useCallback(async () => {
    setLoadingData(true);
    try {
      const { data: userData } = await supabase.auth.getUser();
      if (!userData.user) {
        setProfile(null);
        setPermissionCodes(new Set());
        return;
      }
      const p = await fetchOwnProfile();
      setProfile(p);
      const codes = p?.role_id ? await fetchPermissionCodes(p.role_id) : [];
      setPermissionCodes(new Set(codes));

      const facs = await fetchFactories();
      setFactories(facs);

      // Default scope: owner sees the whole company; factory users are
      // locked to their assigned factory.
      if (p?.roles?.code === 'owner') {
        setScope({ type: 'all' });
      } else if (p?.factory_id) {
        setScope({ type: 'factory', factoryId: p.factory_id });
      } else if (facs.length === 1) {
        setScope({ type: 'factory', factoryId: facs[0].id });
      }
    } catch (err) {
      toast('error', toAppError(err, 'Could not load your account.').friendly);
    } finally {
      setLoadingData(false);
    }
  }, [toast]);

  useEffect(() => {
    let mounted = true;
    (async () => {
      const { data } = await supabase.auth.getSession();
      if (!mounted) return;
      setSession(data.session);
      if (data.session) await refreshAccount();
      setInitializing(false);
    })();

    const { data: sub } = supabase.auth.onAuthStateChange((event, newSession) => {
      setSession(newSession);
      if (event === 'SIGNED_OUT') {
        setProfile(null);
        setPermissionCodes(new Set());
        setFactories([]);
        navigate('/dashboard');
      }
      if (event === 'SIGNED_IN' || event === 'USER_UPDATED') {
        void refreshAccount();
      }
    });

    return () => {
      mounted = false;
      sub.subscription.unsubscribe();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const isOwner = profile?.roles?.code === 'owner' && profile.status === 'active';

  const hasPermission = useCallback(
    (code: string) => permissionCodes.has(code),
    [permissionCodes],
  );

  const value = useMemo<AppState>(
    () => ({
      session,
      profile,
      factories,
      permissionCodes,
      scope,
      route,
      initializing,
      isOwner,
      loadingData,
      refreshAccount,
      setScope: (s: Scope) => setScope(s),
      navigate,
      toast,
      toasts,
      dismissToast,
      hasPermission,
    }),
    [
      session,
      profile,
      factories,
      permissionCodes,
      scope,
      route,
      initializing,
      isOwner,
      loadingData,
      refreshAccount,
      navigate,
      toast,
      toasts,
      dismissToast,
      hasPermission,
    ],
  );

  return <AppContext.Provider value={value}>{children}</AppContext.Provider>;
}

export function useApp(): AppState {
  const ctx = useContext(AppContext);
  if (!ctx) throw new Error('useApp must be used inside AppProvider');
  return ctx;
}

export { logAudit };
