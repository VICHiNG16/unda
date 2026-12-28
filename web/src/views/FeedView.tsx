import React, { useMemo, useState } from 'react';
import {
  Activity,
  Disc3,
  ExternalLink,
  EyeOff,
  Layers,
  RefreshCw,
  UserPlus,
} from 'lucide-react';
import {
  CoverArt,
  formatMmSs,
  LiveSignalBars,
  PlayRingButton,
  RESONATE_WIRE_KEY,
  TrackFeedCard,
} from '../components/Shared';
import { buildOpenUrl, FeedItem, PLATFORMS, StreamingPlatformId, UserProfile, VibeEmoji } from '../types';
import { PreviewState } from '../lib/previewPlayer';

interface FeedViewProps {
  items: FeedItem[];
  isDemo: boolean;
  isLoading: boolean;
  error: string | null;
  nowMs: number;
  preferredPlatform: StreamingPlatformId;
  previewState: PreviewState;
  currentUser: UserProfile | null;
  isBackendConfigured: boolean;
  onRefresh: () => void;
  onTogglePreview: (key: string, item: FeedItem) => void;
  onOpenProfile: (userId: string) => void;
  onOpenFriends: () => void;
  onOpenAuth: () => void;
  onToggleVibe: (item: FeedItem, emoji: VibeEmoji) => void;
  onStopIncognito?: () => Promise<void>;
  onReportWrongMatch: (item: FeedItem, note: string) => Promise<void>;
}

function shortAgeLabel(item: FeedItem, nowMs: number): string {
  if (item.displayStatus === 'LISTENING_NOW') return '';
  if (item.displayStatus === 'PAUSED') return 'paused';
  const diffMs = Math.max(0, nowMs - item.updatedAtEpochMs);
  const mins = Math.floor(diffMs / 60_000);
  const hours = Math.floor(diffMs / 3_600_000);
  const days = Math.floor(diffMs / 86_400_000);
  if (mins < 1) return 'now';
  if (mins < 60) return `${mins}m`;
  if (hours < 24) return `${hours}h`;
  return `${days}d`;
}

