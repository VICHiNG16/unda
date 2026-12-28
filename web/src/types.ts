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
}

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
