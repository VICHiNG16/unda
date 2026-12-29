import React, { useEffect, useMemo, useState } from 'react';
import {
  Check,
  ExternalLink,
  Loader2,
  MessageCircle,
  Music2,
  Plus,
  Search,
  Send,
  Users,
  X,
} from 'lucide-react';
import {
  buildOpenUrl,
  ChatRoom,
  FriendSummary,
  PLATFORMS,
  StreamingPlatformId,
  TrackSummary,
} from '../types';
import { PreviewState } from '../lib/previewPlayer';
import { searchPublicTracks, trackDedupeKey } from '../lib/socialApi';
import { CoverPlayButton } from './Shared';

/** Rich playable track card used inside chat messages, feed posts, profile anthem, and favorites. */
export const EmbeddedTrackCard: React.FC<{
  track: TrackSummary;
  previewKey: string;
  previewState: PreviewState;
  preferredPlatform: StreamingPlatformId;
  onTogglePreview: (key: string, track: TrackSummary) => void;
  note?: string | null;
  compact?: boolean;
  tone?: 'default' | 'sage' | 'elevated';
  rightAction?: React.ReactNode;
}> = ({
  track,
  previewKey,
  previewState,
  preferredPlatform,
  onTogglePreview,
  note,
  compact = false,
  tone = 'default',
  rightAction,
}) => {
  const isCurrent = previewState.activeTrackKey === previewKey;
  const prefPlat = PLATFORMS[preferredPlatform] ?? PLATFORMS.spotify;

  return (
    <div className={`embedded-track ${tone} ${compact ? 'compact' : ''}`}>
      <div className="row" style={{ gap: compact ? 10 : 12 }}>
        <CoverPlayButton
          size={compact ? 'md' : 'lg'}
          url={track.coverUrl}
          alt={track.title}
          isPlaying={isCurrent && previewState.isPlaying}
          isLoading={isCurrent && previewState.isLoading}
          progress={isCurrent ? previewState.progress : 0}
          onClick={(e) => {
            e.stopPropagation();
            onTogglePreview(previewKey, track);
          }}
        />
        <div className="col flex-1" style={{ gap: 2 }}>
          <div
            className="bold truncate"
            style={{ fontSize: compact ? 13.5 : 14.5, letterSpacing: '-0.01em' }}
          >
            {track.title}
          </div>
          <div className="small muted truncate" style={{ fontSize: compact ? 12 : 12.5 }}>
            {track.artist}
          </div>
          {isCurrent && (previewState.isPlaying || previewState.isLoading) && previewState.providerLabel && (
            <div className="mono-label" style={{ color: 'var(--primary)', fontSize: 9.5, marginTop: 1 }}>
              preview · {previewState.providerLabel}
            </div>
          )}
        </div>
        <div className="row" style={{ gap: 2, flexShrink: 0 }} onClick={(e) => e.stopPropagation()}>
          {rightAction}
          <a
            href={buildOpenUrl(preferredPlatform, track)}
            target="_blank"
            rel="noreferrer"
            className={`embedded-open-btn ${compact ? 'compact' : ''}`}
            title={`Open in ${prefPlat.displayName}`}
            aria-label={`Open in ${prefPlat.displayName}`}
          >
            <ExternalLink size={compact ? 13 : 14} />
            {!compact && <span>{prefPlat.shortLabel}</span>}
          </a>
        </div>
      </div>
      {note && (
        <div className="embedded-track-note">
          “{note}”
        </div>
      )}
    </div>
  );
};

interface TrackPickerModalProps {
  title: string;
  subtitle?: string;
  archiveTracks: TrackSummary[];
  favoriteTracks?: TrackSummary[];
  nowPlayingTrack?: TrackSummary | null;
  selectedKeys?: Set<string>;
  allowCustom?: boolean;
  onSelect: (track: TrackSummary) => void;
  onClose: () => void;
}

