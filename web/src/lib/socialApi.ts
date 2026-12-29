import {
  AdminAppConfigState,
  AdminDashboardData,
  AnthemTrack,
  APP_VERSION,
  AppReleaseInfo,
  ChatMember,
  ChatMessage,
  ChatRoom,
  FeedbackCategory,
  FeedbackEntry,
  FeedbackStatus,
  FeedPost,
  FeedPostComment,
  FeedReactionSummary,
  GITHUB_REPO,
  normalizePlatformId,
  SharedProfileCard,
  StreamingPlatformId,
  TrackJson,
  TrackSummary,
  VibeEmoji,
} from '../types';
import { extractFunctionError, mapAuthError, supabase } from './supabase';

// ── Track JSON conversion ────────────────────────────────────────────────────

export function trackToJson(track: TrackSummary | null | undefined): TrackJson | null {
  if (!track || !track.title?.trim() || !track.artist?.trim()) return null;
  return {
    track_id: track.id ?? null,
    title: track.title.trim(),
    artist: track.artist.trim(),
    album: track.album ?? null,
    cover_url: track.coverUrl ?? null,
    duration_ms: track.durationMs ?? null,
    deezer_id: track.deezerId ?? null,
    itunes_id: track.itunesId ?? null,
    itunes_track_url: track.itunesTrackUrl ?? null,
    isrc: track.isrc ?? null,
  };
}

export function anthemToJson(anthem: AnthemTrack | null | undefined): (TrackJson & { note?: string }) | null {
  const base = trackToJson(anthem);
  if (!base) return null;
  const note = anthem?.note?.trim();
  return note ? { ...base, note: note.slice(0, 80) } : base;
}

export function jsonToTrack(raw: unknown): TrackSummary | null {
  if (!raw || typeof raw !== 'object') return null;
  const obj = raw as Record<string, unknown>;
  const title = typeof obj.title === 'string' ? obj.title.trim() : '';
  const artist = typeof obj.artist === 'string' ? obj.artist.trim() : '';
  if (!title && !artist) return null;
  return {
    id: (obj.track_id as string | null) ?? (obj.id as string | null) ?? null,
    title,
    artist,
    album: (obj.album as string | null) ?? null,
    coverUrl: (obj.cover_url as string | null) ?? (obj.coverUrl as string | null) ?? null,
    durationMs: obj.duration_ms != null ? Number(obj.duration_ms) : obj.durationMs != null ? Number(obj.durationMs) : null,
    deezerId: obj.deezer_id != null ? Number(obj.deezer_id) : obj.deezerId != null ? Number(obj.deezerId) : null,
    itunesId: obj.itunes_id != null ? Number(obj.itunes_id) : obj.itunesId != null ? Number(obj.itunesId) : null,
    itunesTrackUrl: (obj.itunes_track_url as string | null) ?? (obj.itunesTrackUrl as string | null) ?? null,
    isrc: (obj.isrc as string | null) ?? null,
  };
}

export function jsonToAnthem(raw: unknown): AnthemTrack | null {
  const base = jsonToTrack(raw);
  if (!base) return null;
  const obj = raw as Record<string, unknown>;
  const note = typeof obj.note === 'string' ? obj.note.trim() : '';
  return { ...base, note: note || null };
}

export function jsonToTrackList(raw: unknown): TrackSummary[] {
  if (!Array.isArray(raw)) return [];
  return raw.map((item) => jsonToTrack(item)).filter((t): t is TrackSummary => t !== null);
}

export async function lookupPublicArtwork(artist: string, title: string): Promise<Partial<TrackSummary>> {
  const term = `${artist} ${title}`.trim();
  if (!term) return {};
  try {
    const res = await fetch(
      `https://itunes.apple.com/search?entity=song&limit=1&term=${encodeURIComponent(term)}`,
    );
    if (!res.ok) return {};
    const json = await res.json();
    const hit = json?.results?.[0];
    if (!hit) return {};
    const art100 = typeof hit.artworkUrl100 === 'string' ? hit.artworkUrl100 : null;
    return {
      album: typeof hit.collectionName === 'string' ? hit.collectionName : null,
      coverUrl: art100 ? art100.replace(/100x100bb/i, '300x300bb') : null,
      itunesId: typeof hit.trackId === 'number' ? hit.trackId : null,
      itunesTrackUrl: typeof hit.trackViewUrl === 'string' ? hit.trackViewUrl : null,
      durationMs: typeof hit.trackTimeMillis === 'number' ? hit.trackTimeMillis : null,
    };
  } catch {
    return {};
  }
}

