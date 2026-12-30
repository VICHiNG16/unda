export const APP_VERSION = '0.9.3';
export const GITHUB_REPO = 'VICHiNG16/unda';
export const GITHUB_RELEASES_URL = `https://github.com/${GITHUB_REPO}/releases`;

export type StreamingPlatformId =
  | 'spotify'
  | 'ytmusic'
  | 'apple_music'
  | 'deezer'
  | 'tidal'
  | 'soundcloud'
  | 'amazon_music'
  | 'qobuz'
  | 'youtube'
  | 'other';

export const PLATFORMS: Record<StreamingPlatformId, { id: StreamingPlatformId; displayName: string; shortLabel: string }> = {
  spotify: { id: 'spotify', displayName: 'Spotify', shortLabel: 'Spotify' },
  ytmusic: { id: 'ytmusic', displayName: 'YouTube Music', shortLabel: 'YT Music' },
  apple_music: { id: 'apple_music', displayName: 'Apple Music', shortLabel: 'Apple Music' },
  deezer: { id: 'deezer', displayName: 'Deezer', shortLabel: 'Deezer' },
  tidal: { id: 'tidal', displayName: 'Tidal', shortLabel: 'Tidal' },
  soundcloud: { id: 'soundcloud', displayName: 'SoundCloud', shortLabel: 'SoundCloud' },
  amazon_music: { id: 'amazon_music', displayName: 'Amazon Music', shortLabel: 'Amazon' },
  qobuz: { id: 'qobuz', displayName: 'Qobuz', shortLabel: 'Qobuz' },
  youtube: { id: 'youtube', displayName: 'YouTube', shortLabel: 'YouTube' },
  other: { id: 'other', displayName: 'Other player', shortLabel: 'Local' },
};

export const VIBE_EMOJIS = ['🔥', '❤️', '🎧', '✨'] as const;
export type VibeEmoji = (typeof VIBE_EMOJIS)[number];

export type FeedDisplayStatus = 'LISTENING_NOW' | 'PAUSED' | 'RECENT';

export interface TrackSummary {
  id: string | null;
  title: string;
  artist: string;
  album?: string | null;
  coverUrl?: string | null;
  durationMs?: number | null;
  deezerId?: number | null;
  itunesId?: number | null;
  isrc?: string | null;
  itunesTrackUrl?: string | null;
}

export interface TrackJson {
  track_id: string | null;
  title: string;
  artist: string;
  album?: string | null;
  cover_url?: string | null;
  duration_ms?: number | null;
  deezer_id?: number | null;
  itunes_id?: number | null;
  itunes_track_url?: string | null;
  isrc?: string | null;
}

export interface AnthemTrack extends TrackSummary {
  note?: string | null;
}

export interface FeedReactionSummary {
  emoji: VibeEmoji;
  count: number;
  reactedByMe: boolean;
  senders: string[];
}

export interface FeedItem {
  userId: string;
  username: string;
  displayName?: string | null;
  avatarUrl?: string | null;
  track: TrackSummary;
  rawKeyHex: string;
  sourceApp: StreamingPlatformId;
  stateCode: number; // 0 stopped, 1 playing, 2 paused
  startedAtEpochMs: number;
  expectedEndAtEpochMs?: number | null;
  updatedAtEpochMs: number;
  displayStatus: FeedDisplayStatus;
  relativeTimeLabel: string;
  reactions: FeedReactionSummary[];
}

export interface UserProfile {
  id: string;
  username: string;
  displayName?: string | null;
  sharing: boolean;
  ghostUntilEpochMs?: number | null;
  historyDays: number;
  bio?: string;
  vibeTag?: string;
  anthemTrack?: AnthemTrack | null;
  favoriteTracks?: TrackSummary[];
}

export type ChatRoomKind = 'dm' | 'group';

export interface ChatMember {
  userId: string;
  username: string;
  displayName?: string | null;
  role: 'admin' | 'member';
  isLive: boolean;
  liveTrackTitle?: string | null;
  liveTrackArtist?: string | null;
}

export interface ChatRoom {
  roomId: string;
  kind: ChatRoomKind;
  title: string;
  subtitle: string;
  peerUserId?: string | null;
  peerUsername?: string | null;
  memberCount: number;
  liveCount: number;
  members: ChatMember[];
  unreadCount: number;
  lastMessageAt: string;
  lastMessagePreview: string;
}

export interface ChatMessage {
  id: number;
  roomId: string;
  seq: number;
  senderId: string;
  senderUsername: string;
  senderDisplayName?: string | null;
  body: string;
  track: TrackSummary | null;
  createdAt: string;
}

export interface FeedPostComment {
  id: number;
  authorId: string;
  authorUsername: string;
  authorDisplayName?: string | null;
  body: string;
  createdAt: string;
}

