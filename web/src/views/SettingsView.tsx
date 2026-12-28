import React, { useEffect, useState } from 'react';
import { Check, ChevronRight, Download, Eye, EyeOff, KeyRound, Loader2, LogOut, Trash2, X } from 'lucide-react';
import { PLATFORMS, StreamingPlatformId, UserProfile } from '../types';
import { mapAuthError, supabase } from '../lib/supabase';

interface SettingsViewProps {
  currentUser: UserProfile | null;
  isDemo: boolean;
  isBackendConfigured: boolean;
  preferredPlatform: StreamingPlatformId;
  onPreferredPlatformChange: (p: StreamingPlatformId) => void;
  onUpdateProfile: (username: string, displayName: string | null) => Promise<void>;
  onUpdatePrivacy: (patch: { sharing?: boolean; ghostUntilEpochMs?: number | null; historyDays?: number }) => Promise<void>;
  onExportData: () => Promise<string>;
  onSignOut: () => Promise<void>;
  onDeleteAccount: () => Promise<void>;
  onOpenAuth: () => void;
  onToggleDemo: (enabled: boolean) => void;
  onNotify: (text: string, isError?: boolean) => void;
}

const PREFERRED_CHOICES: StreamingPlatformId[] = ['spotify', 'ytmusic', 'apple_music', 'deezer'];
const RETENTION_CHOICES = [14, 30, 90] as const;

