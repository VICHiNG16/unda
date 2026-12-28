-- Enrich get_user_profile_detail with listening stats, platform breakdown, top tracks,
-- and a larger recent history window (50 listens).
-- Safe: read-only SECURITY DEFINER RPC (no DELETE/DROP statements).

create or replace function public.get_user_profile_detail(p_target_id uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_profile public.profiles;
  v_is_friend boolean;
  v_can_view_history boolean;
  v_recent jsonb := '[]'::jsonb;
  v_top jsonb := '[]'::jsonb;
  v_stats jsonb := '{}'::jsonb;
  v_total_listens int := 0;
  v_total_listen_ms bigint := 0;
  v_unique_tracks int := 0;
  v_unique_artists int := 0;
  v_streak_days int := 0;
  v_platforms jsonb := '[]'::jsonb;
  v_top_tracks jsonb := '[]'::jsonb;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;

  if exists (
    select 1 from public.blocks where blocker = p_target_id and blocked = v_uid
  ) then
    raise exception 'blocked' using errcode = '42501';
  end if;

  select * into v_profile from public.profiles where id = p_target_id;
  if not found then raise exception 'user_not_found' using errcode = 'P0002'; end if;

  v_is_friend := public.are_friends(v_uid, p_target_id);
  v_can_view_history := (v_uid = p_target_id) or (v_is_friend and v_profile.sharing = 1);

  if v_can_view_history then
    -- Recent listens (last 50)
    select coalesce(jsonb_agg(row_json order by played_at desc), '[]'::jsonb)
    into v_recent
    from (
      select
        l.played_at,
        jsonb_build_object(
          'played_at', l.played_at,
          'played_ms', l.played_ms,
          'source_app', case l.source_app
            when 1 then 'spotify'
            when 2 then 'ytmusic'
            when 3 then 'apple_music'
            when 4 then 'deezer'
            when 5 then 'tidal'
            when 6 then 'soundcloud'
            when 7 then 'amazon_music'
            when 8 then 'qobuz'
            when 9 then 'youtube'
            else 'other'
          end,
          'track_id', l.track_id,
          'title', coalesce(t.title, l.raw_title, ''),
          'artist', coalesce(a.name, l.raw_artist, ''),
          'album', al.title,
          'cover_url', al.cover_url,
          'duration_ms', t.duration_ms,
          'deezer_id', t.deezer_id,
          'itunes_id', t.itunes_id,
          'itunes_track_url', t.itunes_track_url,
          'isrc', t.isrc
        ) as row_json
      from public.listens l
      left join catalog.tracks t on t.id = l.track_id
      left join catalog.artists a on a.id = t.primary_artist_id
      left join catalog.albums al on al.id = t.album_id
      where l.user_id = p_target_id
      order by l.played_at desc
      limit 50
    ) s;

    -- Top artists (7 days)
    select coalesce(jsonb_agg(jsonb_build_object(
      'artist_name', artist_name,
      'plays', plays,
      'image_url', image_url
    ) order by plays desc), '[]'::jsonb)
    into v_top
    from (
      select
        coalesce(a.name, l.raw_artist, 'Necunoscut') as artist_name,
        max(a.image_url) as image_url,
        count(*)::int as plays
      from public.listens l
      left join catalog.tracks t on t.id = l.track_id
      left join catalog.artists a on a.id = t.primary_artist_id
      where l.user_id = p_target_id
        and l.played_at >= now() - interval '7 days'
        and coalesce(a.name, l.raw_artist, '') <> ''
      group by 1
      order by plays desc
      limit 5
    ) top_q;

    -- Aggregate stats (within user's history_days window)
    select
      count(*)::int,
      coalesce(sum(l.played_ms), 0)::bigint,
      count(distinct coalesce(l.track_id::text, encode(l.raw_key, 'hex')))::int,
      count(distinct nullif(lower(coalesce(a.name, l.raw_artist, '')), ''))::int
    into v_total_listens, v_total_listen_ms, v_unique_tracks, v_unique_artists
    from public.listens l
    left join catalog.tracks t on t.id = l.track_id
    left join catalog.artists a on a.id = t.primary_artist_id
    where l.user_id = p_target_id
      and l.played_at >= now() - make_interval(days => v_profile.history_days);

    -- Consecutive UTC day streak ending today or yesterday
    with days as (
      select distinct (l.played_at at time zone 'UTC')::date as d
      from public.listens l
      where l.user_id = p_target_id
        and l.played_at >= now() - make_interval(days => v_profile.history_days)
    ),
    numbered as (
      select d, (d - (row_number() over (order by d))::int) as grp
      from days
    ),
    latest_group as (
      select grp
      from numbered
      where d >= (now() at time zone 'UTC')::date - 1
      order by d desc
      limit 1
    )
    select coalesce((
      select count(*)::int from numbered n join latest_group lg on n.grp = lg.grp
    ), 0)
    into v_streak_days;

    -- Platform breakdown
    select coalesce(jsonb_agg(jsonb_build_object(
      'source_app', source_app,
      'plays', plays
    ) order by plays desc), '[]'::jsonb)
    into v_platforms
    from (
      select
        case l.source_app
          when 1 then 'spotify'
          when 2 then 'ytmusic'
          when 3 then 'apple_music'
          when 4 then 'deezer'
          when 5 then 'tidal'
          when 6 then 'soundcloud'
          when 7 then 'amazon_music'
          when 8 then 'qobuz'
          when 9 then 'youtube'
          else 'other'
        end as source_app,
        count(*)::int as plays
      from public.listens l
      where l.user_id = p_target_id
        and l.played_at >= now() - make_interval(days => v_profile.history_days)
      group by 1
      order by plays desc
      limit 5
    ) plat_q;

    -- Top tracks (within history_days)
    select coalesce(jsonb_agg(jsonb_build_object(
      'plays', plays,
      'track_id', track_id,
      'title', title,
      'artist', artist,
      'album', album,
      'cover_url', cover_url,
      'duration_ms', duration_ms,
      'deezer_id', deezer_id,
      'itunes_id', itunes_id,
      'itunes_track_url', itunes_track_url,
      'isrc', isrc
    ) order by plays desc), '[]'::jsonb)
    into v_top_tracks
    from (
      select
        count(*)::int as plays,
        l.track_id,
        coalesce(max(t.title), max(l.raw_title), '') as title,
        coalesce(max(a.name), max(l.raw_artist), '') as artist,
        max(al.title) as album,
        max(al.cover_url) as cover_url,
        max(t.duration_ms) as duration_ms,
        max(t.deezer_id) as deezer_id,
        max(t.itunes_id) as itunes_id,
        max(t.itunes_track_url) as itunes_track_url,
        max(t.isrc) as isrc
      from public.listens l
      left join catalog.tracks t on t.id = l.track_id
      left join catalog.artists a on a.id = t.primary_artist_id
      left join catalog.albums al on al.id = t.album_id
      where l.user_id = p_target_id
        and l.played_at >= now() - make_interval(days => v_profile.history_days)
        and coalesce(t.title, l.raw_title, '') <> ''
      group by coalesce(l.track_id::text, encode(l.raw_key, 'hex')), l.track_id
      order by plays desc
      limit 5
    ) tt_q;

    v_stats := jsonb_build_object(
      'total_listens', v_total_listens,
      'total_listen_ms', v_total_listen_ms,
      'unique_tracks', v_unique_tracks,
      'unique_artists', v_unique_artists,
      'streak_days', v_streak_days,
      'platform_breakdown', v_platforms,
      'top_tracks', v_top_tracks
    );
  end if;

  return jsonb_build_object(
    'profile', jsonb_build_object(
      'id', v_profile.id,
      'username', v_profile.username::text,
      'display_name', v_profile.display_name,
      'sharing', v_profile.sharing,
      'history_days', v_profile.history_days
    ),
    'is_friend', v_is_friend,
    'recent_listens', v_recent,
    'top_artists', v_top,
    'stats', v_stats
  );
end;
$$;

revoke execute on function public.get_user_profile_detail(uuid) from public, anon;
grant execute on function public.get_user_profile_detail(uuid) to authenticated;