export interface FeedPost {
  id: string;
  authorId: string;
  authorUsername: string;
  authorDisplayName?: string | null;
  groupId?: string | null;
  groupName?: string | null;
  caption: string;
  track: TrackSummary | null;
  createdAt: string;
  reactions: FeedReactionSummary[];
  commentCount: number;
  recentComments: FeedPostComment[];
}

export type FeedbackCategory = 'idea' | 'bug' | 'design' | 'match' | 'other';
export type FeedbackStatus = 'new' | 'reviewed' | 'planned' | 'resolved';

export interface FeedbackEntry {
  id: number;
  category: FeedbackCategory;
  rating: number | null;
  message: string;
  status: FeedbackStatus;
  githubIssueUrl?: string | null;
  createdAt: string;
}

export interface AppReleaseInfo {
  tagName: string;
  version: string;
  name: string;
  body: string;
  htmlUrl: string;
  publishedAt?: string | null;
  apkUrl?: string | null;
  apkName?: string | null;
  sha256?: string | null;
}

export type UpdateCheckStatus =
  | 'idle'
  | 'checking'
  | 'up_to_date'
  | 'update_available'
  | 'no_releases'
  | 'error';

export interface FriendSummary {
  userId: string;
  username: string;
  displayName?: string | null;
}

export interface FriendRequestItem {
  userId: string;
  username: string;
  displayName?: string | null;
  incoming: boolean;
  createdAtEpochMs: number;
}

export interface ListenHistoryItem {
  playedAtEpochMs: number;
  track: TrackSummary;
  sourceApp: StreamingPlatformId;
  playedMs: number;
}

export interface ArtistStat {
  artistName: string;
  plays: number;
}

export interface PlatformStat {
  sourceApp: StreamingPlatformId;
  plays: number;
}

export interface TopTrackStat {
  track: TrackSummary;
  plays: number;
}

export interface UserListeningStats {
  totalListens: number;
  totalListenMs: number;
  uniqueTracks: number;
  uniqueArtists: number;
  streakDays: number;
  peakHourLocal: number | null;
  platformBreakdown: PlatformStat[];
  topTracks: TopTrackStat[];
}

export interface UserProfileDetail {
  profile: UserProfile;
  nowPlaying: FeedItem | null;
  recentListens: ListenHistoryItem[];
  topArtistsThisWeek: ArtistStat[];
  stats: UserListeningStats;
  isFriend: boolean;
}

export function normalizePlatformId(id?: string | null): StreamingPlatformId {
  const k = (id ?? '').toLowerCase();
  return k in PLATFORMS ? (k as StreamingPlatformId) : 'other';
}

export function buildOpenUrl(platform: StreamingPlatformId, track: TrackSummary): string {
  const q = encodeURIComponent(`${track.artist} ${track.title}`.trim()).replace(/%20/g, '+');
  switch (platform) {
    case 'deezer':
      return track.deezerId ? `https://www.deezer.com/track/${track.deezerId}` : `https://www.deezer.com/search/${q}`;
    case 'apple_music':
      return track.itunesTrackUrl
        || (track.itunesId ? `https://music.apple.com/song/${track.itunesId}` : `https://music.apple.com/search?term=${q}`);
    case 'spotify':
      return `https://open.spotify.com/search/${q}`;
    case 'ytmusic':
      return `https://music.youtube.com/search?q=${q}`;
    case 'youtube':
      return `https://www.youtube.com/results?search_query=${q}`;
    case 'tidal':
      return `https://listen.tidal.com/search?q=${q}`;
    case 'soundcloud':
      return `https://soundcloud.com/search?q=${q}`;
    case 'amazon_music':
      return `https://music.amazon.com/search/${q}`;
    case 'qobuz':
      return `https://play.qobuz.com/search?q=${q}`;
    default:
      return track.deezerId ? `https://www.deezer.com/track/${track.deezerId}` : `https://music.youtube.com/search?q=${q}`;
  }
}

export function formatListeningTime(ms: number): string {
  const totalMinutes = Math.max(0, Math.floor(ms / 60_000));
  const hours = Math.floor(totalMinutes / 60);
  const minutes = totalMinutes % 60;
  if (hours > 0 && minutes > 0) return `${hours}h ${minutes}m`;
  if (hours > 0) return `${hours}h`;
  return `${minutes} min`;
}

