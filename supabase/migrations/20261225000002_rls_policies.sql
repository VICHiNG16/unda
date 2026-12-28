-- Row Level Security policies for Undertone.
-- Uses (select auth.uid()) for initPlan caching and enables RLS on catalog tables as defense-in-depth.
-- Writes to now_playing, listens, friend_edges, friend_requests, blocks happen ONLY via SECURITY DEFINER RPCs.

alter table public.profiles           enable row level security;
alter table public.friend_requests    enable row level security;
alter table public.friend_edges       enable row level security;
alter table public.blocks             enable row level security;
alter table public.invite_links       enable row level security;
alter table public.rate_limits        enable row level security;
alter table public.app_config         enable row level security;
alter table public.ops_alerts         enable row level security;
alter table public.match_reports      enable row level security;
alter table public.now_playing        enable row level security;
alter table public.listens            enable row level security;
alter table public.user_artist_daily  enable row level security;

alter table catalog.artists           enable row level security;
alter table catalog.albums            enable row level security;
alter table catalog.tracks            enable row level security;
alter table catalog.track_artists     enable row level security;
alter table catalog.track_aliases     enable row level security;
alter table catalog.resolution_queue  enable row level security;

create or replace function public.are_friends(a uuid, b uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.friend_edges
    where user_id = a and friend_id = b
  );
$$;

-- Profiles: searchable by authenticated users unless blocked by the target.
create policy profiles_read on public.profiles
  for select to authenticated
  using (
    id = (select auth.uid()) or not exists (
      select 1 from public.blocks
      where blocker = profiles.id and blocked = (select auth.uid())
    )
  );

create policy profiles_update_self on public.profiles
  for update to authenticated
  using (id = (select auth.uid()))
  with check (id = (select auth.uid()));

-- Friend requests & edges: read-only to participants (writes go through RPCs).
create policy friend_requests_read on public.friend_requests
  for select to authenticated
  using (user_low = (select auth.uid()) or user_high = (select auth.uid()));

create policy friend_edges_read on public.friend_edges
  for select to authenticated
  using (user_id = (select auth.uid()) or friend_id = (select auth.uid()));

create policy blocks_read on public.blocks
  for select to authenticated
  using (blocker = (select auth.uid()));

create policy invite_links_read_own on public.invite_links
  for select to authenticated
  using (creator_id = (select auth.uid()));

-- App config is publicly readable (kill switch, version gating & remote filters).
create policy app_config_read on public.app_config
  for select to authenticated, anon
  using (true);

-- Now playing: visible to self or friends when sharing=1 and not in ghost mode.
create policy now_playing_read on public.now_playing
  for select to authenticated
  using (
    user_id = (select auth.uid()) or (
      public.are_friends((select auth.uid()), user_id)
      and exists (
        select 1 from public.profiles p
        where p.id = now_playing.user_id
          and p.sharing = 1
          and (p.ghost_until is null or p.ghost_until < now())
      )
    )
  );

-- Listens & aggregates: visible to self or friends (when sharing is enabled).
create policy listens_read on public.listens
  for select to authenticated
  using (
    user_id = (select auth.uid()) or (
      public.are_friends((select auth.uid()), user_id)
      and exists (
        select 1 from public.profiles p
        where p.id = listens.user_id and p.sharing = 1
      )
    )
  );

create policy user_artist_daily_read on public.user_artist_daily
  for select to authenticated
  using (
    user_id = (select auth.uid()) or (
      public.are_friends((select auth.uid()), user_id)
      and exists (
        select 1 from public.profiles p
        where p.id = user_artist_daily.user_id and p.sharing = 1
      )
    )
  );

create policy match_reports_read_own on public.match_reports
  for select to authenticated
  using (reporter_id = (select auth.uid()));

-- Explicit least-privilege grants for public tables.
grant select on public.app_config to anon, authenticated;
grant select on public.profiles, public.friend_requests, public.friend_edges,
  public.blocks, public.invite_links, public.match_reports,
  public.now_playing, public.listens, public.user_artist_daily to authenticated;
grant update (username, display_name, avatar_path, sharing, ghost_until, history_days)
  on public.profiles to authenticated;

-- Catalog schema: read-only for authenticated users (no client policy on resolution_queue).
grant usage on schema catalog to authenticated;
grant select on catalog.artists, catalog.albums, catalog.tracks,
  catalog.track_artists, catalog.track_aliases to authenticated;
revoke insert, update, delete on all tables in schema catalog from authenticated, anon;

create policy catalog_artists_read on catalog.artists for select to authenticated using (true);
create policy catalog_albums_read on catalog.albums for select to authenticated using (true);
create policy catalog_tracks_read on catalog.tracks for select to authenticated using (true);
create policy catalog_track_artists_read on catalog.track_artists for select to authenticated using (true);
create policy catalog_track_aliases_read on catalog.track_aliases for select to authenticated using (true);
