import React, { useEffect, useState } from 'react';
import {
  Bell,
  BellOff,
  Check,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  Copy,
  Download,
  ExternalLink,
  Eye,
  EyeOff,
  KeyRound,
  Loader2,
  LogOut,
  MessageSquarePlus,
  RefreshCw,
  Send,
  ShieldCheck,
  Smartphone,
  Trash2,
  X,
} from 'lucide-react';
import {
  AdminDashboardData,
  APP_VERSION,
  AppReleaseInfo,
  FeedbackCategory,
  FeedbackEntry,
  FeedbackStatus,
  GITHUB_RELEASES_URL,
  PLATFORMS,
  StreamingPlatformId,
  UpdateCheckStatus,
  UserProfile,
} from '../types';
import { mapAuthError, supabase } from '../lib/supabase';
import {
  adminResolveOpsAlert,
  adminUpdateAppConfig,
  adminUpdateFeedbackStatus,
  checkForLatestRelease,
  checkIsAdmin,
  formatShortRelativeTime,
  getAdminDashboard,
  listMyFeedback,
  reloadLatestWebBuild,
  submitFeedback,
} from '../lib/socialApi';

interface SettingsViewProps {
  currentUser: UserProfile | null;
  isBackendConfigured: boolean;
  preferredPlatform: StreamingPlatformId;
  onPreferredPlatformChange: (p: StreamingPlatformId) => void;
  onUpdateProfile: (username: string, displayName: string | null) => Promise<void>;
  onUpdatePrivacy: (patch: { sharing?: boolean; ghostUntilEpochMs?: number | null; historyDays?: number }) => Promise<void>;
  onExportData: () => Promise<string>;
  onSignOut: () => Promise<void>;
  onDeleteAccount: () => Promise<void>;
  onOpenAuth: () => void;
  onNotify: (text: string, isError?: boolean) => void;
}

const PREFERRED_CHOICES: StreamingPlatformId[] = ['spotify', 'ytmusic', 'apple_music', 'deezer'];
const RETENTION_CHOICES = [14, 30, 90] as const;

const FEEDBACK_CATEGORIES: Array<{ id: FeedbackCategory; label: string }> = [
  { id: 'idea', label: 'Idea' },
  { id: 'bug', label: 'Bug' },
  { id: 'design', label: 'Design' },
  { id: 'match', label: 'Music Match' },
  { id: 'other', label: 'Other' },
];

