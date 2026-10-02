import { useRef, useState } from 'react';
import { auth } from '../lib/supabase';
import { Icon } from './Icon';
import { ErrorBox } from './ui';

export function LoginScreen() {
  const [error, setError] = useState<string | null>(null);
  const modalRef = useRef<{ close: () => void } | null>(null);

  function openSignIn(initialView: 'signIn' | 'forgotPassword') {
    setError(null);
    try {
      modalRef.current = auth.openSignInModal({
        appName: 'Whitelight Bakery Database',
        primaryColor: '#1E3A8A',
        initialView,
        onSuccess: async () => {
          modalRef.current?.close();
          // Session state is picked up by the auth state listener.
          window.location.hash = '/dashboard';
        },
        onError: (err) => {
          const message = err instanceof Error ? err.message : 'Sign-in failed.';
          setError(message);
        },
      });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not open sign-in.');
    }
  }

  return (
    <div className="login-screen">
      <div className="login-hero">
        <div className="login-logo">WB</div>
        <h1>WHITELIGHT BAKERY</h1>
        <p>Centralized Multi-Factory Business Database</p>
      </div>

      <div className="login-card">
        <h2>Welcome back</h2>
        <p className="login-sub">
          Sign in with your company account to access the Whitelight Bakery Database.
        </p>

        {error ? <ErrorBox text={error} /> : null}

        <button className="btn btn-primary btn-block" onClick={() => openSignIn('signIn')}>
          <Icon name="user" size={18} />
          Sign In
        </button>

        <button className="btn-link" onClick={() => openSignIn('forgotPassword')}>
          Forgot password?
        </button>

        <div className="login-footer">
          <p>
            One centralized database — all seven factories. Your access is enforced by
            role and factory permissions on the server.
          </p>
          <span className="phase-chip">Phase 1 · Foundation</span>
        </div>
      </div>
    </div>
  );
}
