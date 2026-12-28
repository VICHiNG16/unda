-- Initial schema for Undertone (app.undertone)
-- Designed for zero free-tier overhead, strict privacy, and clean horizontal scaling.

create extension if not exists citext with schema extensions;
create extension if not exists pg_trgm with schema extensions;
create extension if not exists pgcrypto with schema extensions;

set search_path = public, catalog, extensions;

create schema if not exists catalog;

-- =========================================================================
-- Profiles
-- =========================================================================
create table public.profiles (
  id            uuid primary key references auth.users(id) on delete cascade,
  username      extensions.citext not null unique check (username::text ~ '^[a-zA-Z0-9_.]{3,24}$'),
  display_name  text check (char_length(display_name) <= 50),
  avatar_path   text,
  sharing       smallint not null default 1 check (sharing in (0, 1)),
  ghost_until   timestamptz,
  history_days  smallint not null default 30 check (history_days between 7 and 365),
  created_at    timestamptz not null default now()
);
create index profiles_username_trgm on public.profiles using gin ((username::text) extensions.gin_trgm_ops);

-- =========================================================================
-- Social Graph (friend requests, symmetric edges, blocks, invite links)
-- =========================================================================
create table public.friend_requests (
  user_low     uuid not null references public.profiles(id) on delete cascade,
  user_high    uuid not null references public.profiles(id) on delete cascade,
  requested_by uuid not null,
  created_at   timestamptz not null default now(),
  primary key (user_low, user_high),
  check (user_low < user_high),
  check (requested_by in (user_low, user_high))
);
create index friend_requests_user_high_idx on public.friend_requests (user_high);

create table public.friend_edges (
  user_id    uuid not null references public.profiles(id) on delete cascade,
  friend_id  uuid not null references public.profiles(id) on delete cascade,
  since      timestamptz not null default now(),
  primary key (user_id, friend_id),
  check (user_id <> friend_id)
);
create index friend_edges_friend_idx on public.friend_edges (friend_id);

create table public.blocks (
  blocker    uuid not null references public.profiles(id) on delete cascade,
  blocked    uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker, blocked),
  check (blocker <> blocked)
);
create index blocks_blocked_idx on public.blocks (blocked);

create table public.invite_links (
  code       text primary key check (char_length(code) between 8 and 32),
  creator_id uuid not null references public.profiles(id) on delete cascade,
  expires_at timestamptz not null default (now() + interval '7 days'),
  max_uses   int not null default 25 check (max_uses > 0),
  uses       int not null default 0,
  created_at timestamptz not null default now()
);
create index invite_links_creator_idx on public.invite_links (creator_id);

-- =========================================================================
-- Operational & Config Tables
-- =========================================================================
create table public.rate_limits (
  user_id      uuid not null references public.profiles(id) on delete cascade,
  action       text not null,
  window_start timestamptz not null default now(),
  hits         int not null default 1,
  primary key (user_id, action)
);

create table public.app_config (
  id                    int primary key default 1 check (id = 1),
  min_supported_version int not null default 1,
  kill_switch           boolean not null default false,
  kill_switch_message   text,
  filters_json          jsonb not null default '{}'::jsonb,
  feature_flags         jsonb not null default '{}'::jsonb,
  updated_at            timestamptz not null default now()
);

insert into public.app_config (id, min_supported_version, kill_switch, filters_json)
values (1, 1, false, '{}'::jsonb)
on conflict (id) do nothing;

create table public.ops_alerts (
  id         bigserial primary key,
  kind       text not null,
  message    text not null,
  metadata   jsonb not null default '{}'::jsonb,
  resolved   boolean not null default false,
  created_at timestamptz not null default now()
);

-- =========================================================================
-- Central Canonical Music Catalog (schema: catalog)
-- =========================================================================
create table catalog.artists (
  id         uuid primary key default gen_random_uuid(),
  name       text not null,
  name_norm  text not null,
  image_url  text,
  deezer_id  bigint unique,
  itunes_id  bigint unique,
  mbid       uuid unique,
  created_at timestamptz not null default now()
);
create index artists_name_norm_idx on catalog.artists (name_norm);

create table catalog.albums (
  id         uuid primary key default gen_random_uuid(),
  title      text not null,
  cover_url  text,
  deezer_id  bigint unique,
  itunes_id  bigint unique,
  mbid       uuid unique,
  created_at timestamptz not null default now()
);

