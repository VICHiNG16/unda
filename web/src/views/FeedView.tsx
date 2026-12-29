import React, { useEffect, useMemo, useState } from 'react';
import {
  Activity,
  Disc3,
  ExternalLink,
  EyeOff,
  Layers,
  Loader2,
  MessageSquare,
  Music,
  Plus,
  RefreshCw,
  Send,
  Trash2,
  UserPlus,
  Users,
  X,
} from 'lucide-react';
import {
  CoverPlayButton,
  formatMmSs,
  LiveSignalBars,
  RESONATE_WIRE_KEY,
  TrackFeedCard,
} from '../components/Shared';
import { EmbeddedTrackCard, TrackPickerModal } from '../components/SocialShared';
import {
  buildOpenUrl,
  ChatRoom,
  FeedItem,
  FeedPost,
  FeedPostComment,
  PLATFORMS,
  StreamingPlatformId,
  TrackSummary,
  UserProfile,
  VIBE_EMOJIS,
  VibeEmoji,
} from '../types';
import { PreviewState } from '../lib/previewPlayer';
import {
  addFeedPostComment,
  createFeedPost,
  deleteFeedPost,
  formatShortRelativeTime,
  getFeedPostComments,
  toggleFeedPostReaction,
} from '../lib/socialApi';