export async function searchPublicTracks(query: string, signal?: AbortSignal): Promise<TrackSummary[]> {
  const term = query.trim();
  if (term.length < 2) return [];
  try {
    const res = await fetch(
      `https://itunes.apple.com/search?entity=song&limit=15&term=${encodeURIComponent(term)}`,
      { signal },
    );
    if (!res.ok) return [];
    const json = await res.json();
    const results = Array.isArray(json?.results) ? json.results : [];
    const seen = new Set<string>();
    const out: TrackSummary[] = [];
    for (const hit of results) {
      const title = typeof hit.trackName === 'string' ? hit.trackName.trim() : '';
      const artist = typeof hit.artistName === 'string' ? hit.artistName.trim() : '';
      if (!title || !artist) continue;
      const key = `${artist.toLowerCase()}::${title.toLowerCase()}`;
      if (seen.has(key)) continue;
      seen.add(key);
      const art100 = typeof hit.artworkUrl100 === 'string' ? hit.artworkUrl100 : null;
      out.push({
        id: null,
        title,
        artist,
        album: typeof hit.collectionName === 'string' ? hit.collectionName : null,
        coverUrl: art100 ? art100.replace(/100x100bb/i, '300x300bb') : null,
        durationMs: typeof hit.trackTimeMillis === 'number' ? hit.trackTimeMillis : null,
        itunesId: typeof hit.trackId === 'number' ? hit.trackId : null,
        itunesTrackUrl: typeof hit.trackViewUrl === 'string' ? hit.trackViewUrl : null,
      });
    }
    return out;
  } catch {
    return [];
  }
}

export function trackDedupeKey(track: TrackSummary): string {
  return `${track.artist.trim().toLowerCase()}::${track.title.trim().toLowerCase()}`;
}

// ── Profile Customization ────────────────────────────────────────────────────

export async function updateProfileCustomization(params: {
  displayName?: string | null;
  bio: string;
  vibeTag: string;
  anthemTrack: AnthemTrack | null;
  favoriteTracks: TrackSummary[];
}): Promise<void> {
  if (!supabase) throw new Error('Server not configured.');
  const { error } = await supabase.rpc('update_profile_customization', {
    p_display_name: params.displayName?.trim() || null,
    p_bio: params.bio.trim().slice(0, 160),
    p_vibe_tag: params.vibeTag.trim().slice(0, 32),
    p_anthem_track: anthemToJson(params.anthemTrack),
    p_favorite_tracks: params.favoriteTracks
      .slice(0, 4)
      .map((t) => trackToJson(t))
      .filter((t): t is TrackJson => t !== null),
  });
  if (error) throw new Error(mapAuthError(error));
}

// ── Chat & Named Groups ──────────────────────────────────────────────────────

function mapChatMember(raw: Record<string, unknown>): ChatMember {
  return {
    userId: String(raw.user_id ?? ''),
    username: String(raw.username ?? ''),
    displayName: (raw.display_name as string | null) ?? null,
    role: raw.role === 'admin' ? 'admin' : 'member',
    isLive: Boolean(raw.is_live),
    liveTrackTitle: (raw.live_track_title as string | null) ?? null,
    liveTrackArtist: (raw.live_track_artist as string | null) ?? null,
  };
}

function mapChatRoom(raw: Record<string, unknown>): ChatRoom {
  const membersRaw = Array.isArray(raw.members) ? raw.members : [];
  return {
    roomId: String(raw.room_id ?? ''),
    kind: raw.kind === 'group' ? 'group' : 'dm',
    title: String(raw.title ?? 'Conversation'),
    subtitle: String(raw.subtitle ?? ''),
    peerUserId: (raw.peer_user_id as string | null) ?? null,
    peerUsername: (raw.peer_username as string | null) ?? null,
    memberCount: Number(raw.member_count ?? membersRaw.length ?? 0),
    liveCount: Number(raw.live_count ?? 0),
    members: membersRaw.map((m) => mapChatMember(m as Record<string, unknown>)),
    unreadCount: Math.max(0, Number(raw.unread_count ?? 0)),
    lastMessageAt: String(raw.last_message_at ?? ''),
    lastMessagePreview: String(raw.last_message_preview ?? ''),
  };
}

