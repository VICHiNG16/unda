import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Eye, EyeOff, Home, Loader2, Settings, User, Users } from 'lucide-react';
import { BrandLogo, FloatingMiniPlayer } from './components/Shared';
import { ShareTrackModal } from './components/SocialShared';
import {
  APP_VERSION,
  AppReleaseInfo,
  ChatRoom,
  classifyUpdateImportance,
  FeedItem,
  FeedPost,
  FeedReactionSummary,
  FriendRequestItem,
  FriendSummary,
  ListenHistoryItem,
  normalizePlatformId,
  StreamingPlatformId,
  TrackSummary,
  UpdateImportance,
  UserProfile,
  UserProfileDetail,
  VibeEmoji,
} from './types';
import { enrichFeedItem } from './lib/feedStatus';
import { previewPlayer, PreviewState } from './lib/previewPlayer';
import {
  checkForLatestRelease,
  compareVersions,
  getProfileByUsername,
  jsonToAnthem,
  jsonToTrackList,
  listChatRooms,
  listFeedPosts,
  lookupPublicArtwork,
  openOrCreateDm,
  reloadLatestWebBuild,
  sendChatMessage,
  updateProfileCustomization,
} from './lib/socialApi';
import {
  extractFunctionError,
  INITIAL_URL_INFO,
  isSupabaseConfigured,
  mapAuthError,
  supabase,
} from './lib/supabase';
import { AdminConsoleView } from './views/AdminConsoleView';
import { AuthView } from './views/AuthView';
import { CircleView } from './views/CircleView';
import { FeedView } from './views/FeedView';
import { InviteLandingView } from './views/InviteLandingView';
import { ProfileView } from './views/ProfileView';
import { SettingsView } from './views/SettingsView';
import { SharedProfileLandingView } from './views/SharedProfileLandingView';

type TabRoute = 'feed' | 'friends' | 'profile' | 'settings';
const NAV_TABS: readonly TabRoute[] = ['feed', 'friends', 'profile', 'settings'];