export const FeedView: React.FC<FeedViewProps> = ({
  items,
  isDemo,
  isLoading,
  error,
  nowMs,
  preferredPlatform,
  previewState,
  currentUser,
  isBackendConfigured,
  onRefresh,
  onTogglePreview,
  onOpenProfile,
  onOpenFriends,
  onOpenAuth,
  onToggleVibe,
  onStopIncognito,
  onReportWrongMatch,
}) => {
  const [mode, setMode] = useState<'flux' | 'focus'>('flux');
  const [filter, setFilter] = useState<'all' | 'live'>('all');
  const [focusUserId, setFocusUserId] = useState<string | null>(null);
  const [reportTarget, setReportTarget] = useState<FeedItem | null>(null);
  const [reportNote, setReportNote] = useState('');
  const [reportBusy, setReportBusy] = useState(false);

  const liveItems = items.filter((x) => x.displayStatus === 'LISTENING_NOW');
  const pausedItems = items.filter((x) => x.displayStatus === 'PAUSED');
  const recentItems = items.filter((x) => x.displayStatus === 'RECENT');
  const ghostUntil = currentUser?.ghostUntilEpochMs ?? null;
  const ghostActive = Boolean(ghostUntil && ghostUntil > nowMs);
  const ghostTimeLabel = ghostUntil
    ? new Date(ghostUntil).toLocaleTimeString('en-US', { hour: '2-digit', minute: '2-digit', hour12: false })
    : '';

  const orderedItems = useMemo(
    () => [...liveItems, ...pausedItems, ...recentItems],
    [liveItems, pausedItems, recentItems],
  );

  const activeFocusItem = useMemo(() => {
    if (orderedItems.length === 0) return null;
    if (focusUserId) {
      const found = orderedItems.find((x) => x.userId === focusUserId);
      if (found) return found;
    }
    return orderedItems[0];
  }, [orderedItems, focusUserId]);

  const shownPaused = filter === 'live' ? [] : pausedItems;
  const shownRecent = filter === 'live' ? [] : recentItems;

  return (
    <>
      <header className="top-bar">
        <div>
          <h1 className="brand-heading">undertone</h1>
          {isDemo ? (
            <div className="top-bar-sub muted">
              <span className="status-dot warn" />
              demo preview
            </div>
          ) : liveItems.length > 0 ? (
            <div className="top-bar-sub">
              <span className="status-dot" />
              <span className="tnum">{liveItems.length}</span> live
            </div>
          ) : (
            <div className="top-bar-sub muted">
              <span className="tnum">{items.length}</span> in circle
            </div>
          )}
        </div>
        <div className="top-actions">
          {isDemo && isBackendConfigured && (
            <button type="button" className="btn btn-secondary btn-sm" onClick={onOpenAuth}>
              Account
            </button>
          )}
          {items.length > 0 && (
            <button
              type="button"
              className={`icon-btn bordered ${mode === 'focus' ? 'active' : ''}`}
              onClick={() => setMode((m) => (m === 'flux' ? 'focus' : 'flux'))}
              aria-label={mode === 'focus' ? 'Switch to Flux stream' : 'Switch to Focus view'}
              title={mode === 'focus' ? 'Flux stream' : 'Focus view'}
            >
              {mode === 'focus' ? <Layers size={16} /> : <Disc3 size={16} />}
            </button>
          )}
          <button
            type="button"
            className="icon-btn bordered"
            onClick={onRefresh}
            aria-label="Refresh feed"
          >
            <RefreshCw size={15} className={isLoading ? 'spin' : ''} />
          </button>
        </div>
      </header>

      <main className="content">
        {ghostActive && (
          mode === 'focus' ? (
            <div className="row-between">
              <span className="badge warn">
                <EyeOff size={11} />
                Incognito until {ghostTimeLabel}
              </span>
              {onStopIncognito && (
                <button
                  type="button"
                  className="btn btn-ghost btn-sm"
                  style={{ color: 'var(--warning)', padding: '3px 10px' }}
                  onClick={onStopIncognito}
                >
                  Stop
                </button>
              )}
            </div>
          ) : (
            <div className="card card-warn" style={{ padding: '10px 12px' }}>
              <div className="row-between">
                <div className="row" style={{ gap: 8 }}>
                  <EyeOff size={15} color="var(--warning)" />
                  <span className="small" style={{ color: 'var(--warning)', fontWeight: 500 }}>
                    Incognito active until {ghostTimeLabel}
                  </span>
                </div>
                {onStopIncognito && (
                  <button
                    type="button"
                    className="btn btn-sm"
                    style={{
                      background: 'rgba(229,184,105,0.16)',
                      color: 'var(--warning)',
                      border: '1px solid rgba(229,184,105,0.35)',
                    }}
                    onClick={onStopIncognito}
                  >
                    Stop
                  </button>
                )}
              </div>
            </div>
          )
        )}

        {error && (
          <div className="card card-error" style={{ padding: '10px 12px' }}>
            <span className="small" style={{ color: 'var(--error)' }}>{error}</span>
          </div>
        )}

        {previewState.errorMessage && (
          <div className="card card-warn" style={{ padding: '10px 12px' }}>
            <span className="small" style={{ color: 'var(--warning)' }}>{previewState.errorMessage}</span>
          </div>
        )}

        {mode === 'focus' && activeFocusItem ? (
          <>
            <div className="focus-switcher" role="tablist" aria-label="Switch friend">
              {orderedItems.map((it) => {
                const isSelected = it.userId === activeFocusItem.userId;
                const isLive = it.displayStatus === 'LISTENING_NOW';
                const age = shortAgeLabel(it, nowMs);
                return (
                  <button
                    key={`sw_${it.userId}`}
                    type="button"
                    role="tab"
                    aria-selected={isSelected}
                    className={`focus-pill ${isSelected ? 'active' : ''}`}
                    onClick={() => setFocusUserId(it.userId)}
                  >
                    {isLive && <span className="status-dot" />}
                    <span>{it.displayName || it.username}</span>
                    {age && <span className="mono-meta tertiary" style={{ fontSize: 10 }}>{age}</span>}
                  </button>
                );
              })}
            </div>

            {(() => {
              const item = activeFocusItem;
              const isLive = item.displayStatus === 'LISTENING_NOW';
              const isPaused = item.displayStatus === 'PAUSED';
              const key = `focus_${item.userId}_${item.track.title}_${item.track.artist}`;
              const isCurrent = previewState.activeTrackKey === key;
              const plat = PLATFORMS[item.sourceApp] ?? PLATFORMS.other;
              const prefPlat = PLATFORMS[preferredPlatform] ?? PLATFORMS.spotify;
              const durationMs = item.track.durationMs && item.track.durationMs > 0 ? item.track.durationMs : null;
              let elapsedMs = 0;
              let progress = 0;
              if (isLive && durationMs && item.expectedEndAtEpochMs) {
                const remaining = Math.max(0, item.expectedEndAtEpochMs - nowMs);
                elapsedMs = Math.max(0, durationMs - remaining);
                progress = Math.max(0, Math.min(1, elapsedMs / durationMs));
              }
              const totalReactions = item.reactions.reduce((sum, r) => sum + r.count, 0);
              const reactedByMe = item.reactions.some((r) => r.reactedByMe);

              return (
                <div key={item.userId} className="focus-stage">
                  <div className="row-between">
                    <button
                      type="button"
                      className="row"
                      style={{
                        background: 'transparent',
                        border: 'none',
                        padding: 0,
                        cursor: 'pointer',
                        gap: 7,
                      }}
                      onClick={() => onOpenProfile(item.userId)}
                    >
                      {isLive ? (
                        <span className="status-dot" />
                      ) : isPaused ? (
                        <span className="status-dot warn" />
                      ) : (
                        <span className="status-dot muted" />
                      )}
                      <span
                        className="mono-label"
                        style={{
                          color: isLive
                            ? 'var(--primary)'
                            : isPaused
                            ? 'var(--warning)'
                            : 'var(--text-muted)',
                        }}
                      >
                        {(item.displayName || item.username).toUpperCase()}{' '}
                        {isLive ? 'LISTENING NOW' : isPaused ? 'PAUSED' : item.relativeTimeLabel.toUpperCase()}
                      </span>
                    </button>
                    <span className="mono-label tertiary">{plat.shortLabel}</span>
                  </div>

                  <CoverArt url={item.track.coverUrl} alt={item.track.title} size="focus" />

                  <div className="row-between" style={{ alignItems: 'flex-start', gap: 12 }}>
                    <div className="col flex-1" style={{ gap: 3 }}>
                      <h2 className="display-title truncate">{item.track.title}</h2>
                      <div className="muted truncate" style={{ fontSize: 15 }}>
                        {item.track.artist}
                      </div>
                    </div>
                    <div className="row" style={{ gap: 8, flexShrink: 0, paddingTop: 2 }}>
                      <PlayRingButton
                        isPlaying={isCurrent && previewState.isPlaying}
                        isLoading={isCurrent && previewState.isLoading}
                        progress={isCurrent ? previewState.progress : 0}
                        onClick={() => onTogglePreview(key, item)}
                      />
                      <button
                        type="button"
                        className={`icon-btn bordered ${reactedByMe ? 'active' : ''}`}
                        onClick={() => onToggleVibe(item, RESONATE_WIRE_KEY)}
                        aria-pressed={reactedByMe}
                        aria-label={reactedByMe ? 'Remove resonance' : 'Resonate with track'}
                        title={totalReactions > 0 ? `${totalReactions} resonances` : 'Resonate'}
                      >
                        <Activity size={16} />
                      </button>
                    </div>
                  </div>

                  {isLive && durationMs && (
                    <div className="col" style={{ gap: 6 }}>
                      <div className="progress-track">
                        <div className="progress-fill" style={{ width: `${progress * 100}%` }} />
                      </div>
                      <div className="row-between mono-meta tertiary" style={{ fontSize: 10.5 }}>
                        <span>{formatMmSs(elapsedMs)}</span>
                        <span>{formatMmSs(durationMs)}</span>
                      </div>
                    </div>
                  )}

                  <a
                    href={buildOpenUrl(preferredPlatform, item.track)}
                    target="_blank"
                    rel="noreferrer"
                    className="btn btn-secondary btn-xl btn-full"
                  >
                    <ExternalLink size={15} />
                    Open in {prefPlat.displayName}
                  </a>
                </div>
              );
            })()}
          </>
        ) : (
          <>
            {items.length > 0 && (
              <div className="segmented" role="tablist" aria-label="Filter feed">
                <button
                  type="button"
                  role="tab"
                  aria-selected={filter === 'all'}
                  className={filter === 'all' ? 'active' : ''}
                  onClick={() => setFilter('all')}
                >
                  <span>All</span>
                  <span className="seg-count">{items.length}</span>
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={filter === 'live'}
                  className={filter === 'live' ? 'active accent' : ''}
                  onClick={() => setFilter('live')}
                >
                  {filter === 'live' && <LiveSignalBars animating color="var(--primary)" height={9} />}
                  <span>Live</span>
                  <span className="seg-count">{liveItems.length}</span>
                </button>
              </div>
            )}

            {liveItems.length > 0 && (
              <>
                <div className="section-label live">
                  <LiveSignalBars animating color="var(--primary)" height={9} />
                  <span>LIVE NOW · {liveItems.length}</span>
                </div>
                {liveItems.map((item) => {
                  const key = `live_${item.userId}_${item.track.title}_${item.track.artist}`;
                  return (
                    <TrackFeedCard
                      key={key}
                      item={item}
                      previewKey={key}
                      previewState={previewState}
                      preferredPlatform={preferredPlatform}
                      nowMs={nowMs}
                      isDemo={isDemo}
                      onTogglePreview={() => onTogglePreview(key, item)}
                      onUserClick={() => onOpenProfile(item.userId)}
                      onToggleVibe={(emoji) => onToggleVibe(item, emoji)}
                      onReportWrongMatch={() => { setReportNote(''); setReportTarget(item); }}
                    />
                  );
                })}
              </>
            )}

            {shownPaused.length > 0 && (
              <>
                <div className="section-label warn">
                  <span>PAUSED · {shownPaused.length}</span>
                </div>
                {shownPaused.map((item) => {
                  const key = `paused_${item.userId}_${item.track.title}_${item.track.artist}`;
                  return (
                    <TrackFeedCard
                      key={key}
                      item={item}
                      previewKey={key}
                      previewState={previewState}
                      preferredPlatform={preferredPlatform}
                      nowMs={nowMs}
                      isDemo={isDemo}
                      onTogglePreview={() => onTogglePreview(key, item)}
                      onUserClick={() => onOpenProfile(item.userId)}
                      onToggleVibe={(emoji) => onToggleVibe(item, emoji)}
                      onReportWrongMatch={() => { setReportNote(''); setReportTarget(item); }}
                    />
                  );
                })}
              </>
            )}

            {shownRecent.length > 0 && (
              <>
                <div className="section-label muted">
                  <span>RECENT · {shownRecent.length}</span>
                </div>
                {shownRecent.map((item) => {
                  const key = `recent_${item.userId}_${item.track.title}_${item.track.artist}`;
                  return (
                    <TrackFeedCard
                      key={key}
                      item={item}
                      previewKey={key}
                      previewState={previewState}
                      preferredPlatform={preferredPlatform}
                      nowMs={nowMs}
                      isDemo={isDemo}
                      onTogglePreview={() => onTogglePreview(key, item)}
                      onUserClick={() => onOpenProfile(item.userId)}
                      onToggleVibe={(emoji) => onToggleVibe(item, emoji)}
                      onReportWrongMatch={() => { setReportNote(''); setReportTarget(item); }}
                    />
                  );
                })}
              </>
            )}

            {filter === 'live' && liveItems.length === 0 && items.length > 0 && (
              <div className="card" style={{ alignItems: 'center', textAlign: 'center', padding: 24 }}>
                <div className="bold">Nobody is live right now</div>
                <div className="small muted">
                  Switch to All to see paused and recently played tracks from your friends.
                </div>
                <button type="button" className="btn btn-outline btn-sm" onClick={() => setFilter('all')}>
                  Show all ({items.length})
                </button>
              </div>
            )}
          </>
        )}

        {items.length === 0 && !error && !isLoading && (
          <div className="card" style={{ padding: 22, gap: 12 }}>
            <UserPlus size={20} color="var(--primary)" />
            <div className="col" style={{ gap: 4 }}>
              <div className="bold" style={{ fontSize: 16 }}>Your feed is quiet right now</div>
              <div className="small muted" style={{ lineHeight: 1.5 }}>
                Add friends to see what they are playing across Spotify, YT Music, Apple Music, or Deezer.
              </div>
            </div>
            <button type="button" className="btn btn-primary btn-full" onClick={onOpenFriends}>
              Add or invite friends
            </button>
          </div>
        )}
      </main>

      {reportTarget && (
        <div className="modal-backdrop" onClick={() => setReportTarget(null)}>
          <div className="modal-card" role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <div className="col" style={{ gap: 4 }}>
              <span className="mono-label tertiary">METADATA FIX</span>
              <h3 className="modal-title">Report wrong match</h3>
            </div>
            <div className="small muted">
              {reportTarget.track.artist} — {reportTarget.track.title}
            </div>
            <input
              className="input"
              placeholder="What track should this be? (optional)"
              value={reportNote}
              onChange={(e) => setReportNote(e.target.value)}
            />
            <div className="row" style={{ justifyContent: 'flex-end' }}>
              <button type="button" className="btn btn-ghost" onClick={() => setReportTarget(null)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={reportBusy}
                onClick={async () => {
                  setReportBusy(true);
                  await onReportWrongMatch(reportTarget, reportNote.trim());
                  setReportBusy(false);
                  setReportTarget(null);
                }}
              >
                Submit
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
