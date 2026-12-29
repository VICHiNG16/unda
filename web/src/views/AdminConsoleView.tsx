import React, { useEffect, useMemo, useState } from 'react';
import {
  Activity,
  ArrowLeft,
  Bell,
  Database,
  ExternalLink,
  FlaskConical,
  Loader2,
  Radio,
  RefreshCw,
  Search,
  Sparkles,
  Users,
} from 'lucide-react';
import {
  AdminDashboardData,
  APP_VERSION,
  FeedbackStatus,
  PLATFORMS,
  StreamingPlatformId,
  UpdateImportance,
} from '../types';
import {
  adminResolveAllOpsAlerts,
  adminResolveOpsAlert,
  adminSimulateNowPlaying,
  adminUpdateAppConfig,
  adminUpdateFeedbackStatus,
  checkForLatestRelease,
  formatShortRelativeTime,
  getAdminDashboard,
} from '../lib/socialApi';

type AdminTab = 'free_tier' | 'pulse' | 'test_lab' | 'inbox' | 'users_config';

interface AdminConsoleViewProps {
  onBack: () => void;
  onOpenProfile: (userId: string) => void;
  onPreviewUpdateBanner: (importance: UpdateImportance) => void;
  onNotify: (text: string, isError?: boolean) => void;
}

function formatBytes(bytes: number): string {
  const b = Math.max(0, bytes);
  if (b >= 1024 * 1024) return `${(b / (1024 * 1024)).toFixed(1)} MB`;
  if (b >= 1024) return `${Math.round(b / 1024)} KB`;
  return `${b} B`;
}

function formatRunway(days: number): string {
  if (days >= 1095) return '> 3 years on Free Tier';
  if (days >= 365) return `~${(days / 365).toFixed(1)} years remaining`;
  if (days >= 60) return `~${(days / 30).toFixed(1)} months remaining`;
  if (days >= 1) return `${Math.round(days)} days remaining`;
  return '< 1 day remaining';
}

function barColor(pct: number): string {
  if (pct < 65) return 'var(--primary)';
  if (pct < 85) return 'var(--warning)';
  return 'var(--error)';
}

