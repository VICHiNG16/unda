import React, { useMemo, useState } from 'react';
import {
  Activity,
  ArrowLeft,
  ExternalLink,
  EyeOff,
  MoreVertical,
  Plus,
  RefreshCw,
  Search,
  Share2,
  X,
} from 'lucide-react';
import { CoverPlayButton, TrackFeedCard } from '../components/Shared';
import {
  buildOpenUrl,
  formatListeningTime,
  formatRelativeListenTime,
  PLATFORMS,
  StreamingPlatformId,
  UserProfile,
  UserProfileDetail,
} from '../types';
import { PreviewState } from '../lib/previewPlayer';

interface ProfileViewProps {
  detail: UserProfileDetail;
  viewerDetail: UserProfileDetail | null;
  isOwnProfile: boolean;
  isSignedIn: boolean;
  nowMs: number;
  preferredPlatform: StreamingPlatformId;
  previewState: PreviewState;
  currentUser: UserProfile | null;
  onBack?: () => void;
  onOpenAuth?: () => void;
  onRefresh?: () => void;
  onReactivateVisibility?: () => Promise<void>;
  onTogglePreview: (key: string, track: UserProfileDetail['recentListens'][number]['track']) => void;
  onRemoveFriend?: () => Promise<void>;
  onBlockUser?: () => Promise<void>;
  onPublishManual?: (title: string, artist: string) => Promise<void>;
  onNotify: (text: string, isError?: boolean) => void;
}