export const SettingsView: React.FC<SettingsViewProps> = ({
  currentUser,
  isBackendConfigured,
  preferredPlatform,
  onPreferredPlatformChange,
  onUpdateProfile,
  onUpdatePrivacy,
  onExportData,
  onSignOut,
  onDeleteAccount,
  onOpenAuth,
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

  // Feedback state
  const [fbCategory, setFbCategory] = useState<FeedbackCategory>('idea');
  const [fbRating, setFbRating] = useState<number | null>(5);
  const [fbMessage, setFbMessage] = useState('');
  const [fbBusy, setFbBusy] = useState(false);
  const [fbSentEntry, setFbSentEntry] = useState<FeedbackEntry | null>(null);
  const [fbError, setFbError] = useState<string | null>(null);
  const [fbHistoryOpen, setFbHistoryOpen] = useState(false);
  const [fbHistory, setFbHistory] = useState<FeedbackEntry[]>([]);
  const [fbHistoryLoading, setFbHistoryLoading] = useState(false);
  const [fbModalOpen, setFbModalOpen] = useState(false);

  // App Updates state
  const [updateStatus, setUpdateStatus] = useState<UpdateCheckStatus>('idle');
  const [releaseInfo, setReleaseInfo] = useState<AppReleaseInfo | null>(null);
  const [updateError, setUpdateError] = useState<string | null>(null);
  const [notesExpanded, setNotesExpanded] = useState(false);
  const [shaCopied, setShaCopied] = useState(false);

  // Web Notifications state
  const [notifEnabled, setNotifEnabled] = useState(
    () => localStorage.getItem('ut_web_notifications') === '1',
  );
  const notifSupported = typeof window !== 'undefined' && 'Notification' in window;
  const [notifPermission, setNotifPermission] = useState<string>(
    () => (notifSupported ? Notification.permission : 'denied'),
  );

  // Developer Admin state
  const [isAdmin, setIsAdmin] = useState(false);
  const [adminOpen, setAdminOpen] = useState(false);
  const [adminTab, setAdminTab] = useState<'stats' | 'feedback' | 'alerts' | 'config'>('stats');
  const [adminData, setAdminData] = useState<AdminDashboardData | null>(null);
  const [adminLoading, setAdminLoading] = useState(false);
  const [adminError, setAdminError] = useState<string | null>(null);
  const [adminBusy, setAdminBusy] = useState<string | null>(null);
  const [cfgMinVersion, setCfgMinVersion] = useState('1');
  const [cfgKillSwitch, setCfgKillSwitch] = useState(false);
  const [cfgKillMsg, setCfgKillMsg] = useState('');

  useEffect(() => {
    if (!currentUser) {
      setIsAdmin(false);
      return;
    }
    checkIsAdmin().then(setIsAdmin).catch(() => setIsAdmin(false));
  }, [currentUser?.id]);

  async function loadAdminData() {
    setAdminLoading(true);
    setAdminError(null);
    try {
      const data = await getAdminDashboard();
      setAdminData(data);
      setCfgMinVersion(String(data.appConfig.minSupportedVersion));
      setCfgKillSwitch(data.appConfig.killSwitch);
      setCfgKillMsg(data.appConfig.killSwitchMessage ?? '');
    } catch (err) {
      setAdminError(String((err as Error)?.message ?? err));
    } finally {
      setAdminLoading(false);
    }
  }

  async function toggleBrowserNotifications() {
    if (!notifSupported) {
      onNotify('Browser notifications are not supported here.', true);
      return;
    }
    if (notifEnabled) {
      localStorage.setItem('ut_web_notifications', '0');
      setNotifEnabled(false);
      onNotify('Browser notifications muted.');
      return;
    }
    let perm = Notification.permission;
    if (perm === 'default') {
      perm = await Notification.requestPermission();
      setNotifPermission(perm);
    }
    if (perm === 'granted') {
      localStorage.setItem('ut_web_notifications', '1');
      setNotifEnabled(true);
      onNotify('Browser notifications enabled.');
    } else {
      localStorage.setItem('ut_web_notifications', '0');
      setNotifEnabled(false);
      onNotify('Notification permission denied in browser.', true);
    }
  }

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
    if (!sb) {
      setUserAvail('ok');
      return;
    }
    setUserAvail('checking');
    const timer = window.setTimeout(async () => {
      const { data } = await sb.rpc('check_username_available', { p_username: trimmedUser });
      setUserAvail(data ? 'ok' : 'taken');
    }, 300);
    return () => window.clearTimeout(timer);
  }, [trimmedUser, currentUser]);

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

  async function loadFeedbackHistory() {
    if (!currentUser) return;
    setFbHistoryLoading(true);
    try {
      const list = await listMyFeedback();
      setFbHistory(list);
    } catch {
      // ignore quietly
    } finally {
      setFbHistoryLoading(false);
    }
  }

  async function handleSubmitFeedback() {
    if (fbMessage.trim().length < 3 || fbBusy) return;
    setFbBusy(true);
    setFbError(null);
    try {
      const entry = await submitFeedback({
        category: fbCategory,
        message: fbMessage,
        rating: fbRating,
      });
      setFbSentEntry(entry);
      setFbHistory((prev) => [entry, ...prev.filter((x) => x.id !== entry.id)]);
      setFbMessage('');
      onNotify('Feedback sent. Thank you!');
    } catch (err) {
      setFbError(String((err as Error)?.message ?? err));
    } finally {
      setFbBusy(false);
    }
  }

  async function handleCheckUpdates() {
    setUpdateStatus('checking');
    setUpdateError(null);
    const res = await checkForLatestRelease();
    setUpdateStatus(res.status);
    setReleaseInfo(res.release);
    setUpdateError(res.error ?? null);
    if (res.status === 'update_available') {
      setNotesExpanded(true);
    }
  }

  async function copySha256() {
    if (!releaseInfo?.sha256) return;
    try {
      await navigator.clipboard.writeText(releaseInfo.sha256);
    } catch {
      // ignore
    }
    setShaCopied(true);
    onNotify('SHA-256 copied.');
    window.setTimeout(() => setShaCopied(false), 1800);
  }

  const isRealSignedIn = Boolean(currentUser);

  return (
    <>
      <header className="top-bar">
        <div>
          <h1>Settings</h1>
          {!isRealSignedIn && <div className="top-bar-sub muted">on this device</div>}
        </div>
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
                <div className="col" style={{ gap: 4 }}>
                  <span className="small bold">
                    {isBackendConfigured ? 'Sign in to Unda' : 'Server not configured'}
                  </span>
                  <span className="tiny muted" style={{ lineHeight: 1.5 }}>
                    Your listening archive is saved privately on this device. Sign in to add friends, share live tracks, and sync across devices.
                  </span>
                </div>
                <button type="button" className="btn btn-primary btn-full" onClick={onOpenAuth}>
                  Sign in or create account
                </button>
              </div>
            )}
          </div>
        </section>

        {/* PRESENCE & PRIVACY */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">{isRealSignedIn ? 'PRESENCE & PRIVACY' : 'ARCHIVE'}</span>
          </div>
          <div className="setting-card">
            {isRealSignedIn && (
              <>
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
              </>
            )}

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

        {/* FEEDBACK */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">FEEDBACK</span>
          </div>
          <div className="setting-card">
            <button
              type="button"
              className="setting-row setting-row-btn"
              onClick={() => {
                setFbSentEntry(null);
                setFbError(null);
                setFbModalOpen(true);
              }}
            >
              <div className="row" style={{ gap: 10 }}>
                <MessageSquarePlus size={16} color="var(--primary)" />
                <div className="col">
                  <span className="small semibold">Send feedback</span>
                  <span className="tiny muted">Report a bug, suggest an idea, or rate Unda</span>
                </div>
              </div>
              <ChevronRight size={15} color="var(--text-tertiary)" />
            </button>

            {isRealSignedIn && (
              <>
                <button
                  type="button"
                  className="setting-row setting-row-btn"
                  style={{ borderTop: '1px solid var(--hairline)' }}
                  onClick={() => {
                    const next = !fbHistoryOpen;
                    setFbHistoryOpen(next);
                    if (next && fbHistory.length === 0) {
                      loadFeedbackHistory();
                    }
                  }}
                >
                  <div className="row" style={{ gap: 8 }}>
                    <span className="small semibold">My sent feedback</span>
                    {fbHistory.length > 0 && (
                      <span className="mono-meta tertiary">{fbHistory.length}</span>
                    )}
                  </div>
                  {fbHistoryOpen ? (
                    <ChevronUp size={15} color="var(--text-tertiary)" />
                  ) : (
                    <ChevronDown size={15} color="var(--text-tertiary)" />
                  )}
                </button>

                {fbHistoryOpen && (
                  <div className="setting-row-col" style={{ paddingTop: 2, gap: 8 }}>
                    {fbHistoryLoading ? (
                      <div style={{ display: 'flex', justifyContent: 'center', padding: 10 }}>
                        <Loader2 size={15} className="spin" color="var(--text-tertiary)" />
                      </div>
                    ) : fbHistory.length === 0 ? (
                      <div className="tiny muted">You haven’t sent any feedback yet.</div>
                    ) : (
                      fbHistory.map((item) => (
                        <div key={item.id} className="feedback-history-item">
                          <div className="row-between" style={{ gap: 6 }}>
                            <div className="row" style={{ gap: 6 }}>
                              <span className="badge">{item.category}</span>
                              <span
                                className={`badge ${
                                  item.status === 'resolved' || item.status === 'planned'
                                    ? 'accent'
                                    : item.status === 'reviewed'
                                    ? 'warn'
                                    : ''
                                }`}
                              >
                                {item.status}
                              </span>
                              {item.rating !== null && (
                                <span className="mono-meta tertiary" style={{ fontSize: 10 }}>
                                  {item.rating}/5
                                </span>
                              )}
                            </div>
                            <span className="mono-meta tertiary" style={{ fontSize: 10 }}>
                              {formatShortRelativeTime(item.createdAt)}
                            </span>
                          </div>
                          <div className="small muted" style={{ lineHeight: 1.4 }}>
                            {item.message}
                          </div>
                          {item.githubIssueUrl && (
                            <a
                              href={item.githubIssueUrl}
                              target="_blank"
                              rel="noreferrer"
                              className="mono-meta row"
                              style={{ gap: 4, color: 'var(--primary)', fontSize: 10.5, textDecoration: 'none' }}
                            >
                              <ExternalLink size={11} />
                              View tracked issue
                            </a>
                          )}
                        </div>
                      ))
                    )}
                  </div>
                )}
              </>
            )}
          </div>
        </section>

        {/* APP UPDATES */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">APP UPDATES</span>
            <span className="mono-meta muted">v{APP_VERSION}</span>
          </div>
          <div className="setting-card">
            <div className="setting-row-col">
              <div className="row-between" style={{ gap: 8 }}>
                <div className="col" style={{ gap: 2 }}>
                  <span className="small semibold">Unda Web</span>
                  <span className="mono-meta tertiary" style={{ fontSize: 10.5 }}>
                    BUILD {APP_VERSION}
                  </span>
                </div>
                {updateStatus === 'up_to_date' && (
                  <span className="badge accent">
                    <Check size={10} />
                    UP TO DATE
                  </span>
                )}
                {updateStatus === 'update_available' && (
                  <span className="badge warn">
                    UPDATE {releaseInfo?.tagName}
                  </span>
                )}
                {updateStatus === 'no_releases' && (
                  <span className="badge">NO RELEASES YET</span>
                )}
                {updateStatus === 'error' && (
                  <span className="badge error">OFFLINE</span>
                )}
              </div>

              {updateError && (
                <div className="tiny" style={{ color: 'var(--error)' }}>{updateError}</div>
              )}

              <div className="row" style={{ gap: 8 }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm flex-1"
                  disabled={updateStatus === 'checking'}
                  onClick={handleCheckUpdates}
                >
                  {updateStatus === 'checking' ? (
                    <Loader2 size={13} className="spin" />
                  ) : (
                    <RefreshCw size={13} />
                  )}
                  Check for updates
                </button>
                <button
                  type="button"
                  className="btn btn-sage-soft btn-sm flex-1"
                  onClick={() => reloadLatestWebBuild()}
                >
                  Reload Web build
                </button>
              </div>

              {releaseInfo && (
                <div className="release-box">
                  <button
                    type="button"
                    className="row-between"
                    style={{ background: 'none', border: 'none', padding: 0, cursor: 'pointer', width: '100%' }}
                    onClick={() => setNotesExpanded((v) => !v)}
                  >
                    <span className="mono-label" style={{ color: 'var(--primary)' }}>
                      WHAT’S NEW · {releaseInfo.tagName}
                    </span>
                    {notesExpanded ? (
                      <ChevronUp size={14} color="var(--text-tertiary)" />
                    ) : (
                      <ChevronDown size={14} color="var(--text-tertiary)" />
                    )}
                  </button>

                  {notesExpanded && (
                    <div className="col" style={{ gap: 8, marginTop: 8 }}>
                      <div className="release-notes">
                        {releaseInfo.body.trim() || 'No release notes provided.'}
                      </div>

                      {releaseInfo.sha256 && (
                        <div className="sha-box">
                          <span className="mono-label tertiary" style={{ fontSize: 9.5 }}>SHA-256</span>
                          <div className="row-between" style={{ gap: 6 }}>
                            <span className="mono-meta muted truncate" style={{ fontSize: 10 }}>
                              {releaseInfo.sha256}
                            </span>
                            <button
                              type="button"
                              className="icon-btn sm"
                              aria-label="Copy SHA-256 checksum"
                              onClick={copySha256}
                            >
                              {shaCopied ? <Check size={12} color="var(--primary)" /> : <Copy size={12} />}
                            </button>
                          </div>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              )}

              <a
                href={releaseInfo?.apkUrl || GITHUB_RELEASES_URL}
                target="_blank"
                rel="noreferrer"
                className="btn btn-outline btn-sm btn-full"
              >
                <Smartphone size={14} />
                {releaseInfo?.apkUrl ? `Download Android APK (${releaseInfo.tagName})` : 'Download Android APK'}
              </a>
            </div>
          </div>
        </section>

        {/* NOTIFICATIONS */}
        <section className="setting-group">
          <div className="setting-group-header">
            <span className="setting-group-title">NOTIFICATIONS</span>
            <span className="mono-meta muted">
              {notifEnabled && notifPermission === 'granted' ? 'ON' : 'OFF'}
            </span>
          </div>
          <div className="setting-card">
            <div className="setting-row">
              <div className="row" style={{ gap: 10 }}>
                {notifEnabled && notifPermission === 'granted'
                  ? <Bell size={16} color="var(--primary)" />
                  : <BellOff size={16} color="var(--text-muted)" />}
                <div className="col">
                  <span className="small semibold">Browser notifications</span>
                  <span className="tiny muted">
                    {!notifSupported
                      ? 'Unavailable in this browser'
                      : notifPermission === 'denied'
                      ? 'Blocked in browser site settings'
                      : 'Alerts for friend requests and messages when tab is hidden'}
                  </span>
                </div>
              </div>
              <button
                type="button"
                className={`toggle ${notifEnabled && notifPermission === 'granted' ? 'on' : ''}`}
                aria-label="Toggle browser notifications"
                aria-pressed={notifEnabled && notifPermission === 'granted'}
                disabled={!notifSupported}
                onClick={toggleBrowserNotifications}
              />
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

        {/* DEVELOPER (admins only) */}
        {isAdmin && (
          <section className="setting-group">
            <div className="setting-group-header">
              <span className="setting-group-title">DEVELOPER</span>
              <span className="mono-meta" style={{ color: 'var(--primary)' }}>ADMIN</span>
            </div>
            <div className="setting-card">
              <button
                type="button"
                className="setting-row setting-row-btn"
                onClick={() => {
                  setAdminOpen(true);
                  loadAdminData();
                }}
              >
                <div className="row" style={{ gap: 10 }}>
                  <ShieldCheck size={16} color="var(--primary)" />
                  <div className="col">
                    <span className="small semibold">Developer Dashboard</span>
                    <span className="tiny muted">Metrics, feedback inbox, alerts, users & remote config</span>
                  </div>
                </div>
                <ChevronRight size={15} color="var(--text-tertiary)" />
              </button>
            </div>
          </section>
        )}
      </main>

      {/* Developer Admin Modal */}
      {adminOpen && (
        <div className="modal-backdrop" onClick={() => setAdminOpen(false)}>
          <div
            className="modal-card"
            style={{ maxWidth: 560, maxHeight: '85vh', overflowY: 'auto' }}
            role="dialog"
            aria-modal="true"
            aria-label="Developer Dashboard"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="row-between">
              <div className="col" style={{ gap: 2 }}>
                <span className="mono-label" style={{ color: 'var(--primary)' }}>DEVELOPER</span>
                <h3 className="modal-title">Admin Dashboard</h3>
              </div>
              <div className="row" style={{ gap: 6 }}>
                <button
                  type="button"
                  className="icon-btn surface"
                  aria-label="Refresh dashboard"
                  disabled={adminLoading}
                  onClick={loadAdminData}
                >
                  <RefreshCw size={14} className={adminLoading ? 'spin' : ''} />
                </button>
                <button type="button" className="icon-btn surface" aria-label="Close" onClick={() => setAdminOpen(false)}>
                  <X size={16} />
                </button>
              </div>
            </div>

            <div className="segmented">
              {(['stats', 'feedback', 'alerts', 'config'] as const).map((t) => (
                <button
                  key={t}
                  type="button"
                  className={adminTab === t ? 'active' : ''}
                  onClick={() => setAdminTab(t)}
                >
                  {t[0].toUpperCase() + t.slice(1)}
                </button>
              ))}
            </div>

            {adminError && (
              <div className="card card-error" style={{ padding: 10 }}>
                <span className="tiny" style={{ color: 'var(--error)' }}>{adminError}</span>
              </div>
            )}

            {adminLoading && !adminData ? (
              <div className="row" style={{ gap: 8, padding: '16px 0' }}>
                <Loader2 size={15} className="spin" color="var(--primary)" />
                <span className="small muted">Loading metrics...</span>
              </div>
            ) : adminData ? (
              <>
                {adminTab === 'stats' && (
                  <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
                    {[
                      ['Users', adminData.metrics.totalUsers, `${adminData.metrics.active24h} active 24h`],
                      ['Live now', adminData.metrics.liveNow, `${adminData.metrics.active7d} active 7d`],
                      ['Listens', adminData.metrics.totalListens, `${adminData.metrics.totalPosts} posts`],
                      ['Messages', adminData.metrics.totalMessages, `${adminData.metrics.totalRooms} rooms · ${adminData.metrics.totalGroups} groups`],
                      ['Open feedback', adminData.metrics.openFeedback, `${adminData.feedback.length} recent`],
                      ['Open alerts', adminData.metrics.openAlerts, `${adminData.metrics.matchReportsCount} match reports`],
                    ].map(([label, value, sub]) => (
                      <div key={String(label)} className="card" style={{ padding: 12, gap: 2 }}>
                        <span className="mono-label tertiary">{String(label).toUpperCase()}</span>
                        <span style={{ fontSize: 22, fontWeight: 600, color: 'var(--primary)' }}>{value}</span>
                        <span className="tiny muted">{sub}</span>
                      </div>
                    ))}
                  </div>
                )}

                {adminTab === 'feedback' && (
                  <div className="col" style={{ gap: 8 }}>
                    {adminData.feedback.length === 0 ? (
                      <div className="small muted">No feedback submitted yet.</div>
                    ) : adminData.feedback.map((entry) => (
                      <div key={entry.id} className="card" style={{ padding: 12, gap: 8 }}>
                        <div className="row-between" style={{ gap: 8 }}>
                          <span className="mono-meta" style={{ color: 'var(--primary)' }}>
                            @{entry.username} · {entry.category.toUpperCase()}{entry.rating ? ` · ${entry.rating}/5` : ''}
                          </span>
                          <span className="tiny muted">{formatShortRelativeTime(entry.createdAt)}</span>
                        </div>
                        <div className="small" style={{ lineHeight: 1.45 }}>{entry.message}</div>
                        <div className="chip-row">
                          {(['new', 'reviewed', 'planned', 'resolved'] as FeedbackStatus[]).map((st) => (
                            <button
                              key={st}
                              type="button"
                              className={`chip ${entry.status === st ? 'selected' : ''}`}
                              disabled={adminBusy !== null}
                              onClick={async () => {
                                if (entry.status === st) return;
                                setAdminBusy(`fb-${entry.id}`);
                                try {
                                  await adminUpdateFeedbackStatus(entry.id, st);
                                  await loadAdminData();
                                } catch (err) {
                                  onNotify(String((err as Error)?.message ?? err), true);
                                } finally {
                                  setAdminBusy(null);
                                }
                              }}
                            >
                              {st[0].toUpperCase() + st.slice(1)}
                            </button>
                          ))}
                        </div>
                      </div>
                    ))}
                  </div>
                )}

                {adminTab === 'alerts' && (
                  <div className="col" style={{ gap: 10 }}>
                    <span className="mono-label tertiary">OPS ALERTS ({adminData.opsAlerts.length})</span>
                    {adminData.opsAlerts.length === 0 ? (
                      <div className="small muted">No ops alerts.</div>
                    ) : adminData.opsAlerts.map((alert) => (
                      <div key={alert.id} className="card" style={{ padding: 12 }}>
                        <div className="row-between" style={{ gap: 8 }}>
                          <div className="col" style={{ gap: 2, minWidth: 0 }}>
                            <span
                              className="mono-meta"
                              style={{ color: alert.resolved ? 'var(--text-tertiary)' : 'var(--warning)' }}
                            >
                              {alert.kind.toUpperCase()} · {alert.resolved ? 'RESOLVED' : 'OPEN'}
                            </span>
                            <span className="small">{alert.message}</span>
                          </div>
                          {!alert.resolved && (
                            <button
                              type="button"
                              className="btn btn-sage-soft btn-sm"
                              disabled={adminBusy !== null}
                              onClick={async () => {
                                setAdminBusy(`al-${alert.id}`);
                                try {
                                  await adminResolveOpsAlert(alert.id);
                                  await loadAdminData();
                                } catch (err) {
                                  onNotify(String((err as Error)?.message ?? err), true);
                                } finally {
                                  setAdminBusy(null);
                                }
                              }}
                            >
                              Resolve
                            </button>
                          )}
                        </div>
                      </div>
                    ))}

                    <span className="mono-label tertiary" style={{ marginTop: 6 }}>
                      MATCH REPORTS ({adminData.matchReports.length})
                    </span>
                    {adminData.matchReports.map((mr) => (
                      <div key={mr.id} className="card" style={{ padding: 10, gap: 2 }}>
                        <span className="small semibold">{mr.rawTitle} — {mr.rawArtist}</span>
                        <span className="tiny muted">@{mr.reporterUsername}{mr.note ? ` · ${mr.note}` : ''}</span>
                      </div>
                    ))}
                  </div>
                )}

                {adminTab === 'config' && (
                  <div className="col" style={{ gap: 12 }}>
                    <div className="card" style={{ padding: 12, gap: 10 }}>
                      <span className="mono-label" style={{ color: 'var(--primary)' }}>REMOTE CONFIG</span>
                      <div>
                        <label className="label-txt" htmlFor="adm-min-ver">Minimum supported version code</label>
                        <input
                          id="adm-min-ver"
                          className="input"
                          type="number"
                          min={1}
                          value={cfgMinVersion}
                          onChange={(e) => setCfgMinVersion(e.target.value)}
                        />
                      </div>
                      <div className="row-between">
                        <span className="small semibold">Kill switch</span>
                        <button
                          type="button"
                          className={`toggle ${cfgKillSwitch ? 'on' : ''}`}
                          aria-label="Toggle kill switch"
                          aria-pressed={cfgKillSwitch}
                          onClick={() => setCfgKillSwitch((v) => !v)}
                        />
                      </div>
                      <div>
                        <label className="label-txt" htmlFor="adm-kill-msg">Kill switch message</label>
                        <textarea
                          id="adm-kill-msg"
                          className="input"
                          style={{ minHeight: 60, resize: 'vertical' }}
                          maxLength={300}
                          value={cfgKillMsg}
                          onChange={(e) => setCfgKillMsg(e.target.value)}
                        />
                      </div>
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={adminBusy !== null}
                        onClick={async () => {
                          setAdminBusy('cfg');
                          try {
                            await adminUpdateAppConfig({
                              minSupportedVersion: Math.max(1, Number(cfgMinVersion) || 1),
                              killSwitch: cfgKillSwitch,
                              killSwitchMessage: cfgKillMsg.trim() || null,
                            });
                            onNotify('Remote config saved.');
                            await loadAdminData();
                          } catch (err) {
                            onNotify(String((err as Error)?.message ?? err), true);
                          } finally {
                            setAdminBusy(null);
                          }
                        }}
                      >
                        {adminBusy === 'cfg' ? 'Saving...' : 'Save config'}
                      </button>
                    </div>

                    <span className="mono-label tertiary">RECENT USERS ({adminData.recentUsers.length})</span>
                    <div className="col" style={{ gap: 6 }}>
                      {adminData.recentUsers.map((u) => (
                        <div key={u.id} className="card" style={{ padding: 10, gap: 2 }}>
                          <span className="small semibold">{u.displayName || u.username} (@{u.username})</span>
                          <span className="tiny muted font-mono">{u.email || u.id}</span>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </>
            ) : null}
          </div>
        </div>
      )}

      {/* Send Feedback Modal */}
      {fbModalOpen && (
        <div className="modal-backdrop" onClick={() => setFbModalOpen(false)}>
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Send feedback"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="row-between">
              <div className="col" style={{ gap: 2 }}>
                <span className="mono-label tertiary">IMPROVE UNDA</span>
                <h3 className="modal-title">Send feedback</h3>
              </div>
              <button type="button" className="icon-btn surface" aria-label="Close" onClick={() => setFbModalOpen(false)}>
                <X size={16} />
              </button>
            </div>

            {fbSentEntry ? (
              <div className="col" style={{ gap: 12, textAlign: 'center', padding: '12px 0' }}>
                <div
                  style={{
                    width: 44,
                    height: 44,
                    borderRadius: '999px',
                    background: 'var(--accent-muted)',
                    color: 'var(--primary)',
                    display: 'grid',
                    placeItems: 'center',
                    margin: '0 auto',
                  }}
                >
                  <Check size={20} />
                </div>
                <div className="col" style={{ gap: 4 }}>
                  <div className="bold" style={{ fontSize: 16 }}>Thanks for your feedback</div>
                  <div className="small muted">
                    Logged as <span className="font-mono">#{fbSentEntry.id}</span> ({fbSentEntry.category}).
                  </div>
                </div>
                {fbSentEntry.githubIssueUrl && (
                  <a
                    href={fbSentEntry.githubIssueUrl}
                    target="_blank"
                    rel="noreferrer"
                    className="btn btn-secondary btn-sm"
                    style={{ alignSelf: 'center' }}
                  >
                    <ExternalLink size={13} />
                    View GitHub issue
                  </a>
                )}
                <button
                  type="button"
                  className="btn btn-primary btn-full"
                  onClick={() => setFbModalOpen(false)}
                >
                  Done
                </button>
              </div>
            ) : (
              <>
                <div className="col" style={{ gap: 6 }}>
                  <span className="label-txt" style={{ marginBottom: 0 }}>Category</span>
                  <div className="chip-row">
                    {FEEDBACK_CATEGORIES.map((cat) => (
                      <button
                        key={cat.id}
                        type="button"
                        className={`chip ${fbCategory === cat.id ? 'selected' : ''}`}
                        onClick={() => setFbCategory(cat.id)}
                      >
                        {cat.label}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="col" style={{ gap: 6 }}>
                  <span className="label-txt" style={{ marginBottom: 0 }}>Experience (optional)</span>
                  <div className="row" style={{ gap: 6 }}>
                    {[1, 2, 3, 4, 5].map((n) => (
                      <button
                        key={n}
                        type="button"
                        className={`rating-chip ${fbRating === n ? 'selected' : ''}`}
                        onClick={() => setFbRating(fbRating === n ? null : n)}
                      >
                        {n}
                      </button>
                    ))}
                  </div>
                </div>

                <div>
                  <label className="label-txt" htmlFor="fb-msg">Message</label>
                  <textarea
                    id="fb-msg"
                    className="input"
                    style={{ minHeight: 96, resize: 'vertical', lineHeight: 1.45 }}
                    maxLength={2000}
                    placeholder="What worked well, what broke, or what should we build next?"
                    value={fbMessage}
                    onChange={(e) => { setFbMessage(e.target.value); setFbError(null); }}
                  />
                </div>

                {fbError && (
                  <div className="tiny" style={{ color: 'var(--error)' }}>{fbError}</div>
                )}

                <div className="row" style={{ justifyContent: 'flex-end', gap: 8 }}>
                  <button type="button" className="btn btn-ghost" onClick={() => setFbModalOpen(false)}>
                    Cancel
                  </button>
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={fbBusy || fbMessage.trim().length < 3}
                    onClick={handleSubmitFeedback}
                  >
                    {fbBusy ? <Loader2 size={14} className="spin" /> : <Send size={13} />}
                    Submit
                  </button>
                </div>
              </>
            )}
          </div>
        </div>
      )}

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