export function formatRelativeListenTime(playedAtMs: number, nowMs = Date.now()): string {
  if (!playedAtMs) return 'recent';
  const diffMs = Math.max(0, nowMs - playedAtMs);
  const mins = Math.floor(diffMs / 60_000);
  const hours = Math.floor(diffMs / 3_600_000);
  if (mins < 1) return 'just now';
  if (mins < 60) return `${mins}m ago`;
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(diffMs / 86_400_000);
  const d = new Date(playedAtMs);
  const hhmm = d.toLocaleTimeString('en-US', { hour: '2-digit', minute: '2-digit', hour12: false });
  if (days <= 1) return `yesterday, ${hhmm}`;
  return `${d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' })}, ${hhmm}`;
}

export function isTrackResolved(track: TrackSummary): boolean {
  return Boolean(track.id || track.deezerId || track.itunesId);
}

export type UpdateImportance = 'minor' | 'recommended' | 'critical';

export function classifyUpdateImportance(
  currentVersion: string,
  latestVersion: string,
  releaseNotes = '',
): UpdateImportance {
  const notes = releaseNotes.toLowerCase();
  if (
    notes.includes('[critical]')
    || notes.includes('[required]')
    || notes.includes('security fix')
    || notes.includes('breaking change')
  ) {
    return 'critical';
  }
  const parseCore = (v: string) =>
    v.trim().replace(/^v/i, '').split('-')[0].split('+')[0].split('.').map((n) => parseInt(n, 10) || 0);
  const cur = parseCore(currentVersion);
  const lat = parseCore(latestVersion);
  if ((lat[0] ?? 0) > (cur[0] ?? 0)) return 'critical';
  if ((lat[1] ?? 0) > (cur[1] ?? 0)) return 'recommended';
  return 'minor';
}

export interface SharedProfileCard {
  id: string;
  username: string;
  displayName?: string | null;
  bio: string;
  anthemTrack?: AnthemTrack | null;
  favoriteTracks: TrackSummary[];
  isSelf: boolean;
  isFriend: boolean;
  requestStatus: 'none' | 'outgoing' | 'incoming';
}

export interface AdminDashboardMetrics {
  totalUsers: number;
  newUsers7d: number;
  active24h: number;
  active7d: number;
  active30d: number;
  liveNow: number;
  totalListens: number;
  listens24h: number;
  listens7d: number;
  totalRooms: number;
  totalGroups: number;
  totalMessages: number;
  messages24h: number;
  messages7d: number;
  totalPosts: number;
  posts7d: number;
  friendshipsCount: number;
  openFeedback: number;
  openAlerts: number;
  matchReportsCount: number;
}

export interface AdminTableStorageEntry {
  name: string;
  bytes: number;
  rowCount: number;
}

export interface AdminCatalogHealth {
  tracks: number;
  artists: number;
  albums: number;
  aliases: number;
  queuePending: number;
  queueFailed: number;
  lastError?: string | null;
}

export interface AdminStorageTelemetry {
  dbSizeBytes: number;
  dbLimitBytes: number;
  mauLimit: number;
  realtimeLimit: number;
  tables: AdminTableStorageEntry[];
  catalog: AdminCatalogHealth;
}

export interface AdminDailyActivityPoint {
  day: string;
  listens: number;
  activeUsers: number;
  newUsers: number;
}

export interface AdminLiveSessionEntry {
  userId: string;
  username: string;
  displayName?: string | null;
  title: string;
  artist: string;
  sourceApp: StreamingPlatformId;
  state: number;
  updatedAt: string;
}

export interface AdminFeedbackEntry {
  id: number;
  userId?: string | null;
  username: string;
  category: string;
  rating: number | null;
  message: string;
  platform: string;
  appVersion: string;
  status: FeedbackStatus;
  githubIssueUrl?: string | null;
  createdAt: string;
}

export interface AdminMatchReportEntry {
  id: number;
  reporterUsername: string;
  rawArtist: string;
  rawTitle: string;
  note: string;
  createdAt: string;
}

export interface AdminOpsAlertEntry {
  id: number;
  kind: string;
  message: string;
  resolved: boolean;
  createdAt: string;
}

export interface AdminRecentUserEntry {
  id: string;
  username: string;
  displayName?: string | null;
  email: string;
  sharing: number;
  createdAt: string;
  lastActiveAt?: string | null;
  listenCount: number;
}

export interface AdminAppConfigState {
  minSupportedVersion: number;
  killSwitch: boolean;
  killSwitchMessage?: string | null;
}

export interface AdminDashboardData {
  metrics: AdminDashboardMetrics;
  storage: AdminStorageTelemetry;
  dailyActivity: AdminDailyActivityPoint[];
  platformSplit: PlatformStat[];
  liveSessions: AdminLiveSessionEntry[];
  feedback: AdminFeedbackEntry[];
  matchReports: AdminMatchReportEntry[];
  opsAlerts: AdminOpsAlertEntry[];
  recentUsers: AdminRecentUserEntry[];
  appConfig: AdminAppConfigState;
}