interface FeedViewProps {
  items: FeedItem[];
  posts: FeedPost[];
  groups: ChatRoom[];
  archiveTracks: TrackSummary[];
  favoriteTracks: TrackSummary[];
  nowPlayingTrack: TrackSummary | null;
  draftPostTrack: TrackSummary | null;
  isSignedIn: boolean;
  isLoading: boolean;
  error: string | null;
  nowMs: number;
  preferredPlatform: StreamingPlatformId;
  previewState: PreviewState;
  currentUser: UserProfile | null;
  onRefresh: () => void;
  onTogglePreview: (key: string, track: TrackSummary) => void;
  onOpenProfile: (userId: string) => void;
  onOpenFriends: () => void;
  onOpenAuth: () => void;
  onToggleVibe: (item: FeedItem, emoji: VibeEmoji) => void;
  onSendToChat: (track: TrackSummary) => void;
  onRequestPostTrack: (track: TrackSummary | null) => void;
  onPostCreated: (post: FeedPost) => void;
  onPostUpdated: (post: FeedPost) => void;
  onPostDeleted: (postId: string) => void;
  onStopIncognito?: () => Promise<void>;
  onReportWrongMatch: (item: FeedItem, note: string) => Promise<void>;
  onNotify: (text: string, isError?: boolean) => void;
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
  posts,
  groups,
  archiveTracks,
  favoriteTracks,
  nowPlayingTrack,
  draftPostTrack,
  isSignedIn,
  isLoading,
  error,
  nowMs,
  preferredPlatform,
  previewState,
  currentUser,
  onRefresh,
  onTogglePreview,
  onOpenProfile,
  onOpenFriends,
  onOpenAuth,
  onToggleVibe,
  onSendToChat,
  onRequestPostTrack,
  onPostCreated,
  onPostUpdated,
  onPostDeleted,
  onStopIncognito,
  onReportWrongMatch,
  onNotify,
}) => {
  const [mode, setMode] = useState<'flux' | 'focus'>('flux');
  const [filter, setFilter] = useState<'all' | 'live' | 'posts'>('all');
  const [focusUserId, setFocusUserId] = useState<string | null>(null);
  const [reportTarget, setReportTarget] = useState<FeedItem | null>(null);
  const [reportNote, setReportNote] = useState('');
  const [reportBusy, setReportBusy] = useState(false);

  // Composer modal state
  const [composerOpen, setComposerOpen] = useState(false);
  const [composerTrack, setComposerTrack] = useState<TrackSummary | null>(null);
  const [composerCaption, setComposerCaption] = useState('');
  const [composerGroupId, setComposerGroupId] = useState<string>('');
  const [composerBusy, setComposerBusy] = useState(false);
  const [showComposerPicker, setShowComposerPicker] = useState(false);

  // Post comments & delete state
  const [openCommentsPostId, setOpenCommentsPostId] = useState<string | null>(null);
  const [fullCommentsByPost, setFullCommentsByPost] = useState<Record<string, FeedPostComment[]>>({});
  const [loadingCommentsId, setLoadingCommentsId] = useState<string | null>(null);
  const [commentDrafts, setCommentDrafts] = useState<Record<string, string>>({});
  const [submittingCommentId, setSubmittingCommentId] = useState<string | null>(null);
  const [confirmDeletePostId, setConfirmDeletePostId] = useState<string | null>(null);
  const [deletingPost, setDeletingPost] = useState(false);

  // Open composer automatically when another view triggers "Post to feed"
  useEffect(() => {
    if (draftPostTrack) {
      setComposerTrack(draftPostTrack);
      setComposerCaption('');
      setComposerGroupId('');
      setComposerOpen(true);
      onRequestPostTrack(null);
    }
  }, [draftPostTrack, onRequestPostTrack]);

  const liveItems = items.filter((x) => x.displayStatus === 'LISTENING_NOW');
  const pausedItems = items.filter((x) => x.displayStatus === 'PAUSED');
  const recentItems = items.filter((x) => x.displayStatus === 'RECENT');
  const ghostUntil = currentUser?.ghostUntilEpochMs ?? null;
  const ghostActive = Boolean(isSignedIn && ghostUntil && ghostUntil > nowMs);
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

  const showLiveSection = (filter === 'all' || filter === 'live') && liveItems.length > 0;
  const showPausedSection = filter === 'all' && pausedItems.length > 0;
  const showRecentSection = filter === 'all' && recentItems.length > 0;
  const showPostsSection = (filter === 'all' || filter === 'posts') && posts.length > 0;

  const openShareComposer = () => {
    setComposerTrack(nowPlayingTrack ?? archiveTracks[0] ?? null);
    setComposerCaption('');
    setComposerGroupId('');
    setComposerOpen(true);
  };

  const handlePublishPost = async () => {
    if (!composerTrack || composerBusy) return;
    setComposerBusy(true);
    try {
      const created = await createFeedPost({
        caption: composerCaption,
        track: composerTrack,
        groupId: composerGroupId || null,
      });
      onPostCreated(created);
      setComposerOpen(false);
      setComposerCaption('');
      setComposerTrack(null);
      setComposerGroupId('');
      if (filter === 'live') setFilter('all');
      onNotify(composerGroupId ? 'Shared with group.' : 'Track posted to feed.');
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setComposerBusy(false);
    }
  };

  const handleTogglePostReaction = async (post: FeedPost, emoji: VibeEmoji) => {
    const myUsername = currentUser?.username ?? 'you';
    const existing = post.reactions.find((r) => r.emoji === emoji);
    const nextReactions = existing?.reactedByMe
      ? post.reactions
          .map((r) =>
            r.emoji === emoji
              ? { ...r, count: r.count - 1, reactedByMe: false, senders: r.senders.filter((s) => s !== myUsername) }
              : r,
          )
          .filter((r) => r.count > 0)
      : (() => {
          const stripped = post.reactions
            .map((r) =>
              r.reactedByMe
                ? { ...r, count: r.count - 1, reactedByMe: false, senders: r.senders.filter((s) => s !== myUsername) }
                : r,
            )
            .filter((r) => r.count > 0);
          const target = stripped.find((r) => r.emoji === emoji);
          if (target) {
            return stripped.map((r) =>
              r.emoji === emoji
                ? { ...r, count: r.count + 1, reactedByMe: true, senders: [...r.senders, myUsername] }
                : r,
            );
          }
          return [...stripped, { emoji, count: 1, reactedByMe: true, senders: [myUsername] }];
        })();

    onPostUpdated({ ...post, reactions: nextReactions });
    try {
      await toggleFeedPostReaction(post.id, emoji);
    } catch (err) {
      onPostUpdated(post);
      onNotify(String((err as Error)?.message ?? err), true);
    }
  };

  const handleToggleComments = async (post: FeedPost) => {
    if (openCommentsPostId === post.id) {
      setOpenCommentsPostId(null);
      return;
    }
    setOpenCommentsPostId(post.id);
    if (post.commentCount > post.recentComments.length || !fullCommentsByPost[post.id]) {
      setLoadingCommentsId(post.id);
      try {
        const list = await getFeedPostComments(post.id);
        setFullCommentsByPost((prev) => ({ ...prev, [post.id]: list }));
      } catch {
        setFullCommentsByPost((prev) => ({ ...prev, [post.id]: post.recentComments }));
      } finally {
        setLoadingCommentsId(null);
      }
    }
  };

  const handleAddComment = async (post: FeedPost) => {
    const body = (commentDrafts[post.id] ?? '').trim();
    if (!body || submittingCommentId) return;
    setSubmittingCommentId(post.id);
    try {
      const created = await addFeedPostComment(post.id, body);
      setCommentDrafts((prev) => ({ ...prev, [post.id]: '' }));
      setFullCommentsByPost((prev) => ({
        ...prev,
        [post.id]: [...(prev[post.id] ?? post.recentComments), created],
      }));
      onPostUpdated({
        ...post,
        commentCount: post.commentCount + 1,
        recentComments: [...post.recentComments, created].slice(-3),
      });
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setSubmittingCommentId(null);
    }
  };

  const handleDeletePost = async () => {
    if (!confirmDeletePostId || deletingPost) return;
    setDeletingPost(true);
    try {
      await deleteFeedPost(confirmDeletePostId);
      onPostDeleted(confirmDeletePostId);
      setConfirmDeletePostId(null);
      notifyDeleted();
    } catch (err) {
      onNotify(String((err as Error)?.message ?? err), true);
    } finally {
      setDeletingPost(false);
    }
  };

  const notifyDeleted = () => onNotify('Post removed.');

  if (!isSignedIn) {
    return (
      <>
        <header className="top-bar">
          <div>
            <h1 className="brand-heading">unda</h1>
            <div className="top-bar-sub muted">on this device</div>
          </div>
          <div className="top-actions">
            <button type="button" className="btn btn-sage-soft btn-sm" onClick={onOpenAuth}>
              Sign in
            </button>
          </div>
        </header>

        <main className="content">
          <div className="card" style={{ padding: 22, gap: 12 }}>
            <LiveSignalBars animating={false} color="var(--primary)" height={12} />
            <div className="col" style={{ gap: 6 }}>
              <h2 className="modal-title" style={{ fontSize: 19 }}>
                See what your friends are playing
              </h2>
              <p className="small muted" style={{ margin: 0, lineHeight: 1.55 }}>
                Sign in to follow your circle across Spotify, YouTube Music, Apple Music, or Deezer and hear 30-second previews. Your own tracks are already tracked privately in Profile.
              </p>
            </div>
            <button type="button" className="btn btn-primary btn-full" onClick={onOpenAuth}>
              Sign in or create account
            </button>
          </div>
        </main>
      </>
    );
  }

  return (
    <>
      <header className="top-bar">
        <div>
          <h1 className="brand-heading">unda</h1>
          {liveItems.length > 0 ? (
            <div className="top-bar-sub">
              <span className="status-dot" />
              <span className="tnum">{liveItems.length}</span> live
            </div>
          ) : (
            <div className="top-bar-sub muted">
              <span className="tnum">{items.length + posts.length}</span> updates
            </div>
          )}
        </div>
        <div className="top-actions">
          <button
            type="button"
            className="btn btn-sage-soft btn-sm"
            onClick={openShareComposer}
          >
            <Plus size={14} />
            Share track
          </button>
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

                  <CoverPlayButton
                    url={item.track.coverUrl}
                    alt={item.track.title}
                    size="focus"
                    isPlaying={isCurrent && previewState.isPlaying}
                    isLoading={isCurrent && previewState.isLoading}
                    progress={isCurrent ? previewState.progress : 0}
                    onClick={() => onTogglePreview(key, item.track)}
                  />

                  <div className="row-between" style={{ alignItems: 'flex-start', gap: 12 }}>
                    <div className="col flex-1" style={{ gap: 3 }}>
                      <h2 className="display-title truncate">{item.track.title}</h2>
                      <div className="muted truncate" style={{ fontSize: 15 }}>
                        {item.track.artist}
                      </div>
                    </div>
                    <button
                      type="button"
                      className={`resonate-btn ${reactedByMe ? 'active' : ''}`}
                      style={{ marginTop: 2 }}
                      onClick={() => onToggleVibe(item, RESONATE_WIRE_KEY)}
                      aria-pressed={reactedByMe}
                      aria-label={reactedByMe ? 'Remove resonance' : 'Resonate with track'}
                      title={totalReactions > 0 ? `${totalReactions} resonances` : 'Resonate'}
                    >
                      <Activity size={16} />
                      {totalReactions > 0 && <span className="resonate-count">{totalReactions}</span>}
                    </button>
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

                  <div className="row" style={{ gap: 8 }}>
                    <a
                      href={buildOpenUrl(preferredPlatform, item.track)}
                      target="_blank"
                      rel="noreferrer"
                      className="btn btn-secondary btn-xl flex-1"
                    >
                      <ExternalLink size={15} />
                      Open in {prefPlat.displayName}
                    </a>
                    <button
                      type="button"
                      className="icon-btn surface"
                      style={{ width: 44, height: 44 }}
                      aria-label="Send to chat"
                      title="Send to chat"
                      onClick={() => onSendToChat(item.track)}
                    >
                      <Send size={16} />
                    </button>
                  </div>
                </div>
              );
            })()}
          </>
        ) : (
          <>
            <div className="flux-filter-row" role="tablist" aria-label="Filter feed">
              <button
                type="button"
                role="tab"
                aria-selected={filter === 'all'}
                className={`filter-pill ${filter === 'all' ? 'active' : ''}`}
                onClick={() => setFilter('all')}
              >
                <span>All</span>
                <span className="seg-count">{items.length + posts.length}</span>
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={filter === 'live'}
                className={`filter-pill ${filter === 'live' ? 'active accent' : ''}`}
                onClick={() => setFilter('live')}
              >
                {filter === 'live' && <LiveSignalBars animating color="var(--primary)" height={9} />}
                <span>Live</span>
                <span className="seg-count">{liveItems.length}</span>
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={filter === 'posts'}
                className={`filter-pill ${filter === 'posts' ? 'active' : ''}`}
                onClick={() => setFilter('posts')}
              >
                <span>Posts</span>
                <span className="seg-count">{posts.length}</span>
              </button>
            </div>

            {showLiveSection && (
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
                      onTogglePreview={() => onTogglePreview(key, item.track)}
                      onUserClick={() => onOpenProfile(item.userId)}
                      onToggleVibe={(emoji) => onToggleVibe(item, emoji)}
                      onSendToChat={() => onSendToChat(item.track)}
                      onPostToFeed={() => onRequestPostTrack(item.track)}
                      onReportWrongMatch={() => { setReportNote(''); setReportTarget(item); }}
                    />
                  );
                })}
              </>
            )}

            {showPostsSection && (
              <>
                <div className="section-label muted">
                  <span>POSTS · {posts.length}</span>
                </div>
                {posts.map((post) => {
                  const isOwnPost = post.authorId === currentUser?.id;
                  const commentsOpen = openCommentsPostId === post.id;
                  const comments = fullCommentsByPost[post.id] ?? post.recentComments;
                  const commentDraft = commentDrafts[post.id] ?? '';

                  return (
                    <article key={post.id} className="card feed-post-card">
                      <div className="row-between" style={{ gap: 8 }}>
                        <button
                          type="button"
                          className="row flex-1"
                          style={{ background: 'transparent', border: 'none', padding: 0, cursor: 'pointer', gap: 9, minWidth: 0 }}
                          onClick={() => onOpenProfile(post.authorId)}
                        >
                          <div className="avatar sm primary">
                            {(post.authorDisplayName || post.authorUsername).slice(0, 1).toUpperCase()}
                          </div>
                          <div className="row flex-1" style={{ gap: 6, minWidth: 0 }}>
                            <span className="small semibold truncate">
                              {post.authorDisplayName || post.authorUsername}
                            </span>
                            <span className="mono-meta tertiary" style={{ fontSize: 10.5, flexShrink: 0 }}>
                              {formatShortRelativeTime(post.createdAt, nowMs)}
                            </span>
                          </div>
                        </button>

                        <div className="row" style={{ gap: 6, flexShrink: 0 }}>
                          {post.groupName && (
                            <span className="badge accent">
                              <Users size={9} />
                              {post.groupName}
                            </span>
                          )}
                          {isOwnPost && (
                            <button
                              type="button"
                              className="report-icon-btn"
                              aria-label="Delete post"
                              title="Delete post"
                              onClick={() => setConfirmDeletePostId(post.id)}
                            >
                              <Trash2 size={12} />
                            </button>
                          )}
                        </div>
                      </div>

                      {post.caption && (
                        <div className="feed-post-caption">{post.caption}</div>
                      )}

                      {post.track && (
                        <EmbeddedTrackCard
                          track={post.track}
                          previewKey={`post_${post.id}`}
                          previewState={previewState}
                          preferredPlatform={preferredPlatform}
                          onTogglePreview={onTogglePreview}
                          tone="elevated"
                          rightAction={(
                            <button
                              type="button"
                              className="icon-btn sm"
                              style={{ color: 'var(--text-tertiary)' }}
                              title="Send to chat"
                              aria-label="Send to chat"
                              onClick={() => onSendToChat(post.track!)}
                            >
                              <Send size={13} />
                            </button>
                          )}
                        />
                      )}

                      {/* Reactions + Comments bar */}
                      <div className="feed-post-actions">
                        <div className="row" style={{ gap: 5, flexWrap: 'wrap' }}>
                          {VIBE_EMOJIS.map((emoji) => {
                            const rx = post.reactions.find((r) => r.emoji === emoji);
                            const count = rx?.count ?? 0;
                            const active = Boolean(rx?.reactedByMe);
                            return (
                              <button
                                key={emoji}
                                type="button"
                                className={`emoji-pill ${active ? 'active' : ''}`}
                                aria-pressed={active}
                                aria-label={`React with ${emoji}`}
                                title={rx?.senders?.length ? rx.senders.join(', ') : `React ${emoji}`}
                                onClick={() => handleTogglePostReaction(post, emoji)}
                              >
                                <span style={{ fontSize: 12.5 }}>{emoji}</span>
                                {count > 0 && <span className="mono-meta" style={{ fontSize: 10.5 }}>{count}</span>}
                              </button>
                            );
                          })}
                        </div>

                        <button
                          type="button"
                          className={`comment-toggle-btn ${commentsOpen ? 'active' : ''}`}
                          onClick={() => handleToggleComments(post)}
                        >
                          <MessageSquare size={13} />
                          <span className="mono-meta" style={{ fontSize: 10.5 }}>
                            {post.commentCount}
                          </span>
                        </button>
                      </div>

                      {/* Preview latest comment when collapsed */}
                      {!commentsOpen && post.recentComments.length > 0 && (
                        <button
                          type="button"
                          className="feed-comment-peek"
                          onClick={() => handleToggleComments(post)}
                        >
                          <span className="semibold">
                            {post.recentComments[post.recentComments.length - 1].authorDisplayName
                              || post.recentComments[post.recentComments.length - 1].authorUsername}
                          </span>{' '}
                          <span className="muted">
                            {post.recentComments[post.recentComments.length - 1].body}
                          </span>
                        </button>
                      )}

                      {/* Expandable Comments Drawer */}
                      {commentsOpen && (
                        <div className="comments-drawer">
                          {loadingCommentsId === post.id ? (
                            <div style={{ padding: '6px 0', display: 'flex', justifyContent: 'center' }}>
                              <Loader2 size={14} className="spin" color="var(--text-tertiary)" />
                            </div>
                          ) : comments.length === 0 ? (
                            <div className="tiny muted">No comments yet. Be the first to reply.</div>
                          ) : (
                            <div className="col" style={{ gap: 8 }}>
                              {comments.map((c) => (
                                <div key={c.id} className="comment-item">
                                  <div className="row-between" style={{ gap: 8 }}>
                                    <button
                                      type="button"
                                      className="small semibold comment-author"
                                      onClick={() => onOpenProfile(c.authorId)}
                                    >
                                      {c.authorDisplayName || c.authorUsername}
                                    </button>
                                    <span className="mono-meta tertiary" style={{ fontSize: 10 }}>
                                      {formatShortRelativeTime(c.createdAt, nowMs)}
                                    </span>
                                  </div>
                                  <div className="small" style={{ color: 'var(--text)', lineHeight: 1.4 }}>
                                    {c.body}
                                  </div>
                                </div>
                              ))}
                            </div>
                          )}

                          <div className="comment-input-row">
                            <input
                              className="input"
                              style={{ padding: '8px 12px', fontSize: 13 }}
                              placeholder="Write a comment..."
                              maxLength={400}
                              value={commentDraft}
                              onChange={(e) =>
                                setCommentDrafts((prev) => ({ ...prev, [post.id]: e.target.value }))
                              }
                              onKeyDown={(e) => {
                                if (e.key === 'Enter' && !e.shiftKey) {
                                  e.preventDefault();
                                  handleAddComment(post);
                                }
                              }}
                            />
                            <button
                              type="button"
                              className="icon-btn sm surface"
                              style={{ color: commentDraft.trim() ? 'var(--primary)' : 'var(--text-tertiary)' }}
                              disabled={submittingCommentId === post.id || !commentDraft.trim()}
                              aria-label="Post comment"
                              onClick={() => handleAddComment(post)}
                            >
                              {submittingCommentId === post.id ? (
                                <Loader2 size={13} className="spin" />
                              ) : (
                                <Send size={13} />
                              )}
                            </button>
                          </div>
                        </div>
                      )}
                    </article>
                  );
                })}
              </>
            )}

            {showPausedSection && (
              <>
                <div className="section-label warn">
                  <span>PAUSED · {pausedItems.length}</span>
                </div>
                {pausedItems.map((item) => {
                  const key = `paused_${item.userId}_${item.track.title}_${item.track.artist}`;
                  return (
                    <TrackFeedCard
                      key={key}
                      item={item}
                      previewKey={key}
                      previewState={previewState}
                      preferredPlatform={preferredPlatform}
                      nowMs={nowMs}
                      onTogglePreview={() => onTogglePreview(key, item.track)}
                      onUserClick={() => onOpenProfile(item.userId)}
                      onToggleVibe={(emoji) => onToggleVibe(item, emoji)}
                      onSendToChat={() => onSendToChat(item.track)}
                      onPostToFeed={() => onRequestPostTrack(item.track)}
                      onReportWrongMatch={() => { setReportNote(''); setReportTarget(item); }}
                    />
                  );
                })}
              </>
            )}

            {showRecentSection && (
              <>
                <div className="section-label muted">
                  <span>RECENT · {recentItems.length}</span>
                </div>
                {recentItems.map((item) => {
                  const key = `recent_${item.userId}_${item.track.title}_${item.track.artist}`;
                  return (
                    <TrackFeedCard
                      key={key}
                      item={item}
                      previewKey={key}
                      previewState={previewState}
                      preferredPlatform={preferredPlatform}
                      nowMs={nowMs}
                      onTogglePreview={() => onTogglePreview(key, item.track)}
                      onUserClick={() => onOpenProfile(item.userId)}
                      onToggleVibe={(emoji) => onToggleVibe(item, emoji)}
                      onSendToChat={() => onSendToChat(item.track)}
                      onPostToFeed={() => onRequestPostTrack(item.track)}
                      onReportWrongMatch={() => { setReportNote(''); setReportTarget(item); }}
                    />
                  );
                })}
              </>
            )}

            {filter === 'live' && liveItems.length === 0 && (items.length > 0 || posts.length > 0) && (
              <div className="card" style={{ alignItems: 'center', textAlign: 'center', padding: 24 }}>
                <div className="bold">Nobody is live right now</div>
                <div className="small muted">
                  Switch to All to see posts and recently played tracks from your friends.
                </div>
                <button type="button" className="btn btn-outline btn-sm" onClick={() => setFilter('all')}>
                  Show all ({items.length + posts.length})
                </button>
              </div>
            )}

            {filter === 'posts' && posts.length === 0 && (
              <div className="card" style={{ alignItems: 'center', textAlign: 'center', padding: 24 }}>
                <div className="bold">No shared posts yet</div>
                <div className="small muted">
                  Share a favorite track with a short note for your friends or a group.
                </div>
                <button type="button" className="btn btn-primary btn-sm" onClick={openShareComposer}>
                  <Plus size={14} />
                  Share track
                </button>
              </div>
            )}
          </>
        )}

        {items.length === 0 && posts.length === 0 && !error && !isLoading && (
          <div className="card" style={{ padding: 22, gap: 12 }}>
            <UserPlus size={20} color="var(--primary)" />
            <div className="col" style={{ gap: 4 }}>
              <div className="bold" style={{ fontSize: 16 }}>Your feed is quiet right now</div>
              <div className="small muted" style={{ lineHeight: 1.5 }}>
                Share a track post or add friends to see what they are playing across Spotify, YT Music, Apple Music, or Deezer.
              </div>
            </div>
            <div className="row" style={{ gap: 8 }}>
              <button type="button" className="btn btn-primary flex-1" onClick={openShareComposer}>
                Share a track
              </button>
              <button type="button" className="btn btn-secondary flex-1" onClick={onOpenFriends}>
                Add friends
              </button>
            </div>
          </div>
        )}
      </main>

      {/* Share Track Composer Modal */}
      {composerOpen && (
        <div className="modal-backdrop" onClick={() => setComposerOpen(false)}>
          <div
            className="modal-card"
            role="dialog"
            aria-modal="true"
            aria-label="Share track to feed"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="row-between">
              <div className="col" style={{ gap: 2 }}>
                <span className="mono-label tertiary">FEED POST</span>
                <h3 className="modal-title">Share a track</h3>
              </div>
              <button type="button" className="icon-btn surface" aria-label="Close" onClick={() => setComposerOpen(false)}>
                <X size={16} />
              </button>
            </div>

            {composerTrack ? (
              <div className="embedded-track elevated compact">
                <div className="row" style={{ gap: 10 }}>
                  {composerTrack.coverUrl ? (
                    <img src={composerTrack.coverUrl} alt={composerTrack.title} className="cover sm" />
                  ) : (
                    <div className="cover sm"><Music size={15} color="#5C616B" /></div>
                  )}
                  <div className="col flex-1" style={{ gap: 1 }}>
                    <span className="small bold truncate">{composerTrack.title}</span>
                    <span className="tiny muted truncate">{composerTrack.artist}</span>
                  </div>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={() => setShowComposerPicker(true)}
                  >
                    Change
                  </button>
                </div>
              </div>
            ) : (
              <button
                type="button"
                className="btn btn-secondary btn-full"
                onClick={() => setShowComposerPicker(true)}
              >
                <Music size={15} />
                Pick track from Archive
              </button>
            )}

            <div>
              <label className="label-txt" htmlFor="post-caption">Caption</label>
              <textarea
                id="post-caption"
                className="input"
                style={{ minHeight: 84, resize: 'vertical', lineHeight: 1.45 }}
                maxLength={500}
                placeholder="Why does this track hit right now?"
                value={composerCaption}
                onChange={(e) => setComposerCaption(e.target.value)}
              />
              <div className="mono-meta tertiary" style={{ textAlign: 'right', fontSize: 10, marginTop: 4 }}>
                {composerCaption.length}/500
              </div>
            </div>

            <div className="col" style={{ gap: 6 }}>
              <span className="label-txt" style={{ marginBottom: 0 }}>Audience</span>
              <div className="chip-row">
                <button
                  type="button"
                  className={`chip ${composerGroupId === '' ? 'selected' : ''}`}
                  onClick={() => setComposerGroupId('')}
                >
                  All Friends
                </button>
                {groups.map((g) => (
                  <button
                    key={g.roomId}
                    type="button"
                    className={`chip ${composerGroupId === g.roomId ? 'selected' : ''}`}
                    onClick={() => setComposerGroupId(g.roomId)}
                  >
                    <Users size={11} />
                    {g.title}
                  </button>
                ))}
              </div>
            </div>

            <div className="row" style={{ justifyContent: 'flex-end', gap: 8 }}>
              <button type="button" className="btn btn-ghost" onClick={() => setComposerOpen(false)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-primary"
                disabled={composerBusy || !composerTrack}
                onClick={handlePublishPost}
              >
                {composerBusy && <Loader2 size={14} className="spin" />}
                Publish
              </button>
            </div>
          </div>
        </div>
      )}

      {showComposerPicker && (
        <TrackPickerModal
          title="Pick a track"
          subtitle="Choose from your Listening Archive, Favorites, or enter any song."
          archiveTracks={archiveTracks}
          favoriteTracks={favoriteTracks}
          nowPlayingTrack={nowPlayingTrack}
          onSelect={(track) => {
            setComposerTrack(track);
            setShowComposerPicker(false);
          }}
          onClose={() => setShowComposerPicker(false)}
        />
      )}

      {confirmDeletePostId && (
        <div className="modal-backdrop" onClick={() => setConfirmDeletePostId(null)}>
          <div className="modal-card" role="dialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <h3 className="modal-title">Delete this post?</h3>
            <div className="small muted">This post and its reactions will be removed from the feed.</div>
            <div className="row" style={{ justifyContent: 'flex-end' }}>
              <button type="button" className="btn btn-ghost" onClick={() => setConfirmDeletePostId(null)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-danger-solid"
                disabled={deletingPost}
                onClick={handleDeletePost}
              >
                {deletingPost && <Loader2 size={13} className="spin" />}
                Delete
              </button>
            </div>
          </div>
        </div>
      )}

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
