import {
  FeedItem,
  FriendRequestItem,
  FriendSummary,
  TrackSummary,
  UserProfile,
  UserProfileDetail,
} from '../types';
import { enrichFeedItem } from './feedStatus';

export const DEMO_ME: UserProfile = {
  id: 'demo-me',
  username: 'you_local',
  displayName: 'Alex (Demo)',
  sharing: true,
  ghostUntilEpochMs: null,
  historyDays: 30,
};

export const DEMO_TRACKS: Record<string, TrackSummary> = {
  blindingLights: {
    id: 't-blinding-lights',
    title: 'Blinding Lights',
    artist: 'The Weeknd',
    album: 'After Hours',
    coverUrl: 'https://cdn-images.dzcdn.net/images/cover/fd00ebd6d30d7253f813dba3bb1c66a9/500x500-000000-80-0-0.jpg',
    durationMs: 200_000,
    deezerId: 908604612,
    isrc: 'USUG11904206',
  },
  oneMoreTime: {
    id: 't-one-more-time',
    title: 'One More Time',
    artist: 'Daft Punk',
    album: 'Discovery',
    coverUrl: 'https://cdn-images.dzcdn.net/images/cover/2e018122cb56986277102d2041a592c8/500x500-000000-80-0-0.jpg',
    durationMs: 320_000,
    deezerId: 3135553,
    isrc: 'GBDUW0000053',
  },
  getLucky: {
    id: 't-get-lucky',
    title: 'Get Lucky',
    artist: 'Daft Punk',
    album: 'Random Access Memories',
    coverUrl: 'https://cdn-images.dzcdn.net/images/cover/311bba0fc112d15f72c8b5a65f0456c1/500x500-000000-80-0-0.jpg',
    durationMs: 248_000,
    deezerId: 67238735,
    isrc: 'USQX91300108',
  },
  godsPlan: {
    id: 't-gods-plan',
    title: "God's Plan",
    artist: 'Drake',
    album: 'Scorpion',
    coverUrl: 'https://cdn-images.dzcdn.net/images/cover/2893e503f039234157a9940255505e86/500x500-000000-80-0-0.jpg',
    durationMs: 199_000,
    deezerId: 452699232,
    isrc: 'USCM51800004',
  },
  tabiNoTochuu: {
    id: 't-tabi',
    title: 'Tabi no Tochuu',
    artist: 'Natsumi Kiyoura',
    album: 'Spice & Wolf',
    coverUrl: 'https://cdn-images.dzcdn.net/images/cover/8fb2e9278a2dc97a7e0e6e7d47bc8b7c/500x500-000000-80-0-0.jpg',
    durationMs: 278_000,
    deezerId: 2114753717,
  },
};

export const DEMO_FRIENDS: FriendSummary[] = [
  { userId: 'u-andrei', username: 'andrei.m', displayName: 'Andrei' },
  { userId: 'u-maria', username: 'maria_p', displayName: 'Maria' },
  { userId: 'u-vlad', username: 'vlad.beats', displayName: 'Vlad' },
  { userId: 'u-ioana', username: 'ioana.d', displayName: 'Ioana' },
];

export const DEMO_REQUESTS: FriendRequestItem[] = [
  { userId: 'u-alex', username: 'alex.ro', displayName: 'Alex Popescu', incoming: true, createdAtEpochMs: Date.now() - 600_000 },
  { userId: 'u-elena', username: 'elena_v', displayName: 'Elena', incoming: false, createdAtEpochMs: Date.now() - 3_600_000 },
];

export function buildDemoFeed(nowMs = Date.now()): FeedItem[] {
  const raw: Omit<FeedItem, 'displayStatus' | 'relativeTimeLabel'>[] = [
    {
      userId: 'u-andrei',
      username: 'andrei.m',
      displayName: 'Andrei',
      track: DEMO_TRACKS.blindingLights,
      rawKeyHex: 'demo_blinding_lights',
      sourceApp: 'spotify',
      stateCode: 1,
      startedAtEpochMs: nowMs - 48_000,
      expectedEndAtEpochMs: nowMs + 152_000,
      updatedAtEpochMs: nowMs - 48_000,
      reactions: [{ emoji: '🔥', count: 2, reactedByMe: false, senders: ['maria_p', 'vlad.beats'] }],
    },
    {
      userId: 'u-maria',
      username: 'maria_p',
      displayName: 'Maria',
      track: DEMO_TRACKS.oneMoreTime,
      rawKeyHex: 'demo_one_more_time',
      sourceApp: 'ytmusic',
      stateCode: 1,
      startedAtEpochMs: nowMs - 95_000,
      expectedEndAtEpochMs: nowMs + 225_000,
      updatedAtEpochMs: nowMs - 95_000,
      reactions: [{ emoji: '🎧', count: 1, reactedByMe: false, senders: ['andrei.m'] }],
    },
    {
      userId: 'u-vlad',
      username: 'vlad.beats',
      displayName: 'Vlad',
      track: DEMO_TRACKS.getLucky,
      rawKeyHex: 'demo_get_lucky',
      sourceApp: 'apple_music',
      stateCode: 2,
      startedAtEpochMs: nowMs - 180_000,
      expectedEndAtEpochMs: null,
      updatedAtEpochMs: nowMs - 120_000,
      reactions: [],
    },
    {
      userId: 'u-ioana',
      username: 'ioana.d',
      displayName: 'Ioana',
      track: DEMO_TRACKS.godsPlan,
      rawKeyHex: 'demo_gods_plan',
      sourceApp: 'deezer',
      stateCode: 0,
      startedAtEpochMs: nowMs - 1_500_000,
      expectedEndAtEpochMs: null,
      updatedAtEpochMs: nowMs - 1_300_000,
      reactions: [],
    },
  ];
  return raw.map((r) => enrichFeedItem(r, nowMs));
}