export const ProfileView: React.FC<ProfileViewProps> = ({
  detail,
  viewerDetail,
  isOwnProfile,
  isSignedIn,
  nowMs,
  preferredPlatform,
  previewState,
  currentUser,
  onBack,
  onOpenAuth,
  onRefresh,
  onReactivateVisibility,
  onTogglePreview,
  onRemoveFriend,
  onBlockUser,
  onPublishManual,
  onNotify,
}) => {
  const [section, setSection] = useState<'stats' | 'history'>('stats');
  const [historyFilter, setHistoryFilter] = useState('');
  const [menuOpen, setMenuOpen] = useState(false);
  const [confirmAction, setConfirmAction] = useState<'remove' | 'block' | null>(null);
  const [showPublish, setShowPublish] = useState(false);
  const [pubTitle, setPubTitle] = useState('');
  const [pubArtist, setPubArtist] = useState('');
  const [pubBusy, setPubBusy] = useState(false);

  const ghostUntil = currentUser?.ghostUntilEpochMs ?? null;
  const ghostActive = Boolean(isOwnProfile && isSignedIn && ghostUntil && ghostUntil > nowMs);
  const isInvisible = Boolean(isOwnProfile && isSignedIn && currentUser && (!currentUser.sharing || ghostActive));

  const stats = detail.stats;
  const maxArtist = Math.max(1, ...detail.topArtistsThisWeek.map((a) => a.plays));
  const peakShort = stats.peakHourLocal !== null
    ? `${String(stats.peakHourLocal).padStart(2, '0')}–${String((stats.peakHourLocal + 1) % 24).padStart(2, '0')} peak`
    : 'no peak yet';

  // Shared taste card on friend profiles
  const sharedTaste = useMemo(() => {
    if (isOwnProfile || !viewerDetail) return null;
    const myArtists = new Set(viewerDetail.topArtistsThisWeek.map((a) => a.artistName.toLowerCase()));
    const sharedArtists = detail.topArtistsThisWeek
      .filter((a) => myArtists.has(a.artistName.toLowerCase()))
      .map((a) => a.artistName);
    const myTracks = new Set(
      viewerDetail.stats.topTracks.map((t) => `${t.track.artist.toLowerCase()}::${t.track.title.toLowerCase()}`),
    );
    const sharedTracks = detail.stats.topTracks.filter((t) =>
      myTracks.has(`${t.track.artist.toLowerCase()}::${t.track.title.toLowerCase()}`),
    );
    if (sharedArtists.length === 0 && sharedTracks.length === 0) return null;
    const denom = Math.max(1, Math.min(viewerDetail.topArtistsThisWeek.length, detail.topArtistsThisWeek.length));
    const score = Math.min(99, Math.round(((sharedArtists.length / denom) * 70) + Math.min(30, sharedTracks.length * 10)));
    return { sharedArtists, sharedTracksCount: sharedTracks.length, score };
  }, [isOwnProfile, viewerDetail, detail]);

  const filteredHistory = useMemo(() => {
    const q = historyFilter.trim().toLowerCase();
    if (!q) return detail.recentListens;
    return detail.recentListens.filter((l) => {
      const plat = PLATFORMS[l.sourceApp]?.shortLabel.toLowerCase() ?? '';
      return (
        l.track.title.toLowerCase().includes(q)
        || l.track.artist.toLowerCase().includes(q)
        || plat.includes(q)
      );
    });
  }, [detail.recentListens, historyFilter]);

  async function shareProfile() {
    const np = detail.nowPlaying;
    const text = np
      ? `${detail.profile.displayName || detail.profile.username} (@${detail.profile.username}) is listening to "${np.track.title}" by ${np.track.artist} on Unda`
      : `Follow @${detail.profile.username} on Unda`;
    try {
      if (navigator.share) {
        await navigator.share({ title: 'Unda', text });
      } else {
        await navigator.clipboard.writeText(text);
        onNotify('Profile copied to clipboard.');
      }
    } catch {
      // cancelled
    }
  }

  return (
    <>
      <header className="top-bar">
        <div className="row" style={{ gap: 10, minWidth: 0 }}>
          {onBack && (
            <button type="button" className="icon-btn bordered" onClick={onBack} aria-label="Back">
              <ArrowLeft size={16} />
            </button>
          )}
          <div className="col" style={{ gap: 1, minWidth: 0 }}>
            <h1 className="truncate">
              {isOwnProfile ? 'Profile' : detail.profile.displayName || detail.profile.username}
            </h1>
            {!isSignedIn && isOwnProfile ? (
              <div className="top-bar-sub muted">on this device</div>
            ) : isInvisible ? (
              <div className="top-bar-sub warn">
                <span className="status-dot warn" />
                {ghostActive && ghostUntil
                  ? `incognito until ${new Date(ghostUntil).toLocaleTimeString('en-US', { hour: '2-digit', minute: '2-digit', hour12: false })}`
                  : 'sharing paused'}
              </div>
            ) : detail.nowPlaying?.displayStatus === 'LISTENING_NOW' ? (
              <div className="top-bar-sub">
                <span className="status-dot" />
                live now
              </div>
            ) : null}
          </div>
        </div>
        <div className="top-actions">
          {(!isOwnProfile || isSignedIn) && (
            <button type="button" className="icon-btn bordered" onClick={shareProfile} aria-label="Share profile">
              <Share2 size={15} />
            </button>
          )}
          {isOwnProfile && onRefresh && (
            <button type="button" className="icon-btn bordered" onClick={onRefresh} aria-label="Refresh profile">
              <RefreshCw size={15} />
            </button>
          )}
          {!isOwnProfile && (onRemoveFriend || onBlockUser) && (
            <div className="dropdown-wrap">
              <button
                type="button"
                className="icon-btn bordered"
                aria-label="Profile options"
                onClick={() => setMenuOpen((v) => !v)}
              >
                <MoreVertical size={16} />
              </button>
              {menuOpen && (
                <div className="dropdown-menu">
                  {detail.isFriend && onRemoveFriend && (
                    <button type="button" onClick={() => { setMenuOpen(false); setConfirmAction('remove'); }}>
                      Remove friend
                    </button>
                  )}
                  {onBlockUser && (
                    <button
                      type="button"
                      style={{ color: 'var(--error)' }}
                      onClick={() => { setMenuOpen(false); setConfirmAction('block'); }}
                    >
                      Block user
                    </button>
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      </header>

      <main className="content">
        {/* Open editorial Profile Identity Hero directly on canvas */}
        <div className="profile-hero">
          <div className="row" style={{ gap: 14 }}>
            <div className="avatar lg">
              {(isOwnProfile && !isSignedIn
                ? 'Y'
                : (detail.profile.displayName || detail.profile.username).slice(0, 1)
              ).toUpperCase()}
            </div>
            <div className="col flex-1" style={{ gap: 3 }}>
              <div className="row" style={{ gap: 8 }}>
                <span style={{ fontSize: 19, fontWeight: 500, letterSpacing: '-0.02em' }} className="truncate">
                  {isOwnProfile && !isSignedIn
                    ? 'Your listening'
                    : detail.profile.displayName || detail.profile.username}
                </span>
                <span className={`badge ${isOwnProfile ? 'accent' : ''}`}>
                  {isOwnProfile ? (isSignedIn ? 'YOU' : 'LOCAL') : detail.isFriend ? 'FRIEND' : 'PROFILE'}
                </span>
              </div>
              <span className="mono-meta muted">
                {isOwnProfile && !isSignedIn
                  ? `ON THIS DEVICE · ${detail.profile.historyDays}D ARCHIVE`
                  : `@${detail.profile.username} · ${detail.profile.historyDays}D ARCHIVE`}
              </span>
            </div>
            {isOwnProfile && !isSignedIn && onOpenAuth && (
              <button type="button" className="btn btn-sage-soft btn-sm" onClick={onOpenAuth}>
                Sign in
              </button>
            )}
          </div>

          {isInvisible ? (
            <div className="profile-status-pill warn">
              <div className="row" style={{ gap: 7, color: 'var(--warning)' }}>
                <EyeOff size={14} />
                <span className="small" style={{ color: 'var(--warning)', fontWeight: 500 }}>
                  Live presence hidden
                </span>
              </div>
              {onReactivateVisibility && (
                <button
                  type="button"
                  className="btn btn-sage-soft btn-sm"
                  onClick={onReactivateVisibility}
                >
                  Resume
                </button>
              )}
            </div>
          ) : isOwnProfile && onPublishManual ? (
            <div className="profile-status-pill">
              <span className="mono-meta muted" style={{ fontSize: 10.5 }}>
                {!isSignedIn ? 'local archive' : detail.nowPlaying ? 'live on web' : 'manual presence'}
              </span>
              <button
                type="button"
                className="btn btn-sage-soft btn-sm"
                onClick={() => { setPubTitle(''); setPubArtist(''); setShowPublish(true); }}
              >
                <Plus size={13} />
                {isSignedIn ? 'Publish track' : 'Log track'}
              </button>
            </div>
          ) : null}
        </div>

        {/* Live Presence Card when visible and playing */}
        {!isInvisible && detail.nowPlaying && (
          <TrackFeedCard
            item={detail.nowPlaying}
            previewKey={`profile_np_${detail.profile.id}`}
            previewState={previewState}
            preferredPlatform={preferredPlatform}
            nowMs={nowMs}
            isOwnCard={isOwnProfile}
            onTogglePreview={() => onTogglePreview(`profile_np_${detail.profile.id}`, detail.nowPlaying!.track)}
          />
        )}

        {sharedTaste && (
          <div className="card card-accent" style={{ gap: 8 }}>
            <div className="row-between">
              <div className="row" style={{ gap: 7, color: 'var(--primary)' }}>
                <Activity size={14} strokeWidth={2} />
                <span className="mono-label" style={{ color: 'var(--primary)' }}>
                  SHARED TASTE
                </span>
              </div>
              <span className="badge accent tnum">{sharedTaste.score}% MATCH</span>
            </div>
            <div className="small">
              {sharedTaste.sharedArtists.length > 0 && (
                <span>
                  Shared artists: <strong>{sharedTaste.sharedArtists.slice(0, 4).join(', ')}</strong>
                </span>
              )}
              {sharedTaste.sharedTracksCount > 0 && (
                <span className="muted">
                  {' '}· {sharedTaste.sharedTracksCount} tracks in common
                </span>
              )}
            </div>
          </div>
        )}

        <div className="segmented" role="tablist" aria-label="Profile sections">
          <button
            type="button"
            role="tab"
            aria-selected={section === 'stats'}
            className={section === 'stats' ? 'active' : ''}
            onClick={() => setSection('stats')}
          >
            Overview
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={section === 'history'}
            className={section === 'history' ? 'active' : ''}
            onClick={() => setSection('history')}
          >
            <span>Archive</span>
            <span className="seg-count">{detail.recentListens.length}</span>
          </button>
        </div>

        {section === 'stats' ? (
          <>
            {/* 3-Column Compact Metrics Grid (exact onda_profil) */}
            <div className="stats-grid-3">
              <div className="stat-tile">
                <span className="mono-label tertiary" style={{ fontSize: 9.5 }}>LISTENS</span>
                <div className="stat-value sage">{stats.totalListens}</div>
                <div className="mono-meta tertiary" style={{ fontSize: 10 }}>
                  {stats.uniqueTracks} unique
                </div>
              </div>
              <div className="stat-tile">
                <span className="mono-label tertiary" style={{ fontSize: 9.5 }}>TIME</span>
                <div className="stat-value">{formatListeningTime(stats.totalListenMs)}</div>
                <div className="mono-meta tertiary" style={{ fontSize: 10 }}>
                  {detail.profile.historyDays} days
                </div>
              </div>
              <div className="stat-tile">
                <span className="mono-label tertiary" style={{ fontSize: 9.5 }}>STREAK</span>
                <div className="stat-value amber">{stats.streakDays}d</div>
                <div className="mono-meta tertiary truncate" style={{ fontSize: 10 }}>
                  {peakShort}
                </div>
              </div>
            </div>

            {detail.recentListens.length === 0 && detail.topArtistsThisWeek.length === 0 && (
              <div className="card" style={{ padding: 20, gap: 6 }}>
                <div className="bold">No tracks saved yet</div>
                <div className="small muted" style={{ lineHeight: 1.5 }}>
                  {isOwnProfile && !isSignedIn
                    ? 'Log a track above or play music on Android for at least 30 seconds and it will appear in your archive automatically.'
                    : 'Tracks appear here after being played for at least 30 seconds or 50% duration.'}
                </div>
              </div>
            )}

            {detail.topArtistsThisWeek.length > 0 && (
              <section className="setting-group">
                <div className="setting-group-header">
                  <span className="setting-group-title">TOP ARTISTS</span>
                  <span className="mono-label tertiary" style={{ fontSize: 10 }}>7 DAYS</span>
                </div>
                <div className="setting-card">
                  {detail.topArtistsThisWeek.map((artist, idx) => (
                    <button
                      key={artist.artistName}
                      type="button"
                      className="setting-row-col setting-row-btn"
                      onClick={() => {
                        setHistoryFilter(artist.artistName);
                        setSection('history');
                      }}
                    >
                      <div className="row-between" style={{ width: '100%' }}>
                        <div className="row flex-1" style={{ gap: 9 }}>
                          <span
                            className="mono-meta"
                            style={{
                              width: 22,
                              color: idx === 0 ? 'var(--primary)' : 'var(--text-tertiary)',
                              flexShrink: 0,
                            }}
                          >
                            {String(idx + 1).padStart(2, '0')}
                          </span>
                          <span className="semibold truncate">{artist.artistName}</span>
                        </div>
                        <span
                          className="mono-meta"
                          style={{ color: idx === 0 ? 'var(--primary)' : 'var(--text-muted)' }}
                        >
                          {artist.plays}
                        </span>
                      </div>
                      <div className="progress-track">
                        <div
                          className={`progress-fill ${idx === 0 ? '' : 'neutral'}`}
                          style={{ width: `${Math.max(8, (artist.plays / maxArtist) * 100)}%` }}
                        />
                      </div>
                    </button>
                  ))}
                </div>
              </section>
            )}

            {stats.topTracks.length > 0 && (
              <section className="setting-group">
                <div className="setting-group-header">
                  <span className="setting-group-title">TOP TRACKS</span>
                  <span className="mono-label tertiary" style={{ fontSize: 10 }}>
                    {stats.topTracks.length} TRACKS
                  </span>
                </div>
                <div className="setting-card">
                  {stats.topTracks.map((t, idx) => {
                    const key = `profile_top_${detail.profile.id}_${idx}`;
                    const isCurrent = previewState.activeTrackKey === key;
                    return (
                      <div key={key} className="setting-row" style={{ padding: '10px 12px' }}>
                        <div className="row flex-1" style={{ gap: 12 }}>
                          <CoverPlayButton
                            size="md"
                            url={t.track.coverUrl}
                            alt={t.track.title}
                            isPlaying={isCurrent && previewState.isPlaying}
                            isLoading={isCurrent && previewState.isLoading}
                            progress={isCurrent ? previewState.progress : 0}
                            onClick={() => onTogglePreview(key, t.track)}
                          />
                          <div className="col flex-1" style={{ gap: 2 }}>
                            <span className="small bold truncate">{t.track.title}</span>
                            <span className="tiny muted truncate">{t.track.artist}</span>
                          </div>
                        </div>
                        <a
                          href={buildOpenUrl(preferredPlatform, t.track)}
                          target="_blank"
                          rel="noreferrer"
                          className="icon-btn sm"
                          style={{ color: 'var(--text-tertiary)' }}
                          aria-label={`Open in ${PLATFORMS[preferredPlatform].displayName}`}
                        >
                          <ExternalLink size={14} />
                        </a>
                      </div>
                    );
                  })}
                </div>
              </section>
            )}
          </>
        ) : (
          <>
            <div className="input-wrap">
              <span className="input-icon-left"><Search size={15} /></span>
              <input
                className="input pill with-left with-right"
                placeholder="Filter archive (track, artist, service)..."
                aria-label="Filter archive"
                value={historyFilter}
                onChange={(e) => setHistoryFilter(e.target.value)}
              />
              {historyFilter && (
                <button
                  type="button"
                  className="icon-btn sm input-icon-right"
                  aria-label="Clear filter"
                  onClick={() => setHistoryFilter('')}
                >
                  <X size={15} />
                </button>
              )}
            </div>

            {filteredHistory.length === 0 ? (
              <div className="card" style={{ padding: 18 }}>
                <div className="bold">
                  {historyFilter ? `No listens matching "${historyFilter}"` : 'Archive is empty right now'}
                </div>
                <div className="small muted">
                  {historyFilter
                    ? 'Clear the filter to view your full archive.'
                    : 'Tracks appear here after being played for at least 30s or 50% duration.'}
                </div>
              </div>
            ) : (
              <div className="setting-card">
                {filteredHistory.map((item, idx) => {
                  const key = `profile_hist_${detail.profile.id}_${idx}_${item.playedAtEpochMs}`;
                  const isCurrent = previewState.activeTrackKey === key;
                  const platLabel = PLATFORMS[item.sourceApp].shortLabel;
                  return (
                    <div key={key} className="setting-row" style={{ padding: '10px 12px' }}>
                      <div className="row flex-1" style={{ gap: 12 }}>
                        <CoverPlayButton
                          size="md"
                          url={item.track.coverUrl}
                          alt={item.track.title}
                          isPlaying={isCurrent && previewState.isPlaying}
                          isLoading={isCurrent && previewState.isLoading}
                          progress={isCurrent ? previewState.progress : 0}
                          onClick={() => onTogglePreview(key, item.track)}
                        />
                        <div className="col flex-1" style={{ gap: 2 }}>
                          <span className="small bold truncate">{item.track.title}</span>
                          <span className="tiny muted truncate">{item.track.artist}</span>
                          <span className="mono-meta tertiary" style={{ fontSize: 10 }}>
                            {platLabel.toUpperCase()} · {formatRelativeListenTime(item.playedAtEpochMs, nowMs)}
                          </span>
                        </div>
                      </div>
                      <a
                        href={buildOpenUrl(preferredPlatform, item.track)}
                        target="_blank"
                        rel="noreferrer"
                        className="icon-btn sm"
                        style={{ color: 'var(--text-tertiary)' }}
                        aria-label={`Open in ${PLATFORMS[preferredPlatform].displayName}`}
                      >
                        <ExternalLink size={14} />
                      </a>
                    </div>
                  );
                })}
              </div>
            )}
          </>
        )}
      </main>

      {confirmAction && (
        <div className="modal-backdrop" onClick={() => setConfirmAction(null)}>
          <div className="modal-card" role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <h3 className="modal-title">
              {confirmAction === 'remove' ? 'Remove friend?' : 'Block this user?'}
            </h3>
            <div className="small muted">
              {confirmAction === 'remove'
                ? 'You will no longer see each other’s activity in the Feed.'
                : 'Your friendship and requests will be cleared, and they will not be able to view your profile.'}
            </div>
            <div className="row" style={{ justifyContent: 'flex-end' }}>
              <button type="button" className="btn btn-ghost" onClick={() => setConfirmAction(null)}>
                Cancel
              </button>
              <button
                type="button"
                className={`btn ${confirmAction === 'block' ? 'btn-danger-solid' : 'btn-primary'}`}
                onClick={async () => {
                  const act = confirmAction;
                  setConfirmAction(null);
                  if (act === 'remove') await onRemoveFriend?.();
                  else await onBlockUser?.();
                }}
              >
                {confirmAction === 'remove' ? 'Remove' : 'Block'}
              </button>
            </div>
          </div>
        </div>
      )}

      {showPublish && (
        <div className="modal-backdrop" onClick={() => setShowPublish(false)}>
          <div className="modal-card" role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <div className="col" style={{ gap: 4 }}>
              <span className="mono-label tertiary">MANUAL PRESENCE</span>
              <h3 className="modal-title">Publish track</h3>
            </div>
            <div className="small muted">
              Detection is automatic on Android; on Web you can update your current track manually.
            </div>
            <input
              className="input"
              placeholder="Artist (e.g. Daft Punk)"
              value={pubArtist}
              onChange={(e) => setPubArtist(e.target.value)}
            />
            <input
              className="input"
              placeholder="Track title (e.g. One More Time)"
              value={pubTitle}
              onChange={(e) => setPubTitle(e.target.value)}
            />
            <div className="row" style={{ justifyContent: 'flex-end' }}>
              <button type="button" className="btn btn-ghost" onClick={() => setShowPublish(false)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={pubBusy || !pubTitle.trim() || !pubArtist.trim()}
                onClick={async () => {
                  setPubBusy(true);
                  await onPublishManual?.(pubTitle.trim(), pubArtist.trim());
                  setPubBusy(false);
                  setShowPublish(false);
                }}
              >
                Publish live
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