export function mapChatMessage(raw: Record<string, unknown>): ChatMessage {
  return {
    id: Number(raw.id ?? 0),
    roomId: String(raw.room_id ?? ''),
    seq: Number(raw.seq ?? 0),
    senderId: String(raw.sender_id ?? ''),
    senderUsername: String(raw.sender_username ?? ''),
    senderDisplayName: (raw.sender_display_name as string | null) ?? null,
    body: String(raw.body ?? ''),
    track: jsonToTrack(raw.track),
    createdAt: String(raw.created_at ?? new Date().toISOString()),
  };
}

export async function listChatRooms(): Promise<ChatRoom[]> {
  if (!supabase) return [];
  const { data, error } = await supabase.rpc('list_chat_rooms');
  if (error) throw new Error(mapAuthError(error));
  if (!Array.isArray(data)) return [];
  return data.map((r) => mapChatRoom(r as Record<string, unknown>));
}

export async function openOrCreateDm(friendId: string): Promise<string> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('open_or_create_dm', { p_friend_id: friendId });
  if (error || !data) throw new Error(mapAuthError(error));
  return String(data);
}

export async function createChatGroup(params: {
  name: string;
  subtitle?: string;
  memberIds: string[];
}): Promise<string> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('create_chat_group', {
    p_name: params.name.trim(),
    p_subtitle: (params.subtitle ?? '').trim(),
    p_member_ids: params.memberIds,
  });
  if (error || !data) throw new Error(mapAuthError(error));
  return String(data);
}

export async function addChatGroupMembers(roomId: string, memberIds: string[]): Promise<number> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('add_chat_group_members', {
    p_room_id: roomId,
    p_member_ids: memberIds,
  });
  if (error) throw new Error(mapAuthError(error));
  return Number(data ?? 0);
}

export async function updateChatGroup(roomId: string, name: string, subtitle: string): Promise<boolean> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('update_chat_group', {
    p_room_id: roomId,
    p_name: name.trim(),
    p_subtitle: subtitle.trim(),
  });
  if (error) throw new Error(mapAuthError(error));
  return Boolean(data);
}

export async function leaveChatGroup(roomId: string): Promise<boolean> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('leave_chat_group', { p_room_id: roomId });
  if (error) throw new Error(mapAuthError(error));
  return Boolean(data);
}

export async function getChatMessages(params: {
  roomId: string;
  beforeId?: number;
  afterId?: number;
  limit?: number;
}): Promise<ChatMessage[]> {
  if (!supabase) return [];
  const args: Record<string, unknown> = {
    p_room_id: params.roomId,
    p_limit: params.limit ?? 40,
  };
  if (params.beforeId !== undefined) args.p_before_id = params.beforeId;
  if (params.afterId !== undefined) args.p_after_id = params.afterId;
  const { data, error } = await supabase.rpc('get_chat_messages', args);
  if (error) throw new Error(mapAuthError(error));
  if (!Array.isArray(data)) return [];
  return data
    .map((m) => mapChatMessage(m as Record<string, unknown>))
    .sort((a, b) => a.id - b.id);
}

export async function sendChatMessage(params: {
  roomId: string;
  body: string;
  track?: TrackSummary | null;
}): Promise<ChatMessage> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('send_chat_message', {
    p_room_id: params.roomId,
    p_body: params.body.trim(),
    p_track: trackToJson(params.track),
  });
  if (error || !data) throw new Error(mapAuthError(error));
  return mapChatMessage(data as Record<string, unknown>);
}

// ── Feed Posts ───────────────────────────────────────────────────────────────

function mapFeedPostComment(raw: Record<string, unknown>): FeedPostComment {
  return {
    id: Number(raw.id ?? 0),
    authorId: String(raw.author_id ?? ''),
    authorUsername: String(raw.author_username ?? ''),
    authorDisplayName: (raw.author_display_name as string | null) ?? null,
    body: String(raw.body ?? ''),
    createdAt: String(raw.created_at ?? new Date().toISOString()),
  };
}

function mapFeedPostReaction(raw: Record<string, unknown>): FeedReactionSummary {
  return {
    emoji: String(raw.emoji ?? '🔥') as VibeEmoji,
    count: Number(raw.count ?? 0),
    reactedByMe: Boolean(raw.reacted_by_me),
    senders: Array.isArray(raw.senders) ? raw.senders.map((s) => String(s)) : [],
  };
}