/** Reusable modal/sheet with a single global song search bar and recently played below. */
export const TrackPickerModal: React.FC<TrackPickerModalProps> = ({
  title,
  subtitle,
  archiveTracks,
  favoriteTracks: _favoriteTracks = [],
  nowPlayingTrack = null,
  selectedKeys,
  allowCustom: _allowCustom = true,
  onSelect,
  onClose,
}) => {
  void _favoriteTracks;
  void _allowCustom;
  const [query, setQuery] = useState('');
  const [globalResults, setGlobalResults] = useState<TrackSummary[]>([]);
  const [searchingGlobal, setSearchingGlobal] = useState(false);

  const uniqueArchive = useMemo(() => {
    const seen = new Set<string>();
    const out: TrackSummary[] = [];
    if (nowPlayingTrack) {
      seen.add(trackDedupeKey(nowPlayingTrack));
      out.push(nowPlayingTrack);
    }
    for (const t of archiveTracks) {
      const k = trackDedupeKey(t);
      if (!seen.has(k)) {
        seen.add(k);
        out.push(t);
      }
    }
    return out;
  }, [archiveTracks, nowPlayingTrack]);

  const trimmedQuery = query.trim();

  const matchingRecent = useMemo(() => {
    const q = trimmedQuery.toLowerCase();
    if (!q) return uniqueArchive;
    return uniqueArchive.filter(
      (t) =>
        t.title.toLowerCase().includes(q)
        || t.artist.toLowerCase().includes(q)
        || (t.album ?? '').toLowerCase().includes(q),
    );
  }, [uniqueArchive, trimmedQuery]);

  const dedupedGlobal = useMemo(() => {
    const recentKeys = new Set(matchingRecent.map((t) => trackDedupeKey(t)));
    return globalResults.filter((t) => !recentKeys.has(trackDedupeKey(t)));
  }, [globalResults, matchingRecent]);

  useEffect(() => {
    if (trimmedQuery.length < 2) {
      setGlobalResults([]);
      setSearchingGlobal(false);
      return;
    }
    const controller = new AbortController();
    setSearchingGlobal(true);
    const timer = window.setTimeout(async () => {
      const hits = await searchPublicTracks(trimmedQuery, controller.signal);
      if (!controller.signal.aborted) {
        setGlobalResults(hits);
        setSearchingGlobal(false);
      }
    }, 280);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [trimmedQuery]);

  const renderTrackRow = (t: TrackSummary, idx: number, prefix: string) => {
    const key = trackDedupeKey(t);
    const isSelected = selectedKeys?.has(key) ?? false;
    const isNow = Boolean(nowPlayingTrack && trackDedupeKey(nowPlayingTrack) === key);
    return (
      <button
        key={`${prefix}_${key}_${idx}`}
        type="button"
        className={`picker-row ${isSelected ? 'selected' : ''}`}
        onClick={() => onSelect(t)}
      >
        {t.coverUrl ? (
          <img src={t.coverUrl} alt={t.title} className="cover sm" />
        ) : (
          <div className="cover sm">
            <Music2 size={15} color="#5C616B" />
          </div>
        )}
        <div className="col flex-1" style={{ gap: 1, textAlign: 'left' }}>
          <div className="row" style={{ gap: 6 }}>
            <span className="small bold truncate">{t.title}</span>
            {isNow && <span className="badge accent" style={{ fontSize: 8.5, padding: '1px 6px' }}>LIVE</span>}
          </div>
          <span className="tiny muted truncate">{t.artist}</span>
        </div>
        <span className={`picker-check ${isSelected ? 'selected' : ''}`}>
          {isSelected ? <Check size={13} /> : <Plus size={13} />}
        </span>
      </button>
    );
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal-card modal-tall"
        role="dialog"
        aria-modal="true"
        aria-label={title}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="row-between">
          <div className="col" style={{ gap: 2 }}>
            <span className="mono-label tertiary">TRACK PICKER</span>
            <h3 className="modal-title">{title}</h3>
          </div>
          <button type="button" className="icon-btn surface" aria-label="Close" onClick={onClose}>
            <X size={16} />
          </button>
        </div>
        {subtitle && <div className="small muted">{subtitle}</div>}

        <div className="input-wrap">
          <span className="input-icon-left"><Search size={14} /></span>
          <input
            className="input pill with-left with-right"
            placeholder="Search any song or artist..."
            autoFocus
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
          {query && (
            <button
              type="button"
              className="icon-btn sm input-icon-right"
              aria-label="Clear search"
              onClick={() => setQuery('')}
            >
              <X size={14} />
            </button>
          )}
        </div>

        <div className="picker-scroll">
          {trimmedQuery.length >= 2 && (
            <>
              <div className="row" style={{ gap: 6, padding: '2px 2px 4px' }}>
                <span className="mono-label tertiary">SEARCH RESULTS</span>
                {searchingGlobal && <Loader2 size={12} className="spin" color="var(--primary)" />}
              </div>
              {!searchingGlobal && dedupedGlobal.length === 0 && matchingRecent.length === 0 ? (
                <div className="picker-empty">
                  <Music2 size={20} color="var(--text-tertiary)" />
                  <span className="small muted">No songs found for “{trimmedQuery}”.</span>
                </div>
              ) : (
                dedupedGlobal.map((t, idx) => renderTrackRow(t, idx, 'global'))
              )}
            </>
          )}

          {matchingRecent.length > 0 ? (
            <>
              <div
                className="mono-label tertiary"
                style={{ padding: trimmedQuery.length >= 2 ? '10px 2px 4px' : '2px 2px 4px' }}
              >
                RECENTLY PLAYED
              </div>
              {matchingRecent.map((t, idx) => renderTrackRow(t, idx, 'recent'))}
            </>
          ) : (
            trimmedQuery.length < 2 && (
              <div className="picker-empty">
                <Music2 size={20} color="var(--text-tertiary)" />
                <span className="small muted">
                  Search above for any song, or play music to build your recently played list.
                </span>
              </div>
            )
          )}
        </div>
      </div>
    </div>
  );
};

interface ShareTrackModalProps {
  track: TrackSummary;
  rooms: ChatRoom[];
  friends: FriendSummary[];
  onSendToRoom: (roomId: string, body: string, track: TrackSummary) => Promise<void>;
  onSendToFriend: (friendId: string, body: string, track: TrackSummary) => Promise<void>;
  onClose: () => void;
}

/** Quick cross-screen "Send to chat" picker modal. */
export const ShareTrackModal: React.FC<ShareTrackModalProps> = ({
  track,
  rooms,
  friends,
  onSendToRoom,
  onSendToFriend,
  onClose,
}) => {
  const [note, setNote] = useState('');
  const [query, setQuery] = useState('');
  const [busyKey, setBusyKey] = useState<string | null>(null);

  const existingPeerIds = useMemo(
    () => new Set(rooms.filter((r) => r.kind === 'dm' && r.peerUserId).map((r) => r.peerUserId!)),
    [rooms],
  );

  const q = query.trim().toLowerCase();
  const filteredRooms = rooms.filter(
    (r) => !q || r.title.toLowerCase().includes(q) || (r.subtitle ?? '').toLowerCase().includes(q),
  );
  const newFriends = friends.filter(
    (f) =>
      !existingPeerIds.has(f.userId)
      && (!q || (f.displayName ?? '').toLowerCase().includes(q) || f.username.toLowerCase().includes(q)),
  );

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal-card modal-tall"
        role="dialog"
        aria-modal="true"
        aria-label="Send track to chat"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="row-between">
          <div className="col" style={{ gap: 2 }}>
            <span className="mono-label tertiary">SHARE TRACK</span>
            <h3 className="modal-title">Send to chat</h3>
          </div>
          <button type="button" className="icon-btn surface" aria-label="Close" onClick={onClose}>
            <X size={16} />
          </button>
        </div>

        <div className="embedded-track elevated compact">
          <div className="row" style={{ gap: 10 }}>
            {track.coverUrl ? (
              <img src={track.coverUrl} alt={track.title} className="cover sm" />
            ) : (
              <div className="cover sm"><Music2 size={15} color="#5C616B" /></div>
            )}
            <div className="col flex-1" style={{ gap: 1 }}>
              <span className="small bold truncate">{track.title}</span>
              <span className="tiny muted truncate">{track.artist}</span>
            </div>
          </div>
        </div>

        <input
          className="input"
          placeholder="Add a note (optional)..."
          maxLength={400}
          value={note}
          onChange={(e) => setNote(e.target.value)}
        />

        <div className="input-wrap">
          <span className="input-icon-left"><Search size={14} /></span>
          <input
            className="input pill with-left"
            placeholder="Filter conversations or friends..."
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </div>

        <div className="picker-scroll">
          {filteredRooms.length > 0 && (
            <>
              <div className="section-label muted" style={{ marginTop: 2 }}>CONVERSATIONS</div>
              {filteredRooms.map((r) => {
                const key = `room_${r.roomId}`;
                const isBusy = busyKey === key;
                return (
                  <button
                    key={r.roomId}
                    type="button"
                    className="picker-row"
                    disabled={busyKey !== null}
                    onClick={async () => {
                      setBusyKey(key);
                      await onSendToRoom(r.roomId, note, track);
                      setBusyKey(null);
                      onClose();
                    }}
                  >
                    <div className={`avatar ${r.kind === 'group' ? 'live' : 'primary'}`}>
                      {r.kind === 'group' ? <Users size={16} /> : r.title.slice(0, 1).toUpperCase()}
                    </div>
                    <div className="col flex-1" style={{ gap: 1, textAlign: 'left' }}>
                      <span className="small bold truncate">{r.title}</span>
                      <span className="tiny muted truncate">
                        {r.kind === 'group' ? `${r.memberCount} members` : r.peerUsername ? `@${r.peerUsername}` : 'Direct message'}
                      </span>
                    </div>
                    <span className="picker-check selected">
                      {isBusy ? <Loader2 size={13} className="spin" /> : <Send size={12} />}
                    </span>
                  </button>
                );
              })}
            </>
          )}

          {newFriends.length > 0 && (
            <>
              <div className="section-label muted">START DIRECT MESSAGE</div>
              {newFriends.map((f) => {
                const key = `friend_${f.userId}`;
                const isBusy = busyKey === key;
                return (
                  <button
                    key={f.userId}
                    type="button"
                    className="picker-row"
                    disabled={busyKey !== null}
                    onClick={async () => {
                      setBusyKey(key);
                      await onSendToFriend(f.userId, note, track);
                      setBusyKey(null);
                      onClose();
                    }}
                  >
                    <div className="avatar primary">
                      {(f.displayName || f.username).slice(0, 1).toUpperCase()}
                    </div>
                    <div className="col flex-1" style={{ gap: 1, textAlign: 'left' }}>
                      <span className="small bold truncate">{f.displayName || f.username}</span>
                      <span className="tiny muted truncate">@{f.username}</span>
                    </div>
                    <span className="picker-check">
                      {isBusy ? <Loader2 size={13} className="spin" /> : <MessageCircle size={13} />}
                    </span>
                  </button>
                );
              })}
            </>
          )}

          {filteredRooms.length === 0 && newFriends.length === 0 && (
            <div className="picker-empty">
              <span className="small muted">No matching chats or friends yet.</span>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
