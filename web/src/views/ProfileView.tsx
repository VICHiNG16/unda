import React, { useMemo, useState } from 'react';
import {
  Activity,
  ArrowLeft,
  ExternalLink,
  EyeOff,
  Loader2,
  MessageCircle,
  MoreVertical,
  Music,
  Plus,
  RefreshCw,
  Search,
  Send,
  Share2,
  SlidersHorizontal,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react';
import { CoverPlayButton, TrackFeedCard } from '../components/Shared';
import { EmbeddedTrackCard, TrackPickerModal } from '../components/SocialShared';
import {
  AnthemTrack,
  buildOpenUrl,
  formatListeningTime,
  formatRelativeListenTime,
  PLATFORMS,
  StreamingPlatformId,
  TrackSummary,
  UserProfile,
  UserProfileDetail,
} from '../types';
import { PreviewState } from '../lib/previewPlayer';
import { trackDedupeKey } from '../lib/socialApi';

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
  onTogglePreview: (key: string, track: TrackSummary) => void;
  onMessageFriend?: () => void;
  onSendToChat?: (track: TrackSummary) => void;
  onPostToFeed?: (track: TrackSummary) => void;
  onSaveCustomization?: (params: {
    displayName: string | null;
    bio: string;
    vibeTag: string;
    anthemTrack: AnthemTrack | null;
    favoriteTracks: TrackSummary[];
  }) => Promise<void>;
  onRemoveFriend?: () => Promise<void>;
  onBlockUser?: () => Promise<void>;
  onPublishManual?: (title: string, artist: string) => Promise<void>;
  onNotify: (text: string, isError?: boolean) => void;
}

