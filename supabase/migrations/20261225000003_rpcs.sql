-- SECURITY DEFINER RPCs for Undertone.
-- All functions pin search_path = '' and qualify extension calls (extensions.digest, extensions.gen_random_bytes).

create or replace function public.raw_key(p_artist text, p_title text)
returns bytea
language sql
immutable
set search_path = ''
as $$
  select extensions.digest(
    btrim(regexp_replace(lower(normalize(coalesce(p_artist, ''), NFKC)), '\s+', ' ', 'g'))
    || chr(31) ||
    btrim(regexp_replace(lower(normalize(coalesce(p_title, ''), NFKC)), '\s+', ' ', 'g')),
    'sha256'
  );
$$;

create or replace function public.source_app_to_code(p_source_app text)
returns smallint
language sql
immutable
set search_path = ''
as $$
  select case lower(coalesce(p_source_app, 'other'))
    when 'spotify' then 1
    when 'ytmusic' then 2
    when 'apple_music' then 3
    when 'deezer' then 4
    when 'tidal' then 5
    when 'soundcloud' then 6
    when 'amazon_music' then 7
    when 'qobuz' then 8
    when 'youtube' then 9
    else 0
  end::smallint;
$$;

create or replace function public.enforce_rate_limit(
  p_user_id uuid,
  p_action text,
  p_max_hits int,
  p_window interval
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_hits int;
  v_start timestamptz;
begin
  select hits, window_start into v_hits, v_start
  from public.rate_limits
  where user_id = p_user_id and action = p_action
  for update;

  if not found or now() - v_start >= p_window then
    insert into public.rate_limits (user_id, action, window_start, hits)
    values (p_user_id, p_action, now(), 1)
    on conflict (user_id, action) do update
      set window_start = now(), hits = 1;
    return;
  end if;

  if v_hits >= p_max_hits then
    raise exception 'rate_limit_exceeded' using errcode = '42501';
  end if;

  update public.rate_limits
  set hits = hits + 1
  where user_id = p_user_id and action = p_action;
end;
$$;

-- Never allow clients to invoke enforce_rate_limit directly.
revoke execute on function public.enforce_rate_limit(uuid, text, int, interval) from public, authenticated, anon;

-- =========================================================================
-- Automatic profile provisioning on new auth.users signup
-- =========================================================================
create or replace function public.handle_new_auth_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_base text;
  v_suffix text := substr(replace(new.id::text, '-', ''), 1, 5);
  v_username text;
begin
  v_base := lower(regexp_replace(split_part(coalesce(new.email, 'user'), '@', 1), '[^a-zA-Z0-9_.]', '', 'g'));
  v_base := left(v_base, 18);
  if char_length(v_base) < 3 then
    v_base := 'user';
  end if;
  v_username := v_base || '_' || v_suffix;

  insert into public.profiles (id, username, display_name)
  values (new.id, v_username::extensions.citext, null)
  on conflict (id) do nothing;

  return new;
end;
$$;

revoke execute on function public.handle_new_auth_user() from public, authenticated, anon;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_auth_user();

-- =========================================================================
-- Profiles & Onboarding
-- =========================================================================
create or replace function public.check_username_available(p_username text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select p_username ~ '^[a-zA-Z0-9_.]{3,24}$'
    and not exists (
      select 1 from public.profiles
      where lower(username::text) = lower(p_username)
    );
$$;

create or replace function public.ensure_profile(p_username text, p_display_name text default null)
returns public.profiles
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_row public.profiles;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  if p_username !~ '^[a-zA-Z0-9_.]{3,24}$' then
    raise exception 'invalid_username' using errcode = '22023';
  end if;

  insert into public.profiles (id, username, display_name)
  values (v_uid, lower(p_username)::extensions.citext, nullif(left(btrim(coalesce(p_display_name, '')), 50), ''))
  on conflict (id) do update set
    username = excluded.username,
    display_name = coalesce(excluded.display_name, public.profiles.display_name)
  returning * into v_row;

  return v_row;
end;
$$;

-- =========================================================================
-- Now Playing & Listens (idempotent, server-computed raw_key, monotonic device_seq)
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
  v_key bytea;
  v_track uuid;
  v_end timestamptz;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  perform public.enforce_rate_limit(v_uid, 'publish', 30, interval '1 minute');

  if p_state = 0 then
    update public.now_playing np
    set state = 0,
        expected_end_at = null,
        device_id = p_device_id,
        device_seq = p_device_seq,
        updated_at = now()
    where np.user_id = v_uid
      and (np.device_id <> p_device_id or np.device_seq < p_device_seq);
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

-- =========================================================================
-- Friends, Requests, Invites & Profile Detail
-- =========================================================================
create or replace function public.get_friend_requests()
returns table (
  user_id uuid,
  username text,
  display_name text,
  incoming boolean,
  created_at timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
  select
    p.id as user_id,
    p.username::text,
    p.display_name,
    (fr.requested_by <> auth.uid()) as incoming,
    fr.created_at
  from public.friend_requests fr
  join public.profiles p on p.id = case when fr.user_low = auth.uid() then fr.user_high else fr.user_low end
  where auth.uid() is not null
    and (fr.user_low = auth.uid() or fr.user_high = auth.uid())
  order by fr.created_at desc;
$$;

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
      limit 30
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
    'top_artists', v_top
  );
end;
$$;

create or replace function public.send_friend_request(p_username text)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_target uuid;
  v_low uuid;
  v_high uuid;
  v_existing_by uuid;
  v_count int;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  perform public.enforce_rate_limit(v_uid, 'friend_request', 50, interval '1 day');

  select id into v_target from public.profiles where lower(username::text) = lower(btrim(p_username));
  if not found then raise exception 'user_not_found' using errcode = 'P0002'; end if;
  if v_target = v_uid then raise exception 'cannot_add_self' using errcode = '22023'; end if;

  if exists (
    select 1 from public.blocks
    where (blocker = v_target and blocked = v_uid)
       or (blocker = v_uid and blocked = v_target)
  ) then
    raise exception 'blocked' using errcode = '42501';
  end if;

  if public.are_friends(v_uid, v_target) then
    return 'already_friends';
  end if;

  select count(*) into v_count from public.friend_edges where user_id = v_uid;
  if v_count >= 1000 then raise exception 'friend_limit_reached' using errcode = '22023'; end if;

  v_low := least(v_uid, v_target);
  v_high := greatest(v_uid, v_target);

  select requested_by into v_existing_by
  from public.friend_requests
  where user_low = v_low and user_high = v_high;

  if found and v_existing_by = v_target then
    delete from public.friend_requests where user_low = v_low and user_high = v_high;
    insert into public.friend_edges (user_id, friend_id)
    values (v_uid, v_target), (v_target, v_uid)
    on conflict do nothing;
    return 'accepted';
  end if;

  insert into public.friend_requests (user_low, user_high, requested_by)
  values (v_low, v_high, v_uid)
  on conflict do nothing;

  return 'pending';
end;
$$;

create or replace function public.respond_friend_request(p_other_user uuid, p_accept boolean)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_low uuid := least(v_uid, p_other_user);
  v_high uuid := greatest(v_uid, p_other_user);
  v_req_by uuid;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;

  select requested_by into v_req_by
  from public.friend_requests
  where user_low = v_low and user_high = v_high;

  if not found then return; end if;
  if v_req_by = v_uid and p_accept then
    raise exception 'cannot_accept_own_request' using errcode = '42501';
  end if;

  delete from public.friend_requests where user_low = v_low and user_high = v_high;

  if p_accept then
    insert into public.friend_edges (user_id, friend_id)
    values (v_uid, p_other_user), (p_other_user, v_uid)
    on conflict do nothing;
  end if;
end;
$$;

create or replace function public.remove_friend(p_friend_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  delete from public.friend_edges
  where (user_id = v_uid and friend_id = p_friend_id)
     or (user_id = p_friend_id and friend_id = v_uid);
end;
$$;

create or replace function public.block_user(p_target_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_low uuid := least(v_uid, p_target_id);
  v_high uuid := greatest(v_uid, p_target_id);
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  if p_target_id = v_uid then raise exception 'cannot_block_self' using errcode = '22023'; end if;

  insert into public.blocks (blocker, blocked) values (v_uid, p_target_id) on conflict do nothing;
  delete from public.friend_requests where user_low = v_low and user_high = v_high;
  delete from public.friend_edges
  where (user_id = v_uid and friend_id = p_target_id)
     or (user_id = p_target_id and friend_id = v_uid);
end;
$$;

create or replace function public.create_invite_link()
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_code text;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  perform public.enforce_rate_limit(v_uid, 'create_invite', 20, interval '1 day');
  v_code := encode(extensions.gen_random_bytes(9), 'base64');
  v_code := replace(replace(replace(v_code, '+', '-'), '/', '_'), '=', '');
  insert into public.invite_links (code, creator_id) values (v_code, v_uid);
  return v_code;
end;
$$;

create or replace function public.redeem_invite_link(p_code text)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_creator uuid;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;

  select creator_id into v_creator
  from public.invite_links
  where code = p_code and expires_at > now() and uses < max_uses
  for update;

  if not found then raise exception 'invalid_or_expired_invite' using errcode = 'P0002'; end if;
  if v_creator = v_uid then return 'self'; end if;

  update public.invite_links set uses = uses + 1 where code = p_code;

  insert into public.friend_edges (user_id, friend_id)
  values (v_uid, v_creator), (v_creator, v_uid)
  on conflict do nothing;

  return 'accepted';
end;
$$;

-- =========================================================================
-- Feed Queries (fan-out on read, delta polling support)
-- =========================================================================
create or replace function public.get_feed_changes(p_since timestamptz default null)
returns table (
  user_id uuid,
  username text,
  display_name text,
  avatar_path text,
  track_id uuid,
  title text,
  artist text,
  album text,
  cover_url text,
  duration_ms int,
  deezer_id bigint,
  itunes_id bigint,
  itunes_track_url text,
  isrc text,
  raw_key_hex text,
  source_app text,
  state smallint,
  started_at timestamptz,
  expected_end_at timestamptz,
  updated_at timestamptz,
  server_now timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
  select
    p.id as user_id,
    p.username::text,
    p.display_name,
    p.avatar_path,
    np.track_id,
    coalesce(t.title, np.raw_title) as title,
    coalesce(a.name, np.raw_artist) as artist,
    al.title as album,
    al.cover_url,
    t.duration_ms,
    t.deezer_id,
    t.itunes_id,
    t.itunes_track_url,
    t.isrc,
    encode(np.raw_key, 'hex') as raw_key_hex,
    np.source_app,
    np.state,
    np.started_at,
    np.expected_end_at,
    np.updated_at,
    now() as server_now
  from public.friend_edges fe
  join public.profiles p on p.id = fe.friend_id
  join public.now_playing np on np.user_id = fe.friend_id
  left join catalog.tracks t on t.id = np.track_id
  left join catalog.artists a on a.id = t.primary_artist_id
  left join catalog.albums al on al.id = t.album_id
  where fe.user_id = auth.uid()
    and p.sharing = 1
    and (p.ghost_until is null or p.ghost_until < now())
    and (p_since is null or np.updated_at >= p_since)
  order by np.updated_at desc
  limit 200;
$$;

create or replace function public.get_feed()
returns table (
  user_id uuid,
  username text,
  display_name text,
  avatar_path text,
  track_id uuid,
  title text,
  artist text,
  album text,
  cover_url text,
  duration_ms int,
  deezer_id bigint,
  itunes_id bigint,
  itunes_track_url text,
  isrc text,
  raw_key_hex text,
  source_app text,
  state smallint,
  started_at timestamptz,
  expected_end_at timestamptz,
  updated_at timestamptz,
  server_now timestamptz
)
language sql
stable
security definer
set search_path = ''
as $$
  select * from public.get_feed_changes(null);
$$;

-- =========================================================================
-- Reports & GDPR Data Export
-- =========================================================================
create or replace function public.report_wrong_match(
  p_raw_key_hex text,
  p_raw_artist text,
  p_raw_title text,
  p_reported_track_id uuid default null,
  p_note text default null
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode = '28000'; end if;
  insert into public.match_reports (reporter_id, raw_key, raw_artist, raw_title, reported_track_id, note)
  values (v_uid, decode(p_raw_key_hex, 'hex'), left(p_raw_artist, 300), left(p_raw_title, 300), p_reported_track_id, left(p_note, 500))
  on conflict (reporter_id, raw_key) do update set
    reported_track_id = excluded.reported_track_id,
    note = excluded.note,
    created_at = now();
end;
$$;

create or replace function public.export_my_data()
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  select jsonb_build_object(
    'exported_at', now(),
    'profile', (select to_jsonb(p) from public.profiles p where p.id = auth.uid()),
    'friends', coalesce((
      select jsonb_agg(jsonb_build_object('friend_id', fe.friend_id, 'since', fe.since))
      from public.friend_edges fe where fe.user_id = auth.uid()
    ), '[]'::jsonb),
    'now_playing', (select to_jsonb(np) from public.now_playing np where np.user_id = auth.uid()),
    'listens', coalesce((
      select jsonb_agg(to_jsonb(l)) from public.listens l where l.user_id = auth.uid()
    ), '[]'::jsonb)
  );
$$;