function mapFeedPost(raw: Record<string, unknown>): FeedPost {
  const rx = Array.isArray(raw.reactions) ? raw.reactions : [];
  const comments = Array.isArray(raw.recent_comments) ? raw.recent_comments : [];
  return {
    id: String(raw.id ?? ''),
    authorId: String(raw.author_id ?? ''),
    authorUsername: String(raw.author_username ?? ''),
    authorDisplayName: (raw.author_display_name as string | null) ?? null,
    groupId: (raw.group_id as string | null) ?? null,
    groupName: (raw.group_name as string | null) ?? null,
    caption: String(raw.caption ?? ''),
    track: jsonToTrack(raw.track),
    createdAt: String(raw.created_at ?? new Date().toISOString()),
    reactions: rx.map((r) => mapFeedPostReaction(r as Record<string, unknown>)),
    commentCount: Number(raw.comment_count ?? comments.length ?? 0),
    recentComments: comments.map((c) => mapFeedPostComment(c as Record<string, unknown>)),
  };
}

export async function listFeedPosts(params?: {
  groupId?: string | null;
  before?: string | null;
  limit?: number;
}): Promise<FeedPost[]> {
  if (!supabase) return [];
  const args: Record<string, unknown> = { p_limit: params?.limit ?? 30 };
  if (params?.groupId) args.p_group_id = params.groupId;
  if (params?.before) args.p_before = params.before;
  const { data, error } = await supabase.rpc('list_feed_posts', args);
  if (error) throw new Error(mapAuthError(error));
  if (!Array.isArray(data)) return [];
  return data.map((p) => mapFeedPost(p as Record<string, unknown>));
}

export async function createFeedPost(params: {
  caption: string;
  track: TrackSummary;
  groupId?: string | null;
}): Promise<FeedPost> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('create_feed_post', {
    p_caption: params.caption.trim(),
    p_track: trackToJson(params.track),
    p_group_id: params.groupId || null,
  });
  if (error || !data) throw new Error(mapAuthError(error));
  return mapFeedPost(data as Record<string, unknown>);
}

export async function toggleFeedPostReaction(postId: string, emoji: VibeEmoji): Promise<string> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('toggle_feed_post_reaction', {
    p_post_id: postId,
    p_emoji: emoji,
  });
  if (error) throw new Error(mapAuthError(error));
  return String(data ?? '');
}

export async function addFeedPostComment(postId: string, body: string): Promise<FeedPostComment> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('add_feed_post_comment', {
    p_post_id: postId,
    p_body: body.trim(),
  });
  if (error || !data) throw new Error(mapAuthError(error));
  return mapFeedPostComment(data as Record<string, unknown>);
}

export async function getFeedPostComments(postId: string): Promise<FeedPostComment[]> {
  if (!supabase) return [];
  const { data, error } = await supabase.rpc('get_feed_post_comments', { p_post_id: postId });
  if (error) throw new Error(mapAuthError(error));
  if (!Array.isArray(data)) return [];
  return data.map((c) => mapFeedPostComment(c as Record<string, unknown>));
}

export async function deleteFeedPost(postId: string): Promise<boolean> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('delete_feed_post', { p_post_id: postId });
  if (error) throw new Error(mapAuthError(error));
  return Boolean(data);
}

// ── Feedback ─────────────────────────────────────────────────────────────────

function mapFeedbackEntry(raw: Record<string, unknown>): FeedbackEntry {
  return {
    id: Number(raw.id ?? 0),
    category: (String(raw.category ?? 'idea') as FeedbackCategory),
    rating: raw.rating != null ? Number(raw.rating) : null,
    message: String(raw.message ?? ''),
    status: (String(raw.status ?? 'new') as FeedbackStatus),
    githubIssueUrl: (raw.github_issue_url as string | null) ?? null,
    createdAt: String(raw.created_at ?? new Date().toISOString()),
  };
}

