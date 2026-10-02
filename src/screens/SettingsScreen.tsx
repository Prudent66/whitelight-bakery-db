import { useState } from 'react';
import { useApp } from '../context/AppContext';
import { logAudit, toAppError, updateProfile } from '../lib/api';
import { supabase } from '../lib/supabase';
import { Card, ConfirmDialog, ErrorBox, Field } from '../components/ui';

export function SettingsScreen() {
  const { profile, toast, refreshAccount, navigate } = useApp();
  const [fullName, setFullName] = useState(profile?.full_name ?? '');
  const [phone, setPhone] = useState(profile?.phone ?? '');
  const [savingProfile, setSavingProfile] = useState(false);

  const [password, setPassword] = useState('');
  const [password2, setPassword2] = useState('');
  const [pwError, setPwError] = useState<string | null>(null);
  const [savingPw, setSavingPw] = useState(false);

  const [confirmLogout, setConfirmLogout] = useState(false);

  async function saveProfile() {
    if (!profile) return;
    setSavingProfile(true);
    try {
      await updateProfile(profile.id, { full_name: fullName, phone: phone || null });
      await logAudit({
        action: 'update',
        module: 'settings',
        record_id: profile.id,
        new_value: { full_name: fullName, phone: phone || null },
      });
      await refreshAccount();
      toast('success', 'Profile updated.');
    } catch (err) {
      toast('error', toAppError(err, 'Could not update your profile.').friendly);
    } finally {
      setSavingProfile(false);
    }
  }

  async function changePassword() {
    setPwError(null);
    if (password.length < 8) {
      setPwError('Password must be at least 8 characters.');
      return;
    }
    if (password !== password2) {
      setPwError('Passwords do not match.');
      return;
    }
    setSavingPw(true);
    try {
      const { error } = await supabase.auth.updateUser({ password });
      if (error) throw error;
      await logAudit({ action: 'update', module: 'auth', new_value: { changed: 'password' } });
      setPassword('');
      setPassword2('');
      toast('success', 'Password changed.');
    } catch (err) {
      setPwError(toAppError(err, 'Could not change the password.').friendly);
    } finally {
      setSavingPw(false);
    }
  }

  async function logout() {
    setConfirmLogout(false);
    try {
      await logAudit({ action: 'logout', module: 'auth' });
    } catch {
      // audit failure must not block sign-out
    }
    await supabase.auth.signOut();
    navigate('/dashboard');
  }

  return (
    <div className="screen">
      <Card title="My Profile">
        <div className="profile-head">
          <div className="avatar lg">{(profile?.full_name || profile?.email || 'U').charAt(0).toUpperCase()}</div>
          <div>
            <strong>{profile?.full_name || 'Unnamed user'}</strong>
            <span>{profile?.email}</span>
            <span className="role-line">
              {profile?.roles?.name ?? 'No role assigned'}
              {profile?.home_factory ? ` · ${profile.home_factory.name}` : ''}
            </span>
          </div>
        </div>

        <Field label="Full Name">
          <input value={fullName} onChange={(e) => setFullName(e.target.value)} />
        </Field>
        <Field label="Phone">
          <input value={phone} onChange={(e) => setPhone(e.target.value)} inputMode="tel" />
        </Field>
        <button className="btn btn-primary btn-block" onClick={saveProfile} disabled={savingProfile}>
          {savingProfile ? 'Saving...' : 'Save Profile'}
        </button>
      </Card>

      <Card title="Change Password">
        {pwError ? <ErrorBox text={pwError} /> : null}
        <Field label="New Password" hint="At least 8 characters.">
          <input
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete="new-password"
          />
        </Field>
        <Field label="Confirm New Password">
          <input
            type="password"
            value={password2}
            onChange={(e) => setPassword2(e.target.value)}
            autoComplete="new-password"
          />
        </Field>
        <button className="btn btn-primary btn-block" onClick={changePassword} disabled={savingPw}>
          {savingPw ? 'Updating...' : 'Update Password'}
        </button>
        <p className="card-note">
          Forgot your password instead? Sign out and use “Forgot password?” on the login
          screen to receive a reset link.
        </p>
      </Card>

      <Card title="About">
        <ul className="about-list">
          <li>
            <span>Application</span>
            <strong>Whitelight Bakery Database</strong>
          </li>
          <li>
            <span>Architecture</span>
            <strong>One centralized database · all 7 factories</strong>
          </li>
          <li>
            <span>Current Phase</span>
            <strong>Phase 1 — Foundation</strong>
          </li>
        </ul>
      </Card>

      <button className="btn btn-danger btn-block" onClick={() => setConfirmLogout(true)}>
        Sign Out
      </button>

      <ConfirmDialog
        open={confirmLogout}
        title="Sign Out"
        message="End your session and return to the login screen?"
        confirmLabel="Sign Out"
        danger
        onConfirm={logout}
        onCancel={() => setConfirmLogout(false)}
      />
    </div>
  );
}