create table catalog.tracks (
  id                uuid primary key default gen_random_uuid(),
  title             text not null,
  title_norm        text not null,
  duration_ms       int,
  isrc              text,
  explicit          boolean,
  album_id          uuid references catalog.albums(id) on delete set null,
  primary_artist_id uuid not null references catalog.artists(id),
  deezer_id         bigint unique,
  itunes_id         bigint unique,
  itunes_track_url  text,
  mbid              uuid unique,
  created_at        timestamptz not null default now()
);
create index tracks_isrc_idx on catalog.tracks (isrc) where isrc is not null;
create index tracks_album_id_idx on catalog.tracks (album_id);
create index tracks_primary_artist_id_idx on catalog.tracks (primary_artist_id);

create table catalog.track_artists (
  track_id  uuid not null references catalog.tracks(id) on delete cascade,
  artist_id uuid not null references catalog.artists(id) on delete cascade,
  role      smallint not null default 0,
  position  smallint not null default 0,
  primary key (track_id, artist_id)
);
create index track_artists_artist_id_idx on catalog.track_artists (artist_id);

create table catalog.track_aliases (
  raw_key    bytea primary key,
  track_id   uuid not null references catalog.tracks(id) on delete cascade,
  confidence real not null check (confidence >= 0 and confidence <= 1.2),
  source     smallint not null check (source in (1, 2, 3)), -- 1 deezer, 2 itunes, 3 manual
  created_at timestamptz not null default now()
);
create index track_aliases_track_id_idx on catalog.track_aliases (track_id);

create table catalog.resolution_queue (
  raw_key         bytea primary key,
  raw_artist      text not null,
  raw_title       text not null,
  duration_ms     int,
  source_pkg      text,
  status          text not null default 'pending' check (status in ('pending', 'working', 'unresolved')),
  attempts        int not null default 0,
  seen_count      int not null default 1,
  last_error      text,
  next_attempt_at timestamptz not null default now(),
  locked_until    timestamptz,
  created_at      timestamptz not null default now()
);
create index resolution_queue_pending_idx
  on catalog.resolution_queue (next_attempt_at)
  where status in ('pending', 'working');

create table public.match_reports (
  id                bigserial primary key,
  reporter_id       uuid not null references public.profiles(id) on delete cascade,
  raw_key           bytea not null,
  raw_artist        text not null,
  raw_title         text not null,
  reported_track_id uuid references catalog.tracks(id) on delete set null,
  note              text check (char_length(note) <= 500),
  created_at        timestamptz not null default now(),
  unique (reporter_id, raw_key)
);
create index match_reports_reported_track_id_idx on public.match_reports (reported_track_id);

-- =========================================================================
-- Now Playing (1 row per user)
-- =========================================================================
create table public.now_playing (
  user_id         uuid primary key references public.profiles(id) on delete cascade,
  track_id        uuid references catalog.tracks(id) on delete set null,
  raw_key         bytea,
  raw_title       text not null default '' check (char_length(raw_title) <= 300),
  raw_artist      text not null default '' check (char_length(raw_artist) <= 300),
  source_app      text not null default 'other',
  state           smallint not null check (state in (0, 1, 2)), -- 0 stopped, 1 playing, 2 paused
  started_at      timestamptz not null default now(),
  expected_end_at timestamptz,
  device_id       uuid not null,
  device_seq      bigint not null,
  updated_at      timestamptz not null default now()
);
create index now_playing_track_id_idx on public.now_playing (track_id);
create index now_playing_unresolved_idx on public.now_playing (raw_key) where track_id is null and raw_key is not null;
create index now_playing_updated_idx on public.now_playing (updated_at desc);

-- =========================================================================
-- Listen History (compact row, ~145B) + Long-Term Daily Artist Aggregates
-- =========================================================================
create table public.listens (
  user_id    uuid not null references public.profiles(id) on delete cascade,
  played_at  timestamptz not null,
  track_id   uuid references catalog.tracks(id) on delete set null,
  raw_key    bytea,
  raw_artist text,
  raw_title  text,
  played_ms  int not null check (played_ms >= 0),
  source_app smallint not null default 0,
  primary key (user_id, played_at)
);
create index listens_track_id_idx on public.listens (track_id);
create index listens_unresolved_idx on public.listens (raw_key) where track_id is null and raw_key is not null;

create table public.user_artist_daily (
  user_id   uuid not null references public.profiles(id) on delete cascade,
  day       date not null,
  artist_id uuid not null references catalog.artists(id) on delete cascade,
  plays     int not null check (plays > 0),
  primary key (user_id, day, artist_id)
);
create index user_artist_daily_artist_id_idx on public.user_artist_daily (artist_id);