export async function submitFeedback(params: {
  category: FeedbackCategory;
  message: string;
  rating: number | null;
  metadata?: Record<string, unknown>;
}): Promise<FeedbackEntry> {
  if (!supabase) throw new Error('Server not configured.');
  const trimmed = params.message.trim();
  const meta = {
    user_agent: typeof navigator !== 'undefined' ? navigator.userAgent : '',
    viewport: typeof window !== 'undefined' ? `${window.innerWidth}x${window.innerHeight}` : '',
    ...(params.metadata ?? {}),
  };

  // Try Edge Function first (creates GitHub issue if configured on backend)
  try {
    const { data, error } = await supabase.functions.invoke('submit-feedback', {
      body: {
        category: params.category,
        message: trimmed,
        rating: params.rating,
        platform: 'web',
        app_version: APP_VERSION,
        metadata: meta,
      },
    });
    if (!error && data && typeof data === 'object') {
      const payload = (data as { feedback?: unknown }).feedback ?? data;
      return mapFeedbackEntry(payload as Record<string, unknown>);
    }
    if (error) {
      // Log quietly and fall back to RPC
      await extractFunctionError(error);
    }
  } catch {
    // Fall through to RPC fallback
  }

  const { data: rpcData, error: rpcErr } = await supabase.rpc('submit_user_feedback', {
    p_category: params.category,
    p_message: trimmed,
    p_rating: params.rating,
    p_platform: 'web',
    p_app_version: APP_VERSION,
    p_metadata: meta,
  });
  if (rpcErr || !rpcData) throw new Error(mapAuthError(rpcErr));
  return mapFeedbackEntry(rpcData as Record<string, unknown>);
}

export async function listMyFeedback(): Promise<FeedbackEntry[]> {
  if (!supabase) return [];
  const { data, error } = await supabase.rpc('list_my_feedback');
  if (error) throw new Error(mapAuthError(error));
  if (!Array.isArray(data)) return [];
  return data.map((f) => mapFeedbackEntry(f as Record<string, unknown>));
}

// ── GitHub Release Update Checker ────────────────────────────────────────────

interface ParsedVersion {
  nums: number[];
  pre: string;
}

function parseVersion(v: string): ParsedVersion {
  const cleaned = v.trim().replace(/^v/i, '');
  const [core, ...rest] = cleaned.split('-');
  const nums = core.split('.').map((n) => parseInt(n, 10) || 0);
  return { nums, pre: rest.join('-').toLowerCase() };
}

/** Returns >0 if `a` is newer than `b`, <0 if older, 0 if equal. */
export function compareVersions(a: string, b: string): number {
  const pa = parseVersion(a);
  const pb = parseVersion(b);
  const len = Math.max(pa.nums.length, pb.nums.length);
  for (let i = 0; i < len; i++) {
    const da = pa.nums[i] ?? 0;
    const db = pb.nums[i] ?? 0;
    if (da !== db) return da - db;
  }
  if (!pa.pre && pb.pre) return 1;
  if (pa.pre && !pb.pre) return -1;
  if (pa.pre === pb.pre) return 0;
  return pa.pre.localeCompare(pb.pre, undefined, { numeric: true });
}

function extractSha256(body: string, assets: Array<{ name?: string; digest?: string }>): string | null {
  for (const asset of assets) {
    if (typeof asset.digest === 'string' && asset.digest.startsWith('sha256:')) {
      return asset.digest.slice('sha256:'.length);
    }
  }
  const match = body.match(/(?:sha-?256[:\s`]+)([a-f0-9]{64})/i);
  return match?.[1] ?? null;
}

export async function checkForLatestRelease(): Promise<{
  status: 'up_to_date' | 'update_available' | 'no_releases' | 'error';
  release: AppReleaseInfo | null;
  error?: string;
}> {
  try {
    const res = await fetch(`https://api.github.com/repos/${GITHUB_REPO}/releases/latest`, {
      headers: { Accept: 'application/vnd.github+json' },
    });
    if (res.status === 404) {
      return { status: 'no_releases', release: null };
    }
    if (!res.ok) {
      return { status: 'error', release: null, error: `GitHub API returned ${res.status}` };
    }
    const json = await res.json() as {
      tag_name?: string;
      name?: string;
      body?: string;
      html_url?: string;
      published_at?: string;
      assets?: Array<{ name?: string; browser_download_url?: string; digest?: string }>;
    };
    const tag = String(json.tag_name ?? '').trim();
    const version = tag.replace(/^v/i, '');
    const assets = Array.isArray(json.assets) ? json.assets : [];
    const apkAsset = assets.find((a) => typeof a.name === 'string' && a.name.toLowerCase().endsWith('.apk'));
    const body = String(json.body ?? '');

    const release: AppReleaseInfo = {
      tagName: tag || `v${APP_VERSION}`,
      version: version || APP_VERSION,
      name: String(json.name || tag || 'Latest release'),
      body,
      htmlUrl: String(json.html_url || `https://github.com/${GITHUB_REPO}/releases`),
      publishedAt: json.published_at ?? null,
      apkUrl: apkAsset?.browser_download_url ?? null,
      apkName: apkAsset?.name ?? null,
      sha256: extractSha256(body, assets),
    };

    const isNewer = compareVersions(release.version, APP_VERSION) > 0;
    return {
      status: isNewer ? 'update_available' : 'up_to_date',
      release,
    };
  } catch {
    return { status: 'error', release: null, error: 'Offline or unable to reach GitHub.' };
  }
}