const VIBE_SUGGESTIONS = ['late night', 'vinyl mode', 'focus flow', 'roadtrip', 'discovery', 'lo-fi calm'];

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
  onMessageFriend,
  onSendToChat,
  onPostToFeed,
  onSaveCustomization,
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

  // Customize modal state
  const [showCustomize, setShowCustomize] = useState(false);
  const [custName, setCustName] = useState('');
  const [custBio, setCustBio] = useState('');
  const [custVibe, setCustVibe] = useState('');
  const [custAnthem, setCustAnthem] = useState<AnthemTrack | null>(null);
  const [custAnthemNote, setCustAnthemNote] = useState('');
  const [custFavorites, setCustFavorites] = useState<TrackSummary[]>([]);
  const [custSaving, setCustSaving] = useState(false);
  const [pickerMode, setPickerMode] = useState<'anthem' | 'favorite' | null>(null);

  const ghostUntil = currentUser?.ghostUntilEpochMs ?? null;
  const ghostActive = Boolean(isOwnProfile && isSignedIn && ghostUntil && ghostUntil > nowMs);
  const isInvisible = Boolean(isOwnProfile && isSignedIn && currentUser && (!currentUser.sharing || ghostActive));

  const profileBio = detail.profile.bio ?? (isOwnProfile ? currentUser?.bio : '') ?? '';
  const profileVibe = detail.profile.vibeTag ?? (isOwnProfile ? currentUser?.vibeTag : '') ?? '';
  const profileAnthem = detail.profile.anthemTrack ?? (isOwnProfile ? currentUser?.anthemTrack : null) ?? null;
  const profileFavorites = (detail.profile.favoriteTracks ?? (isOwnProfile ? currentUser?.favoriteTracks : []) ?? []).slice(0, 4);

  const archiveTracks = useMemo(
    () => detail.recentListens.map((l) => l.track),
    [detail.recentListens],
  );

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

  const openCustomizeModal = () => {
    setCustName(detail.profile.displayName ?? currentUser?.displayName ?? '');
    setCustBio(profileBio);
    setCustVibe(profileVibe);
    setCustAnthem(profileAnthem);
    setCustAnthemNote(profileAnthem?.note ?? '');
    setCustFavorites(profileFavorites);
    setPickerMode(null);
    setShowCustomize(true);
  };

  const handleSaveCustomize = async () => {
    if (!onSaveCustomization || custSaving) return;
    setCustSaving(true);
    try {
      await onSaveCustomization({
        displayName: custName.trim() || null,
        bio: custBio.trim(),
        vibeTag: custVibe.trim(),
        anthemTrack: custAnthem
          ? { ...custAnthem, note: custAnthemNote.trim() || null }
          : null,
        favoriteTracks: custFavorites.slice(0, 4),
      });
      setShowCustomize(false);
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setCustSaving(false);
    }
  };

  const selectedFavKeys = useMemo(
    () => new Set(custFavorites.map((t) => trackDedupeKey(t))),
    [custFavorites],
  );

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
          {!isOwnProfile && detail.isFriend && onMessageFriend && (
            <button
              type="button"
              className="btn btn-sage-soft btn-sm"
              onClick={onMessageFriend}
            >
              <MessageCircle size={13} />
              Message
            </button>
          )}
          {isOwnProfile && isSignedIn && onSaveCustomization && (
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={openCustomizeModal}
            >
              <SlidersHorizontal size={13} />
              Customize
            </button>
          )}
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
              <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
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
              {(profileVibe || profileBio) && (
                <div className="col" style={{ gap: 6, marginTop: 6 }}>
                  {profileVibe && (
                    <div>
                      <span className="badge accent">
                        <Sparkles size={10} />
                        {profileVibe}
                      </span>
                    </div>
                  )}
                  {profileBio && (
                    <p className="profile-bio">{profileBio}</p>
                  )}
                </div>
              )}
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

        {/* Pinned Anthem Card */}
        {profileAnthem && (
          <section className="setting-group">
            <div className="setting-group-header">
              <span className="setting-group-title" style={{ color: 'var(--primary)' }}>ANTHEM</span>
              {isOwnProfile && isSignedIn && onSaveCustomization && (
                <button
                  type="button"
                  className="mono-label tertiary"
                  style={{ background: 'none', border: 'none', cursor: 'pointer', padding: 0 }}
                  onClick={openCustomizeModal}
                >
                  EDIT
                </button>
              )}
            </div>
            <EmbeddedTrackCard
              track={profileAnthem}
              note={profileAnthem.note}
              previewKey={`anthem_${detail.profile.id}`}
              previewState={previewState}
              preferredPlatform={preferredPlatform}
              onTogglePreview={onTogglePreview}
              tone="sage"
              rightAction={
                onSendToChat && isSignedIn ? (
                  <button
                    type="button"
                    className="icon-btn sm"
                    style={{ color: 'var(--primary)' }}
                    aria-label="Send anthem to chat"
                    title="Send to chat"
                    onClick={() => onSendToChat(profileAnthem)}
                  >
                    <Send size={13} />
                  </button>
                ) : undefined
              }
            />
          </section>
        )}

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
            onSendToChat={onSendToChat && isSignedIn ? () => onSendToChat(detail.nowPlaying!.track) : undefined}
            onPostToFeed={onPostToFeed && isSignedIn ? () => onPostToFeed(detail.nowPlaying!.track) : undefined}
          />
        )}

        {/* Favorite Tracks Showcase (up to 4 tracks) */}
        {profileFavorites.length > 0 && (
          <section className="setting-group">
            <div className="setting-group-header">
              <span className="setting-group-title">FAVORITES</span>
              <span className="mono-label tertiary" style={{ fontSize: 10 }}>
                {profileFavorites.length}/4
              </span>
            </div>
            <div className="favorites-grid">
              {profileFavorites.map((fav, idx) => {
                const key = `fav_${detail.profile.id}_${idx}_${trackDedupeKey(fav)}`;
                const isCurrent = previewState.activeTrackKey === key;
                return (
                  <div key={key} className="favorite-tile">
                    <div className="row" style={{ gap: 10 }}>
                      <CoverPlayButton
                        size="md"
                        url={fav.coverUrl}
                        alt={fav.title}
                        isPlaying={isCurrent && previewState.isPlaying}
                        isLoading={isCurrent && previewState.isLoading}
                        progress={isCurrent ? previewState.progress : 0}
                        onClick={() => onTogglePreview(key, fav)}
                      />
                      <div className="col flex-1" style={{ gap: 1 }}>
                        <span className="small bold truncate">{fav.title}</span>
                        <span className="tiny muted truncate">{fav.artist}</span>
                      </div>
                      <a
                        href={buildOpenUrl(preferredPlatform, fav)}
                        target="_blank"
                        rel="noreferrer"
                        className="icon-btn sm"
                        style={{ color: 'var(--text-tertiary)' }}
                        aria-label={`Open in ${PLATFORMS[preferredPlatform].displayName}`}
                      >
                        <ExternalLink size={13} />
                      </a>
                    </div>
                  </div>
                );
              })}
            </div>
          </section>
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
            {/* 3-Column Compact Metrics Grid */}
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
                        <div className="row" style={{ gap: 2, flexShrink: 0 }}>
                          {isSignedIn && onSendToChat && (
                            <button
                              type="button"
                              className="icon-btn sm"
                              style={{ color: 'var(--text-tertiary)' }}
                              aria-label="Send to chat"
                              title="Send to chat"
                              onClick={() => onSendToChat(t.track)}
                            >
                              <Send size={13} />
                            </button>
                          )}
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
                      <div className="row" style={{ gap: 1, flexShrink: 0 }}>
                        {isSignedIn && onPostToFeed && (
                          <button
                            type="button"
                            className="icon-btn sm"
                            style={{ color: 'var(--text-tertiary)' }}
                            title="Post to feed"
                            aria-label="Post to feed"
                            onClick={() => onPostToFeed(item.track)}
                          >
                            <Share2 size={13} />
                          </button>
                        )}
                        {isSignedIn && onSendToChat && (
                          <button
                            type="button"
                            className="icon-btn sm"
                            style={{ color: 'var(--text-tertiary)' }}
                            title="Send to chat"
                            aria-label="Send to chat"
                            onClick={() => onSendToChat(item.track)}
                          >
                            <Send size={13} />
                          </button>
                        )}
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
                    </div>
                  );
                })}
              </div>
            )}
          </>
        )}
      </main>

      {/* Customize Profile Modal */}
      {showCustomize && (
        <div className="modal-backdrop" onClick={() => setShowCustomize(false)}>
          <div
            className="modal-card modal-tall"
            role="dialog"
            aria-modal="true"
            aria-label="Customize profile"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="row-between">
              <div className="col" style={{ gap: 2 }}>
                <span className="mono-label tertiary">IDENTITY & TASTE</span>
                <h3 className="modal-title">Customize profile</h3>
              </div>
              <button type="button" className="icon-btn surface" aria-label="Close" onClick={() => setShowCustomize(false)}>
                <X size={16} />
              </button>
            </div>

            <div className="picker-scroll" style={{ gap: 14 }}>
              <div>
                <label className="label-txt" htmlFor="cust-name">Display name</label>
                <input
                  id="cust-name"
                  className="input"
                  maxLength={40}
                  value={custName}
                  onChange={(e) => setCustName(e.target.value)}
                />
              </div>

              <div>
                <label className="label-txt" htmlFor="cust-bio">Bio</label>
                <textarea
                  id="cust-bio"
                  className="input"
                  style={{ minHeight: 72, resize: 'vertical', lineHeight: 1.4 }}
                  maxLength={160}
                  placeholder="A short line about your sound..."
                  value={custBio}
                  onChange={(e) => setCustBio(e.target.value)}
                />
                <div className="mono-meta tertiary" style={{ textAlign: 'right', fontSize: 10, marginTop: 3 }}>
                  {custBio.length}/160
                </div>
              </div>

              <div className="col" style={{ gap: 7 }}>
                <label className="label-txt" htmlFor="cust-vibe" style={{ marginBottom: 0 }}>Vibe tag</label>
                <input
                  id="cust-vibe"
                  className="input"
                  maxLength={32}
                  placeholder="e.g. late night, vinyl mode"
                  value={custVibe}
                  onChange={(e) => setCustVibe(e.target.value)}
                />
                <div className="chip-row">
                  {VIBE_SUGGESTIONS.map((v) => (
                    <button
                      key={v}
                      type="button"
                      className={`chip ${custVibe.toLowerCase() === v ? 'selected' : ''}`}
                      style={{ padding: '4px 10px', fontSize: 11.5 }}
                      onClick={() => setCustVibe(custVibe.toLowerCase() === v ? '' : v)}
                    >
                      {v}
                    </button>
                  ))}
                </div>
              </div>

              <div className="col" style={{ gap: 8 }}>
                <div className="row-between">
                  <span className="label-txt" style={{ marginBottom: 0 }}>Pinned Anthem</span>
                  {custAnthem && (
                    <button
                      type="button"
                      className="mono-label"
                      style={{ color: 'var(--error)', background: 'none', border: 'none', cursor: 'pointer' }}
                      onClick={() => { setCustAnthem(null); setCustAnthemNote(''); }}
                    >
                      CLEAR
                    </button>
                  )}
                </div>
                {custAnthem ? (
                  <div className="col" style={{ gap: 8 }}>
                    <div className="embedded-track sage compact">
                      <div className="row" style={{ gap: 10 }}>
                        {custAnthem.coverUrl ? (
                          <img src={custAnthem.coverUrl} alt={custAnthem.title} className="cover sm" />
                        ) : (
                          <div className="cover sm"><Music size={15} color="#5C616B" /></div>
                        )}
                        <div className="col flex-1" style={{ gap: 1 }}>
                          <span className="small bold truncate">{custAnthem.title}</span>
                          <span className="tiny muted truncate">{custAnthem.artist}</span>
                        </div>
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => setPickerMode('anthem')}
                        >
                          Change
                        </button>
                      </div>
                    </div>
                    <input
                      className="input"
                      maxLength={80}
                      placeholder="Short note on why this is your anthem (optional)"
                      value={custAnthemNote}
                      onChange={(e) => setCustAnthemNote(e.target.value)}
                    />
                  </div>
                ) : (
                  <button
                    type="button"
                    className="btn btn-secondary btn-full"
                    onClick={() => setPickerMode('anthem')}
                  >
                    <Music size={14} />
                    Pick Anthem from Archive
                  </button>
                )}
              </div>

              <div className="col" style={{ gap: 8 }}>
                <div className="row-between">
                  <span className="label-txt" style={{ marginBottom: 0 }}>
                    Favorite Tracks ({custFavorites.length}/4)
                  </span>
                  {custFavorites.length < 4 && (
                    <button
                      type="button"
                      className="mono-label"
                      style={{ color: 'var(--primary)', background: 'none', border: 'none', cursor: 'pointer' }}
                      onClick={() => setPickerMode('favorite')}
                    >
                      + ADD
                    </button>
                  )}
                </div>

                {custFavorites.length === 0 ? (
                  <div className="tiny muted">Pin up to 4 tracks to showcase on your profile.</div>
                ) : (
                  <div className="col" style={{ gap: 6 }}>
                    {custFavorites.map((fav, idx) => (
                      <div key={`${trackDedupeKey(fav)}_${idx}`} className="embedded-track elevated compact">
                        <div className="row" style={{ gap: 10 }}>
                          {fav.coverUrl ? (
                            <img src={fav.coverUrl} alt={fav.title} className="cover sm" />
                          ) : (
                            <div className="cover sm"><Music size={14} color="#5C616B" /></div>
                          )}
                          <div className="col flex-1" style={{ gap: 1 }}>
                            <span className="small bold truncate">{fav.title}</span>
                            <span className="tiny muted truncate">{fav.artist}</span>
                          </div>
                          <button
                            type="button"
                            className="icon-btn sm"
                            style={{ color: 'var(--error)' }}
                            aria-label={`Remove ${fav.title}`}
                            onClick={() =>
                              setCustFavorites((prev) => prev.filter((_, i) => i !== idx))
                            }
                          >
                            <Trash2 size={13} />
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>

            <div className="row" style={{ justifyContent: 'flex-end', gap: 8 }}>
              <button type="button" className="btn btn-ghost" onClick={() => setShowCustomize(false)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={custSaving}
                onClick={handleSaveCustomize}
              >
                {custSaving && <Loader2 size={14} className="spin" />}
                Save profile
              </button>
            </div>
          </div>
        </div>
      )}

      {pickerMode && (
        <TrackPickerModal
          title={pickerMode === 'anthem' ? 'Pick your Anthem' : 'Add Favorite Track'}
          subtitle={
            pickerMode === 'anthem'
              ? 'Featured at the top of your profile.'
              : `Choose up to 4 tracks (${custFavorites.length}/4 selected).`
          }
          archiveTracks={archiveTracks}
          favoriteTracks={custFavorites}
          nowPlayingTrack={detail.nowPlaying?.track ?? null}
          selectedKeys={pickerMode === 'favorite' ? selectedFavKeys : undefined}
          onSelect={(track) => {
            if (pickerMode === 'anthem') {
              setCustAnthem(track);
            } else {
              const k = trackDedupeKey(track);
              setCustFavorites((prev) => {
                if (prev.some((t) => trackDedupeKey(t) === k)) {
                  return prev.filter((t) => trackDedupeKey(t) !== k);
                }
                if (prev.length >= 4) return prev;
                return [...prev, track];
              });
            }
            setPickerMode(null);
          }}
          onClose={() => setPickerMode(null)}
        />
      )}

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
