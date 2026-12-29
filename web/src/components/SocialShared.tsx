import React, { useMemo, useState } from 'react';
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
import { lookupPublicArtwork, trackDedupeKey } from '../lib/socialApi';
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

/** Reusable modal/sheet for picking a track from Listening Archive, Favorites, or Custom entry. */
export const TrackPickerModal: React.FC<TrackPickerModalProps> = ({
  title,
  subtitle,
  archiveTracks,
  favoriteTracks = [],
  nowPlayingTrack = null,
  selectedKeys,
  allowCustom = true,
  onSelect,
  onClose,
}) => {
  const [tab, setTab] = useState<'recent' | 'favorites' | 'custom'>('recent');
  const [query, setQuery] = useState('');
  const [customArtist, setCustomArtist] = useState('');
  const [customTitle, setCustomTitle] = useState('');
  const [customBusy, setCustomBusy] = useState(false);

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

  const list = tab === 'favorites' ? favoriteTracks : uniqueArchive;
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return list;
    return list.filter(
      (t) =>
        t.title.toLowerCase().includes(q)
        || t.artist.toLowerCase().includes(q)
        || (t.album ?? '').toLowerCase().includes(q),
    );
  }, [list, query]);

  async function handleCustomPick() {
    const a = customArtist.trim();
    const t = customTitle.trim();
    if (!a || !t) return;
    setCustomBusy(true);
    const enriched = await lookupPublicArtwork(a, t);
    setCustomBusy(false);
    onSelect({
      id: null,
      title: t,
      artist: a,
      album: enriched.album ?? null,
      coverUrl: enriched.coverUrl ?? null,
      durationMs: enriched.durationMs ?? null,
      itunesId: enriched.itunesId ?? null,
      itunesTrackUrl: enriched.itunesTrackUrl ?? null,
    });
  }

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

        <div className="segmented" role="tablist">
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'recent'}
            className={tab === 'recent' ? 'active' : ''}
            onClick={() => setTab('recent')}
          >
            Recent
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'favorites'}
            className={tab === 'favorites' ? 'active' : ''}
            onClick={() => setTab('favorites')}
          >
            Favorites
          </button>
          {allowCustom && (
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'custom'}
              className={tab === 'custom' ? 'active' : ''}
              onClick={() => setTab('custom')}
            >
              Custom
            </button>
          )}
        </div>

        {tab === 'custom' ? (
          <div className="col" style={{ gap: 10 }}>
            <div className="small muted">
              Search any song manually. We’ll fetch album art and preview links automatically.
            </div>
            <input
              className="input"
              placeholder="Artist (e.g. Frank Ocean)"
              value={customArtist}
              onChange={(e) => setCustomArtist(e.target.value)}
            />
            <input
              className="input"
              placeholder="Track title (e.g. Nights)"
              value={customTitle}
              onChange={(e) => setCustomTitle(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && customArtist.trim() && customTitle.trim()) {
                  handleCustomPick();
                }
              }}
            />
            <button
              type="button"
              className="btn btn-primary btn-full"
              disabled={customBusy || !customArtist.trim() || !customTitle.trim()}
              onClick={handleCustomPick}
            >
              {customBusy ? <Loader2 size={14} className="spin" /> : <Plus size={14} />}
              Use this track
            </button>
          </div>
        ) : (
          <>
            <div className="input-wrap">
              <span className="input-icon-left"><Search size={14} /></span>
              <input
                className="input pill with-left with-right"
                placeholder="Search title or artist..."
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
              {filtered.length === 0 ? (
                <div className="picker-empty">
                  <Music2 size={20} color="var(--text-tertiary)" />
                  <span className="small muted">
                    {tab === 'favorites'
                      ? 'No favorite tracks pinned yet.'
                      : query
                      ? `No tracks match "${query.trim()}".`
                      : 'Your archive is empty. Try the Custom tab.'}
                  </span>
                </div>
              ) : (
                filtered.map((t, idx) => {
                  const key = trackDedupeKey(t);
                  const isSelected = selectedKeys?.has(key) ?? false;
                  const isNow = Boolean(nowPlayingTrack && trackDedupeKey(nowPlayingTrack) === key);
                  return (
                    <button
                      key={`${key}_${idx}`}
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
                })
              )}
            </div>
          </>
        )}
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
