-- Polish presence, server-side anti-skip guard (30s minimum), ghost-mode enforcement,
-- and live now_playing inside get_user_profile_detail.
-- Contains NO DROP or DELETE statements.

-- =========================================================================
-- 1. report_listens: enforce >= 30s played_ms anti-skip guard server-side
-- =========================================================================
create or replace function public.report_listens(p_items jsonb)
returns int
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_item jsonb;
  v_played_at timestamptz;
  v_artist text;
  v_title text;
  v_key bytea;
  v_track uuid;
  v_dur int;
  v_played_ms int;
  v_source smallint;
  v_inserted int := 0;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  if jsonb_typeof(p_items) <> 'array' then raise exception 'invalid_items' using errcode = '22023'; end if;
  if jsonb_array_length(p_items) > 100 then raise exception 'batch_too_large' using errcode = '22023'; end if;

  for v_item in select * from jsonb_array_elements(p_items) loop
    v_played_at := (v_item ->> 'played_at')::timestamptz;
    if v_played_at is null or v_played_at > now() + interval '5 minutes' or v_played_at < now() - interval '14 days' then
      continue;
    end if;

    v_artist := left(btrim(coalesce(v_item ->> 'artist', '')), 300);
    v_title := left(btrim(coalesce(v_item ->> 'title', '')), 300);
    if v_artist = '' or v_title = '' then continue; end if;

    v_dur := nullif(v_item ->> 'duration_ms', '')::int;
    v_played_ms := greatest(coalesce((v_item ->> 'played_ms')::int, 0), 0);
    -- Anti-skip guard: never persist listens shorter than 30 seconds.
    if v_played_ms < 30000 then continue; end if;

    v_source := public.source_app_to_code(v_item ->> 'source_app');
    v_key := public.raw_key(v_artist, v_title);

    select a.track_id into v_track from catalog.track_aliases a where a.raw_key = v_key;

    insert into public.listens (user_id, played_at, track_id, raw_key, raw_artist, raw_title, played_ms, source_app)
    values (
      v_uid, v_played_at, v_track,
      case when v_track is null then v_key else null end,
      case when v_track is null then v_artist else null end,
      case when v_track is null then v_title else null end,
      v_played_ms, v_source
    )
    on conflict (user_id, played_at) do nothing;

    if found then
      v_inserted := v_inserted + 1;
      if v_track is null then
        insert into catalog.resolution_queue (raw_key, raw_artist, raw_title, duration_ms, source_pkg)
        values (v_key, v_artist, v_title, v_dur, v_item ->> 'source_pkg')
        on conflict (raw_key) do update set seen_count = catalog.resolution_queue.seen_count + 1;
      end if;
    end if;
  end loop;

  return v_inserted;
end;
$$;

revoke execute on function public.report_listens(jsonb) from public, anon;
grant execute on function public.report_listens(jsonb) to authenticated;