export function buildDemoProfileDetail(userId: string, now = Date.now()): UserProfileDetail {
  const f = DEMO_FRIENDS.find((x) => x.userId === userId);
  const isFriend = Boolean(f);
  const profile: UserProfile = f
    ? { id: f.userId, username: f.username, displayName: f.displayName, sharing: true, historyDays: 30 }
    : DEMO_ME;

  const isAndrei = userId === 'u-andrei';
  const npTrack = isAndrei ? DEMO_TRACKS.blindingLights : userId === 'u-maria' ? DEMO_TRACKS.oneMoreTime : DEMO_TRACKS.blindingLights;
  const npSource = isAndrei ? 'spotify' : userId === 'u-maria' ? 'ytmusic' : 'spotify';

  const recentListens = [
    { playedAtEpochMs: now - 300_000, track: DEMO_TRACKS.blindingLights, sourceApp: 'spotify' as const, playedMs: 180_000 },
    { playedAtEpochMs: now - 900_000, track: DEMO_TRACKS.oneMoreTime, sourceApp: 'ytmusic' as const, playedMs: 240_000 },
    { playedAtEpochMs: now - 2_400_000, track: DEMO_TRACKS.getLucky, sourceApp: 'apple_music' as const, playedMs: 210_000 },
    { playedAtEpochMs: now - 5_400_000, track: DEMO_TRACKS.godsPlan, sourceApp: 'deezer' as const, playedMs: 190_000 },
    { playedAtEpochMs: now - 14_400_000, track: DEMO_TRACKS.blindingLights, sourceApp: 'spotify' as const, playedMs: 200_000 },
    { playedAtEpochMs: now - 86_400_000, track: DEMO_TRACKS.oneMoreTime, sourceApp: 'ytmusic' as const, playedMs: 300_000 },
    { playedAtEpochMs: now - 172_800_000, track: DEMO_TRACKS.getLucky, sourceApp: 'spotify' as const, playedMs: 248_000 },
    { playedAtEpochMs: now - 259_200_000, track: DEMO_TRACKS.godsPlan, sourceApp: 'deezer' as const, playedMs: 199_000 },
  ];

  return {
    profile,
    isFriend,
    nowPlaying: enrichFeedItem(
      {
        userId: profile.id,
        username: profile.username,
        displayName: profile.displayName,
        track: npTrack,
        rawKeyHex: 'demo_np',
        sourceApp: npSource,
        stateCode: 1,
        startedAtEpochMs: now - 55_000,
        expectedEndAtEpochMs: now + 145_000,
        updatedAtEpochMs: now - 55_000,
        reactions: !isFriend ? [{ emoji: '🔥', count: 2, reactedByMe: false, senders: ['andrei.m', 'maria_p'] }] : [],
      },
      now,
    ),
    recentListens: isFriend ? recentListens.slice(0, 6) : recentListens,
    topArtistsThisWeek: isFriend
      ? [
          { artistName: 'The Weeknd', plays: 11 },
          { artistName: 'Daft Punk', plays: 9 },
          { artistName: 'Drake', plays: 4 },
        ]
      : [
          { artistName: 'Daft Punk', plays: 14 },
          { artistName: 'The Weeknd', plays: 11 },
          { artistName: 'Drake', plays: 7 },
        ],
    stats: {
      totalListens: isFriend ? 24 : 32,
      totalListenMs: isFriend ? 4_850_000 : 6_420_000,
      uniqueTracks: isFriend ? 11 : 14,
      uniqueArtists: isFriend ? 5 : 6,
      streakDays: isFriend ? 4 : 5,
      peakHourLocal: isFriend ? 22 : 21,
      platformBreakdown: isFriend
        ? [
            { sourceApp: 'spotify', plays: 18 },
            { sourceApp: 'ytmusic', plays: 6 },
          ]
        : [
            { sourceApp: 'spotify', plays: 16 },
            { sourceApp: 'ytmusic', plays: 8 },
            { sourceApp: 'apple_music', plays: 5 },
            { sourceApp: 'deezer', plays: 3 },
          ],
      topTracks: [
        { track: DEMO_TRACKS.blindingLights, plays: isFriend ? 7 : 9 },
        { track: DEMO_TRACKS.oneMoreTime, plays: isFriend ? 5 : 7 },
        { track: DEMO_TRACKS.getLucky, plays: 5 },
        { track: DEMO_TRACKS.godsPlan, plays: 4 },
      ],
    },
  };
}