export async function reloadLatestWebBuild(): Promise<void> {
  try {
    if ('caches' in window) {
      const keys = await caches.keys();
      await Promise.all(keys.map((k) => caches.delete(k)));
    }
  } catch {
    // ignore cache clear failures
  }
  try {
    if ('serviceWorker' in navigator) {
      const regs = await navigator.serviceWorker.getRegistrations();
      await Promise.all(regs.map((r) => r.update().catch(() => {})));
    }
  } catch {
    // ignore SW errors
  }
  const url = new URL(window.location.href);
  url.searchParams.set('_r', String(Date.now()));
  window.location.replace(url.toString());
}

export function formatShortRelativeTime(iso: string, nowMs = Date.now()): string {
  const ts = Date.parse(iso);
  if (!Number.isFinite(ts)) return '';
  const diff = Math.max(0, nowMs - ts);
  const mins = Math.floor(diff / 60_000);
  const hours = Math.floor(diff / 3_600_000);
  const days = Math.floor(diff / 86_400_000);
  if (mins < 1) return 'now';
  if (mins < 60) return `${mins}m`;
  if (hours < 24) return `${hours}h`;
  if (days < 7) return `${days}d`;
  return new Date(ts).toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
}

export function formatDateDivider(iso: string): string {
  const ts = Date.parse(iso);
  if (!Number.isFinite(ts)) return '';
  const d = new Date(ts);
  const now = new Date();
  const sameDay = (a: Date, b: Date) =>
    a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
  if (sameDay(d, now)) return 'TODAY';
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  if (sameDay(d, yesterday)) return 'YESTERDAY';
  return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' }).toUpperCase();
}

// ── Shareable Profile Links ──────────────────────────────────────────────────

export async function getProfileByUsername(username: string): Promise<SharedProfileCard> {
  if (!supabase) throw new Error('Server not configured.');
  const cleaned = username.trim().replace(/^@+/, '');
  const { data, error } = await supabase.rpc('get_profile_by_username', { p_username: cleaned });
  if (error || !data) throw new Error(mapAuthError(error));
  const raw = data as Record<string, unknown>;
  const req = String(raw.request_status ?? 'none');
  return {
    id: String(raw.id ?? ''),
    username: String(raw.username ?? cleaned),
    displayName: (raw.display_name as string | null) ?? null,
    bio: String(raw.bio ?? ''),
    anthemTrack: jsonToAnthem(raw.anthem_track),
    favoriteTracks: jsonToTrackList(raw.favorite_tracks),
    isSelf: Boolean(raw.is_self),
    isFriend: Boolean(raw.is_friend),
    requestStatus: req === 'outgoing' || req === 'incoming' ? req : 'none',
  };
}

// ── Admin / Developer Dashboard ──────────────────────────────────────────────

export async function checkIsAdmin(): Promise<boolean> {
  if (!supabase) return false;
  const { data, error } = await supabase.rpc('is_admin');
  if (error) return false;
  return Boolean(data);
}