function buildWebBaseUrl(): string {
  const cleanPath = window.location.pathname
    .replace(/\/index\.html$/i, '')
    .replace(/\/i\/[^?#]*$/i, '')
    .replace(/\/+$/, '');
  return `${window.location.origin}${cleanPath}`;
}

function parseInviteFromLocation(): string | null {
  const pathMatch = window.location.pathname.match(/\/i\/([^/?#]+)/i);
  if (pathMatch?.[1]) return decodeURIComponent(pathMatch[1]);
  const hashMatch = window.location.hash.match(/^#\/i\/([^/?#]+)/i);
  if (hashMatch?.[1]) return decodeURIComponent(hashMatch[1]);
  const qs = new URLSearchParams(window.location.search).get('invite');
  return qs?.trim() || null;
}

function parseSharedUsernameFromLocation(): string | null {
  const pathMatch = window.location.pathname.match(/\/u\/([^/?#]+)/i);
  if (pathMatch?.[1]) return decodeURIComponent(pathMatch[1]).replace(/^@+/, '');
  const hashMatch = window.location.hash.match(/^#\/u\/([^/?#]+)/i);
  if (hashMatch?.[1]) return decodeURIComponent(hashMatch[1]).replace(/^@+/, '');
  const qs = new URLSearchParams(window.location.search).get('u');
  return qs?.trim().replace(/^@+/, '') || null;
}

function aggregateReactions(
  rows: Array<{ target_user_id: string; raw_key_hex: string; sender_id: string; sender_username: string; emoji: string }>,
  myId: string,
): Map<string, FeedReactionSummary[]> {
  const grouped = new Map<string, Map<VibeEmoji, { count: number; reactedByMe: boolean; senders: string[] }>>();
  for (const r of rows) {
    const key = `${r.target_user_id}::${r.raw_key_hex.toLowerCase()}`;
    const emoji = r.emoji as VibeEmoji;
    if (!grouped.has(key)) grouped.set(key, new Map());
    const em = grouped.get(key)!;
    const prev = em.get(emoji) ?? { count: 0, reactedByMe: false, senders: [] };
    prev.count += 1;
    if (r.sender_id === myId) prev.reactedByMe = true;
    prev.senders.push(r.sender_username);
    em.set(emoji, prev);
  }
  const out = new Map<string, FeedReactionSummary[]>();
  grouped.forEach((em, key) => {
    out.set(
      key,
      Array.from(em.entries()).map(([emoji, v]) => ({ emoji, ...v })),
    );
  });
  return out;
}

function mapFeedRow(row: Record<string, unknown>, serverNowMs: number): FeedItem {
  return enrichFeedItem(
    {
      userId: String(row.user_id),
      username: String(row.username ?? ''),
      displayName: (row.display_name as string | null) ?? null,
      avatarUrl: (row.avatar_path as string | null) ?? null,
      track: {
        id: (row.track_id as string | null) ?? null,
        title: String(row.title ?? ''),
        artist: String(row.artist ?? ''),
        album: (row.album as string | null) ?? null,
        coverUrl: (row.cover_url as string | null) ?? null,
        durationMs: row.duration_ms ? Number(row.duration_ms) : null,
        deezerId: row.deezer_id ? Number(row.deezer_id) : null,
        itunesId: row.itunes_id ? Number(row.itunes_id) : null,
        isrc: (row.isrc as string | null) ?? null,
        itunesTrackUrl: (row.itunes_track_url as string | null) ?? null,
      },
      rawKeyHex: String(row.raw_key_hex ?? ''),
      sourceApp: normalizePlatformId(row.source_app as string),
      stateCode: Number(row.state ?? 0),
      startedAtEpochMs: row.started_at ? Date.parse(String(row.started_at)) : serverNowMs,
      expectedEndAtEpochMs: row.expected_end_at ? Date.parse(String(row.expected_end_at)) : null,
      updatedAtEpochMs: row.updated_at ? Date.parse(String(row.updated_at)) : serverNowMs,
      reactions: [],
    },
    serverNowMs,
  );
}

const LOCAL_LISTENS_KEY = 'unda_local_listens';
const GUEST_MODE_KEY = 'unda_guest_mode';

function readLocalListens(): ListenHistoryItem[] {
  try {
    const raw = localStorage.getItem(LOCAL_LISTENS_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function writeLocalListens(items: ListenHistoryItem[]) {
  try {
    localStorage.setItem(LOCAL_LISTENS_KEY, JSON.stringify(items.slice(0, 500)));
  } catch {
    // ignore storage quota errors
  }
}

function computeStreakDays(listens: ListenHistoryItem[]): number {
  if (listens.length === 0) return 0;
  const dayKeys = new Set<string>();
  for (const l of listens) {
    if (!l.playedAtEpochMs) continue;
    const d = new Date(l.playedAtEpochMs);
    dayKeys.add(`${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`);
  }
  const cursor = new Date();
  cursor.setHours(0, 0, 0, 0);
  let streak = 0;
  const todayKey = `${cursor.getFullYear()}-${cursor.getMonth()}-${cursor.getDate()}`;
  if (!dayKeys.has(todayKey)) {
    cursor.setDate(cursor.getDate() - 1);
  }
  while (dayKeys.has(`${cursor.getFullYear()}-${cursor.getMonth()}-${cursor.getDate()}`)) {
    streak += 1;
    cursor.setDate(cursor.getDate() - 1);
  }
  return streak;
}

function buildLocalProfileDetail(allListens: ListenHistoryItem[], historyDays: number): UserProfileDetail {
  const now = Date.now();
  const sinceMs = now - historyDays * 86_400_000;
  const weekSinceMs = now - 7 * 86_400_000;
  const listens = allListens
    .filter((l) => l.playedAtEpochMs >= sinceMs)
    .sort((a, b) => b.playedAtEpochMs - a.playedAtEpochMs);

  let totalListenMs = 0;
  const uniqueTrackSet = new Set<string>();
  const uniqueArtistSet = new Set<string>();
  const hourCounts = new Map<number, number>();
  const platformCounts = new Map<StreamingPlatformId, number>();
  const artistWeekCounts = new Map<string, { name: string; plays: number }>();
  const topTrackCounts = new Map<string, { track: TrackSummary; plays: number }>();

  for (const l of listens) {
    totalListenMs += Math.max(0, l.playedMs || 0);
    const aKey = l.track.artist.trim().toLowerCase();
    const tKey = `${aKey}::${l.track.title.trim().toLowerCase()}`;
    uniqueTrackSet.add(tKey);
    if (aKey) uniqueArtistSet.add(aKey);
    if (l.playedAtEpochMs) {
      const h = new Date(l.playedAtEpochMs).getHours();
      hourCounts.set(h, (hourCounts.get(h) ?? 0) + 1);
    }
    platformCounts.set(l.sourceApp, (platformCounts.get(l.sourceApp) ?? 0) + 1);
    if (l.playedAtEpochMs >= weekSinceMs && aKey) {
      const prevA = artistWeekCounts.get(aKey) ?? { name: l.track.artist, plays: 0 };
      prevA.plays += 1;
      artistWeekCounts.set(aKey, prevA);
    }
    const prevT = topTrackCounts.get(tKey) ?? { track: l.track, plays: 0 };
    prevT.plays += 1;
    if (!prevT.track.coverUrl && l.track.coverUrl) prevT.track = l.track;
    topTrackCounts.set(tKey, prevT);
  }

  let peakHour: number | null = null;
  let peakCnt = 0;
  hourCounts.forEach((c, h) => {
    if (c > peakCnt) {
      peakCnt = c;
      peakHour = h;
    }
  });

  return {
    profile: {
      id: 'local-me',
      username: 'local',
      displayName: 'Your listening',
      sharing: false,
      ghostUntilEpochMs: null,
      historyDays,
    },
    isFriend: false,
    nowPlaying: null,
    recentListens: listens,
    topArtistsThisWeek: Array.from(artistWeekCounts.values())
      .sort((a, b) => b.plays - a.plays)
      .slice(0, 8)
      .map((a) => ({ artistName: a.name, plays: a.plays })),
    stats: {
      totalListens: listens.length,
      totalListenMs,
      uniqueTracks: uniqueTrackSet.size,
      uniqueArtists: uniqueArtistSet.size,
      streakDays: computeStreakDays(listens),
      peakHourLocal: peakHour,
      platformBreakdown: Array.from(platformCounts.entries())
        .map(([sourceApp, plays]) => ({ sourceApp, plays }))
        .sort((a, b) => b.plays - a.plays),
      topTracks: Array.from(topTrackCounts.values())
        .sort((a, b) => b.plays - a.plays)
        .slice(0, 8),
    },
  };
}

export function App() {
  const [authReady, setAuthReady] = useState(false);
  const [sessionUserId, setSessionUserId] = useState<string | null>(null);
  const [guestMode, setGuestMode] = useState(() => localStorage.getItem(GUEST_MODE_KEY) === '1');
  const [localListens, setLocalListens] = useState<ListenHistoryItem[]>(() => readLocalListens());
  const [localHistoryDays, setLocalHistoryDays] = useState<number>(() => {
    const saved = Number(localStorage.getItem('unda_local_history_days'));
    return saved === 14 || saved === 30 || saved === 90 ? saved : 30;
  });
  const flushedLocalRef = useRef(false);
  const [showAuth, setShowAuth] = useState(false);
  const [recoveryMode, setRecoveryMode] = useState(() => INITIAL_URL_INFO.mode === 'recovery');
  const [recoveryPass, setRecoveryPass] = useState('');
  const [recoveryConfirm, setRecoveryConfirm] = useState('');
  const [showRecPass, setShowRecPass] = useState(false);
  const [showRecConfirm, setShowRecConfirm] = useState(false);
  const [recoveryBusy, setRecoveryBusy] = useState(false);
  const [recoveryError, setRecoveryError] = useState<string | null>(null);
  const [bridgeDismissed, setBridgeDismissed] = useState(false);
  const [androidBridgeSession, setAndroidBridgeSession] = useState<{
    accessToken: string;
    refreshToken: string;
    isRecoveryDone?: boolean;
  } | null>(null);
  const bridgeRedirectedRef = useRef(false);
  const [inviteCode, setInviteCode] = useState<string | null>(() => parseInviteFromLocation());
  const [sharedUsername, setSharedUsername] = useState<string | null>(() => parseSharedUsernameFromLocation());
  const notifBaselineInitRef = useRef(false);
  const notifRoomTsRef = useRef<Map<string, number>>(new Map());
  const notifReqIdsRef = useRef<Set<string>>(new Set());
  const [updateBanner, setUpdateBanner] = useState<{
    release: AppReleaseInfo;
    importance: UpdateImportance;
  } | null>(null);

  // Automatic quiet update check (10m soft cooldown, hydrates cache, checks on focus/visibility)
  useEffect(() => {
    const showIfUnsnoozed = (release: AppReleaseInfo) => {
      if (compareVersions(release.version, APP_VERSION) <= 0) {
        localStorage.removeItem('ut_cached_release_json');
        return;
      }
      const importance = classifyUpdateImportance(APP_VERSION, release.version, release.body);
      const snoozedVer = localStorage.getItem('ut_snoozed_update_ver') || '';
      const snoozeUntil = Number(localStorage.getItem('ut_snoozed_update_until') || '0');
      if (importance !== 'critical' && snoozedVer === release.version && Date.now() < snoozeUntil) {
        return;
      }
      setUpdateBanner({ release, importance });
    };

    try {
      const cachedRaw = localStorage.getItem('ut_cached_release_json');
      if (cachedRaw) {
        const cached = JSON.parse(cachedRaw) as AppReleaseInfo;
        if (cached?.version) showIfUnsnoozed(cached);
      }
    } catch {
      localStorage.removeItem('ut_cached_release_json');
    }

    const maybeCheck = async () => {
      const now = Date.now();
      const lastCheck = Number(localStorage.getItem('ut_last_update_check_ms') || '0');
      if (now - lastCheck < 10 * 60_000) return;
      const res = await checkForLatestRelease();
      if (res.status !== 'update_available' && res.status !== 'up_to_date') return;
      localStorage.setItem('ut_last_update_check_ms', String(Date.now()));
      if (res.status === 'update_available' && res.release) {
        localStorage.setItem('ut_cached_release_json', JSON.stringify(res.release));
        showIfUnsnoozed(res.release);
      } else {
        localStorage.removeItem('ut_cached_release_json');
      }
    };

    const timer = window.setTimeout(() => { void maybeCheck(); }, 1500);
    const onVisibility = () => { if (!document.hidden) void maybeCheck(); };
    const onFocus = () => { void maybeCheck(); };
    document.addEventListener('visibilitychange', onVisibility);
    window.addEventListener('focus', onFocus);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('visibilitychange', onVisibility);
      window.removeEventListener('focus', onFocus);
    };
  }, []);
  const [tab, setTab] = useState<TabRoute>('feed');
  const [viewingUserId, setViewingUserId] = useState<string | null>(null);
  const tabRef = useRef<TabRoute>(tab);
  const viewingUserIdRef = useRef<string | null>(viewingUserId);
  useEffect(() => { tabRef.current = tab; }, [tab]);
  useEffect(() => { viewingUserIdRef.current = viewingUserId; }, [viewingUserId]);
  const [adminConsoleOpen, setAdminConsoleOpen] = useState(false);
  const [preferredPlatform, setPreferredPlatform] = useState<StreamingPlatformId>(() => {
    const saved = localStorage.getItem('ut_preferred_platform');
    return saved ? normalizePlatformId(saved) : 'spotify';
  });

  const [currentUser, setCurrentUser] = useState<UserProfile | null>(null);
  const [feedItems, setFeedItems] = useState<FeedItem[]>([]);
  const [feedPosts, setFeedPosts] = useState<FeedPost[]>([]);
  const [feedLoading, setFeedLoading] = useState(false);
  const [feedError, setFeedError] = useState<string | null>(null);
  const [chatRooms, setChatRooms] = useState<ChatRoom[]>([]);
  const [chatRoomsLoading, setChatRoomsLoading] = useState(false);
  const [activeRoomId, setActiveRoomId] = useState<string | null>(null);
  const [shareToChatTrack, setShareToChatTrack] = useState<TrackSummary | null>(null);
  const [draftPostTrack, setDraftPostTrack] = useState<TrackSummary | null>(null);
  const [friends, setFriends] = useState<FriendSummary[]>([]);
  const [requests, setRequests] = useState<FriendRequestItem[]>([]);
  const [myDetail, setMyDetail] = useState<UserProfileDetail | null>(null);
  const [friendDetail, setFriendDetail] = useState<UserProfileDetail | null>(null);
  const [nowMs, setNowMs] = useState(Date.now());
  const [previewState, setPreviewState] = useState<PreviewState>({
    activeTrackKey: null,
    trackTitle: null,
    trackArtist: null,
    coverUrl: null,
    isLoading: false,
    isPlaying: false,
    isPaused: false,
    progress: 0,
    providerLabel: null,
    errorMessage: null,
  });
  const [toast, setToast] = useState<{ text: string; isError: boolean } | null>(null);

  const notify = useCallback((text: string, isError = false) => {
    setToast({ text, isError });
    window.setTimeout(() => setToast((cur) => (cur?.text === text ? null : cur)), 2800);
  }, []);

  useEffect(() => previewPlayer.subscribe(setPreviewState), []);

  useEffect(() => {
    const onHash = () => setInviteCode(parseInviteFromLocation());
    window.addEventListener('hashchange', onHash);
    return () => window.removeEventListener('hashchange', onHash);
  }, []);

  // 1-second ticker for live progress bars when anyone is listening
  const hasLive = feedItems.some((x) => x.displayStatus === 'LISTENING_NOW')
    || myDetail?.nowPlaying?.displayStatus === 'LISTENING_NOW'
    || friendDetail?.nowPlaying?.displayStatus === 'LISTENING_NOW';

  useEffect(() => {
    if (!hasLive) return;
    const id = window.setInterval(() => setNowMs(Date.now()), 1000);
    return () => window.clearInterval(id);
  }, [hasLive]);

  // Listen to Supabase session & password recovery / Android HTTPS bridge
  useEffect(() => {
    if (!supabase) {
      setAuthReady(true);
      return;
    }
    const maybeBounceAndroid = (sess: { access_token?: string; refresh_token?: string | null } | null, event?: string) => {
      if (
        INITIAL_URL_INFO.client === 'android'
        && sess?.access_token
        && INITIAL_URL_INFO.mode !== 'recovery'
        && event !== 'PASSWORD_RECOVERY'
      ) {
        const nextBridge = {
          accessToken: sess.access_token,
          refreshToken: sess.refresh_token ?? '',
        };
        setAndroidBridgeSession(nextBridge);
        if (!bridgeRedirectedRef.current) {
          bridgeRedirectedRef.current = true;
          const deepLink = `unda://login-callback#access_token=${encodeURIComponent(nextBridge.accessToken)}&refresh_token=${encodeURIComponent(nextBridge.refreshToken)}`;
          window.location.replace(deepLink);
        }
      }
    };
    supabase.auth.getSession().then(({ data }) => {
      setSessionUserId(data.session?.user?.id ?? null);
      maybeBounceAndroid(data.session);
      setAuthReady(true);
    });
    const { data: sub } = supabase.auth.onAuthStateChange((ev, sess) => {
      setSessionUserId(sess?.user?.id ?? null);
      if (ev === 'PASSWORD_RECOVERY') {
        setRecoveryMode(true);
        setShowAuth(false);
        return;
      }
      if (sess?.user) {
        localStorage.removeItem(GUEST_MODE_KEY);
        setGuestMode(false);
        setShowAuth(false);
        maybeBounceAndroid(sess, ev);
      }
    });
    return () => sub.subscription.unsubscribe();
  }, []);

  const refreshChatRooms = useCallback(async () => {
    if (!supabase || !sessionUserId) return;
    setChatRoomsLoading(true);
    try {
      const rooms = await listChatRooms();
      setChatRooms(rooms);
    } catch {
      // Ignore quietly if migration is not yet live
    } finally {
      setChatRoomsLoading(false);
    }
  }, [sessionUserId]);

  const loadAllLive = useCallback(async (uid: string, opts?: { silent?: boolean }) => {
    if (!supabase) return;
    if (!opts?.silent) setFeedLoading(true);
    try {
      const [{ data: prof }, { data: fRows, error: fErr }, { data: reqRows }] = await Promise.all([
        supabase
          .from('profiles')
          .select('id, username, display_name, sharing, ghost_until, history_days, bio, vibe_tag, anthem_track, favorite_tracks')
          .eq('id', uid)
          .maybeSingle(),
        supabase.rpc('get_feed'),
        supabase.rpc('get_friend_requests'),
      ]);
      if (prof) {
        const p = prof as Record<string, unknown>;
        setCurrentUser({
          id: String(p.id),
          username: String(p.username ?? ''),
          displayName: (p.display_name as string | null) ?? null,
          sharing: p.sharing === 1,
          ghostUntilEpochMs: p.ghost_until ? Date.parse(String(p.ghost_until)) : null,
          historyDays: Number(p.history_days ?? 30),
          bio: typeof p.bio === 'string' ? p.bio : '',
          vibeTag: typeof p.vibe_tag === 'string' ? p.vibe_tag : '',
          anthemTrack: jsonToAnthem(p.anthem_track),
          favoriteTracks: jsonToTrackList(p.favorite_tracks),
        });
      }
      if (fErr) {
        setFeedError(mapAuthError(fErr));
      } else {
        const list = Array.isArray(fRows) ? fRows : [];
        const sNow = list[0]?.server_now ? Date.parse(list[0].server_now) : Date.now();
        const mapped = list.map((r) => mapFeedRow(r as Record<string, unknown>, sNow));
        if (mapped.length > 0) {
          const targetIds = Array.from(new Set(mapped.map((m) => m.userId)));
          const { data: rxRows } = await supabase.rpc('get_feed_reactions', { p_target_users: targetIds });
          if (Array.isArray(rxRows) && rxRows.length > 0) {
            const rxMap = aggregateReactions(rxRows, uid);
            mapped.forEach((m) => {
              m.reactions = rxMap.get(`${m.userId}::${m.rawKeyHex.toLowerCase()}`) ?? [];
            });
          }
        }
        setFeedItems(mapped);
        setFeedError(null);
      }

      setRequests(
        Array.isArray(reqRows)
          ? reqRows.map((r) => ({
              userId: r.user_id,
              username: r.username,
              displayName: r.display_name,
              incoming: Boolean(r.incoming),
              createdAtEpochMs: r.created_at ? Date.parse(r.created_at) : 0,
            }))
          : [],
      );

      const { data: edges } = await supabase.from('friend_edges').select('friend_id').eq('user_id', uid);
      const friendIds = (edges ?? []).map((e) => e.friend_id as string);
      if (friendIds.length > 0) {
        const { data: fProfs } = await supabase.from('profiles').select('id, username, display_name').in('id', friendIds);
        setFriends(
          (fProfs ?? []).map((p) => ({
            userId: p.id,
            username: p.username,
            displayName: p.display_name,
          })),
        );
      } else {
        setFriends([]);
      }

      // Fetch social chat rooms & feed posts in parallel (non-fatal)
      Promise.all([
        listChatRooms().then((rooms) => {
          setChatRooms(rooms);
          if (
            notifBaselineInitRef.current
            && document.hidden
            && localStorage.getItem('ut_web_notifications') === '1'
            && 'Notification' in window
            && Notification.permission === 'granted'
          ) {
            rooms.forEach((r) => {
              const ts = r.lastMessageAt ? Date.parse(r.lastMessageAt) : 0;
              const prev = notifRoomTsRef.current.get(r.roomId) ?? 0;
              if (r.unreadCount > 0 && ts > prev) {
                const n = new Notification(r.title || 'New message', {
                  body: r.lastMessagePreview || 'Sent a message',
                });
                n.onclick = () => {
                  window.focus();
                  setTab('friends');
                  setActiveRoomId(r.roomId);
                  n.close();
                };
              }
            });
          }
          const nextMap = new Map(notifRoomTsRef.current);
          rooms.forEach((r) => {
            const ts = r.lastMessageAt ? Date.parse(r.lastMessageAt) : 0;
            if (ts > (nextMap.get(r.roomId) ?? 0)) nextMap.set(r.roomId, ts);
          });
          notifRoomTsRef.current = nextMap;
        }).catch(() => {}),
        listFeedPosts({ limit: 30 }).then(setFeedPosts).catch(() => {}),
      ]);

      // Notify on new incoming friend requests when tab is hidden
      const incomingReqList = (Array.isArray(reqRows) ? reqRows : []).filter((r) => Boolean(r.incoming));
      if (
        notifBaselineInitRef.current
        && document.hidden
        && localStorage.getItem('ut_web_notifications') === '1'
        && 'Notification' in window
        && Notification.permission === 'granted'
      ) {
        incomingReqList.forEach((req) => {
          const fromId = String(req.user_id ?? '');
          if (fromId && !notifReqIdsRef.current.has(fromId)) {
            const label = (req.display_name as string | null) || `@${String(req.username ?? '')}`;
            const n = new Notification('New friend request', {
              body: `${label} wants to connect with you on Unda.`,
            });
            n.onclick = () => {
              window.focus();
              setTab('friends');
              n.close();
            };
          }
        });
      }
      notifReqIdsRef.current = new Set(incomingReqList.map((r) => String(r.user_id ?? '')).filter(Boolean));
      notifBaselineInitRef.current = true;
    } finally {
      if (!opts?.silent) setFeedLoading(false);
    }
  }, []);

  const loadProfileDetail = useCallback(
    async (targetId: string, asMine: boolean, opts?: { silent?: boolean }) => {
      if (!supabase || !sessionUserId) {
        if (asMine) {
          setMyDetail(buildLocalProfileDetail(localListens, localHistoryDays));
        }
        return;
      }
      const { data, error } = await supabase.rpc('get_user_profile_detail', { p_target_id: targetId });
      if (error || !data) {
        if (!opts?.silent) {
          notify(mapAuthError(error), true);
        }
        return;
      }
      const p = data.profile;
      const listens = (data.recent_listens ?? []).map((l: Record<string, unknown>) => ({
        playedAtEpochMs: l.played_at ? Date.parse(String(l.played_at)) : 0,
        playedMs: Number(l.played_ms ?? 0),
        sourceApp: normalizePlatformId(l.source_app as string),
        track: {
          id: (l.track_id as string | null) ?? null,
          title: String(l.title ?? ''),
          artist: String(l.artist ?? ''),
          album: (l.album as string | null) ?? null,
          coverUrl: (l.cover_url as string | null) ?? null,
          durationMs: l.duration_ms ? Number(l.duration_ms) : null,
          deezerId: l.deezer_id ? Number(l.deezer_id) : null,
          itunesId: l.itunes_id ? Number(l.itunes_id) : null,
          isrc: (l.isrc as string | null) ?? null,
          itunesTrackUrl: (l.itunes_track_url as string | null) ?? null,
        },
      }));
      const hours = new Map<number, number>();
      listens.forEach((l: { playedAtEpochMs: number }) => {
        if (l.playedAtEpochMs) {
          const h = new Date(l.playedAtEpochMs).getHours();
          hours.set(h, (hours.get(h) ?? 0) + 1);
        }
      });
      let peakHour: number | null = null;
      let peakCnt = 0;
      hours.forEach((c, h) => { if (c > peakCnt) { peakCnt = c; peakHour = h; } });
      const npRow = data.now_playing as Record<string, unknown> | null;
      const detail: UserProfileDetail = {
        profile: {
          id: p.id,
          username: p.username,
          displayName: p.display_name,
          sharing: p.sharing === 1,
          ghostUntilEpochMs: p.ghost_until ? Date.parse(p.ghost_until) : null,
          historyDays: p.history_days ?? 30,
          bio: typeof p.bio === 'string' ? p.bio : '',
          vibeTag: typeof p.vibe_tag === 'string' ? p.vibe_tag : '',
          anthemTrack: jsonToAnthem(p.anthem_track),
          favoriteTracks: jsonToTrackList(p.favorite_tracks),
        },
        isFriend: Boolean(data.is_friend),
        nowPlaying: npRow
          ? mapFeedRow(npRow, npRow.server_now ? Date.parse(String(npRow.server_now)) : Date.now())
          : null,
        recentListens: listens,
        topArtistsThisWeek: (data.top_artists ?? []).map((a: Record<string, unknown>) => ({
          artistName: String(a.artist_name ?? ''),
          plays: Number(a.plays ?? 0),
        })),
        stats: {
          totalListens: Number(data.stats?.total_listens ?? listens.length),
          totalListenMs: Number(data.stats?.total_listen_ms ?? 0),
          uniqueTracks: Number(data.stats?.unique_tracks ?? 0),
          uniqueArtists: Number(data.stats?.unique_artists ?? 0),
          streakDays: Number(data.stats?.streak_days ?? 0),
          peakHourLocal: peakHour,
          platformBreakdown: (data.stats?.platform_breakdown ?? []).map((pb: Record<string, unknown>) => ({
            sourceApp: normalizePlatformId(pb.source_app as string),
            plays: Number(pb.plays ?? 0),
          })),
          topTracks: (data.stats?.top_tracks ?? []).map((t: Record<string, unknown>) => ({
            plays: Number(t.plays ?? 0),
            track: {
              id: (t.track_id as string | null) ?? null,
              title: String(t.title ?? ''),
              artist: String(t.artist ?? ''),
              album: (t.album as string | null) ?? null,
              coverUrl: (t.cover_url as string | null) ?? null,
              durationMs: t.duration_ms ? Number(t.duration_ms) : null,
              deezerId: t.deezer_id ? Number(t.deezer_id) : null,
              itunesId: t.itunes_id ? Number(t.itunes_id) : null,
              isrc: (t.isrc as string | null) ?? null,
              itunesTrackUrl: (t.itunes_track_url as string | null) ?? null,
            },
          })),
        },
      };
      if (asMine) setMyDetail(detail);
      else setFriendDetail(detail);
    },
    [sessionUserId, localListens, localHistoryDays, notify],
  );

  // Flush any real local listens saved before signing in to Supabase once
  useEffect(() => {
    if (!authReady) return;
    if (!sessionUserId) {
      flushedLocalRef.current = false;
      setCurrentUser(null);
      setFeedItems([]);
      setFeedPosts([]);
      setChatRooms([]);
      setActiveRoomId(null);
      setFriends([]);
      setRequests([]);
      setMyDetail(buildLocalProfileDetail(localListens, localHistoryDays));
      setFeedError(null);
      return;
    }

    const sb = supabase;
    const syncAndLoad = async () => {
      if (sb && !flushedLocalRef.current) {
        const pending = readLocalListens();
        if (pending.length > 0) {
          flushedLocalRef.current = true;
          const cutoff = Date.now() - 14 * 86_400_000;
          const payload = pending
            .filter((l) => l.playedAtEpochMs >= cutoff)
            .slice(0, 100)
            .map((l) => ({
              played_at: new Date(l.playedAtEpochMs).toISOString(),
              artist: l.track.artist,
              title: l.track.title,
              duration_ms: l.track.durationMs ?? null,
              played_ms: Math.max(30_000, l.playedMs || l.track.durationMs || 210_000),
              source_app: l.sourceApp,
              source_pkg: 'app.unda.web',
            }));
          if (payload.length > 0) {
            const { error } = await sb.rpc('report_listens', { p_items: payload });
            if (!error) {
              localStorage.removeItem(LOCAL_LISTENS_KEY);
              setLocalListens([]);
            } else {
              flushedLocalRef.current = false;
            }
          } else {
            localStorage.removeItem(LOCAL_LISTENS_KEY);
            setLocalListens([]);
          }
        }
      }
      await loadAllLive(sessionUserId);
      await loadProfileDetail(sessionUserId, true);
    };
    syncAndLoad();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [authReady, sessionUserId]);

  useEffect(() => {
    if (!sessionUserId) {
      setMyDetail(buildLocalProfileDetail(localListens, localHistoryDays));
    }
  }, [sessionUserId, localListens, localHistoryDays]);

  // Automatic silent refresh for feed, posts, live friends, requests, chat unread counts & open profiles
  useEffect(() => {
    if (!sessionUserId || !supabase) return;
    let tick = 0;
    const runSilent = (forceProfiles = false) => {
      if (document.hidden && !forceProfiles) return;
      loadAllLive(sessionUserId, { silent: true });
      if (forceProfiles || tabRef.current === 'profile' || tick % 2 === 0) {
        loadProfileDetail(sessionUserId, true, { silent: true });
      }
      const openFriendId = viewingUserIdRef.current;
      if (openFriendId && openFriendId !== sessionUserId) {
        loadProfileDetail(openFriendId, false, { silent: true });
      }
      tick += 1;
    };
    const id = window.setInterval(() => runSilent(false), 8_000);
    const onVisibility = () => {
      if (!document.hidden) runSilent(true);
    };
    const onFocus = () => runSilent(true);
    document.addEventListener('visibilitychange', onVisibility);
    window.addEventListener('focus', onFocus);
    return () => {
      window.clearInterval(id);
      document.removeEventListener('visibilitychange', onVisibility);
      window.removeEventListener('focus', onFocus);
    };
  }, [sessionUserId, loadAllLive, loadProfileDetail]);

  // Supabase Realtime subscription on now_playing for instant live song updates in browser
  useEffect(() => {
    const sb = supabase;
    if (!sessionUserId || !sb) return;
    let debounceTimer: number | null = null;
    let artworkRetryTimer: number | null = null;

    const triggerRefresh = (needsArtworkFollowup: boolean) => {
      if (debounceTimer !== null) window.clearTimeout(debounceTimer);
      debounceTimer = window.setTimeout(() => {
        loadAllLive(sessionUserId, { silent: true });
        loadProfileDetail(sessionUserId, true, { silent: true });
        const openFriendId = viewingUserIdRef.current;
        if (openFriendId && openFriendId !== sessionUserId) {
          loadProfileDetail(openFriendId, false, { silent: true });
        }
      }, 350);

      if (needsArtworkFollowup) {
        if (artworkRetryTimer !== null) window.clearTimeout(artworkRetryTimer);
        artworkRetryTimer = window.setTimeout(() => {
          loadAllLive(sessionUserId, { silent: true });
          loadProfileDetail(sessionUserId, true, { silent: true });
          const openFriendId = viewingUserIdRef.current;
          if (openFriendId && openFriendId !== sessionUserId) {
            loadProfileDetail(openFriendId, false, { silent: true });
          }
        }, 3_500);
      }
    };

    const channel = sb
      .channel(`now_playing_live_${sessionUserId}`)
      .on(
        'postgres_changes',
        { event: '*', schema: 'public', table: 'now_playing' },
        (payload) => {
          const row = payload.new as Record<string, unknown> | undefined;
          const stateCode = Number(row?.state ?? 0);
          const hasTrackId = Boolean(row?.track_id);
          const needsArtworkFollowup = !hasTrackId && (stateCode === 1 || stateCode === 2);
          triggerRefresh(needsArtworkFollowup);
        },
      )
      .subscribe();

    return () => {
      if (debounceTimer !== null) window.clearTimeout(debounceTimer);
      if (artworkRetryTimer !== null) window.clearTimeout(artworkRetryTimer);
      sb.removeChannel(channel);
    };
  }, [sessionUserId, loadAllLive, loadProfileDetail]);

  // Resolve shared /u/<username> link once signed in
  useEffect(() => {
    if (!authReady || !sessionUserId || !sharedUsername) return;
    const target = sharedUsername;
    getProfileByUsername(target)
      .then((card) => {
        clearSharedUsername();
        openProfile(card.id);
      })
      .catch(() => {
        clearSharedUsername();
        notify(`Could not find @${target}.`, true);
      });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [authReady, sessionUserId, sharedUsername]);

  const handleToggleVibe = useCallback(
    async (item: FeedItem, emoji: VibeEmoji) => {
      // Optimistic local update
      setFeedItems((prev) =>
        prev.map((row) => {
          if (row.userId !== item.userId || row.rawKeyHex !== item.rawKeyHex) return row;
          const existing = row.reactions.find((r) => r.emoji === emoji);
          let next: FeedReactionSummary[];
          if (existing?.reactedByMe) {
            next = row.reactions
              .map((r) => (r.emoji === emoji ? { ...r, count: r.count - 1, reactedByMe: false, senders: r.senders.filter((s) => s !== (currentUser?.username ?? 'you')) } : r))
              .filter((r) => r.count > 0);
          } else {
            const withoutMine = row.reactions
              .map((r) => (r.reactedByMe ? { ...r, count: r.count - 1, reactedByMe: false, senders: r.senders.filter((s) => s !== (currentUser?.username ?? 'you')) } : r))
              .filter((r) => r.count > 0);
            const target = withoutMine.find((r) => r.emoji === emoji);
            if (target) {
              next = withoutMine.map((r) =>
                r.emoji === emoji
                  ? { ...r, count: r.count + 1, reactedByMe: true, senders: [...r.senders, currentUser?.username ?? 'you'] }
                  : r,
              );
            } else {
              next = [...withoutMine, { emoji, count: 1, reactedByMe: true, senders: [currentUser?.username ?? 'you'] }];
            }
          }
          return { ...row, reactions: next };
        }),
      );

      if (supabase && sessionUserId) {
        const { error } = await supabase.rpc('toggle_feed_reaction', {
          p_target_user: item.userId,
          p_raw_key_hex: item.rawKeyHex,
          p_emoji: emoji,
        });
        if (error) {
          notify(mapAuthError(error), true);
          loadAllLive(sessionUserId);
        }
      }
    },
    [sessionUserId, currentUser?.username, notify, loadAllLive],
  );

  const handleSearchUsers = useCallback(
    async (query: string): Promise<FriendSummary[]> => {
      const q = query.trim().toLowerCase();
      if (!supabase || !sessionUserId) return [];
      const safe = q.replace(/[%_,()]/g, '');
      if (safe.length < 2) return [];
      const { data, error } = await supabase
        .from('profiles')
        .select('id, username, display_name')
        .or(`username.ilike.%${safe}%,display_name.ilike.%${safe}%`)
        .neq('id', sessionUserId)
        .limit(20);
      if (error) return [];
      return (data ?? []).map((p) => ({
        userId: p.id,
        username: p.username,
        displayName: p.display_name,
      }));
    },
    [sessionUserId],
  );

  const incomingCount = requests.filter((r) => r.incoming).length;
  const totalUnreadChat = useMemo(
    () => chatRooms.reduce((sum, r) => sum + r.unreadCount, 0),
    [chatRooms],
  );
  const groupRooms = useMemo(
    () => chatRooms.filter((r) => r.kind === 'group'),
    [chatRooms],
  );
  const myArchiveTracks = useMemo(
    () => (myDetail?.recentListens ?? []).map((l) => l.track),
    [myDetail],
  );
  const myFavoriteTracks = useMemo(
    () => myDetail?.profile.favoriteTracks ?? currentUser?.favoriteTracks ?? [],
    [myDetail, currentUser],
  );

  const handleMessageFriend = useCallback(
    async (friendId: string) => {
      if (!supabase || !sessionUserId) {
        setShowAuth(true);
        return;
      }
      try {
        const roomId = await openOrCreateDm(friendId);
        await refreshChatRooms();
        setViewingUserId(null);
        setFriendDetail(null);
        setActiveRoomId(roomId);
        setTab('friends');
      } catch (err) {
        notify(mapAuthError(err), true);
      }
    },
    [sessionUserId, refreshChatRooms, notify],
  );

  const handlePostToFeedShortcut = useCallback((track: TrackSummary) => {
    setDraftPostTrack(track);
    setViewingUserId(null);
    setFriendDetail(null);
    setTab('feed');
  }, []);

  function openProfile(uid: string) {
    if (uid === sessionUserId || uid === 'local-me') {
      setViewingUserId(null);
      setTab('profile');
      if (sessionUserId) loadProfileDetail(sessionUserId, true);
      return;
    }
    setViewingUserId(uid);
    loadProfileDetail(uid, false);
  }

  function clearInvite() {
    setInviteCode(null);
    if (window.location.hash.startsWith('#/i/')) window.location.hash = '';
    if (window.location.search.includes('invite=')) {
      window.history.replaceState({}, '', window.location.pathname);
    }
  }

  function clearSharedUsername() {
    setSharedUsername(null);
    if (window.location.hash.startsWith('#/u/')) window.location.hash = '';
    if (window.location.search.includes('u=')) {
      window.history.replaceState({}, '', window.location.pathname);
    }
  }

  if (!authReady) {
    return <div className="app-shell" />;
  }

  if (sharedUsername && !sessionUserId && !showAuth) {
    return (
      <div className="app-shell">
        <SharedProfileLandingView
          username={sharedUsername}
          preferredPlatform={preferredPlatform}
          previewState={previewState}
          onTogglePreview={(key, track) => previewPlayer.toggle(key, track)}
          onSignInToAdd={(u) => {
            setSharedUsername(u);
            setShowAuth(true);
          }}
          onDismiss={clearSharedUsername}
        />
      </div>
    );
  }

  if (inviteCode) {
    return (
      <div className="app-shell">
        <InviteLandingView
          code={inviteCode}
          isAuthenticated={Boolean(sessionUserId)}
          onDismiss={clearInvite}
          onGoToAuth={() => { clearInvite(); setShowAuth(true); }}
          onAccepted={() => {
            clearInvite();
            setTab('friends');
            if (sessionUserId) loadAllLive(sessionUserId);
          }}
        />
      </div>
    );
  }

  function cleanUrlParams() {
    const cleanPath = window.location.pathname.replace(/\/index\.html$/i, '');
    window.history.replaceState({}, '', cleanPath || '/');
  }

  async function handleSaveRecoveredPassword(e: React.FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    if (recoveryPass.length < 6) {
      setRecoveryError('Password must be at least 6 characters.');
      return;
    }
    if (recoveryPass !== recoveryConfirm) {
      setRecoveryError('Passwords do not match.');
      return;
    }
    setRecoveryBusy(true);
    setRecoveryError(null);
    try {
      const { error } = await supabase.auth.updateUser({ password: recoveryPass });
      if (error) throw error;
      cleanUrlParams();
      if (INITIAL_URL_INFO.client === 'android') {
        const { data } = await supabase.auth.getSession();
        const at = data.session?.access_token ?? '';
        const rt = data.session?.refresh_token ?? '';
        setAndroidBridgeSession({ accessToken: at, refreshToken: rt, isRecoveryDone: true });
        setRecoveryMode(false);
        if (at) {
          bridgeRedirectedRef.current = true;
          const deepLink = `unda://login-callback#access_token=${encodeURIComponent(at)}&refresh_token=${encodeURIComponent(rt)}&type=recovery_done`;
          window.location.replace(deepLink);
        }
      } else {
        setRecoveryMode(false);
        setRecoveryPass('');
        setRecoveryConfirm('');
        notify('Password updated.');
      }
    } catch (err) {
      setRecoveryError(mapAuthError(err));
    } finally {
      setRecoveryBusy(false);
    }
  }

  if (recoveryMode) {
    return (
      <div className="app-shell">
        <div className="content auth-content view-transition">
          <div className="card" style={{ padding: 24, gap: 16 }}>
            <div className="row" style={{ gap: 10 }}>
              <BrandLogo size={36} />
              <div className="col" style={{ gap: 2 }}>
                <span className="brand-wordmark" style={{ fontSize: 19 }}>Unda</span>
                <span className="mono-label tertiary">PASSWORD RECOVERY</span>
              </div>
            </div>
            <h2 className="display-title" style={{ fontSize: 22 }}>Set a new password</h2>
            <form onSubmit={handleSaveRecoveredPassword} className="col" style={{ gap: 12 }}>
              <div>
                <label className="label-txt" htmlFor="rec-pass">New password</label>
                <div className="input-wrap">
                  <input
                    id="rec-pass"
                    className="input with-right"
                    type={showRecPass ? 'text' : 'password'}
                    required
                    minLength={6}
                    autoComplete="new-password"
                    placeholder="At least 6 characters"
                    value={recoveryPass}
                    onChange={(e) => setRecoveryPass(e.target.value)}
                  />
                  <button
                    type="button"
                    className="icon-btn input-icon-right"
                    onClick={() => setShowRecPass((v) => !v)}
                    aria-label={showRecPass ? 'Hide password' : 'Show password'}
                  >
                    {showRecPass ? <EyeOff size={16} /> : <Eye size={16} />}
                  </button>
                </div>
              </div>
              <div>
                <label className="label-txt" htmlFor="rec-confirm">Confirm password</label>
                <div className="input-wrap">
                  <input
                    id="rec-confirm"
                    className="input with-right"
                    type={showRecConfirm ? 'text' : 'password'}
                    required
                    minLength={6}
                    autoComplete="new-password"
                    placeholder="Repeat new password"
                    value={recoveryConfirm}
                    onChange={(e) => setRecoveryConfirm(e.target.value)}
                  />
                  <button
                    type="button"
                    className="icon-btn input-icon-right"
                    onClick={() => setShowRecConfirm((v) => !v)}
                    aria-label={showRecConfirm ? 'Hide password' : 'Show password'}
                  >
                    {showRecConfirm ? <EyeOff size={16} /> : <Eye size={16} />}
                  </button>
                </div>
              </div>
              {recoveryError && (
                <div className="card card-error" style={{ padding: 10, borderRadius: 'var(--radius-control)' }}>
                  <span className="small" style={{ color: 'var(--error)' }}>{recoveryError}</span>
                </div>
              )}
              <button
                type="submit"
                className="btn btn-primary btn-full"
                disabled={recoveryBusy || recoveryPass.length < 6 || !recoveryConfirm}
              >
                {recoveryBusy && <Loader2 size={15} className="spin" />}
                Save new password
              </button>
            </form>
            <button
              type="button"
              className="btn btn-ghost btn-full small"
              onClick={() => {
                cleanUrlParams();
                setRecoveryMode(false);
                setShowAuth(true);
              }}
            >
              Back to sign in
            </button>
          </div>
        </div>
      </div>
    );
  }

  const bridgeTokens = androidBridgeSession
    ?? (INITIAL_URL_INFO.accessToken
      ? { accessToken: INITIAL_URL_INFO.accessToken, refreshToken: INITIAL_URL_INFO.refreshToken ?? '' }
      : null);

  if (
    !bridgeDismissed
    && INITIAL_URL_INFO.client === 'android'
    && !recoveryMode
    && (bridgeTokens || INITIAL_URL_INFO.errorDescription)
  ) {
    const deepLink = bridgeTokens
      ? `unda://login-callback#access_token=${encodeURIComponent(bridgeTokens.accessToken)}&refresh_token=${encodeURIComponent(bridgeTokens.refreshToken)}${androidBridgeSession?.isRecoveryDone ? '&type=recovery_done' : ''}`
      : 'unda://login-callback';
    return (
      <div className="app-shell">
        <div className="content auth-content view-transition">
          <div className="card" style={{ padding: 24, gap: 16, textAlign: 'center', alignItems: 'center' }}>
            <BrandLogo size={46} />
            <span className="badge accent">
              {androidBridgeSession?.isRecoveryDone ? 'PASSWORD UPDATED' : 'ANDROID BRIDGE'}
            </span>
            <h2 className="display-title" style={{ fontSize: 22 }}>
              {INITIAL_URL_INFO.errorDescription && !bridgeTokens
                ? 'Could not complete sign-in'
                : 'Signed in to Unda'}
            </h2>
            <p className="small muted" style={{ margin: 0, lineHeight: 1.55 }}>
              {INITIAL_URL_INFO.errorDescription && !bridgeTokens
                ? mapAuthError(INITIAL_URL_INFO.errorDescription)
                : 'Tap below if the Android app did not open automatically.'}
            </p>
            {bridgeTokens && (
              <a href={deepLink} className="btn btn-primary btn-full">
                Open Unda on Android
              </a>
            )}
            <button
              type="button"
              className="btn btn-ghost btn-full small"
              onClick={() => {
                cleanUrlParams();
                setBridgeDismissed(true);
                setAndroidBridgeSession(null);
              }}
            >
              Continue in Web browser
            </button>
          </div>
        </div>
      </div>
    );
  }

  const showOnboarding = showAuth || (!sessionUserId && !guestMode);
  if (showOnboarding) {
    return (
      <div className="app-shell">
        <AuthView
          onContinueWithoutAccount={() => {
            localStorage.setItem(GUEST_MODE_KEY, '1');
            setGuestMode(true);
            setShowAuth(false);
            setTab('profile');
          }}
          onAuthenticated={() => {
            localStorage.removeItem(GUEST_MODE_KEY);
            setGuestMode(false);
            setShowAuth(false);
            setTab('feed');
          }}
        />
      </div>
    );
  }

  return (
    <div className={`app-shell${adminConsoleOpen ? ' app-shell-wide' : ''}`}>
      {toast && (
        <div className={`toast ${toast.isError ? 'error' : ''}`} role="status">
          {toast.text}
        </div>
      )}

      <div
        key={adminConsoleOpen ? 'admin-console' : viewingUserId ? `friend-${viewingUserId}` : tab === 'friends' && activeRoomId ? `chat-${activeRoomId}` : tab}
        className="view-transition"
      >
      {adminConsoleOpen ? (
        <AdminConsoleView
          onBack={() => setAdminConsoleOpen(false)}
          onOpenProfile={(uid) => {
            setAdminConsoleOpen(false);
            openProfile(uid);
          }}
          onPreviewUpdateBanner={(importance) => {
            setUpdateBanner({
              importance,
              release: {
                tagName: 'v0.9.9-preview',
                version: '0.9.9-preview',
                name: 'Preview Update',
                body: `Previewing how the ${importance} update banner looks in Unda.`,
                htmlUrl: 'https://github.com/VICHiNG16/unda/releases/latest',
              },
            });
          }}
          onNotify={notify}
        />
      ) : viewingUserId && friendDetail ? (
        <ProfileView
          detail={friendDetail}
          viewerDetail={myDetail}
          isOwnProfile={false}
          isSignedIn={Boolean(sessionUserId)}
          nowMs={nowMs}
          preferredPlatform={preferredPlatform}
          previewState={previewState}
          currentUser={currentUser}
          onBack={() => { setViewingUserId(null); setFriendDetail(null); }}
          onTogglePreview={(key, track) => previewPlayer.toggle(key, track)}
          onMessageFriend={() => handleMessageFriend(viewingUserId)}
          onAddFriend={async (uname) => {
            if (!supabase || !sessionUserId) return;
            const { error } = await supabase.rpc('send_friend_request', { p_username: uname });
            if (error) {
              notify(mapAuthError(error), true);
              throw error;
            }
            notify(`Friend request sent to @${uname}.`);
          }}
          onSendToChat={(track) => setShareToChatTrack(track)}
          onPostToFeed={handlePostToFeedShortcut}
          onRemoveFriend={async () => {
            if (supabase && sessionUserId) {
              const { error } = await supabase.rpc('remove_friend', { p_friend_id: viewingUserId });
              if (error) { notify(mapAuthError(error), true); return; }
              loadAllLive(sessionUserId);
            }
            setFriends((prev) => prev.filter((f) => f.userId !== viewingUserId));
            setViewingUserId(null);
            setFriendDetail(null);
            notify('Friend removed.');
          }}
          onBlockUser={async () => {
            if (supabase && sessionUserId) {
              const { error } = await supabase.rpc('block_user', { p_target_id: viewingUserId });
              if (error) { notify(mapAuthError(error), true); return; }
              loadAllLive(sessionUserId);
            }
            setFriends((prev) => prev.filter((f) => f.userId !== viewingUserId));
            setViewingUserId(null);
            setFriendDetail(null);
            notify('User blocked.');
          }}
          onNotify={notify}
        />
      ) : tab === 'feed' ? (
        <FeedView
          items={feedItems}
          posts={feedPosts}
          groups={groupRooms}
          archiveTracks={myArchiveTracks}
          favoriteTracks={myFavoriteTracks}
          nowPlayingTrack={myDetail?.nowPlaying?.track ?? null}
          draftPostTrack={draftPostTrack}
          isSignedIn={Boolean(sessionUserId)}
          isLoading={feedLoading}
          error={feedError}
          nowMs={nowMs}
          preferredPlatform={preferredPlatform}
          previewState={previewState}
          currentUser={currentUser}
          onRefresh={() => {
            if (sessionUserId) loadAllLive(sessionUserId);
          }}
          onTogglePreview={(key, track) => previewPlayer.toggle(key, track)}
          onOpenProfile={openProfile}
          onOpenFriends={() => setTab('friends')}
          onOpenAuth={() => setShowAuth(true)}
          onToggleVibe={handleToggleVibe}
          onSendToChat={(track) => setShareToChatTrack(track)}
          onRequestPostTrack={(track) => setDraftPostTrack(track)}
          onPostCreated={(post) => setFeedPosts((prev) => [post, ...prev])}
          onPostUpdated={(post) => setFeedPosts((prev) => prev.map((p) => (p.id === post.id ? post : p)))}
          onPostDeleted={(postId) => setFeedPosts((prev) => prev.filter((p) => p.id !== postId))}
          onStopIncognito={async () => {
            setCurrentUser((u) => (u ? { ...u, ghostUntilEpochMs: null } : u));
            if (supabase && sessionUserId) {
              await supabase.from('profiles').update({ ghost_until: null }).eq('id', sessionUserId);
            }
            notify('Incognito stopped.');
          }}
          onReportWrongMatch={async (item, note) => {
            if (!supabase) return;
            const { error } = await supabase.rpc('report_wrong_match', {
              p_raw_key_hex: item.rawKeyHex,
              p_raw_artist: item.track.artist,
              p_raw_title: item.track.title,
              p_reported_track_id: item.track.id,
              p_note: note,
            });
            if (error) notify(mapAuthError(error), true);
            else notify('Thanks! Your report was submitted.');
          }}
          onNotify={notify}
        />
      ) : tab === 'friends' ? (
        <CircleView
          isSignedIn={Boolean(sessionUserId)}
          currentUserId={sessionUserId}
          rooms={chatRooms}
          roomsLoading={chatRoomsLoading}
          initialLoading={feedLoading}
          activeRoomId={activeRoomId}
          friends={friends}
          requests={requests}
          feedItems={feedItems}
          archiveTracks={myArchiveTracks}
          favoriteTracks={myFavoriteTracks}
          nowPlayingTrack={myDetail?.nowPlaying?.track ?? null}
          preferredPlatform={preferredPlatform}
          previewState={previewState}
          nowMs={nowMs}
          onSelectRoom={setActiveRoomId}
          onRefreshAll={async () => {
            if (sessionUserId) await loadAllLive(sessionUserId, { silent: true });
          }}
          onSearchUsers={handleSearchUsers}
          onSendRequest={async (username) => {
            if (!supabase || !sessionUserId) return;
            const { error } = await supabase.rpc('send_friend_request', { p_username: username });
            if (error) notify(mapAuthError(error), true);
            else {
              notify(`Request sent to @${username}`);
              loadAllLive(sessionUserId, { silent: true });
            }
          }}
          onRespondRequest={async (userId, accept) => {
            if (!supabase || !sessionUserId) return;
            const { error } = await supabase.rpc('respond_friend_request', { p_other_user: userId, p_accept: accept });
            if (error) notify(mapAuthError(error), true);
            else {
              notify(accept ? 'Request accepted.' : 'Request updated.');
              loadAllLive(sessionUserId, { silent: true });
            }
          }}
          onCreateInviteLink={async () => {
            if (!supabase) throw new Error('Server not configured.');
            const { data, error } = await supabase.rpc('create_invite_link');
            if (error || !data) throw new Error(mapAuthError(error));
            return `${buildWebBaseUrl()}/i/${data}`;
          }}
          onRedeemInviteCode={async (code) => {
            if (!supabase || !sessionUserId) return;
            const { error } = await supabase.rpc('redeem_invite_link', { p_code: code });
            if (error) notify(mapAuthError(error), true);
            else {
              notify('Invite accepted.');
              loadAllLive(sessionUserId, { silent: true });
            }
          }}
          onMessageFriend={handleMessageFriend}
          onTogglePreview={(key, track) => previewPlayer.toggle(key, track)}
          onOpenProfile={openProfile}
          onOpenAuth={() => setShowAuth(true)}
          onNotify={notify}
        />
      ) : tab === 'profile' ? (
        myDetail ? (
          <ProfileView
            detail={myDetail}
            viewerDetail={myDetail}
            isOwnProfile
            isSignedIn={Boolean(sessionUserId)}
            nowMs={nowMs}
            preferredPlatform={preferredPlatform}
            previewState={previewState}
            currentUser={currentUser}
            onOpenAuth={() => setShowAuth(true)}
            onReactivateVisibility={async () => {
              if (supabase && sessionUserId) {
                await supabase.from('profiles').update({ sharing: 1, ghost_until: null }).eq('id', sessionUserId);
              }
              setCurrentUser((u) => (u ? { ...u, sharing: true, ghostUntilEpochMs: null } : u));
              notify('Visibility restored.');
            }}
            onTogglePreview={(key, track) => previewPlayer.toggle(key, track)}
            onSendToChat={(track) => setShareToChatTrack(track)}
            onPostToFeed={handlePostToFeedShortcut}
            onSaveCustomization={async (params) => {
              if (!sessionUserId) return;
              await updateProfileCustomization(params);
              setCurrentUser((u) =>
                u
                  ? {
                      ...u,
                      displayName: params.displayName ?? u.displayName,
                      bio: params.bio,
                      vibeTag: params.vibeTag,
                      anthemTrack: params.anthemTrack,
                      favoriteTracks: params.favoriteTracks,
                    }
                  : u,
              );
              await loadProfileDetail(sessionUserId, true);
              notify('Profile customized.');
            }}
            onRefresh={() => {
              if (sessionUserId) loadProfileDetail(sessionUserId, true);
              else setMyDetail(buildLocalProfileDetail(localListens, localHistoryDays));
            }}
            onPublishManual={async (title, artist) => {
              if (!supabase || !sessionUserId) {
                const enriched = await lookupPublicArtwork(artist, title);
                const durationMs = enriched.durationMs ?? 210_000;
                const entry: ListenHistoryItem = {
                  playedAtEpochMs: Date.now(),
                  sourceApp: 'other',
                  playedMs: Math.max(30_000, durationMs),
                  track: {
                    id: null,
                    title,
                    artist,
                    album: enriched.album ?? null,
                    coverUrl: enriched.coverUrl ?? null,
                    durationMs,
                    itunesId: enriched.itunesId ?? null,
                    itunesTrackUrl: enriched.itunesTrackUrl ?? null,
                  },
                };
                setLocalListens((prev) => {
                  const next = [entry, ...prev];
                  writeLocalListens(next);
                  return next;
                });
                notify('Track saved to your local archive.');
                return;
              }
              const deviceId = localStorage.getItem('ut_web_device_id') ?? crypto.randomUUID();
              localStorage.setItem('ut_web_device_id', deviceId);
              const nextSeq = Number(localStorage.getItem('ut_web_device_seq') ?? '0') + 1;
              localStorage.setItem('ut_web_device_seq', String(nextSeq));
              const { error } = await supabase.rpc('publish_now_playing', {
                p_title: title,
                p_artist: artist,
                p_duration_ms: 210000,
                p_position_ms: 0,
                p_speed: 1.0,
                p_state: 1,
                p_source_app: 'other',
                p_source_pkg: 'app.unda.web',
                p_device_id: deviceId,
                p_device_seq: nextSeq,
              });
              if (error) notify(mapAuthError(error), true);
              else {
                notify('Track published live.');
                await loadProfileDetail(sessionUserId, true);
              }
            }}
            onNotify={notify}
          />
        ) : (
          <main className="content"><div className="small muted">Loading profile...</div></main>
        )
      ) : (
        <SettingsView
          currentUser={currentUser}
          isBackendConfigured={isSupabaseConfigured}
          preferredPlatform={preferredPlatform}
          onPreferredPlatformChange={(p) => {
            setPreferredPlatform(p);
            localStorage.setItem('ut_preferred_platform', p);
          }}
          onUpdateProfile={async (username, displayName) => {
            if (!supabase || !sessionUserId) return;
            const { data, error } = await supabase.rpc('ensure_profile', {
              p_username: username,
              p_display_name: displayName,
            });
            if (error) throw new Error(mapAuthError(error));
            setCurrentUser({
              id: data.id,
              username: data.username,
              displayName: data.display_name,
              sharing: data.sharing === 1,
              ghostUntilEpochMs: currentUser?.ghostUntilEpochMs ?? null,
              historyDays: data.history_days ?? 30,
            });
            loadProfileDetail(sessionUserId, true);
          }}
          onUpdatePrivacy={async (patch) => {
            if (!sessionUserId) {
              if (patch.historyDays !== undefined) {
                setLocalHistoryDays(patch.historyDays);
                localStorage.setItem('unda_local_history_days', String(patch.historyDays));
                notify('Setting saved.');
              }
              return;
            }
            const nextGhost = 'ghostUntilEpochMs' in patch ? patch.ghostUntilEpochMs : currentUser?.ghostUntilEpochMs;
            const nextSharing = patch.sharing ?? currentUser?.sharing ?? true;
            const nextDays = patch.historyDays ?? currentUser?.historyDays ?? 30;
            setCurrentUser((u) => (u ? { ...u, sharing: nextSharing, ghostUntilEpochMs: nextGhost ?? null, historyDays: nextDays } : u));
            if (supabase) {
              const dbPatch: Record<string, unknown> = {};
              if (patch.sharing !== undefined) dbPatch.sharing = patch.sharing ? 1 : 0;
              if ('ghostUntilEpochMs' in patch) dbPatch.ghost_until = patch.ghostUntilEpochMs ? new Date(patch.ghostUntilEpochMs).toISOString() : null;
              if (patch.historyDays !== undefined) dbPatch.history_days = patch.historyDays;
              await supabase.from('profiles').update(dbPatch).eq('id', sessionUserId);
            }
            notify('Setting saved.');
          }}
          onExportData={async () => {
            if (!supabase || !sessionUserId) {
              return JSON.stringify({ mode: 'local', listens: localListens }, null, 2);
            }
            const { data, error } = await supabase.rpc('export_my_data');
            if (error) throw new Error(mapAuthError(error));
            return JSON.stringify(data, null, 2);
          }}
          onSignOut={async () => {
            await supabase?.auth.signOut();
            setSessionUserId(null);
            setCurrentUser(null);
            setShowAuth(true);
            notify('Signed out.');
          }}
          onDeleteAccount={async () => {
            if (!supabase) return;
            const { error } = await supabase.functions.invoke('delete-account');
            if (error) {
              const { message: fnMsg } = await extractFunctionError(error);
              notify(mapAuthError(fnMsg || error), true);
              return;
            }
            // Clear local session without calling global logout (user row is already gone)
            setSessionUserId(null);
            setCurrentUser(null);
            setMyDetail(null);
            setFriendDetail(null);
            setFeedItems([]);
            setFriends([]);
            setRequests([]);
            setShowAuth(true);
            await supabase.auth.signOut({ scope: 'local' }).catch(() => {});
            notify('Account permanently deleted.');
          }}
          onOpenAuth={() => setShowAuth(true)}
          onOpenAdminConsole={() => setAdminConsoleOpen(true)}
          onNotify={notify}
        />
      )}
      </div>

      {shareToChatTrack && (
        <ShareTrackModal
          track={shareToChatTrack}
          rooms={chatRooms}
          friends={friends}
          onSendToRoom={async (roomId, body, track) => {
            try {
              await sendChatMessage({ roomId, body, track });
              await refreshChatRooms();
              setViewingUserId(null);
              setFriendDetail(null);
              setActiveRoomId(roomId);
              setTab('friends');
              notify('Track sent.');
            } catch (err) {
              notify(String((err as Error)?.message ?? err), true);
            }
          }}
          onSendToFriend={async (friendId, body, track) => {
            try {
              const roomId = await openOrCreateDm(friendId);
              await sendChatMessage({ roomId, body, track });
              await refreshChatRooms();
              setViewingUserId(null);
              setFriendDetail(null);
              setActiveRoomId(roomId);
              setTab('friends');
              notify('Track sent.');
            } catch (err) {
              notify(String((err as Error)?.message ?? err), true);
            }
          }}
          onClose={() => setShareToChatTrack(null)}
        />
      )}

      <FloatingMiniPlayer
        state={previewState}
        onPauseOrResume={() => previewPlayer.pauseOrResume()}
        onStop={() => previewPlayer.stop()}
      />

      {updateBanner && (
        <div
          style={{
            position: 'fixed',
            left: '50%',
            transform: 'translateX(-50%)',
            bottom: 84,
            zIndex: 45,
            width: 'min(440px, calc(100vw - 24px))',
            background: 'var(--surface-high, #22252A)',
            border: '1px solid rgba(255,255,255,0.08)',
            borderRadius: 14,
            padding: '9px 12px',
            boxShadow: '0 10px 28px rgba(0,0,0,0.45)',
            display: 'flex',
            alignItems: 'center',
            gap: 10,
          }}
          role="status"
        >
          <div className="col flex-1" style={{ gap: 1, minWidth: 0 }}>
            <span className="small semibold truncate">v{updateBanner.release.version} available</span>
            <span
              className="mono-meta"
              style={{
                fontSize: 9,
                color: updateBanner.importance === 'minor' ? 'var(--text-tertiary)' : 'var(--primary)',
              }}
            >
              {updateBanner.importance === 'critical'
                ? 'IMPORTANT UPDATE'
                : updateBanner.importance === 'recommended'
                ? 'RECOMMENDED UPDATE'
                : 'MINOR UPDATE'}
            </span>
          </div>
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={() => {
              const { release, importance } = updateBanner;
              if (importance !== 'critical') {
                const days = importance === 'recommended' ? 3 : 7;
                localStorage.setItem('ut_snoozed_update_ver', release.version);
                localStorage.setItem('ut_snoozed_update_until', String(Date.now() + days * 86_400_000));
              }
              setUpdateBanner(null);
            }}
          >
            Later
          </button>
          <button
            type="button"
            className="btn btn-primary btn-sm"
            onClick={() => {
              setUpdateBanner(null);
              reloadLatestWebBuild();
            }}
          >
            Update
          </button>
        </div>
      )}

      {!adminConsoleOpen && (
      <div className="nav-dock-wrap">
        <nav className="bottom-nav" aria-label="Main navigation">
          <span
            className="nav-pill-bg"
            aria-hidden="true"
            style={{
              transform: `translateX(${NAV_TABS.indexOf(tab) * 100}%)`,
            }}
          />
          <button
            type="button"
            className={`nav-item ${!viewingUserId && tab === 'feed' ? 'active' : ''}`}
            onClick={() => { setViewingUserId(null); setFriendDetail(null); setTab('feed'); }}
          >
            <Home size={18} strokeWidth={!viewingUserId && tab === 'feed' ? 2.1 : 1.7} />
            Feed
          </button>
          <button
            type="button"
            className={`nav-item ${!viewingUserId && tab === 'friends' ? 'active' : ''}`}
            onClick={() => {
              setViewingUserId(null);
              setFriendDetail(null);
              setActiveRoomId(null);
              setTab('friends');
              if (sessionUserId) loadAllLive(sessionUserId, { silent: true });
            }}
          >
            <Users size={18} strokeWidth={!viewingUserId && tab === 'friends' ? 2.1 : 1.7} />
            Friends
            {(incomingCount + totalUnreadChat) > 0 && (
              <span className="nav-badge">
                {(incomingCount + totalUnreadChat) > 99 ? '99+' : (incomingCount + totalUnreadChat)}
              </span>
            )}
          </button>
          <button
            type="button"
            className={`nav-item ${!viewingUserId && tab === 'profile' ? 'active' : ''}`}
            onClick={() => {
              setViewingUserId(null);
              setFriendDetail(null);
              setTab('profile');
              if (sessionUserId) loadProfileDetail(sessionUserId, true);
            }}
          >
            <User size={18} strokeWidth={!viewingUserId && tab === 'profile' ? 2.1 : 1.7} />
            Profile
          </button>
          <button
            type="button"
            className={`nav-item ${!viewingUserId && tab === 'settings' ? 'active' : ''}`}
            onClick={() => { setViewingUserId(null); setFriendDetail(null); setTab('settings'); }}
          >
            <Settings size={18} strokeWidth={!viewingUserId && tab === 'settings' ? 2.1 : 1.7} />
            Settings
          </button>
        </nav>
      </div>
      )}
    </div>
  );
}
export default App;