export const SettingsView: React.FC<SettingsViewProps> = ({
  currentUser,
  isDemo,
  isBackendConfigured,
  preferredPlatform,
  onPreferredPlatformChange,
  onUpdateProfile,
  onUpdatePrivacy,
  onExportData,
  onSignOut,
  onDeleteAccount,
  onOpenAuth,
  onToggleDemo,
  onNotify,
}) => {
  const [displayName, setDisplayName] = useState(currentUser?.displayName ?? '');
  const [username, setUsername] = useState(currentUser?.username ?? '');
  const [userAvail, setUserAvail] = useState<'idle' | 'checking' | 'ok' | 'taken' | 'invalid'>('idle');
  const [saveFeedback, setSaveFeedback] = useState<{ text: string; isError: boolean } | null>(null);
  const [saving, setSaving] = useState(false);
  const [confirmSignOut, setConfirmSignOut] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [showChangePass, setShowChangePass] = useState(false);
  const [newPass, setNewPass] = useState('');
  const [confirmPass, setConfirmPass] = useState('');
  const [showNewPass, setShowNewPass] = useState(false);
  const [showConfirmPass, setShowConfirmPass] = useState(false);
  const [passBusy, setPassBusy] = useState(false);
  const [passError, setPassError] = useState<string | null>(null);

  useEffect(() => {
    setDisplayName(currentUser?.displayName ?? '');
    setUsername(currentUser?.username ?? '');
  }, [currentUser?.id, currentUser?.username, currentUser?.displayName]);

  const trimmedUser = username.trim().toLowerCase();
  const trimmedName = displayName.trim();
  const isDirty = Boolean(
    currentUser
      && (trimmedUser !== currentUser.username.toLowerCase()
        || trimmedName !== (currentUser.displayName ?? '')),
  );

  useEffect(() => {
    if (!currentUser || trimmedUser === currentUser.username.toLowerCase()) {
      setUserAvail('idle');
      return;
    }
    if (!/^[a-z0-9_.]{3,24}$/.test(trimmedUser)) {
      setUserAvail('invalid');
      return;
    }
    const sb = supabase;
    if (!sb || isDemo) {
      setUserAvail('ok');
      return;
    }
    setUserAvail('checking');
    const timer = window.setTimeout(async () => {
      const { data } = await sb.rpc('check_username_available', { p_username: trimmedUser });
      setUserAvail(data ? 'ok' : 'taken');
    }, 300);
    return () => window.clearTimeout(timer);
  }, [trimmedUser, currentUser, isDemo]);

  const now = Date.now();
  const ghostUntil = currentUser?.ghostUntilEpochMs ?? null;
  const ghostActive = Boolean(ghostUntil && ghostUntil > now);
  const ghostMode: 'off' | '1h' | '8h' = !ghostActive
    ? 'off'
    : (ghostUntil! - now) > 2 * 3_600_000
    ? '8h'
    : '1h';

  async function saveProfile() {
    setSaving(true);
    setSaveFeedback(null);
    try {
      await onUpdateProfile(trimmedUser, trimmedName || null);
      setSaveFeedback({ text: `Profile saved: @${trimmedUser}`, isError: false });
    } catch (err) {
      setSaveFeedback({ text: String((err as Error)?.message ?? err), isError: true });
    } finally {
      setSaving(false);
    }
  }

  const isRealSignedIn = Boolean(currentUser && !isDemo);

  return (
    <>
      <header className="top-bar">
        <h1>Settings</h1>
      </header>

      <main className="content" style={{ gap: 18 }}>
        {/* PROFILE */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">PROFILE</span>
            {isRealSignedIn && (
              <span className="mono-meta muted">@{currentUser!.username}</span>
            )}
          </div>
          <div className="setting-card">
            {isRealSignedIn ? (
              <div className="setting-row-col">
                <div>
                  <label className="label-txt" htmlFor="set-name">Display name</label>
                  <input
                    id="set-name"
                    className="input"
                    value={displayName}
                    onChange={(e) => { setDisplayName(e.target.value); setSaveFeedback(null); }}
                  />
                </div>
                <div>
                  <label className="label-txt" htmlFor="set-user">Username</label>
                  <input
                    id="set-user"
                    className="input font-mono"
                    value={username}
                    onChange={(e) => { setUsername(e.target.value); setSaveFeedback(null); }}
                  />
                  {userAvail !== 'idle' && (
                    <div
                      className="mono-meta row"
                      style={{
                        marginTop: 5,
                        gap: 5,
                        fontSize: 10.5,
                        color:
                          userAvail === 'ok'
                            ? 'var(--text-muted)'
                            : userAvail === 'checking'
                            ? 'var(--text-tertiary)'
                            : 'var(--error)',
                      }}
                    >
                      {userAvail === 'checking' && <Loader2 size={12} className="spin" />}
                      {userAvail === 'ok' && <Check size={12} color="var(--primary)" />}
                      {(userAvail === 'taken' || userAvail === 'invalid') && <X size={12} />}
                      <span>
                        {userAvail === 'checking' && 'Checking availability...'}
                        {userAvail === 'ok' && `@${trimmedUser} is available`}
                        {userAvail === 'taken' && 'Username unavailable'}
                        {userAvail === 'invalid' && '3-24 characters (letters, numbers, _ or .)'}
                      </span>
                    </div>
                  )}
                </div>

                {saveFeedback && (
                  <div
                    className="tiny"
                    style={{
                      color: saveFeedback.isError ? 'var(--error)' : 'var(--primary)',
                      fontWeight: 600,
                    }}
                  >
                    {saveFeedback.text}
                  </div>
                )}

                <button
                  type="button"
                  className="btn btn-primary btn-full"
                  disabled={
                    saving
                    || !isDirty
                    || userAvail === 'taken'
                    || userAvail === 'invalid'
                    || trimmedUser.length < 3
                  }
                  onClick={saveProfile}
                >
                  {saving && <Loader2 size={14} className="spin" />}
                  Save
                </button>
              </div>
            ) : (
              <div className="setting-row-col">
                <div className="col" style={{ gap: 2 }}>
                  <span className="small semibold">
                    {isBackendConfigured ? 'Demo mode active' : 'Server not configured'}
                  </span>
                  <span className="tiny muted">
                    Sign in with a real account to sync your profile and friends.
                  </span>
                </div>
                <button type="button" className="btn btn-primary btn-full" onClick={onOpenAuth}>
                  Sign in / Create account
                </button>
              </div>
            )}
          </div>
        </section>

        {/* PRESENCE & PRIVACY */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">PRESENCE & PRIVACY</span>
          </div>
          <div className="setting-card">
            <div className="setting-row">
              <div className="col">
                <span className="small semibold">Live sharing</span>
                <span className="tiny muted">Visible only to friends in your circle</span>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={Boolean(currentUser?.sharing ?? true)}
                aria-label="Live sharing"
                className={`switch ${(currentUser?.sharing ?? true) ? 'on' : ''}`}
                onClick={() => onUpdatePrivacy({ sharing: !(currentUser?.sharing ?? true) })}
              />
            </div>

            <div className="setting-row-col">
              <div className="row-between">
                <span className="small semibold">Incognito</span>
                <span
                  className="mono-meta"
                  style={{ color: ghostActive ? 'var(--warning)' : 'var(--text-tertiary)' }}
                >
                  {ghostActive && ghostUntil
                    ? `until ${new Date(ghostUntil).toLocaleTimeString('en-US', { hour: '2-digit', minute: '2-digit', hour12: false })}`
                    : 'off'}
                </span>
              </div>
              <div className="segmented" role="tablist" aria-label="Incognito duration">
                <button
                  type="button"
                  role="tab"
                  aria-selected={ghostMode === 'off'}
                  className={ghostMode === 'off' ? 'active' : ''}
                  onClick={() => onUpdatePrivacy({ ghostUntilEpochMs: null })}
                >
                  Off
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={ghostMode === '1h'}
                  className={ghostMode === '1h' ? 'active' : ''}
                  onClick={() => onUpdatePrivacy({ ghostUntilEpochMs: Date.now() + 3_600_000 })}
                >
                  1h
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={ghostMode === '8h'}
                  className={ghostMode === '8h' ? 'active' : ''}
                  onClick={() => onUpdatePrivacy({ ghostUntilEpochMs: Date.now() + 8 * 3_600_000 })}
                >
                  8h
                </button>
              </div>
            </div>

            <div className="setting-row-col">
              <div className="row-between">
                <span className="small semibold">Archive retention</span>
                <span className="mono-meta muted">{currentUser?.historyDays ?? 30}d</span>
              </div>
              <div className="segmented" role="tablist" aria-label="Archive retention">
                {RETENTION_CHOICES.map((days) => (
                  <button
                    key={days}
                    type="button"
                    role="tab"
                    aria-selected={(currentUser?.historyDays ?? 30) === days}
                    className={(currentUser?.historyDays ?? 30) === days ? 'active' : ''}
                    onClick={() => onUpdatePrivacy({ historyDays: days })}
                  >
                    {days}d
                  </button>
                ))}
              </div>
            </div>
          </div>
        </section>

        {/* CAPTURE / PREFERENCES */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">CAPTURE / PREFERENCES</span>
          </div>
          <div className="setting-card">
            <div className="setting-row">
              <div className="col">
                <span className="small semibold">Web presence source</span>
                <span className="tiny muted">
                  Manual from the Profile tab. Use the Android app for automatic media detection.
                </span>
              </div>
              <span className="badge">WEB</span>
            </div>

            {/* Hide demo switch when signed into a real account */}
            {isBackendConfigured && !isRealSignedIn && (
              <div className="setting-row">
                <div className="col">
                  <span className="small semibold">Local demo mode</span>
                  <span className="tiny muted">Simulated friends with live Deezer previews</span>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={isDemo}
                  aria-label="Local demo mode"
                  className={`switch ${isDemo ? 'on' : ''}`}
                  onClick={() => onToggleDemo(!isDemo)}
                />
              </div>
            )}
          </div>
        </section>

        {/* PREFERRED SERVICE */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">PREFERRED SERVICE</span>
          </div>
          <div className="setting-card">
            <div className="setting-row-col">
              <span className="tiny muted">
                Used for direct "Open in..." links on every track card.
              </span>
              <div className="chip-row">
                {PREFERRED_CHOICES.map((p) => (
                  <button
                    key={p}
                    type="button"
                    className={`chip ${preferredPlatform === p ? 'selected' : ''}`}
                    onClick={() => onPreferredPlatformChange(p)}
                  >
                    {PLATFORMS[p].shortLabel}
                  </button>
                ))}
              </div>
            </div>
          </div>
        </section>

        {/* ACCOUNT & DATA */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">ACCOUNT & DATA</span>
          </div>
          <div className="setting-card">
            <button
              type="button"
              className="setting-row setting-row-btn"
              onClick={async () => {
                try {
                  const json = await onExportData();
                  const blob = new Blob([json], { type: 'application/json' });
                  const url = URL.createObjectURL(blob);
                  const a = document.createElement('a');
                  a.href = url;
                  a.download = 'unda-export.json';
                  a.click();
                  URL.revokeObjectURL(url);
                  onNotify('JSON export downloaded.');
                } catch (err) {
                  onNotify(String((err as Error)?.message ?? err), true);
                }
              }}
            >
              <div className="row" style={{ gap: 10 }}>
                <Download size={16} color="var(--text-muted)" />
                <div className="col">
                  <span className="small semibold">Export my data (JSON)</span>
                  <span className="tiny muted">Full GDPR-compliant archive</span>
                </div>
              </div>
              <ChevronRight size={15} color="var(--text-tertiary)" />
            </button>

            {isRealSignedIn && (
              <>
                <button
                  type="button"
                  className="setting-row setting-row-btn"
                  onClick={() => {
                    setNewPass('');
                    setConfirmPass('');
                    setPassError(null);
                    setShowChangePass(true);
                  }}
                >
                  <div className="row" style={{ gap: 10 }}>
                    <KeyRound size={16} color="var(--text-muted)" />
                    <span className="small semibold">Change password</span>
                  </div>
                  <ChevronRight size={15} color="var(--text-tertiary)" />
                </button>

                <button
                  type="button"
                  className="setting-row setting-row-btn"
                  onClick={() => setConfirmSignOut(true)}
                >
                  <div className="row" style={{ gap: 10 }}>
                    <LogOut size={16} color="var(--text-muted)" />
                    <span className="small semibold">Sign out</span>
                  </div>
                  <ChevronRight size={15} color="var(--text-tertiary)" />
                </button>

                <button
                  type="button"
                  className="setting-row setting-row-btn"
                  onClick={() => setConfirmDelete(true)}
                >
                  <div className="row" style={{ gap: 10 }}>
                    <Trash2 size={16} color="var(--error)" />
                    <span className="small semibold" style={{ color: 'var(--error)' }}>
                      Delete account
                    </span>
                  </div>
                  <ChevronRight size={15} color="var(--error)" />
                </button>
              </>
            )}
          </div>
        </section>
      </main>

      {showChangePass && (
        <div className="modal-backdrop" onClick={() => setShowChangePass(false)}>
          <div className="modal-card" role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <h3 className="modal-title">Change password</h3>
            <div className="col" style={{ gap: 10 }}>
              <div>
                <label className="label-txt" htmlFor="chg-pass">New password</label>
                <div className="input-wrap">
                  <input
                    id="chg-pass"
                    className="input with-right"
                    type={showNewPass ? 'text' : 'password'}
                    autoComplete="new-password"
                    placeholder="At least 6 characters"
                    value={newPass}
                    onChange={(e) => { setNewPass(e.target.value); setPassError(null); }}
                  />
                  <button
                    type="button"
                    className="icon-btn input-icon-right"
                    onClick={() => setShowNewPass((v) => !v)}
                    aria-label={showNewPass ? 'Hide password' : 'Show password'}
                  >
                    {showNewPass ? <EyeOff size={16} /> : <Eye size={16} />}
                  </button>
                </div>
              </div>
              <div>
                <label className="label-txt" htmlFor="chg-pass-confirm">Confirm password</label>
                <div className="input-wrap">
                  <input
                    id="chg-pass-confirm"
                    className="input with-right"
                    type={showConfirmPass ? 'text' : 'password'}
                    autoComplete="new-password"
                    placeholder="Repeat new password"
                    value={confirmPass}
                    onChange={(e) => { setConfirmPass(e.target.value); setPassError(null); }}
                  />
                  <button
                    type="button"
                    className="icon-btn input-icon-right"
                    onClick={() => setShowConfirmPass((v) => !v)}
                    aria-label={showConfirmPass ? 'Hide password' : 'Show password'}
                  >
                    {showConfirmPass ? <EyeOff size={16} /> : <Eye size={16} />}
                  </button>
                </div>
              </div>
              {passError && (
                <div className="tiny" style={{ color: 'var(--error)', fontWeight: 500 }}>
                  {passError}
                </div>
              )}
            </div>
            <div className="row" style={{ justifyContent: 'flex-end' }}>
              <button type="button" className="btn btn-ghost" onClick={() => setShowChangePass(false)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={passBusy || newPass.length < 6 || !confirmPass}
                onClick={async () => {
                  if (!supabase) return;
                  if (newPass !== confirmPass) {
                    setPassError('Passwords do not match.');
                    return;
                  }
                  setPassBusy(true);
                  setPassError(null);
                  try {
                    const { error } = await supabase.auth.updateUser({ password: newPass });
                    if (error) throw error;
                    setShowChangePass(false);
                    onNotify('Password updated.');
                  } catch (err) {
                    setPassError(mapAuthError(err));
                  } finally {
                    setPassBusy(false);
                  }
                }}
              >
                {passBusy && <Loader2 size={14} className="spin" />}
                Save password
              </button>
            </div>
          </div>
        </div>
      )}

      {confirmSignOut && (
        <div className="modal-backdrop" onClick={() => setConfirmSignOut(false)}>
          <div className="modal-card" role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <h3 className="modal-title">Sign out?</h3>
            <div className="small muted">You can sign back in anytime with your email and password.</div>
            <div className="row" style={{ justifyContent: 'flex-end' }}>
              <button type="button" className="btn btn-ghost" onClick={() => setConfirmSignOut(false)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={async () => { setConfirmSignOut(false); await onSignOut(); }}
              >
                Sign out
              </button>
            </div>
          </div>
        </div>
      )}

      {confirmDelete && (
        <div className="modal-backdrop" onClick={() => setConfirmDelete(false)}>
          <div className="modal-card" role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <h3 className="modal-title">Delete account permanently?</h3>
            <div className="small muted">
              This action is irreversible and will delete your profile, friends, and full archive.
            </div>
            <div className="row" style={{ justifyContent: 'flex-end' }}>
              <button type="button" className="btn btn-ghost" onClick={() => setConfirmDelete(false)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-danger-solid"
                onClick={async () => { setConfirmDelete(false); await onDeleteAccount(); }}
              >
                Delete permanently
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