export const AdminConsoleView: React.FC<AdminConsoleViewProps> = ({
  onBack,
  onOpenProfile,
  onPreviewUpdateBanner,
  onNotify,
}) => {
  const [tab, setTab] = useState<AdminTab>('free_tier');
  const [data, setData] = useState<AdminDashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyKey, setBusyKey] = useState<string | null>(null);
  const [rpcPingMs, setRpcPingMs] = useState<number | null>(null);

  // Free-tier capacity simulator state
  const [simUsers, setSimUsers] = useState(250);
  const [simListensPerDay, setSimListensPerDay] = useState(40);
  const [simRetentionDays, setSimRetentionDays] = useState(30);

  // Test Lab state
  const [ghPingMs, setGhPingMs] = useState<number | null>(null);
  const [ghLatestVer, setGhLatestVer] = useState<string | null>(null);
  const [benchmarking, setBenchmarking] = useState(false);
  const [simTitle, setSimTitle] = useState('Midnight City');
  const [simArtist, setSimArtist] = useState('M83');
  const [simPlatform, setSimPlatform] = useState<StreamingPlatformId>('spotify');

  // Inbox filter
  const [fbFilter, setFbFilter] = useState<'all' | 'open' | 'new' | 'planned' | 'resolved'>('all');

  // Users & Config state
  const [userSearch, setUserSearch] = useState('');
  const [cfgMinVersion, setCfgMinVersion] = useState('1');
  const [cfgKillSwitch, setCfgKillSwitch] = useState(false);
  const [cfgKillMsg, setCfgKillMsg] = useState('');

  async function loadDashboard() {
    setLoading(true);
    setError(null);
    const start = performance.now();
    try {
      const res = await getAdminDashboard();
      setRpcPingMs(Math.round(performance.now() - start));
      setData(res);
      setCfgMinVersion(String(res.appConfig.minSupportedVersion));
      setCfgKillSwitch(res.appConfig.killSwitch);
      setCfgKillMsg(res.appConfig.killSwitchMessage ?? '');
    } catch (err) {
      setError(String((err as Error)?.message ?? err));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadDashboard();
  }, []);

  async function runBenchmark() {
    setBenchmarking(true);
    try {
      await loadDashboard();
      const ghStart = performance.now();
      const ghRes = await checkForLatestRelease();
      setGhPingMs(Math.round(performance.now() - ghStart));
      setGhLatestVer(ghRes.release?.version ?? null);
      onNotify('Latency benchmark complete.');
    } catch {
      onNotify('Benchmark failed.', true);
    } finally {
      setBenchmarking(false);
    }
  }

  async function fireTestBrowserNotification() {
    if (typeof window === 'undefined' || !('Notification' in window)) {
      onNotify('Browser notifications are not supported here.', true);
      return;
    }
    let perm = Notification.permission;
    if (perm === 'default') perm = await Notification.requestPermission();
    if (perm !== 'granted') {
      onNotify('Notification permission denied in browser.', true);
      return;
    }
    new Notification('[Test] Unda Developer Console', {
      body: 'Browser push notifications are working on this device.',
    });
    onNotify('Test browser notification sent.');
  }

  const openInboxCount = (data?.metrics.openFeedback ?? 0) + (data?.metrics.openAlerts ?? 0);

  const filteredFeedback = useMemo(() => {
    const list = data?.feedback ?? [];
    if (fbFilter === 'all') return list;
    if (fbFilter === 'open') return list.filter((f) => f.status !== 'resolved');
    return list.filter((f) => f.status === fbFilter);
  }, [data?.feedback, fbFilter]);

  const filteredUsers = useMemo(() => {
    const list = data?.recentUsers ?? [];
    const q = userSearch.trim().toLowerCase();
    if (!q) return list;
    return list.filter(
      (u) =>
        u.username.toLowerCase().includes(q)
        || (u.displayName ?? '').toLowerCase().includes(q)
        || u.email.toLowerCase().includes(q),
    );
  }, [data?.recentUsers, userSearch]);

  // Free-tier simulation math
  const baseMb = 14.0;
  const projectedMb = baseMb + (simUsers * simRetentionDays * simListensPerDay * 320 + simUsers * 45_000) / (1024 * 1024);
  const projectedPct = (projectedMb / 500) * 100;
  const estPeakConcurrent = Math.max(1, Math.round(simUsers * 0.06));
  const maxUsersFit = Math.max(
    1,
    Math.floor(((500 - baseMb) * 1024 * 1024) / (simRetentionDays * simListensPerDay * 320 + 45_000)),
  );
  const simVerdict: { label: string; cls: 'sage' | 'warn' | 'error'; color: string } =
    projectedMb <= 350 && estPeakConcurrent <= 180
      ? { label: 'FITS FREE TIER', cls: 'sage', color: 'var(--primary)' }
      : projectedMb <= 500
      ? { label: 'NEARING 500MB — USE 14D RETENTION', cls: 'warn', color: 'var(--warning)' }
      : { label: 'EXCEEDS FREE TIER', cls: 'error', color: 'var(--error)' };

  return (
    <>
      <header className="top-bar" style={{ paddingLeft: 20, paddingRight: 20 }}>
        <div className="row" style={{ gap: 12, minWidth: 0 }}>
          <button type="button" className="icon-btn bordered" onClick={onBack} aria-label="Back to settings">
            <ArrowLeft size={16} />
          </button>
          <div className="col" style={{ gap: 2, minWidth: 0 }}>
            <h1 className="truncate">Developer Console</h1>
            <div className={`top-bar-sub ${(data?.metrics.liveNow ?? 0) > 0 ? '' : 'muted'}`}>
              {data && <span className="status-dot" />}
              <span>
                v{APP_VERSION} · {rpcPingMs !== null ? `${rpcPingMs}ms supabase` : 'supabase'}
              </span>
            </div>
          </div>
        </div>
        <div className="top-actions">
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            disabled={loading}
            onClick={loadDashboard}
          >
            <RefreshCw size={14} className={loading ? 'spin' : ''} />
            Refresh
          </button>
        </div>
      </header>

      <main className="admin-page">
        <div className="admin-tabs" role="tablist">
          {(
            [
              ['free_tier', 'Free Tier'],
              ['pulse', 'Pulse'],
              ['test_lab', 'Test Lab'],
              ['inbox', openInboxCount > 0 ? `Inbox (${openInboxCount})` : 'Inbox'],
              ['users_config', 'Users & Config'],
            ] as Array<[AdminTab, string]>
          ).map(([key, label]) => (
            <button
              key={key}
              type="button"
              role="tab"
              aria-selected={tab === key}
              className={`chip ${tab === key ? 'selected' : ''}`}
              onClick={() => setTab(key)}
            >
              {label}
            </button>
          ))}
        </div>

        {error && !data && (
          <div className="card card-error">
            <span className="mono-label" style={{ color: 'var(--error)' }}>TELEMETRY UNAVAILABLE</span>
            <p className="small muted" style={{ margin: 0 }}>{error}</p>
            <button type="button" className="btn btn-primary btn-sm" style={{ alignSelf: 'flex-start' }} onClick={loadDashboard}>
              Retry
            </button>
          </div>
        )}

        {loading && !data ? (
          <div className="card" style={{ alignItems: 'center', padding: 48 }}>
            <Loader2 size={24} className="spin" color="var(--primary)" />
            <span className="mono-label tertiary">LOADING TELEMETRY...</span>
          </div>
        ) : data ? (
          <>
            {tab === 'free_tier' && (() => {
              const dbBytes = Math.max(0, data.storage.dbSizeBytes);
              const dbLimit = Math.max(1, data.storage.dbLimitBytes);
              const dbPct = Math.min(100, (dbBytes / dbLimit) * 100);
              const mauPct = Math.min(100, (data.metrics.active30d / Math.max(1, data.storage.mauLimit)) * 100);
              const rtPct = Math.min(100, (data.metrics.liveNow / Math.max(1, data.storage.realtimeLimit)) * 100);
              const dailyListens = data.metrics.listens7d / 7;
              const dailyMsgs = data.metrics.messages7d / 7;
              const dailyGrowthBytes = dailyListens * 320 + dailyMsgs * 260 + 16_384;
              const runwayDays = dailyGrowthBytes > 0 ? Math.max(0, dbLimit - dbBytes) / dailyGrowthBytes : 9999;
              const maxTableBytes = Math.max(1, ...data.storage.tables.map((t) => t.bytes));

              return (
                <>
                  <div className="admin-two-col">
                    <div className="card">
                      <div className="row-between">
                        <div className="row" style={{ gap: 8 }}>
                          <Database size={16} color="var(--primary)" />
                          <span className="mono-label" style={{ color: 'var(--primary)' }}>SUPABASE FREE TIER QUOTAS</span>
                        </div>
                        <span className={`admin-badge ${dbPct < 65 ? 'sage' : dbPct < 85 ? 'warn' : 'error'}`}>
                          {dbPct < 65 ? 'HEALTHY' : dbPct < 85 ? 'WATCH' : 'CRITICAL'}
                        </span>
                      </div>

                      {[
                        ['Postgres Database', `${formatBytes(dbBytes)} / ${formatBytes(dbLimit)}`, dbPct],
                        ['Monthly Active Users (30d)', `${data.metrics.active30d.toLocaleString()} / ${data.storage.mauLimit.toLocaleString()}`, mauPct],
                        ['Live Concurrent Streams', `${data.metrics.liveNow} / ${data.storage.realtimeLimit}`, rtPct],
                      ].map(([label, val, pct]) => (
                        <div key={String(label)} className="col" style={{ gap: 5 }}>
                          <div className="row-between" style={{ gap: 8 }}>
                            <span className="small">{label}</span>
                            <span className="mono-meta" style={{ color: barColor(Number(pct)) }}>
                              {val} ({Number(pct).toFixed(1)}%)
                            </span>
                          </div>
                          <div className="admin-progress-track">
                            <div
                              className="admin-progress-fill"
                              style={{
                                width: `${Math.max(Number(pct) > 0 ? 1.5 : 0, Number(pct))}%`,
                                background: barColor(Number(pct)),
                              }}
                            />
                          </div>
                        </div>
                      ))}

                      <div className="admin-stat-card" style={{ marginTop: 4 }}>
                        <span className="mono-label tertiary">ESTIMATED RUNWAY AT CURRENT PACE</span>
                        <span style={{ fontSize: 20, fontWeight: 600, color: 'var(--primary)' }}>
                          {formatRunway(runwayDays)}
                        </span>
                        <span className="tiny muted font-mono">
                          ~{formatBytes(dailyGrowthBytes)}/day · {data.metrics.listens7d} listens & {data.metrics.messages7d} msgs last 7d
                        </span>
                      </div>
                    </div>

                    <div className="card">
                      <div className="row-between" style={{ gap: 8, flexWrap: 'wrap' }}>
                        <div className="row" style={{ gap: 8 }}>
                          <Sparkles size={16} color="var(--primary)" />
                          <span className="mono-label" style={{ color: 'var(--primary)' }}>CAPACITY & RUNWAY SIMULATOR</span>
                        </div>
                        <span className={`admin-badge ${simVerdict.cls}`}>{simVerdict.label}</span>
                      </div>

                      <div className="col" style={{ gap: 6 }}>
                        <span className="mono-label tertiary">SIMULATED ACTIVE USERS</span>
                        <div className="chip-row">
                          {[50, 250, 1000, 5000, 10000].map((n) => (
                            <button
                              key={n}
                              type="button"
                              className={`chip ${simUsers === n ? 'selected' : ''}`}
                              onClick={() => setSimUsers(n)}
                            >
                              {n >= 1000 ? `${n / 1000}k` : n}
                            </button>
                          ))}
                        </div>
                      </div>

                      <div className="col" style={{ gap: 6 }}>
                        <span className="mono-label tertiary">LISTENS / USER / DAY</span>
                        <div className="chip-row">
                          {[15, 40, 80].map((r) => (
                            <button
                              key={r}
                              type="button"
                              className={`chip ${simListensPerDay === r ? 'selected' : ''}`}
                              onClick={() => setSimListensPerDay(r)}
                            >
                              {r} / day
                            </button>
                          ))}
                        </div>
                      </div>

                      <div className="col" style={{ gap: 6 }}>
                        <span className="mono-label tertiary">ARCHIVE RETENTION</span>
                        <div className="chip-row">
                          {[14, 30, 90].map((d) => (
                            <button
                              key={d}
                              type="button"
                              className={`chip ${simRetentionDays === d ? 'selected' : ''}`}
                              onClick={() => setSimRetentionDays(d)}
                            >
                              {d}d
                            </button>
                          ))}
                        </div>
                      </div>

                      <div className="admin-two-col">
                        <div className="admin-stat-card">
                          <span className="mono-label tertiary">PROJECTED DB</span>
                          <span style={{ fontSize: 20, fontWeight: 600, color: simVerdict.color }}>
                            {projectedMb.toFixed(1)} MB
                          </span>
                          <span className="tiny muted font-mono">{projectedPct.toFixed(1)}% of 500 MB</span>
                        </div>
                        <div className="admin-stat-card">
                          <span className="mono-label tertiary">MAX USERS (500MB)</span>
                          <span style={{ fontSize: 20, fontWeight: 600, color: estPeakConcurrent <= 180 ? 'var(--primary)' : 'var(--warning)' }}>
                            {maxUsersFit.toLocaleString()}
                          </span>
                          <span className="tiny muted font-mono">Peak ~{estPeakConcurrent} / 200 RT</span>
                        </div>
                      </div>

                      <div className="admin-progress-track">
                        <div
                          className="admin-progress-fill"
                          style={{
                            width: `${Math.min(100, Math.max(1.5, projectedPct))}%`,
                            background: simVerdict.color,
                          }}
                        />
                      </div>
                    </div>
                  </div>

                  <div className="admin-two-col">
                    <div className="card">
                      <span className="mono-label" style={{ color: 'var(--primary)' }}>TABLE STORAGE BREAKDOWN</span>
                      <div className="col" style={{ gap: 10 }}>
                        {data.storage.tables.map((t) => (
                          <div key={t.name} className="col" style={{ gap: 4 }}>
                            <div className="row-between" style={{ gap: 8 }}>
                              <span className="font-mono small truncate">{t.name}</span>
                              <span className="mono-meta muted">
                                {t.rowCount.toLocaleString()} rows · {formatBytes(t.bytes)}
                              </span>
                            </div>
                            <div className="admin-progress-track">
                              <div
                                className="admin-progress-fill"
                                style={{
                                  width: `${Math.max(t.bytes > 0 ? 2 : 0, (t.bytes / maxTableBytes) * 100)}%`,
                                  background: 'var(--primary)',
                                }}
                              />
                            </div>
                          </div>
                        ))}
                      </div>
                    </div>

                    <div className="card">
                      <span className="mono-label" style={{ color: 'var(--primary)' }}>CATALOG & MATCHER QUEUE</span>
                      <div className="admin-two-col">
                        <div className="admin-stat-card">
                          <span className="mono-label tertiary">TRACKS</span>
                          <span style={{ fontSize: 20, fontWeight: 600, color: 'var(--primary)' }}>{data.storage.catalog.tracks}</span>
                          <span className="tiny muted font-mono">{data.storage.catalog.aliases} cached aliases</span>
                        </div>
                        <div className="admin-stat-card">
                          <span className="mono-label tertiary">ARTISTS</span>
                          <span style={{ fontSize: 20, fontWeight: 600 }}>{data.storage.catalog.artists}</span>
                          <span className="tiny muted font-mono">{data.storage.catalog.albums} albums</span>
                        </div>
                        <div className="admin-stat-card">
                          <span className="mono-label tertiary">QUEUE PENDING</span>
                          <span style={{ fontSize: 20, fontWeight: 600, color: data.storage.catalog.queuePending > 25 ? 'var(--warning)' : 'var(--text)' }}>
                            {data.storage.catalog.queuePending}
                          </span>
                          <span className="tiny muted font-mono">awaiting match</span>
                        </div>
                        <div className="admin-stat-card">
                          <span className="mono-label tertiary">QUEUE FAILED</span>
                          <span style={{ fontSize: 20, fontWeight: 600, color: data.storage.catalog.queueFailed > 0 ? 'var(--error)' : 'var(--primary)' }}>
                            {data.storage.catalog.queueFailed}
                          </span>
                          <span className="tiny muted font-mono">matcher errors</span>
                        </div>
                      </div>
                      {data.storage.catalog.lastError && (
                        <div className="card card-error" style={{ padding: 10 }}>
                          <span className="tiny font-mono" style={{ color: 'var(--error)' }}>
                            Last error: {data.storage.catalog.lastError}
                          </span>
                        </div>
                      )}
                    </div>
                  </div>
                </>
              );
            })()}

            {tab === 'pulse' && (() => {
              const m = data.metrics;
              const maxListens = Math.max(1, ...data.dailyActivity.map((d) => d.listens));
              const totalPlays = Math.max(1, data.platformSplit.reduce((acc, p) => acc + p.plays, 0));
              return (
                <>
                  <div className="admin-kpi-grid">
                    {[
                      ['Total Users', m.totalUsers, `+${m.newUsers7d} last 7d`, 'var(--primary)'],
                      ['Active 24h / 7d / 30d', `${m.active24h} / ${m.active7d} / ${m.active30d}`, 'unique listeners', 'var(--text)'],
                      ['Live Now', m.liveNow, 'playing past 5m', 'var(--primary)'],
                      ['Total Listens', m.totalListens, `${m.listens24h} today · ${m.listens7d} 7d`, 'var(--text)'],
                      ['Messages', m.totalMessages, `${m.messages24h} 24h · ${m.totalRooms}r / ${m.totalGroups}g`, 'var(--text)'],
                      ['Feed Posts', m.totalPosts, `+${m.posts7d} last 7d`, 'var(--text)'],
                      ['Friendships', m.friendshipsCount, 'active pairs', 'var(--primary)'],
                      ['Open Triage', `${m.openFeedback} fb · ${m.openAlerts} al`, `${m.matchReportsCount} match reports`, m.openFeedback + m.openAlerts > 0 ? 'var(--warning)' : 'var(--primary)'],
                    ].map(([label, val, sub, color]) => (
                      <div key={String(label)} className="card" style={{ gap: 3 }}>
                        <span className="mono-label tertiary">{String(label).toUpperCase()}</span>
                        <span style={{ fontSize: 22, fontWeight: 600, color: String(color) }}>{val}</span>
                        <span className="tiny muted font-mono">{sub}</span>
                      </div>
                    ))}
                  </div>

                  <div className="admin-two-col">
                    <div className="card">
                      <div className="row" style={{ gap: 8 }}>
                        <Activity size={16} color="var(--primary)" />
                        <span className="mono-label" style={{ color: 'var(--primary)' }}>14-DAY LISTENS ACTIVITY</span>
                      </div>
                      <div className="admin-chart-bars">
                        {data.dailyActivity.map((pt, idx) => {
                          const hPct = Math.max(pt.listens > 0 ? 6 : 3, (pt.listens / maxListens) * 100);
                          const showLabel = idx === 0 || idx === 6 || idx === data.dailyActivity.length - 1;
                          return (
                            <div
                              key={pt.day}
                              className="admin-chart-col"
                              title={`${pt.day}: ${pt.listens} listens, ${pt.activeUsers} active users, ${pt.newUsers} signups`}
                            >
                              {pt.listens > 0 && (showLabel || pt.listens === maxListens) && (
                                <span className="mono-meta" style={{ fontSize: 9, color: 'var(--primary)' }}>
                                  {pt.listens}
                                </span>
                              )}
                              <div
                                className="admin-chart-bar"
                                style={{
                                  height: `${hPct * 0.72}%`,
                                  background: pt.listens > 0 ? 'var(--primary)' : 'var(--surface-high)',
                                }}
                              />
                              <span className="tiny muted font-mono" style={{ fontSize: 8.5, height: 12 }}>
                                {showLabel ? pt.day : ''}
                              </span>
                            </div>
                          );
                        })}
                      </div>
                    </div>

                    <div className="card">
                      <span className="mono-label" style={{ color: 'var(--primary)' }}>PLATFORM BREAKDOWN</span>
                      {data.platformSplit.length === 0 ? (
                        <span className="small muted">No listens recorded yet.</span>
                      ) : (
                        <div className="col" style={{ gap: 9 }}>
                          {data.platformSplit.map((p) => {
                            const pct = (p.plays / totalPlays) * 100;
                            return (
                              <div key={p.sourceApp} className="col" style={{ gap: 4 }}>
                                <div className="row-between">
                                  <span className="small">{PLATFORMS[p.sourceApp]?.displayName ?? p.sourceApp}</span>
                                  <span className="mono-meta muted">{p.plays} ({pct.toFixed(0)}%)</span>
                                </div>
                                <div className="admin-progress-track">
                                  <div className="admin-progress-fill" style={{ width: `${Math.max(2, pct)}%`, background: 'var(--primary)' }} />
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      )}
                    </div>
                  </div>

                  <div className="card">
                    <div className="row" style={{ gap: 8 }}>
                      <Radio size={16} color="var(--primary)" />
                      <span className="mono-label" style={{ color: 'var(--primary)' }}>
                        LIVE RIGHT NOW ({data.liveSessions.length})
                      </span>
                    </div>
                    {data.liveSessions.length === 0 ? (
                      <span className="small muted">No active listening sessions yet.</span>
                    ) : (
                      <div className="admin-two-col">
                        {data.liveSessions.map((s) => (
                          <button
                            key={s.userId}
                            type="button"
                            className="admin-stat-card card-clickable"
                            style={{ textAlign: 'left', cursor: 'pointer' }}
                            onClick={() => onOpenProfile(s.userId)}
                          >
                            <div className="row-between" style={{ width: '100%' }}>
                              <span className="mono-meta" style={{ color: 'var(--text)' }}>@{s.username}</span>
                              <span className={`admin-badge ${s.state === 1 ? 'sage' : 'warn'}`}>
                                {s.state === 1 ? 'PLAYING' : 'PAUSED'}
                              </span>
                            </div>
                            <span className="small semibold truncate" style={{ width: '100%' }}>
                              {s.title} — {s.artist}
                            </span>
                            <span className="tiny muted font-mono">
                              {PLATFORMS[s.sourceApp]?.shortLabel ?? s.sourceApp} · {formatShortRelativeTime(s.updatedAt)}
                            </span>
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                </>
              );
            })()}

            {tab === 'test_lab' && (
              <div className="admin-two-col">
                <div className="card">
                  <div className="row" style={{ gap: 8 }}>
                    <FlaskConical size={16} color="var(--primary)" />
                    <span className="mono-label" style={{ color: 'var(--primary)' }}>LATENCY & HEALTH BENCHMARK</span>
                  </div>
                  <div className="admin-two-col">
                    <div className="admin-stat-card">
                      <span className="mono-label tertiary">SUPABASE RPC</span>
                      <span style={{ fontSize: 20, fontWeight: 600, color: (rpcPingMs ?? 0) < 800 ? 'var(--primary)' : 'var(--warning)' }}>
                        {rpcPingMs !== null ? `${rpcPingMs} ms` : '—'}
                      </span>
                      <span className="tiny muted font-mono">get_admin_dashboard</span>
                    </div>
                    <div className="admin-stat-card">
                      <span className="mono-label tertiary">GITHUB RELEASES</span>
                      <span style={{ fontSize: 20, fontWeight: 600 }}>
                        {ghPingMs !== null ? `${ghPingMs} ms` : '—'}
                      </span>
                      <span className="tiny muted font-mono">
                        {ghLatestVer ? `latest v${ghLatestVer}` : 'not measured'}
                      </span>
                    </div>
                  </div>
                  <button type="button" className="btn btn-primary btn-sm" disabled={benchmarking} onClick={runBenchmark}>
                    {benchmarking ? <Loader2 size={14} className="spin" /> : <RefreshCw size={14} />}
                    {benchmarking ? 'Running benchmark...' : 'Run latency benchmark'}
                  </button>
                </div>

                <div className="card">
                  <div className="row" style={{ gap: 8 }}>
                    <Bell size={16} color="var(--primary)" />
                    <span className="mono-label" style={{ color: 'var(--primary)' }}>NOTIFICATIONS & UPDATE POPUP LAB</span>
                  </div>
                  <button type="button" className="btn btn-secondary btn-sm" onClick={fireTestBrowserNotification}>
                    Fire Test Browser Notification
                  </button>
                  <span className="mono-label tertiary" style={{ marginTop: 6 }}>PREVIEW UPDATE BANNER</span>
                  <div className="chip-row">
                    {(['minor', 'recommended', 'critical'] as UpdateImportance[]).map((imp) => (
                      <button
                        key={imp}
                        type="button"
                        className="chip"
                        onClick={() => onPreviewUpdateBanner(imp)}
                      >
                        {imp[0].toUpperCase() + imp.slice(1)}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="card" style={{ gridColumn: '1 / -1' }}>
                  <div className="row" style={{ gap: 8 }}>
                    <Radio size={16} color="var(--primary)" />
                    <span className="mono-label" style={{ color: 'var(--primary)' }}>LIVE PRESENCE SIMULATOR</span>
                  </div>
                  <div className="admin-two-col">
                    <div>
                      <label className="label-txt" htmlFor="sim-title">Track title</label>
                      <input id="sim-title" className="input" value={simTitle} onChange={(e) => setSimTitle(e.target.value)} />
                    </div>
                    <div>
                      <label className="label-txt" htmlFor="sim-artist">Artist</label>
                      <input id="sim-artist" className="input" value={simArtist} onChange={(e) => setSimArtist(e.target.value)} />
                    </div>
                  </div>
                  <div className="chip-row">
                    {(['spotify', 'ytmusic', 'apple_music', 'deezer'] as StreamingPlatformId[]).map((p) => (
                      <button
                        key={p}
                        type="button"
                        className={`chip ${simPlatform === p ? 'selected' : ''}`}
                        onClick={() => setSimPlatform(p)}
                      >
                        {PLATFORMS[p].shortLabel}
                      </button>
                    ))}
                  </div>
                  <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      disabled={busyKey !== null || !simTitle.trim() || !simArtist.trim()}
                      onClick={async () => {
                        setBusyKey('sim_live');
                        try {
                          await adminSimulateNowPlaying({
                            title: simTitle,
                            artist: simArtist,
                            sourceApp: simPlatform,
                            stateCode: 1,
                          });
                          onNotify('Broadcasting simulated track live.');
                          await loadDashboard();
                        } catch (err) {
                          onNotify(String((err as Error)?.message ?? err), true);
                        } finally {
                          setBusyKey(null);
                        }
                      }}
                    >
                      Broadcast Live
                    </button>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      disabled={busyKey !== null}
                      onClick={async () => {
                        setBusyKey('sim_stop');
                        try {
                          await adminSimulateNowPlaying({
                            title: simTitle || 'Stopped',
                            artist: simArtist || 'Unda',
                            sourceApp: simPlatform,
                            stateCode: 0,
                          });
                          onNotify('Stopped simulated presence.');
                          await loadDashboard();
                        } catch (err) {
                          onNotify(String((err as Error)?.message ?? err), true);
                        } finally {
                          setBusyKey(null);
                        }
                      }}
                    >
                      Stop Live
                    </button>
                  </div>
                </div>
              </div>
            )}

            {tab === 'inbox' && (
              <>
                <div className="chip-row">
                  {(
                    [
                      ['all', `All (${data.feedback.length})`],
                      ['open', `Open (${data.feedback.filter((f) => f.status !== 'resolved').length})`],
                      ['new', 'New'],
                      ['planned', 'Planned'],
                      ['resolved', 'Resolved'],
                    ] as Array<[typeof fbFilter, string]>
                  ).map(([k, lbl]) => (
                    <button
                      key={k}
                      type="button"
                      className={`chip ${fbFilter === k ? 'selected' : ''}`}
                      onClick={() => setFbFilter(k)}
                    >
                      {lbl}
                    </button>
                  ))}
                </div>

                <div className="admin-two-col">
                  {filteredFeedback.length === 0 ? (
                    <div className="card">
                      <span className="small muted">No feedback matches this filter.</span>
                    </div>
                  ) : (
                    filteredFeedback.map((entry) => (
                      <div key={entry.id} className="card" style={{ gap: 8 }}>
                        <div className="row-between" style={{ gap: 8 }}>
                          <span className="mono-meta" style={{ color: 'var(--primary)' }}>
                            @{entry.username} · {entry.category.toUpperCase()}{entry.rating ? ` · ${entry.rating}/5` : ''}
                          </span>
                          <span className="tiny muted font-mono">{formatShortRelativeTime(entry.createdAt)}</span>
                        </div>
                        <div className="small" style={{ lineHeight: 1.5 }}>{entry.message}</div>
                        <div className="row-between" style={{ gap: 8, flexWrap: 'wrap' }}>
                          <span className="tiny muted font-mono">
                            {entry.platform || 'unknown'} · v{entry.appVersion || '?'}
                          </span>
                          {entry.githubIssueUrl && (
                            <a
                              href={entry.githubIssueUrl}
                              target="_blank"
                              rel="noreferrer"
                              className="row tiny"
                              style={{ gap: 4, color: 'var(--primary)', textDecoration: 'none' }}
                            >
                              Open GitHub Issue <ExternalLink size={12} />
                            </a>
                          )}
                        </div>
                        <div className="chip-row">
                          {(['new', 'reviewed', 'planned', 'resolved'] as FeedbackStatus[]).map((st) => (
                            <button
                              key={st}
                              type="button"
                              className={`chip ${entry.status === st ? 'selected' : ''}`}
                              disabled={busyKey !== null}
                              onClick={async () => {
                                if (entry.status === st) return;
                                setBusyKey(`fb-${entry.id}`);
                                try {
                                  await adminUpdateFeedbackStatus(entry.id, st);
                                  onNotify(`Feedback #${entry.id} -> ${st}`);
                                  await loadDashboard();
                                } catch (err) {
                                  onNotify(String((err as Error)?.message ?? err), true);
                                } finally {
                                  setBusyKey(null);
                                }
                              }}
                            >
                              {st[0].toUpperCase() + st.slice(1)}
                            </button>
                          ))}
                        </div>
                      </div>
                    ))
                  )}
                </div>

                <div className="card">
                  <div className="row-between" style={{ gap: 8, flexWrap: 'wrap' }}>
                    <span className="mono-label tertiary">OPS ALERTS ({data.opsAlerts.length})</span>
                    {data.opsAlerts.some((a) => !a.resolved) && (
                      <button
                        type="button"
                        className="btn btn-sage-soft btn-sm"
                        disabled={busyKey !== null}
                        onClick={async () => {
                          setBusyKey('resolve_all');
                          try {
                            const count = await adminResolveAllOpsAlerts();
                            onNotify(`Resolved ${count} alert(s).`);
                            await loadDashboard();
                          } catch (err) {
                            onNotify(String((err as Error)?.message ?? err), true);
                          } finally {
                            setBusyKey(null);
                          }
                        }}
                      >
                        Resolve all open ({data.opsAlerts.filter((a) => !a.resolved).length})
                      </button>
                    )}
                  </div>
                  {data.opsAlerts.length === 0 ? (
                    <span className="small muted">No ops alerts.</span>
                  ) : (
                    <div className="col" style={{ gap: 8 }}>
                      {data.opsAlerts.map((alert) => (
                        <div key={alert.id} className="admin-stat-card">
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
                                disabled={busyKey !== null}
                                onClick={async () => {
                                  setBusyKey(`al-${alert.id}`);
                                  try {
                                    await adminResolveOpsAlert(alert.id);
                                    await loadDashboard();
                                  } catch (err) {
                                    onNotify(String((err as Error)?.message ?? err), true);
                                  } finally {
                                    setBusyKey(null);
                                  }
                                }}
                              >
                                Resolve
                              </button>
                            )}
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                <div className="card">
                  <span className="mono-label tertiary">MATCH REPORTS ({data.matchReports.length})</span>
                  {data.matchReports.length === 0 ? (
                    <span className="small muted">No wrong-match reports.</span>
                  ) : (
                    <div className="admin-two-col">
                      {data.matchReports.map((mr) => (
                        <div key={mr.id} className="admin-stat-card">
                          <span className="small semibold">{mr.rawTitle} — {mr.rawArtist}</span>
                          <span className="tiny muted font-mono">
                            @{mr.reporterUsername}{mr.note ? ` · ${mr.note}` : ''}
                          </span>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </>
            )}

            {tab === 'users_config' && (
              <>
                <div className="card">
                  <span className="mono-label" style={{ color: 'var(--primary)' }}>REMOTE CONFIG</span>
                  <span className="tiny muted">
                    Current web build: <span className="font-mono">v{APP_VERSION}</span>. Raising minimum versionCode above Android builds forces a critical update modal.
                  </span>
                  <div className="admin-two-col">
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
                    <div className="row-between" style={{ alignSelf: 'end', paddingBottom: 8 }}>
                      <span className="small semibold">Kill switch</span>
                      <button
                        type="button"
                        className={`toggle ${cfgKillSwitch ? 'on' : ''}`}
                        aria-label="Toggle kill switch"
                        aria-pressed={cfgKillSwitch}
                        onClick={() => setCfgKillSwitch((v) => !v)}
                      />
                    </div>
                  </div>
                  <div>
                    <label className="label-txt" htmlFor="adm-kill-msg">Kill switch message</label>
                    <textarea
                      id="adm-kill-msg"
                      className="input"
                      style={{ minHeight: 64, resize: 'vertical' }}
                      maxLength={300}
                      value={cfgKillMsg}
                      onChange={(e) => setCfgKillMsg(e.target.value)}
                    />
                  </div>
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    style={{ alignSelf: 'flex-start' }}
                    disabled={busyKey !== null}
                    onClick={async () => {
                      setBusyKey('cfg');
                      try {
                        await adminUpdateAppConfig({
                          minSupportedVersion: Math.max(1, Number(cfgMinVersion) || 1),
                          killSwitch: cfgKillSwitch,
                          killSwitchMessage: cfgKillMsg.trim() || null,
                        });
                        onNotify('Remote config saved.');
                        await loadDashboard();
                      } catch (err) {
                        onNotify(String((err as Error)?.message ?? err), true);
                      } finally {
                        setBusyKey(null);
                      }
                    }}
                  >
                    {busyKey === 'cfg' ? 'Saving...' : 'Save config'}
                  </button>
                </div>

                <div className="card">
                  <div className="row-between" style={{ gap: 10, flexWrap: 'wrap' }}>
                    <div className="row" style={{ gap: 8 }}>
                      <Users size={16} color="var(--primary)" />
                      <span className="mono-label" style={{ color: 'var(--primary)' }}>
                        USERS DIRECTORY ({filteredUsers.length})
                      </span>
                    </div>
                    <div className="input-wrap" style={{ minWidth: 220, flex: '0 1 280px' }}>
                      <Search size={14} className="input-icon-left" color="var(--text-tertiary)" />
                      <input
                        className="input with-left"
                        placeholder="Search username or email"
                        value={userSearch}
                        onChange={(e) => setUserSearch(e.target.value)}
                      />
                    </div>
                  </div>
                  <div className="admin-table-wrap">
                    <table className="admin-table">
                      <thead>
                        <tr>
                          <th>User</th>
                          <th>Email</th>
                          <th>Listens</th>
                          <th>Last active</th>
                          <th />
                        </tr>
                      </thead>
                      <tbody>
                        {filteredUsers.map((u) => (
                          <tr key={u.id}>
                            <td>
                              <div className="col" style={{ gap: 1 }}>
                                <span className="semibold">{u.displayName || u.username}</span>
                                <span className="tiny muted font-mono">@{u.username}</span>
                              </div>
                            </td>
                            <td className="font-mono tiny muted">{u.email || u.id}</td>
                            <td className="font-mono">{u.listenCount}</td>
                            <td className="font-mono tiny muted">
                              {u.lastActiveAt ? formatShortRelativeTime(u.lastActiveAt) : 'never'}
                            </td>
                            <td style={{ textAlign: 'right' }}>
                              <button
                                type="button"
                                className="btn btn-secondary btn-sm"
                                onClick={() => onOpenProfile(u.id)}
                              >
                                View profile
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              </>
            )}
          </>
        ) : null}
      </main>
    </>
  );
};