export async function getAdminDashboard(): Promise<AdminDashboardData> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('get_admin_dashboard');
  if (error || !data) throw new Error(mapAuthError(error));
  const root = data as Record<string, unknown>;
  const m = (root.metrics ?? {}) as Record<string, unknown>;
  const s = (root.storage ?? {}) as Record<string, unknown>;
  const cat = (s.catalog ?? {}) as Record<string, unknown>;
  const tbls = Array.isArray(s.tables) ? s.tables : [];
  const daily = Array.isArray(root.daily_activity) ? root.daily_activity : [];
  const ps = Array.isArray(root.platform_split) ? root.platform_split : [];
  const ls = Array.isArray(root.live_sessions) ? root.live_sessions : [];
  const cfg = (root.app_config ?? {}) as Record<string, unknown>;
  const fb = Array.isArray(root.feedback) ? root.feedback : [];
  const mr = Array.isArray(root.match_reports) ? root.match_reports : [];
  const oa = Array.isArray(root.ops_alerts) ? root.ops_alerts : [];
  const ru = Array.isArray(root.recent_users) ? root.recent_users : [];
  return {
    metrics: {
      totalUsers: Number(m.total_users ?? 0),
      newUsers7d: Number(m.new_users_7d ?? 0),
      active24h: Number(m.active_24h ?? 0),
      active7d: Number(m.active_7d ?? 0),
      active30d: Number(m.active_30d ?? 0),
      liveNow: Number(m.live_now ?? 0),
      totalListens: Number(m.total_listens ?? 0),
      listens24h: Number(m.listens_24h ?? 0),
      listens7d: Number(m.listens_7d ?? 0),
      totalRooms: Number(m.total_rooms ?? 0),
      totalGroups: Number(m.total_groups ?? 0),
      totalMessages: Number(m.total_messages ?? 0),
      messages24h: Number(m.messages_24h ?? 0),
      messages7d: Number(m.messages_7d ?? 0),
      totalPosts: Number(m.total_posts ?? 0),
      posts7d: Number(m.posts_7d ?? 0),
      friendshipsCount: Number(m.friendships_count ?? 0),
      openFeedback: Number(m.open_feedback ?? 0),
      openAlerts: Number(m.open_alerts ?? 0),
      matchReportsCount: Number(m.match_reports_count ?? 0),
    },
    storage: {
      dbSizeBytes: Number(s.db_size_bytes ?? 0),
      dbLimitBytes: Number(s.db_limit_bytes ?? 524_288_000),
      mauLimit: Number(s.mau_limit ?? 50_000),
      realtimeLimit: Number(s.realtime_limit ?? 200),
      tables: tbls.map((item) => {
        const o = item as Record<string, unknown>;
        return {
          name: String(o.name ?? ''),
          bytes: Number(o.bytes ?? 0),
          rowCount: Number(o.row_count ?? 0),
        };
      }),
      catalog: {
        tracks: Number(cat.tracks ?? 0),
        artists: Number(cat.artists ?? 0),
        albums: Number(cat.albums ?? 0),
        aliases: Number(cat.aliases ?? 0),
        queuePending: Number(cat.queue_pending ?? 0),
        queueFailed: Number(cat.queue_failed ?? 0),
        lastError: (cat.last_error as string | null) ?? null,
      },
    },
    dailyActivity: daily.map((item) => {
      const o = item as Record<string, unknown>;
      return {
        day: String(o.day ?? ''),
        listens: Number(o.listens ?? 0),
        activeUsers: Number(o.active_users ?? 0),
        newUsers: Number(o.new_users ?? 0),
      };
    }),
    platformSplit: ps.map((item) => {
      const o = item as Record<string, unknown>;
      return {
        sourceApp: normalizePlatformId(String(o.source_app ?? 'other')),
        plays: Number(o.plays ?? 0),
      };
    }),
    liveSessions: ls.map((item) => {
      const o = item as Record<string, unknown>;
      return {
        userId: String(o.user_id ?? ''),
        username: String(o.username ?? ''),
        displayName: (o.display_name as string | null) ?? null,
        title: String(o.title ?? ''),
        artist: String(o.artist ?? ''),
        sourceApp: normalizePlatformId(String(o.source_app ?? 'other')),
        state: Number(o.state ?? 0),
        updatedAt: String(o.updated_at ?? ''),
      };
    }),
    feedback: fb.map((item) => {
      const o = item as Record<string, unknown>;
      return {
        id: Number(o.id ?? 0),
        userId: (o.user_id as string | null) ?? null,
        username: String(o.username ?? 'unknown'),
        category: String(o.category ?? ''),
        rating: o.rating != null ? Number(o.rating) : null,
        message: String(o.message ?? ''),
        platform: String(o.platform ?? ''),
        appVersion: String(o.app_version ?? ''),
        status: String(o.status ?? 'new') as FeedbackStatus,
        githubIssueUrl: (o.github_issue_url as string | null) ?? null,
        createdAt: String(o.created_at ?? ''),
      };
    }),
    matchReports: mr.map((item) => {
      const o = item as Record<string, unknown>;
      return {
        id: Number(o.id ?? 0),
        reporterUsername: String(o.reporter_username ?? 'unknown'),
        rawArtist: String(o.raw_artist ?? ''),
        rawTitle: String(o.raw_title ?? ''),
        note: String(o.note ?? ''),
        createdAt: String(o.created_at ?? ''),
      };
    }),
    opsAlerts: oa.map((item) => {
      const o = item as Record<string, unknown>;
      return {
        id: Number(o.id ?? 0),
        kind: String(o.kind ?? ''),
        message: String(o.message ?? ''),
        resolved: Boolean(o.resolved),
        createdAt: String(o.created_at ?? ''),
      };
    }),
    recentUsers: ru.map((item) => {
      const o = item as Record<string, unknown>;
      return {
        id: String(o.id ?? ''),
        username: String(o.username ?? ''),
        displayName: (o.display_name as string | null) ?? null,
        email: String(o.email ?? ''),
        sharing: Number(o.sharing ?? 1),
        createdAt: String(o.created_at ?? ''),
        lastActiveAt: (o.last_active_at as string | null) ?? null,
        listenCount: Number(o.listen_count ?? 0),
      };
    }),
    appConfig: {
      minSupportedVersion: Number(cfg.min_supported_version ?? 1),
      killSwitch: Boolean(cfg.kill_switch),
      killSwitchMessage: (cfg.kill_switch_message as string | null) ?? null,
    },
  };
}