-- =========================================================================
-- 2. publish_now_playing: enforce sharing/ghost mode & clean unscrobbled skips
-- =========================================================================
create or replace function public.publish_now_playing(
  p_title text,
  p_artist text,
  p_duration_ms int,
  p_position_ms int,
  p_speed real,
  p_state smallint,
  p_source_app text,
  p_source_pkg text,
  p_device_id uuid,
  p_device_seq bigint
)
returns table (track_id uuid, needs_resolution boolean)
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_sharing smallint;
  v_ghost_until timestamptz;
  v_key bytea;
  v_track uuid;
  v_end timestamptz;
  v_prev_np public.now_playing;
  v_has_recent_scrobble boolean := false;
  v_last_listen record;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  perform public.enforce_rate_limit(v_uid, 'publish', 30, interval '1 minute');

  select p.sharing, p.ghost_until
    into v_sharing, v_ghost_until
  from public.profiles p
  where p.id = v_uid;

  if coalesce(v_sharing, 1) = 0 or (v_ghost_until is not null and v_ghost_until > now()) then
    update public.now_playing np
    set state = 0,
        expected_end_at = null,
        updated_at = now()
    where np.user_id = v_uid and np.state <> 0;
    return query select null::uuid, false;
    return;
  end if;

  if p_state = 0 then
    select * into v_prev_np from public.now_playing np where np.user_id = v_uid;

    if found and (v_prev_np.device_id <> p_device_id or v_prev_np.device_seq < p_device_seq) then
      if now() - v_prev_np.started_at < interval '30 seconds' then
        select exists (
          select 1 from public.listens l
          where l.user_id = v_uid
            and l.played_at >= now() - interval '15 minutes'
            and (
              (v_prev_np.track_id is not null and l.track_id = v_prev_np.track_id)
              or (v_prev_np.raw_key is not null and l.raw_key = v_prev_np.raw_key)
            )
        ) into v_has_recent_scrobble;

        if not v_has_recent_scrobble then
          select
            l.played_at,
            l.track_id,
            l.raw_key,
            coalesce(t.title, l.raw_title, '') as title,
            coalesce(a.name, l.raw_artist, '') as artist,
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
            end as source_app
          into v_last_listen
          from public.listens l
          left join catalog.tracks t on t.id = l.track_id
          left join catalog.artists a on a.id = t.primary_artist_id
          where l.user_id = v_uid
          order by l.played_at desc
          limit 1;

          if found and v_last_listen.title <> '' then
            update public.now_playing np
            set track_id = v_last_listen.track_id,
                raw_key = coalesce(v_last_listen.raw_key, public.raw_key(v_last_listen.artist, v_last_listen.title)),
                raw_title = left(v_last_listen.title, 300),
                raw_artist = left(v_last_listen.artist, 300),
                source_app = v_last_listen.source_app,
                state = 0,
                started_at = v_last_listen.played_at,
                expected_end_at = null,
                device_id = p_device_id,
                device_seq = p_device_seq,
                updated_at = v_last_listen.played_at
            where np.user_id = v_uid;
            return query select null::uuid, false;
            return;
          end if;
        end if;
      end if;

      update public.now_playing np
      set state = 0,
          expected_end_at = null,
          device_id = p_device_id,
          device_seq = p_device_seq,
          updated_at = now()
      where np.user_id = v_uid;
    end if;

    return query select null::uuid, false;
    return;
  end if;

  if p_state not in (1, 2) then
    raise exception 'invalid_state' using errcode = '22023';
  end if;
  if char_length(btrim(coalesce(p_title, ''))) = 0 or char_length(btrim(coalesce(p_artist, ''))) = 0 then
    raise exception 'empty_metadata' using errcode = '22023';
  end if;

  v_key := public.raw_key(p_artist, p_title);
  select a.track_id into v_track from catalog.track_aliases a where a.raw_key = v_key;

  if p_state = 1 and coalesce(p_duration_ms, 0) > 0 then
    v_end := now() + make_interval(
      secs => greatest(p_duration_ms - coalesce(p_position_ms, 0), 0)
              / 1000.0 / greatest(coalesce(p_speed, 1.0), 0.25)
    );
  end if;

  insert into public.now_playing as np (
    user_id, track_id, raw_key, raw_title, raw_artist, source_app,
    state, started_at, expected_end_at, device_id, device_seq, updated_at
  )
  values (
    v_uid, v_track, v_key, left(btrim(p_title), 300), left(btrim(p_artist), 300),
    coalesce(p_source_app, 'other'), p_state,
    now() - make_interval(secs => greatest(coalesce(p_position_ms, 0), 0) / 1000.0),
    v_end, p_device_id, p_device_seq, now()
  )
  on conflict (user_id) do update set
    track_id = excluded.track_id,
    raw_key = excluded.raw_key,
    raw_title = excluded.raw_title,
    raw_artist = excluded.raw_artist,
    source_app = excluded.source_app,
    state = excluded.state,
    started_at = case
      when np.raw_key = excluded.raw_key and np.state <> 0 then np.started_at
      else excluded.started_at
    end,
    expected_end_at = excluded.expected_end_at,
    device_id = excluded.device_id,
    device_seq = excluded.device_seq,
    updated_at = now()
  where np.device_id <> excluded.device_id or np.device_seq < excluded.device_seq;

  if v_track is null then
    insert into catalog.resolution_queue (raw_key, raw_artist, raw_title, duration_ms, source_pkg)
    values (v_key, left(btrim(p_artist), 300), left(btrim(p_title), 300), p_duration_ms, p_source_pkg)
    on conflict (raw_key) do update set seen_count = catalog.resolution_queue.seen_count + 1;
  end if;

  return query select v_track, (v_track is null);
end;
$$;

revoke execute on function public.publish_now_playing(text, text, int, int, real, smallint, text, text, uuid, bigint) from public, anon;
grant execute on function public.publish_now_playing(text, text, int, int, real, smallint, text, text, uuid, bigint) to authenticated;

-- =========================================================================
-- 3. get_user_profile_detail: include live now_playing matching FeedRowDto
-- =========================================================================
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
  v_can_view_np boolean;
  v_now_playing jsonb := null;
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
  v_can_view_np := (v_uid = p_target_id) or (
    v_is_friend
    and v_profile.sharing = 1
    and (v_profile.ghost_until is null or v_profile.ghost_until < now())
  );

  if v_can_view_np then
    select jsonb_build_object(
      'user_id', v_profile.id,
      'username', v_profile.username::text,
      'display_name', v_profile.display_name,
      'avatar_path', v_profile.avatar_path,
      'track_id', np.track_id,
      'title', coalesce(t.title, np.raw_title, ''),
      'artist', coalesce(a.name, np.raw_artist, ''),
      'album', al.title,
      'cover_url', al.cover_url,
      'duration_ms', t.duration_ms,
      'deezer_id', t.deezer_id,
      'itunes_id', t.itunes_id,
      'itunes_track_url', t.itunes_track_url,
      'isrc', t.isrc,
      'raw_key_hex', coalesce(encode(np.raw_key, 'hex'), ''),
      'source_app', np.source_app,
      'state', np.state,
      'started_at', np.started_at,
      'expected_end_at', np.expected_end_at,
      'updated_at', np.updated_at,
      'server_now', now()
    )
    into v_now_playing
    from public.now_playing np
    left join catalog.tracks t on t.id = np.track_id
    left join catalog.artists a on a.id = t.primary_artist_id
    left join catalog.albums al on al.id = t.album_id
    where np.user_id = p_target_id
      and coalesce(t.title, np.raw_title, '') <> '';
  end if;

  if v_can_view_history then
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
    'now_playing', v_now_playing,
    'recent_listens', v_recent,
    'top_artists', v_top,
    'stats', v_stats
  );
end;
$$;

revoke execute on function public.get_user_profile_detail(uuid) from public, anon;
grant execute on function public.get_user_profile_detail(uuid) to authenticated;
