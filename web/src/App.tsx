import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Eye, EyeOff, Home, Loader2, Settings, User, Users } from 'lucide-react';
import { BrandLogo, FloatingMiniPlayer } from './components/Shared';
import {
  buildDemoFeed,
  buildDemoProfileDetail,
  DEMO_FRIENDS,
  DEMO_ME,
  DEMO_REQUESTS,
} from './lib/demoData';
import { enrichFeedItem } from './lib/feedStatus';
import { previewPlayer, PreviewState } from './lib/previewPlayer';
import { INITIAL_URL_INFO, isSupabaseConfigured, mapAuthError, supabase } from './lib/supabase';
import {
  FeedItem,
  FeedReactionSummary,
  FriendRequestItem,
  FriendSummary,
  normalizePlatformId,
  StreamingPlatformId,
  UserProfile,
  UserProfileDetail,
  VibeEmoji,
} from './types';
import { AuthView } from './views/AuthView';
import { FeedView } from './views/FeedView';
import { FriendsView } from './views/FriendsView';
import { InviteLandingView } from './views/InviteLandingView';
import { ProfileView } from './views/ProfileView';
import { SettingsView } from './views/SettingsView';

type TabRoute = 'feed' | 'friends' | 'profile' | 'settings';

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

export function App() {
  const [authReady, setAuthReady] = useState(false);
  const [sessionUserId, setSessionUserId] = useState<string | null>(null);
  const [isDemo, setIsDemo] = useState(false);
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
  const [tab, setTab] = useState<TabRoute>('feed');
  const [viewingUserId, setViewingUserId] = useState<string | null>(null);
  const [preferredPlatform, setPreferredPlatform] = useState<StreamingPlatformId>(() => {
    const saved = localStorage.getItem('ut_preferred_platform');
    return saved ? normalizePlatformId(saved) : 'spotify';
  });

  const [currentUser, setCurrentUser] = useState<UserProfile | null>(null);
  const [feedItems, setFeedItems] = useState<FeedItem[]>([]);
  const [feedLoading, setFeedLoading] = useState(false);
  const [feedError, setFeedError] = useState<string | null>(null);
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
        setIsDemo(false);
        setShowAuth(false);
        maybeBounceAndroid(sess, ev);
      }
    });
    return () => sub.subscription.unsubscribe();
  }, []);

  const loadAllLive = useCallback(async (uid: string) => {
    if (!supabase) return;
    setFeedLoading(true);
    try {
      const [{ data: prof }, { data: fRows, error: fErr }, { data: reqRows }] = await Promise.all([
        supabase.from('profiles').select('id, username, display_name, sharing, ghost_until, history_days').eq('id', uid).maybeSingle(),
        supabase.rpc('get_feed'),
        supabase.rpc('get_friend_requests'),
      ]);
      if (prof) {
        setCurrentUser({
          id: prof.id,
          username: prof.username,
          displayName: prof.display_name,
          sharing: prof.sharing === 1,
          ghostUntilEpochMs: prof.ghost_until ? Date.parse(prof.ghost_until) : null,
          historyDays: prof.history_days ?? 30,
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
    } finally {
      setFeedLoading(false);
    }
  }, []);

  const loadProfileDetail = useCallback(
    async (targetId: string, asMine: boolean) => {
      if (isDemo || !supabase || !sessionUserId) {
        const d = buildDemoProfileDetail(targetId);
        if (asMine) setMyDetail({ ...d, profile: currentUser ?? DEMO_ME });
        else setFriendDetail(d);
        return;
      }
      const { data, error } = await supabase.rpc('get_user_profile_detail', { p_target_id: targetId });
      if (error || !data) {
        notify(mapAuthError(error), true);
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
    [isDemo, sessionUserId, currentUser, notify],
  );

  // Hydrate demo vs live ONLY when auth mode or signed-in user ID changes
  useEffect(() => {
    if (!authReady) return;
    if (isDemo) {
      setCurrentUser({ ...DEMO_ME });
      setFeedItems(buildDemoFeed());
      setFriends(DEMO_FRIENDS);
      setRequests(DEMO_REQUESTS);
      setMyDetail(buildDemoProfileDetail('demo-me'));
      setFeedError(null);
    } else if (sessionUserId) {
      loadAllLive(sessionUserId);
      loadProfileDetail(sessionUserId, true);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [authReady, isDemo, sessionUserId]);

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

      if (!isDemo && supabase && sessionUserId) {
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
    [isDemo, sessionUserId, currentUser?.username, notify, loadAllLive],
  );

  const handleSearchUsers = useCallback(
    async (query: string): Promise<FriendSummary[]> => {
      const q = query.trim().toLowerCase();
      if (isDemo || !supabase || !sessionUserId) {
        return DEMO_FRIENDS.filter(
          (f) => f.username.toLowerCase().includes(q) || (f.displayName ?? '').toLowerCase().includes(q),
        );
      }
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
    [isDemo, sessionUserId],
  );

  const incomingCount = requests.filter((r) => r.incoming).length;

  function openProfile(uid: string) {
    if (uid === sessionUserId || uid === 'demo-me') {
      setViewingUserId(null);
      setTab('profile');
      if (sessionUserId && !isDemo) loadProfileDetail(sessionUserId, true);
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

  if (!authReady) {
    return <div className="app-shell" />;
  }

  if (inviteCode) {
    return (
      <div className="app-shell">
        <InviteLandingView
          code={inviteCode}
          isAuthenticated={Boolean(sessionUserId)}
          isDemo={isDemo}
          onDismiss={clearInvite}
          onGoToAuth={() => { clearInvite(); setShowAuth(true); setIsDemo(false); }}
          onAccepted={() => {
            clearInvite();
            setTab('friends');
            if (sessionUserId && !isDemo) loadAllLive(sessionUserId);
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

  const showOnboarding = showAuth || (!sessionUserId && !isDemo);
  if (showOnboarding) {
    return (
      <div className="app-shell">
        <AuthView
          onEnterDemo={() => { setIsDemo(true); setShowAuth(false); setTab('feed'); }}
          onAuthenticated={() => { setIsDemo(false); setShowAuth(false); setTab('feed'); }}
        />
      </div>
    );
  }

  return (
    <div className="app-shell">
      {toast && (
        <div className={`toast ${toast.isError ? 'error' : ''}`} role="status">
          {toast.text}
        </div>
      )}

      <div
        key={viewingUserId ? `friend-${viewingUserId}` : tab}
        className="view-transition"
      >
      {viewingUserId && friendDetail ? (
        <ProfileView
          detail={friendDetail}
          viewerDetail={myDetail}
          isOwnProfile={false}
          isDemo={isDemo}
          nowMs={nowMs}
          preferredPlatform={preferredPlatform}
          previewState={previewState}
          currentUser={currentUser}
          onBack={() => { setViewingUserId(null); setFriendDetail(null); }}
          onTogglePreview={(key, track) => previewPlayer.toggle(key, track)}
          onRemoveFriend={async () => {
            if (!isDemo && supabase && sessionUserId) {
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
            if (!isDemo && supabase && sessionUserId) {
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
          isDemo={isDemo}
          isLoading={feedLoading}
          error={feedError}
          nowMs={nowMs}
          preferredPlatform={preferredPlatform}
          previewState={previewState}
          currentUser={currentUser}
          isBackendConfigured={isSupabaseConfigured}
          onRefresh={() => {
            if (isDemo) setFeedItems(buildDemoFeed());
            else if (sessionUserId) loadAllLive(sessionUserId);
          }}
          onTogglePreview={(key, item) => previewPlayer.toggle(key, item.track)}
          onOpenProfile={openProfile}
          onOpenFriends={() => setTab('friends')}
          onOpenAuth={() => { setIsDemo(false); setShowAuth(true); }}
          onToggleVibe={handleToggleVibe}
          onStopIncognito={async () => {
            setCurrentUser((u) => (u ? { ...u, ghostUntilEpochMs: null } : u));
            if (!isDemo && supabase && sessionUserId) {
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
        />
      ) : tab === 'friends' ? (
        <FriendsView
          friends={friends}
          requests={requests}
          feedItems={feedItems}
          onSearchUsers={handleSearchUsers}
          onSendRequest={async (username) => {
            if (isDemo || !supabase || !sessionUserId) {
              notify(`Demo request sent to @${username}`);
              return;
            }
            const { error } = await supabase.rpc('send_friend_request', { p_username: username });
            if (error) notify(mapAuthError(error), true);
            else {
              notify(`Request sent to @${username}`);
              loadAllLive(sessionUserId);
            }
          }}
          onRespondRequest={async (userId, accept) => {
            if (isDemo || !supabase || !sessionUserId) {
              const req = requests.find((r) => r.userId === userId);
              setRequests((prev) => prev.filter((r) => r.userId !== userId));
              if (accept && req) {
                setFriends((prev) => [...prev, { userId: req.userId, username: req.username, displayName: req.displayName }]);
                notify(`You are now friends with @${req.username}.`);
              } else {
                notify('Request updated.');
              }
              return;
            }
            const { error } = await supabase.rpc('respond_friend_request', { p_other_user: userId, p_accept: accept });
            if (error) notify(mapAuthError(error), true);
            else {
              notify(accept ? 'Request accepted.' : 'Request updated.');
              loadAllLive(sessionUserId);
            }
          }}
          onCreateInviteLink={async () => {
            if (isDemo || !supabase) return `${buildWebBaseUrl()}/i/DEMO123`;
            const { data, error } = await supabase.rpc('create_invite_link');
            if (error || !data) throw new Error(mapAuthError(error));
            return `${buildWebBaseUrl()}/i/${data}`;
          }}
          onRedeemInviteCode={async (code) => {
            if (isDemo || !supabase || !sessionUserId) {
              notify(`Demo invite "${code}" accepted.`);
              return;
            }
            const { error } = await supabase.rpc('redeem_invite_link', { p_code: code });
            if (error) notify(mapAuthError(error), true);
            else {
              notify('Invite accepted.');
              loadAllLive(sessionUserId);
            }
          }}
          onOpenProfile={openProfile}
          onNotify={notify}
        />
      ) : tab === 'profile' ? (
        myDetail ? (
          <ProfileView
            detail={myDetail}
            viewerDetail={myDetail}
            isOwnProfile
            isDemo={isDemo}
            nowMs={nowMs}
            preferredPlatform={preferredPlatform}
            previewState={previewState}
            currentUser={currentUser}
            onReactivateVisibility={async () => {
              if (!isDemo && supabase && sessionUserId) {
                await supabase.from('profiles').update({ sharing: 1, ghost_until: null }).eq('id', sessionUserId);
              }
              setCurrentUser((u) => (u ? { ...u, sharing: true, ghostUntilEpochMs: null } : u));
              notify('Visibility restored.');
            }}
            onTogglePreview={(key, track) => previewPlayer.toggle(key, track)}
            onRefresh={() => {
              if (isDemo) setMyDetail(buildDemoProfileDetail('demo-me'));
              else if (sessionUserId) loadProfileDetail(sessionUserId, true);
            }}
            onPublishManual={async (title, artist) => {
              if (!supabase || !sessionUserId) return;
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
          isDemo={isDemo}
          isBackendConfigured={isSupabaseConfigured}
          preferredPlatform={preferredPlatform}
          onPreferredPlatformChange={(p) => {
            setPreferredPlatform(p);
            localStorage.setItem('ut_preferred_platform', p);
          }}
          onUpdateProfile={async (username, displayName) => {
            if (!supabase || isDemo) {
              setCurrentUser((u) => (u ? { ...u, username, displayName } : u));
              return;
            }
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
            if (sessionUserId) loadProfileDetail(sessionUserId, true);
          }}
          onUpdatePrivacy={async (patch) => {
            const nextGhost = 'ghostUntilEpochMs' in patch ? patch.ghostUntilEpochMs : currentUser?.ghostUntilEpochMs;
            const nextSharing = patch.sharing ?? currentUser?.sharing ?? true;
            const nextDays = patch.historyDays ?? currentUser?.historyDays ?? 30;
            setCurrentUser((u) => (u ? { ...u, sharing: nextSharing, ghostUntilEpochMs: nextGhost ?? null, historyDays: nextDays } : u));
            if (!isDemo && supabase && sessionUserId) {
              const dbPatch: Record<string, unknown> = {};
              if (patch.sharing !== undefined) dbPatch.sharing = patch.sharing ? 1 : 0;
              if ('ghostUntilEpochMs' in patch) dbPatch.ghost_until = patch.ghostUntilEpochMs ? new Date(patch.ghostUntilEpochMs).toISOString() : null;
              if (patch.historyDays !== undefined) dbPatch.history_days = patch.historyDays;
              await supabase.from('profiles').update(dbPatch).eq('id', sessionUserId);
            }
            notify('Setting saved.');
          }}
          onExportData={async () => {
            if (isDemo || !supabase) return JSON.stringify({ mode: 'demo', profile: DEMO_ME }, null, 2);
            const { data, error } = await supabase.rpc('export_my_data');
            if (error) throw new Error(mapAuthError(error));
            return JSON.stringify(data, null, 2);
          }}
          onSignOut={async () => {
            await supabase?.auth.signOut();
            setSessionUserId(null);
            setCurrentUser(null);
            setIsDemo(false);
            setShowAuth(true);
            notify('Signed out.');
          }}
          onDeleteAccount={async () => {
            if (!supabase) return;
            const { error } = await supabase.functions.invoke('delete-account');
            if (error) {
              notify(mapAuthError(error), true);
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
            setIsDemo(false);
            setShowAuth(true);
            await supabase.auth.signOut({ scope: 'local' }).catch(() => {});
            notify('Account permanently deleted.');
          }}
          onOpenAuth={() => { setIsDemo(false); setShowAuth(true); }}
          onToggleDemo={(enabled) => {
            setIsDemo(enabled);
            if (enabled) setTab('feed');
          }}
          onNotify={notify}
        />
      )}
      </div>

      <FloatingMiniPlayer
        state={previewState}
        onPauseOrResume={() => previewPlayer.pauseOrResume()}
        onStop={() => previewPlayer.stop()}
      />

      <div className="nav-dock-wrap">
        <nav className="bottom-nav" aria-label="Main navigation">
          <span
            className="nav-pill-bg"
            aria-hidden="true"
            style={{
              transform: `translateX(${
                (['feed', 'friends', 'profile', 'settings'] as const).indexOf(tab) * 100
              }%)`,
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
            onClick={() => { setViewingUserId(null); setFriendDetail(null); setTab('friends'); }}
          >
            <Users size={18} strokeWidth={!viewingUserId && tab === 'friends' ? 2.1 : 1.7} />
            Friends
            {incomingCount > 0 && <span className="nav-badge">{incomingCount > 9 ? '9+' : incomingCount}</span>}
          </button>
          <button
            type="button"
            className={`nav-item ${!viewingUserId && tab === 'profile' ? 'active' : ''}`}
            onClick={() => {
              setViewingUserId(null);
              setFriendDetail(null);
              setTab('profile');
              if (sessionUserId && !isDemo) loadProfileDetail(sessionUserId, true);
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
    </div>
  );
}
export default App;