export async function adminUpdateFeedbackStatus(feedbackId: number, status: FeedbackStatus): Promise<boolean> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('admin_update_feedback_status', {
    p_feedback_id: feedbackId,
    p_status: status,
  });
  if (error) throw new Error(mapAuthError(error));
  return Boolean(data);
}

export async function adminResolveOpsAlert(alertId: number): Promise<boolean> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('admin_resolve_ops_alert', { p_alert_id: alertId });
  if (error) throw new Error(mapAuthError(error));
  return Boolean(data);
}

export async function adminResolveAllOpsAlerts(): Promise<number> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('admin_resolve_all_ops_alerts');
  if (error) throw new Error(mapAuthError(error));
  return Number(data ?? 0);
}

export async function adminSimulateNowPlaying(params: {
  title: string;
  artist: string;
  sourceApp?: StreamingPlatformId;
  stateCode?: number;
}): Promise<void> {
  if (!supabase) throw new Error('Server not configured.');
  const deviceId = localStorage.getItem('ut_web_device_id') ?? crypto.randomUUID();
  localStorage.setItem('ut_web_device_id', deviceId);
  const nextSeq = Number(localStorage.getItem('ut_web_device_seq') ?? '0') + 1;
  localStorage.setItem('ut_web_device_seq', String(nextSeq));
  const { error } = await supabase.rpc('publish_now_playing', {
    p_title: params.title.trim(),
    p_artist: params.artist.trim(),
    p_duration_ms: 210_000,
    p_position_ms: 0,
    p_speed: 1.0,
    p_state: params.stateCode ?? 1,
    p_source_app: params.sourceApp ?? 'spotify',
    p_source_pkg: 'app.unda.admin_test',
    p_device_id: deviceId,
    p_device_seq: nextSeq,
  });
  if (error) throw new Error(mapAuthError(error));
}

export async function adminUpdateAppConfig(params: AdminAppConfigState): Promise<AdminAppConfigState> {
  if (!supabase) throw new Error('Server not configured.');
  const { data, error } = await supabase.rpc('admin_update_app_config', {
    p_min_supported_version: Math.max(1, params.minSupportedVersion),
    p_kill_switch: params.killSwitch,
    p_kill_switch_message: params.killSwitchMessage?.trim() || null,
  });
  if (error) throw new Error(mapAuthError(error));
  const out = (data ?? {}) as Record<string, unknown>;
  return {
    minSupportedVersion: Number(out.min_supported_version ?? params.minSupportedVersion),
    killSwitch: Boolean(out.kill_switch),
    killSwitchMessage: (out.kill_switch_message as string | null) ?? null,
  };
}
