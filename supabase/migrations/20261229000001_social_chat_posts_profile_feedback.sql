-- Social Experience Migration:
-- 1. Profile customization (bio, vibe_tag, anthem_track, favorite_tracks)
-- 2. DB-optimized chat & named groups (chat_rooms, chat_members, chat_messages + catalog dedup)
-- 3. Feed posts, reactions & comments (feed_posts, feed_post_reactions, feed_post_comments)
-- 4. User feedback & ops alerts (user_feedback, submit_user_feedback, list_my_feedback)
--
-- Purely additive DDL and soft-state updates. No destructive statements anywhere.
-- Uses (select auth.uid()) initPlan caching in RLS, pinned search_path = '',
-- explicit least-privilege GRANT/REVOKE, and covering indexes on every FK.

-- =========================================================================
-- 0. Internal track JSON sanitization & catalog deduplication helpers
-- =========================================================================
create or replace function public._sanitize_track_json(
  p_track jsonb,
  p_include_note boolean default false
)
returns jsonb
language plpgsql
immutable
set search_path = ''
as $$
declare
  v_title text;
  v_artist text;
  v_track_id_raw text;
  v_track_id text := null;
  v_album text;
  v_cover_url text;
  v_dur_raw text;
  v_dur_ms int := null;
  v_dz_raw text;
  v_dz_id bigint := null;
  v_it_raw text;
  v_it_id bigint := null;
  v_it_url text;
  v_isrc text;
  v_out jsonb;
begin
  if p_track is null or jsonb_typeof(p_track) <> 'object' then
    return null;
  end if;

  v_title := left(btrim(coalesce(p_track ->> 'title', '')), 300);
  v_artist := left(btrim(coalesce(p_track ->> 'artist', '')), 300);
  if v_title = '' or v_artist = '' then
    return null;
  end if;

  v_track_id_raw := btrim(coalesce(p_track ->> 'track_id', ''));
  if v_track_id_raw ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
    v_track_id := lower(v_track_id_raw);
  end if;

  v_album := nullif(left(btrim(coalesce(p_track ->> 'album', '')), 300), '');

  v_cover_url := nullif(left(btrim(coalesce(p_track ->> 'cover_url', '')), 1000), '');
  if v_cover_url is not null and v_cover_url !~* '^https?://' then
    v_cover_url := null;
  end if;

  v_dur_raw := btrim(coalesce(p_track ->> 'duration_ms', ''));
  if v_dur_raw ~ '^[0-9]{1,9}$' then
    v_dur_ms := v_dur_raw::int;
  end if;

  v_dz_raw := btrim(coalesce(p_track ->> 'deezer_id', ''));
  if v_dz_raw ~ '^[0-9]{1,18}$' then
    v_dz_id := v_dz_raw::bigint;
  end if;

  v_it_raw := btrim(coalesce(p_track ->> 'itunes_id', ''));
  if v_it_raw ~ '^[0-9]{1,18}$' then
    v_it_id := v_it_raw::bigint;
  end if;

  v_it_url := nullif(left(btrim(coalesce(p_track ->> 'itunes_track_url', '')), 1000), '');
  if v_it_url is not null and v_it_url !~* '^https?://' then
    v_it_url := null;
  end if;

  v_isrc := nullif(left(btrim(coalesce(p_track ->> 'isrc', '')), 32), '');

  v_out := jsonb_build_object(
    'track_id', v_track_id,
    'title', v_title,
    'artist', v_artist,
    'album', v_album,
    'cover_url', v_cover_url,
    'duration_ms', v_dur_ms,
    'deezer_id', v_dz_id,
    'itunes_id', v_it_id,
    'itunes_track_url', v_it_url,
    'isrc', v_isrc
  );

  if p_include_note then
    v_out := v_out || jsonb_build_object(
      'note', left(btrim(coalesce(p_track ->> 'note', '')), 80)
    );
  end if;

  return v_out;
end;
$$;

revoke execute on function public._sanitize_track_json(jsonb, boolean) from public, anon, authenticated;

create or replace function public._resolve_catalog_track_id(p_track jsonb)
returns uuid
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_raw_id text;
  v_candidate uuid;
  v_artist text;
  v_title text;
  v_resolved uuid;
begin
  if p_track is null or jsonb_typeof(p_track) <> 'object' then
    return null;
  end if;

  v_raw_id := btrim(coalesce(p_track ->> 'track_id', ''));
  if v_raw_id ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
    v_candidate := v_raw_id::uuid;
    select t.id into v_resolved
    from catalog.tracks t
    where t.id = v_candidate;
    if v_resolved is not null then
      return v_resolved;
    end if;
  end if;

  v_artist := left(btrim(coalesce(p_track ->> 'artist', '')), 300);
  v_title := left(btrim(coalesce(p_track ->> 'title', '')), 300);
  if v_artist <> '' and v_title <> '' then
    select a.track_id into v_resolved
    from catalog.track_aliases a
    where a.raw_key = public.raw_key(v_artist, v_title);
    if v_resolved is not null then
      return v_resolved;
    end if;
  end if;

  return null;
end;
$$;

revoke execute on function public._resolve_catalog_track_id(jsonb) from public, anon, authenticated;

-- =========================================================================
-- 1. Profile Customization
-- =========================================================================
alter table public.profiles
  add column if not exists bio text not null default '' check (char_length(bio) <= 160);

alter table public.profiles
  add column if not exists vibe_tag text not null default '' check (char_length(vibe_tag) <= 32);

alter table public.profiles
  add column if not exists anthem_track jsonb;

alter table public.profiles
  add column if not exists favorite_tracks jsonb not null default '[]'::jsonb
    check (jsonb_typeof(favorite_tracks) = 'array' and jsonb_array_length(favorite_tracks) <= 4);

grant update (bio, vibe_tag, anthem_track, favorite_tracks)
  on public.profiles to authenticated;

create or replace function public.update_profile_customization(
  p_display_name text default null,
  p_bio text default '',
  p_vibe_tag text default '',
  p_anthem_track jsonb default null,
  p_favorite_tracks jsonb default '[]'::jsonb
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_anthem jsonb := null;
  v_favorites jsonb := '[]'::jsonb;
  v_elem jsonb;
  v_clean jsonb;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;

  v_anthem := public._sanitize_track_json(p_anthem_track, true);

  if p_favorite_tracks is not null and jsonb_typeof(p_favorite_tracks) = 'array' then
    for v_elem in select * from jsonb_array_elements(p_favorite_tracks) loop
      exit when jsonb_array_length(v_favorites) >= 4;
      v_clean := public._sanitize_track_json(v_elem, false);
      if v_clean is not null then
        v_favorites := v_favorites || jsonb_build_array(v_clean);
      end if;
    end loop;
  end if;

  update public.profiles
  set display_name = case
        when p_display_name is null then public.profiles.display_name
        else nullif(left(btrim(p_display_name), 50), '')
      end,
      bio = left(btrim(coalesce(p_bio, '')), 160),
      vibe_tag = left(btrim(coalesce(p_vibe_tag, '')), 32),
      anthem_track = v_anthem,
      favorite_tracks = v_favorites
  where id = v_uid;

  return jsonb_build_object('ok', true);
end;
$$;

revoke execute on function public.update_profile_customization(text, text, text, jsonb, jsonb) from public, anon;
grant execute on function public.update_profile_customization(text, text, text, jsonb, jsonb) to authenticated;

-- Update get_user_profile_detail preserving every existing field + adding customization fields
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
      'history_days', v_profile.history_days,
      'bio', v_profile.bio,
      'vibe_tag', v_profile.vibe_tag,
      'anthem_track', v_profile.anthem_track,
      'favorite_tracks', v_profile.favorite_tracks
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

-- =========================================================================
-- 2. DB-Optimized Chat & Named Groups
-- =========================================================================
create table if not exists public.chat_rooms (
  id uuid primary key default gen_random_uuid(),
  kind smallint not null check (kind in (0, 1)),
  dm_pair text,
  name text check (name is null or char_length(name) <= 60),
  subtitle text not null default '' check (char_length(subtitle) <= 80),
  created_by uuid references public.profiles(id),
  message_seq bigint not null default 0,
  last_message_at timestamptz not null default now(),
  last_message_preview text not null default '',
  last_sender_id uuid references public.profiles(id),
  created_at timestamptz not null default now()
);

create unique index if not exists chat_rooms_dm_pair_idx
  on public.chat_rooms (dm_pair) where kind = 0;
create index if not exists chat_rooms_created_by_idx
  on public.chat_rooms (created_by);
create index if not exists chat_rooms_last_sender_id_idx
  on public.chat_rooms (last_sender_id);
create index if not exists chat_rooms_last_message_at_idx
  on public.chat_rooms (last_message_at desc);

create table if not exists public.chat_members (
  room_id uuid not null references public.chat_rooms(id),
  user_id uuid not null references public.profiles(id),
  role smallint not null default 0 check (role in (0, 1)),
  active boolean not null default true,
  last_read_seq bigint not null default 0,
  joined_at timestamptz not null default now(),
  primary key (room_id, user_id)
);

create index if not exists chat_members_user_active_idx
  on public.chat_members (user_id, room_id) where active = true;
create index if not exists chat_members_user_id_idx
  on public.chat_members (user_id);

create table if not exists public.chat_messages (
  id bigserial primary key,
  room_id uuid not null references public.chat_rooms(id),
  seq bigint not null,
  sender_id uuid not null references public.profiles(id),
  body text not null default '' check (char_length(body) <= 1000),
  track_id uuid references catalog.tracks(id),
  track_snapshot jsonb,
  created_at timestamptz not null default now(),
  check (char_length(btrim(body)) > 0 or track_id is not null or track_snapshot is not null)
);

create index if not exists chat_messages_room_id_desc_idx
  on public.chat_messages (room_id, id desc);
create unique index if not exists chat_messages_room_seq_idx
  on public.chat_messages (room_id, seq);
create index if not exists chat_messages_sender_id_idx
  on public.chat_messages (sender_id);
create index if not exists chat_messages_track_id_idx
  on public.chat_messages (track_id);

create or replace function public.is_chat_member(p_room_id uuid, p_user_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select p_room_id is not null
    and p_user_id is not null
    and p_user_id = (select auth.uid())
    and exists (
      select 1
      from public.chat_members cm
      where cm.room_id = p_room_id
        and cm.user_id = p_user_id
        and cm.active = true
    );
$$;

revoke execute on function public.is_chat_member(uuid, uuid) from public, anon;
grant execute on function public.is_chat_member(uuid, uuid) to authenticated;

alter table public.chat_rooms enable row level security;
alter table public.chat_members enable row level security;
alter table public.chat_messages enable row level security;

revoke all on public.chat_rooms, public.chat_members, public.chat_messages from public, anon;
grant select on public.chat_rooms, public.chat_members, public.chat_messages to authenticated;

do $$
begin
  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'chat_rooms' and policyname = 'chat_rooms_select'
  ) then
    create policy chat_rooms_select on public.chat_rooms
      for select to authenticated
      using (public.is_chat_member(id, (select auth.uid())));
  end if;

  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'chat_members' and policyname = 'chat_members_select'
  ) then
    create policy chat_members_select on public.chat_members
      for select to authenticated
      using (public.is_chat_member(room_id, (select auth.uid())));
  end if;

  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'chat_messages' and policyname = 'chat_messages_select'
  ) then
    create policy chat_messages_select on public.chat_messages
      for select to authenticated
      using (public.is_chat_member(room_id, (select auth.uid())));
  end if;
end $$;

do $$
begin
  alter publication supabase_realtime add table public.chat_messages;
exception when others then
  null;
end $$;

create or replace function public.open_or_create_dm(p_friend_id uuid)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_pair text;
  v_room_id uuid;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if p_friend_id is null or p_friend_id = v_uid then
    raise exception 'invalid_target' using errcode = '22023';
  end if;
  if exists (
    select 1 from public.blocks b
    where (b.blocker = p_friend_id and b.blocked = v_uid)
       or (b.blocker = v_uid and b.blocked = p_friend_id)
  ) then
    raise exception 'blocked' using errcode = '42501';
  end if;
  if not public.are_friends(v_uid, p_friend_id) then
    raise exception 'not_friends' using errcode = '42501';
  end if;

  v_pair := least(v_uid, p_friend_id)::text || ':' || greatest(v_uid, p_friend_id)::text;

  select r.id into v_room_id
  from public.chat_rooms r
  where r.kind = 0 and r.dm_pair = v_pair;

  if v_room_id is null then
    insert into public.chat_rooms (kind, dm_pair, created_by)
    values (0, v_pair, v_uid)
    on conflict (dm_pair) where kind = 0 do nothing
    returning id into v_room_id;

    if v_room_id is null then
      select r.id into v_room_id
      from public.chat_rooms r
      where r.kind = 0 and r.dm_pair = v_pair;
    end if;
  end if;

  insert into public.chat_members (room_id, user_id, role, active)
  values (v_room_id, v_uid, 0, true), (v_room_id, p_friend_id, 0, true)
  on conflict (room_id, user_id) do update set active = true;

  return v_room_id;
end;
$$;

revoke execute on function public.open_or_create_dm(uuid) from public, anon;
grant execute on function public.open_or_create_dm(uuid) to authenticated;

create or replace function public.create_chat_group(
  p_name text,
  p_subtitle text default '',
  p_member_ids uuid[] default '{}'
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_name text;
  v_subtitle text;
  v_room_id uuid;
  v_mid uuid;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  perform public.enforce_rate_limit(v_uid, 'create_group', 20, interval '1 day');

  v_name := left(btrim(coalesce(p_name, '')), 60);
  if char_length(v_name) < 1 then
    raise exception 'invalid_group_name' using errcode = '22023';
  end if;
  v_subtitle := left(btrim(coalesce(p_subtitle, '')), 80);

  insert into public.chat_rooms (kind, name, subtitle, created_by)
  values (1, v_name, v_subtitle, v_uid)
  returning id into v_room_id;

  insert into public.chat_members (room_id, user_id, role, active)
  values (v_room_id, v_uid, 1, true)
  on conflict (room_id, user_id) do update set role = 1, active = true;

  for v_mid in
    select distinct x from unnest(coalesce(p_member_ids, '{}'::uuid[])) as x
    where x is not null and x <> v_uid
  loop
    if public.are_friends(v_uid, v_mid)
       and not exists (
         select 1 from public.blocks b
         where (b.blocker = v_mid and b.blocked = v_uid)
            or (b.blocker = v_uid and b.blocked = v_mid)
       )
    then
      insert into public.chat_members (room_id, user_id, role, active)
      values (v_room_id, v_mid, 0, true)
      on conflict (room_id, user_id) do update set active = true;
    end if;
  end loop;

  return v_room_id;
end;
$$;

revoke execute on function public.create_chat_group(text, text, uuid[]) from public, anon;
grant execute on function public.create_chat_group(text, text, uuid[]) to authenticated;

create or replace function public.add_chat_group_members(
  p_room_id uuid,
  p_member_ids uuid[]
)
returns int
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_kind smallint;
  v_mid uuid;
  v_was_active boolean;
  v_added int := 0;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;

  select r.kind into v_kind from public.chat_rooms r where r.id = p_room_id;
  if not found or v_kind <> 1 then
    raise exception 'group_not_found' using errcode = 'P0002';
  end if;
  if not public.is_chat_member(p_room_id, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  for v_mid in
    select distinct x from unnest(coalesce(p_member_ids, '{}'::uuid[])) as x
    where x is not null and x <> v_uid
  loop
    if not public.are_friends(v_uid, v_mid) then
      continue;
    end if;
    if exists (
      select 1 from public.blocks b
      where (b.blocker = v_mid and b.blocked = v_uid)
         or (b.blocker = v_uid and b.blocked = v_mid)
    ) then
      continue;
    end if;

    select cm.active into v_was_active
    from public.chat_members cm
    where cm.room_id = p_room_id and cm.user_id = v_mid;

    if not found then
      insert into public.chat_members (room_id, user_id, role, active)
      values (p_room_id, v_mid, 0, true);
      v_added := v_added + 1;
    elsif not v_was_active then
      update public.chat_members
      set active = true, joined_at = now()
      where room_id = p_room_id and user_id = v_mid;
      v_added := v_added + 1;
    end if;
  end loop;

  return v_added;
end;
$$;

revoke execute on function public.add_chat_group_members(uuid, uuid[]) from public, anon;
grant execute on function public.add_chat_group_members(uuid, uuid[]) to authenticated;

create or replace function public.update_chat_group(
  p_room_id uuid,
  p_name text,
  p_subtitle text default ''
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_name text;
  v_subtitle text;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if not public.is_chat_member(p_room_id, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  v_name := left(btrim(coalesce(p_name, '')), 60);
  if char_length(v_name) < 1 then
    raise exception 'invalid_group_name' using errcode = '22023';
  end if;
  v_subtitle := left(btrim(coalesce(p_subtitle, '')), 80);

  update public.chat_rooms
  set name = v_name,
      subtitle = v_subtitle
  where id = p_room_id and kind = 1;

  return found;
end;
$$;

revoke execute on function public.update_chat_group(uuid, text, text) from public, anon;
grant execute on function public.update_chat_group(uuid, text, text) to authenticated;

create or replace function public.leave_chat_group(p_room_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;

  if not exists (
    select 1 from public.chat_rooms r where r.id = p_room_id and r.kind = 1
  ) then
    return false;
  end if;

  update public.chat_members
  set active = false
  where room_id = p_room_id
    and user_id = v_uid
    and active = true;

  return found;
end;
$$;

revoke execute on function public.leave_chat_group(uuid) from public, anon;
grant execute on function public.leave_chat_group(uuid) to authenticated;

create or replace function public.list_chat_rooms()
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  with me as (
    select auth.uid() as uid
  ),
  my_rooms as (
    select
      r.id as room_id,
      r.kind,
      r.name,
      r.subtitle,
      r.message_seq,
      r.last_message_at,
      r.last_message_preview,
      cm.last_read_seq
    from me
    join public.chat_members cm on cm.user_id = me.uid and cm.active = true
    join public.chat_rooms r on r.id = cm.room_id
    where me.uid is not null
  ),
  room_members as (
    select
      mr.room_id,
      m.user_id,
      p.username::text as username,
      p.display_name,
      m.role,
      (
        np.state = 1
        and np.updated_at > now() - interval '6 hours'
        and coalesce(t.title, np.raw_title, '') <> ''
        and (
          m.user_id = me.uid
          or (
            public.are_friends(me.uid, m.user_id)
            and p.sharing = 1
            and (p.ghost_until is null or p.ghost_until < now())
            and not exists (
              select 1 from public.blocks b
              where (b.blocker = m.user_id and b.blocked = me.uid)
                 or (b.blocker = me.uid and b.blocked = m.user_id)
            )
          )
        )
      ) as is_live,
      case
        when np.state = 1
          and np.updated_at > now() - interval '6 hours'
          and coalesce(t.title, np.raw_title, '') <> ''
          and (
            m.user_id = me.uid
            or (
              public.are_friends(me.uid, m.user_id)
              and p.sharing = 1
              and (p.ghost_until is null or p.ghost_until < now())
              and not exists (
                select 1 from public.blocks b
                where (b.blocker = m.user_id and b.blocked = me.uid)
                   or (b.blocker = me.uid and b.blocked = m.user_id)
              )
            )
          )
        then coalesce(t.title, np.raw_title, '')
        else null
      end as live_track_title,
      case
        when np.state = 1
          and np.updated_at > now() - interval '6 hours'
          and coalesce(t.title, np.raw_title, '') <> ''
          and (
            m.user_id = me.uid
            or (
              public.are_friends(me.uid, m.user_id)
              and p.sharing = 1
              and (p.ghost_until is null or p.ghost_until < now())
              and not exists (
                select 1 from public.blocks b
                where (b.blocker = m.user_id and b.blocked = me.uid)
                   or (b.blocker = me.uid and b.blocked = m.user_id)
              )
            )
          )
        then coalesce(a.name, np.raw_artist, '')
        else null
      end as live_track_artist
    from me
    join my_rooms mr on true
    join public.chat_members m on m.room_id = mr.room_id and m.active = true
    join public.profiles p on p.id = m.user_id
    left join public.now_playing np on np.user_id = m.user_id
    left join catalog.tracks t on t.id = np.track_id
    left join catalog.artists a on a.id = t.primary_artist_id
  ),
  assembled as (
    select
      mr.room_id,
      mr.last_message_at,
      jsonb_build_object(
        'room_id', mr.room_id,
        'kind', case when mr.kind = 0 then 'dm' else 'group' end,
        'title', case
          when mr.kind = 0 then coalesce(
            (select coalesce(nullif(btrim(rm.display_name), ''), rm.username)
             from room_members rm
             where rm.room_id = mr.room_id and rm.user_id <> me.uid
             limit 1),
            'Direct message'
          )
          else coalesce(nullif(btrim(mr.name), ''), 'Group')
        end,
        'subtitle', case
          when mr.kind = 0 then coalesce(
            (select '@' || rm.username
             from room_members rm
             where rm.room_id = mr.room_id and rm.user_id <> me.uid
             limit 1),
            ''
          )
          else mr.subtitle
        end,
        'peer_user_id', case
          when mr.kind = 0 then (
            select rm.user_id
            from room_members rm
            where rm.room_id = mr.room_id and rm.user_id <> me.uid
            limit 1
          )
          else null
        end,
        'peer_username', case
          when mr.kind = 0 then (
            select rm.username
            from room_members rm
            where rm.room_id = mr.room_id and rm.user_id <> me.uid
            limit 1
          )
          else null
        end,
        'member_count', coalesce((
          select count(*)::int from room_members rm where rm.room_id = mr.room_id
        ), 0),
        'live_count', coalesce((
          select count(*)::int from room_members rm where rm.room_id = mr.room_id and rm.is_live
        ), 0),
        'members', coalesce((
          select jsonb_agg(
            jsonb_build_object(
              'user_id', rm.user_id,
              'username', rm.username,
              'display_name', rm.display_name,
              'role', case when rm.role = 1 then 'admin' else 'member' end,
              'is_live', rm.is_live,
              'live_track_title', rm.live_track_title,
              'live_track_artist', rm.live_track_artist
            )
            order by rm.is_live desc, rm.role desc, lower(rm.username) asc
          )
          from room_members rm
          where rm.room_id = mr.room_id
        ), '[]'::jsonb),
        'unread_count', greatest(0, mr.message_seq - mr.last_read_seq)::int,
        'last_message_at', mr.last_message_at,
        'last_message_preview', mr.last_message_preview
      ) as room_json
    from me
    join my_rooms mr on true
  )
  select coalesce(jsonb_agg(a.room_json order by a.last_message_at desc), '[]'::jsonb)
  from assembled a;
$$;

revoke execute on function public.list_chat_rooms() from public, anon;
grant execute on function public.list_chat_rooms() to authenticated;

create or replace function public.get_chat_messages(
  p_room_id uuid,
  p_before_id bigint default null,
  p_after_id bigint default null,
  p_limit int default 40
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_limit int := greatest(1, least(coalesce(p_limit, 40), 100));
  v_room_seq bigint;
  v_result jsonb;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if not public.is_chat_member(p_room_id, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  if p_before_id is null then
    select r.message_seq into v_room_seq
    from public.chat_rooms r
    where r.id = p_room_id;

    if v_room_seq is not null then
      update public.chat_members
      set last_read_seq = v_room_seq
      where room_id = p_room_id
        and user_id = v_uid
        and last_read_seq < v_room_seq;
    end if;
  end if;

  if p_after_id is not null then
    select coalesce(jsonb_agg(sub.msg_json order by sub.id asc), '[]'::jsonb)
    into v_result
    from (
      select
        m.id,
        jsonb_build_object(
          'id', m.id,
          'room_id', m.room_id,
          'seq', m.seq,
          'sender_id', m.sender_id,
          'sender_username', p.username::text,
          'sender_display_name', p.display_name,
          'body', m.body,
          'track', case
            when m.track_id is not null and t.id is not null then jsonb_build_object(
              'track_id', t.id,
              'title', t.title,
              'artist', coalesce(a.name, ''),
              'album', al.title,
              'cover_url', al.cover_url,
              'duration_ms', t.duration_ms,
              'deezer_id', t.deezer_id,
              'itunes_id', t.itunes_id,
              'itunes_track_url', t.itunes_track_url,
              'isrc', t.isrc
            )
            else m.track_snapshot
          end,
          'created_at', m.created_at
        ) as msg_json
      from public.chat_messages m
      join public.profiles p on p.id = m.sender_id
      left join catalog.tracks t on t.id = m.track_id
      left join catalog.artists a on a.id = t.primary_artist_id
      left join catalog.albums al on al.id = t.album_id
      where m.room_id = p_room_id
        and m.id > p_after_id
      order by m.id asc
      limit v_limit
    ) sub;
  else
    select coalesce(jsonb_agg(sub.msg_json order by sub.id asc), '[]'::jsonb)
    into v_result
    from (
      select
        m.id,
        jsonb_build_object(
          'id', m.id,
          'room_id', m.room_id,
          'seq', m.seq,
          'sender_id', m.sender_id,
          'sender_username', p.username::text,
          'sender_display_name', p.display_name,
          'body', m.body,
          'track', case
            when m.track_id is not null and t.id is not null then jsonb_build_object(
              'track_id', t.id,
              'title', t.title,
              'artist', coalesce(a.name, ''),
              'album', al.title,
              'cover_url', al.cover_url,
              'duration_ms', t.duration_ms,
              'deezer_id', t.deezer_id,
              'itunes_id', t.itunes_id,
              'itunes_track_url', t.itunes_track_url,
              'isrc', t.isrc
            )
            else m.track_snapshot
          end,
          'created_at', m.created_at
        ) as msg_json
      from public.chat_messages m
      join public.profiles p on p.id = m.sender_id
      left join catalog.tracks t on t.id = m.track_id
      left join catalog.artists a on a.id = t.primary_artist_id
      left join catalog.albums al on al.id = t.album_id
      where m.room_id = p_room_id
        and (p_before_id is null or m.id < p_before_id)
      order by m.id desc
      limit v_limit
    ) sub;
  end if;

  return v_result;
end;
$$;

revoke execute on function public.get_chat_messages(uuid, bigint, bigint, int) from public, anon;
grant execute on function public.get_chat_messages(uuid, bigint, bigint, int) to authenticated;

create or replace function public.send_chat_message(
  p_room_id uuid,
  p_body text default '',
  p_track jsonb default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_kind smallint;
  v_body text;
  v_track_id uuid;
  v_track_snapshot jsonb;
  v_preview text;
  v_track_json jsonb := null;
  v_seq bigint;
  v_msg_id bigint;
  v_created_at timestamptz;
  v_sender_username text;
  v_sender_display_name text;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  perform public.enforce_rate_limit(v_uid, 'chat_send', 45, interval '1 minute');

  select r.kind into v_kind from public.chat_rooms r where r.id = p_room_id;
  if not found then
    raise exception 'room_not_found' using errcode = 'P0002';
  end if;
  if not public.is_chat_member(p_room_id, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  if v_kind = 0 and exists (
    select 1
    from public.chat_members cm
    join public.blocks b
      on (b.blocker = cm.user_id and b.blocked = v_uid)
      or (b.blocker = v_uid and b.blocked = cm.user_id)
    where cm.room_id = p_room_id
      and cm.user_id <> v_uid
  ) then
    raise exception 'blocked' using errcode = '42501';
  end if;

  v_body := left(btrim(coalesce(p_body, '')), 1000);
  v_track_id := public._resolve_catalog_track_id(p_track);
  if v_track_id is null then
    v_track_snapshot := public._sanitize_track_json(p_track, false);
  else
    v_track_snapshot := null;
  end if;

  if v_body = '' and v_track_id is null and v_track_snapshot is null then
    raise exception 'empty_message' using errcode = '22023';
  end if;

  if v_track_id is not null then
    select jsonb_build_object(
      'track_id', t.id,
      'title', t.title,
      'artist', coalesce(a.name, ''),
      'album', al.title,
      'cover_url', al.cover_url,
      'duration_ms', t.duration_ms,
      'deezer_id', t.deezer_id,
      'itunes_id', t.itunes_id,
      'itunes_track_url', t.itunes_track_url,
      'isrc', t.isrc
    )
    into v_track_json
    from catalog.tracks t
    left join catalog.artists a on a.id = t.primary_artist_id
    left join catalog.albums al on al.id = t.album_id
    where t.id = v_track_id;
  else
    v_track_json := v_track_snapshot;
  end if;

  if v_body <> '' then
    v_preview := left(v_body, 120);
  else
    v_preview := left(
      '♪ ' || coalesce(v_track_json ->> 'title', 'Track')
        || case
             when coalesce(v_track_json ->> 'artist', '') <> '' then ' · ' || (v_track_json ->> 'artist')
             else ''
           end,
      120
    );
  end if;

  update public.chat_rooms
  set message_seq = message_seq + 1,
      last_message_at = now(),
      last_message_preview = v_preview,
      last_sender_id = v_uid
  where id = p_room_id
  returning message_seq into v_seq;

  insert into public.chat_messages (room_id, seq, sender_id, body, track_id, track_snapshot)
  values (p_room_id, v_seq, v_uid, v_body, v_track_id, v_track_snapshot)
  returning id, created_at into v_msg_id, v_created_at;

  update public.chat_members
  set last_read_seq = greatest(last_read_seq, v_seq)
  where room_id = p_room_id and user_id = v_uid;

  select p.username::text, p.display_name
  into v_sender_username, v_sender_display_name
  from public.profiles p
  where p.id = v_uid;

  return jsonb_build_object(
    'id', v_msg_id,
    'room_id', p_room_id,
    'seq', v_seq,
    'sender_id', v_uid,
    'sender_username', v_sender_username,
    'sender_display_name', v_sender_display_name,
    'body', v_body,
    'track', v_track_json,
    'created_at', v_created_at
  );
end;
$$;

revoke execute on function public.send_chat_message(uuid, text, jsonb) from public, anon;
grant execute on function public.send_chat_message(uuid, text, jsonb) to authenticated;

-- =========================================================================
-- 3. Feed Posts, Reactions & Comments
-- =========================================================================
create table if not exists public.feed_posts (
  id uuid primary key default gen_random_uuid(),
  author_id uuid not null references public.profiles(id),
  group_id uuid references public.chat_rooms(id),
  caption text not null default '' check (char_length(caption) <= 500),
  track_id uuid references catalog.tracks(id),
  track_snapshot jsonb,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  check (char_length(btrim(caption)) > 0 or track_id is not null or track_snapshot is not null)
);

create index if not exists feed_posts_created_idx
  on public.feed_posts (created_at desc) where deleted_at is null;
create index if not exists feed_posts_author_id_idx
  on public.feed_posts (author_id);
create index if not exists feed_posts_group_id_idx
  on public.feed_posts (group_id);
create index if not exists feed_posts_track_id_idx
  on public.feed_posts (track_id);

create table if not exists public.feed_post_reactions (
  post_id uuid not null references public.feed_posts(id),
  user_id uuid not null references public.profiles(id),
  emoji text not null default '' check (emoji in ('', '🔥', '❤️', '🎧', '✨')),
  updated_at timestamptz not null default now(),
  primary key (post_id, user_id)
);

create index if not exists feed_post_reactions_user_id_idx
  on public.feed_post_reactions (user_id);
create index if not exists feed_post_reactions_post_active_idx
  on public.feed_post_reactions (post_id) where emoji <> '';

create table if not exists public.feed_post_comments (
  id bigserial primary key,
  post_id uuid not null references public.feed_posts(id),
  author_id uuid not null references public.profiles(id),
  body text not null check (char_length(btrim(body)) between 1 and 400),
  created_at timestamptz not null default now()
);

create index if not exists feed_post_comments_post_id_idx
  on public.feed_post_comments (post_id, id asc);
create index if not exists feed_post_comments_author_id_idx
  on public.feed_post_comments (author_id);

create or replace function public.can_view_feed_post(p_post_id uuid, p_viewer_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select p_post_id is not null
    and p_viewer_id is not null
    and p_viewer_id = (select auth.uid())
    and exists (
      select 1
      from public.feed_posts fp
      where fp.id = p_post_id
        and fp.deleted_at is null
        and (
          fp.author_id = p_viewer_id
          or (
            not exists (
              select 1 from public.blocks b
              where (b.blocker = fp.author_id and b.blocked = p_viewer_id)
                 or (b.blocker = p_viewer_id and b.blocked = fp.author_id)
            )
            and (
              (fp.group_id is null and public.are_friends(p_viewer_id, fp.author_id))
              or (fp.group_id is not null and public.is_chat_member(fp.group_id, p_viewer_id))
            )
          )
        )
    );
$$;

revoke execute on function public.can_view_feed_post(uuid, uuid) from public, anon;
grant execute on function public.can_view_feed_post(uuid, uuid) to authenticated;

alter table public.feed_posts enable row level security;
alter table public.feed_post_reactions enable row level security;
alter table public.feed_post_comments enable row level security;

revoke all on public.feed_posts, public.feed_post_reactions, public.feed_post_comments from public, anon;
grant select on public.feed_posts, public.feed_post_reactions, public.feed_post_comments to authenticated;

do $$
begin
  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'feed_posts' and policyname = 'feed_posts_select'
  ) then
    create policy feed_posts_select on public.feed_posts
      for select to authenticated
      using (public.can_view_feed_post(id, (select auth.uid())));
  end if;

  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'feed_post_reactions' and policyname = 'feed_post_reactions_select'
  ) then
    create policy feed_post_reactions_select on public.feed_post_reactions
      for select to authenticated
      using (public.can_view_feed_post(post_id, (select auth.uid())));
  end if;

  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'feed_post_comments' and policyname = 'feed_post_comments_select'
  ) then
    create policy feed_post_comments_select on public.feed_post_comments
      for select to authenticated
      using (public.can_view_feed_post(post_id, (select auth.uid())));
  end if;
end $$;

create or replace function public.create_feed_post(
  p_caption text,
  p_track jsonb,
  p_group_id uuid default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_caption text;
  v_track_id uuid;
  v_track_snapshot jsonb;
  v_track_json jsonb := null;
  v_group_name text := null;
  v_post_id uuid;
  v_created_at timestamptz;
  v_author_username text;
  v_author_display_name text;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  perform public.enforce_rate_limit(v_uid, 'feed_post', 30, interval '1 hour');

  if p_group_id is not null then
    select r.name into v_group_name
    from public.chat_rooms r
    where r.id = p_group_id and r.kind = 1;
    if not found then
      raise exception 'group_not_found' using errcode = 'P0002';
    end if;
    if not public.is_chat_member(p_group_id, v_uid) then
      raise exception 'forbidden' using errcode = '42501';
    end if;
  end if;

  v_caption := left(btrim(coalesce(p_caption, '')), 500);
  v_track_id := public._resolve_catalog_track_id(p_track);
  if v_track_id is null then
    v_track_snapshot := public._sanitize_track_json(p_track, false);
  else
    v_track_snapshot := null;
  end if;

  if v_caption = '' and v_track_id is null and v_track_snapshot is null then
    raise exception 'empty_post' using errcode = '22023';
  end if;

  insert into public.feed_posts (author_id, group_id, caption, track_id, track_snapshot)
  values (v_uid, p_group_id, v_caption, v_track_id, v_track_snapshot)
  returning id, created_at into v_post_id, v_created_at;

  if v_track_id is not null then
    select jsonb_build_object(
      'track_id', t.id,
      'title', t.title,
      'artist', coalesce(a.name, ''),
      'album', al.title,
      'cover_url', al.cover_url,
      'duration_ms', t.duration_ms,
      'deezer_id', t.deezer_id,
      'itunes_id', t.itunes_id,
      'itunes_track_url', t.itunes_track_url,
      'isrc', t.isrc
    )
    into v_track_json
    from catalog.tracks t
    left join catalog.artists a on a.id = t.primary_artist_id
    left join catalog.albums al on al.id = t.album_id
    where t.id = v_track_id;
  else
    v_track_json := v_track_snapshot;
  end if;

  select p.username::text, p.display_name
  into v_author_username, v_author_display_name
  from public.profiles p
  where p.id = v_uid;

  return jsonb_build_object(
    'id', v_post_id,
    'author_id', v_uid,
    'author_username', v_author_username,
    'author_display_name', v_author_display_name,
    'group_id', p_group_id,
    'group_name', v_group_name,
    'caption', v_caption,
    'track', v_track_json,
    'created_at', v_created_at,
    'reactions', '[]'::jsonb,
    'comment_count', 0,
    'recent_comments', '[]'::jsonb
  );
end;
$$;

revoke execute on function public.create_feed_post(text, jsonb, uuid) from public, anon;
grant execute on function public.create_feed_post(text, jsonb, uuid) to authenticated;

create or replace function public.list_feed_posts(
  p_group_id uuid default null,
  p_before timestamptz default null,
  p_limit int default 30
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_limit int := greatest(1, least(coalesce(p_limit, 30), 60));
  v_result jsonb;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;

  if p_group_id is not null and not public.is_chat_member(p_group_id, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  with visible_posts as (
    select
      fp.id,
      fp.author_id,
      fp.group_id,
      r.name as group_name,
      fp.caption,
      fp.track_id,
      fp.track_snapshot,
      fp.created_at,
      p.username::text as author_username,
      p.display_name as author_display_name
    from public.feed_posts fp
    join public.profiles p on p.id = fp.author_id
    left join public.chat_rooms r on r.id = fp.group_id
    where fp.deleted_at is null
      and (p_before is null or fp.created_at < p_before)
      and (
        (p_group_id is not null and fp.group_id = p_group_id)
        or (
          p_group_id is null
          and (
            fp.author_id = v_uid
            or (fp.group_id is null and public.are_friends(v_uid, fp.author_id))
            or (fp.group_id is not null and public.is_chat_member(fp.group_id, v_uid))
          )
        )
      )
      and (
        fp.author_id = v_uid
        or not exists (
          select 1 from public.blocks b
          where (b.blocker = fp.author_id and b.blocked = v_uid)
             or (b.blocker = v_uid and b.blocked = fp.author_id)
        )
      )
    order by fp.created_at desc
    limit v_limit
  )
  select coalesce(jsonb_agg(
    jsonb_build_object(
      'id', vp.id,
      'author_id', vp.author_id,
      'author_username', vp.author_username,
      'author_display_name', vp.author_display_name,
      'group_id', vp.group_id,
      'group_name', vp.group_name,
      'caption', vp.caption,
      'track', case
        when vp.track_id is not null and t.id is not null then jsonb_build_object(
          'track_id', t.id,
          'title', t.title,
          'artist', coalesce(a.name, ''),
          'album', al.title,
          'cover_url', al.cover_url,
          'duration_ms', t.duration_ms,
          'deezer_id', t.deezer_id,
          'itunes_id', t.itunes_id,
          'itunes_track_url', t.itunes_track_url,
          'isrc', t.isrc
        )
        else vp.track_snapshot
      end,
      'created_at', vp.created_at,
      'reactions', coalesce((
        select jsonb_agg(
          jsonb_build_object(
            'emoji', rg.emoji,
            'count', rg.cnt,
            'reacted_by_me', rg.reacted_by_me,
            'senders', rg.senders
          )
          order by rg.cnt desc, rg.emoji asc
        )
        from (
          select
            pr.emoji,
            count(*)::int as cnt,
            bool_or(pr.user_id = v_uid) as reacted_by_me,
            jsonb_agg(rp.username::text order by pr.updated_at desc) as senders
          from public.feed_post_reactions pr
          join public.profiles rp on rp.id = pr.user_id
          where pr.post_id = vp.id
            and pr.emoji <> ''
          group by pr.emoji
        ) rg
      ), '[]'::jsonb),
      'comment_count', coalesce((
        select count(*)::int
        from public.feed_post_comments fc
        where fc.post_id = vp.id
      ), 0),
      'recent_comments', coalesce((
        select jsonb_agg(rc.c_json order by rc.id asc)
        from (
          select
            fc.id,
            jsonb_build_object(
              'id', fc.id,
              'author_id', fc.author_id,
              'author_username', cp.username::text,
              'author_display_name', cp.display_name,
              'body', fc.body,
              'created_at', fc.created_at
            ) as c_json
          from public.feed_post_comments fc
          join public.profiles cp on cp.id = fc.author_id
          where fc.post_id = vp.id
          order by fc.id desc
          limit 3
        ) rc
      ), '[]'::jsonb)
    )
    order by vp.created_at desc
  ), '[]'::jsonb)
  into v_result
  from visible_posts vp
  left join catalog.tracks t on t.id = vp.track_id
  left join catalog.artists a on a.id = t.primary_artist_id
  left join catalog.albums al on al.id = t.album_id;

  return v_result;
end;
$$;

revoke execute on function public.list_feed_posts(uuid, timestamptz, int) from public, anon;
grant execute on function public.list_feed_posts(uuid, timestamptz, int) to authenticated;

create or replace function public.toggle_feed_post_reaction(
  p_post_id uuid,
  p_emoji text
)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_cur text;
  v_next text;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if p_emoji not in ('🔥', '❤️', '🎧', '✨') then
    raise exception 'invalid_emoji' using errcode = '22023';
  end if;
  if not public.can_view_feed_post(p_post_id, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  select pr.emoji into v_cur
  from public.feed_post_reactions pr
  where pr.post_id = p_post_id and pr.user_id = v_uid;

  if v_cur = p_emoji then
    v_next := '';
  else
    v_next := p_emoji;
  end if;

  insert into public.feed_post_reactions (post_id, user_id, emoji, updated_at)
  values (p_post_id, v_uid, v_next, now())
  on conflict (post_id, user_id) do update set
    emoji = excluded.emoji,
    updated_at = now();

  return v_next;
end;
$$;

revoke execute on function public.toggle_feed_post_reaction(uuid, text) from public, anon;
grant execute on function public.toggle_feed_post_reaction(uuid, text) to authenticated;

create or replace function public.add_feed_post_comment(
  p_post_id uuid,
  p_body text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_body text;
  v_id bigint;
  v_created_at timestamptz;
  v_username text;
  v_display_name text;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  perform public.enforce_rate_limit(v_uid, 'feed_comment', 60, interval '1 minute');

  if not public.can_view_feed_post(p_post_id, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  v_body := left(btrim(coalesce(p_body, '')), 400);
  if char_length(v_body) < 1 then
    raise exception 'empty_comment' using errcode = '22023';
  end if;

  insert into public.feed_post_comments (post_id, author_id, body)
  values (p_post_id, v_uid, v_body)
  returning id, created_at into v_id, v_created_at;

  select p.username::text, p.display_name
  into v_username, v_display_name
  from public.profiles p
  where p.id = v_uid;

  return jsonb_build_object(
    'id', v_id,
    'author_id', v_uid,
    'author_username', v_username,
    'author_display_name', v_display_name,
    'body', v_body,
    'created_at', v_created_at
  );
end;
$$;

revoke execute on function public.add_feed_post_comment(uuid, text) from public, anon;
grant execute on function public.add_feed_post_comment(uuid, text) to authenticated;

create or replace function public.get_feed_post_comments(p_post_id uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_result jsonb;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if not public.can_view_feed_post(p_post_id, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  select coalesce(jsonb_agg(sub.c_json order by sub.id asc), '[]'::jsonb)
  into v_result
  from (
    select
      fc.id,
      jsonb_build_object(
        'id', fc.id,
        'author_id', fc.author_id,
        'author_username', p.username::text,
        'author_display_name', p.display_name,
        'body', fc.body,
        'created_at', fc.created_at
      ) as c_json
    from public.feed_post_comments fc
    join public.profiles p on p.id = fc.author_id
    where fc.post_id = p_post_id
    order by fc.id asc
    limit 200
  ) sub;

  return v_result;
end;
$$;

revoke execute on function public.get_feed_post_comments(uuid) from public, anon;
grant execute on function public.get_feed_post_comments(uuid) to authenticated;

create or replace function public.delete_feed_post(p_post_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;

  update public.feed_posts
  set deleted_at = now()
  where id = p_post_id
    and author_id = v_uid
    and deleted_at is null;

  return found;
end;
$$;

revoke execute on function public.delete_feed_post(uuid) from public, anon;
grant execute on function public.delete_feed_post(uuid) to authenticated;

-- =========================================================================
-- 4. User Feedback & Ops Alerts
-- =========================================================================
create table if not exists public.user_feedback (
  id bigserial primary key,
  user_id uuid references public.profiles(id),
  username text,
  category text not null default 'idea' check (category in ('idea', 'bug', 'design', 'match', 'other')),
  rating smallint check (rating is null or rating between 1 and 5),
  message text not null check (char_length(btrim(message)) between 3 and 2000),
  platform text not null default 'unknown' check (platform in ('android', 'web', 'unknown')),
  app_version text not null default '',
  metadata jsonb not null default '{}'::jsonb,
  status text not null default 'new' check (status in ('new', 'reviewed', 'planned', 'resolved')),
  github_issue_url text,
  created_at timestamptz not null default now()
);

create index if not exists user_feedback_user_id_idx
  on public.user_feedback (user_id, created_at desc);

alter table public.user_feedback enable row level security;

revoke all on public.user_feedback from public, anon;
grant select on public.user_feedback to authenticated;

do $$
begin
  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'user_feedback' and policyname = 'user_feedback_select_own'
  ) then
    create policy user_feedback_select_own on public.user_feedback
      for select to authenticated
      using (user_id = (select auth.uid()));
  end if;
end $$;

create or replace function public.submit_user_feedback(
  p_category text,
  p_message text,
  p_rating smallint default null,
  p_platform text default 'unknown',
  p_app_version text default '',
  p_metadata jsonb default '{}'::jsonb
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_username text := null;
  v_category text;
  v_message text;
  v_platform text;
  v_app_version text;
  v_metadata jsonb;
  v_row public.user_feedback;
begin
  if v_uid is not null then
    perform public.enforce_rate_limit(v_uid, 'submit_feedback', 15, interval '1 day');
    select p.username::text into v_username
    from public.profiles p
    where p.id = v_uid;
  end if;

  v_category := lower(btrim(coalesce(p_category, 'idea')));
  if v_category not in ('idea', 'bug', 'design', 'match', 'other') then
    raise exception 'invalid_category' using errcode = '22023';
  end if;

  v_message := btrim(coalesce(p_message, ''));
  if char_length(v_message) < 3 or char_length(v_message) > 2000 then
    raise exception 'invalid_message' using errcode = '22023';
  end if;

  if p_rating is not null and (p_rating < 1 or p_rating > 5) then
    raise exception 'invalid_rating' using errcode = '22023';
  end if;

  v_platform := lower(btrim(coalesce(p_platform, 'unknown')));
  if v_platform not in ('android', 'web', 'unknown') then
    v_platform := 'unknown';
  end if;

  v_app_version := left(btrim(coalesce(p_app_version, '')), 64);

  if p_metadata is not null and jsonb_typeof(p_metadata) = 'object' then
    v_metadata := p_metadata;
  else
    v_metadata := '{}'::jsonb;
  end if;

  insert into public.user_feedback (
    user_id, username, category, rating, message, platform, app_version, metadata
  )
  values (
    v_uid, v_username, v_category, p_rating, v_message, v_platform, v_app_version, v_metadata
  )
  returning * into v_row;

  insert into public.ops_alerts (kind, message, metadata)
  values (
    'user_feedback',
    format('[%s] %s', upper(v_row.category), left(v_row.message, 280)),
    jsonb_build_object(
      'feedback_id', v_row.id,
      'category', v_row.category,
      'rating', v_row.rating,
      'platform', v_row.platform,
      'app_version', v_row.app_version,
      'username', v_row.username,
      'message', v_row.message
    )
  );

  return jsonb_build_object(
    'id', v_row.id,
    'category', v_row.category,
    'rating', v_row.rating,
    'message', v_row.message,
    'status', v_row.status,
    'github_issue_url', v_row.github_issue_url,
    'created_at', v_row.created_at
  );
end;
$$;

revoke execute on function public.submit_user_feedback(text, text, smallint, text, text, jsonb) from public;
grant execute on function public.submit_user_feedback(text, text, smallint, text, text, jsonb) to authenticated, anon;

create or replace function public.list_my_feedback()
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce(jsonb_agg(sub.row_json order by sub.created_at desc), '[]'::jsonb)
  from (
    select
      f.created_at,
      jsonb_build_object(
        'id', f.id,
        'category', f.category,
        'rating', f.rating,
        'message', f.message,
        'status', f.status,
        'github_issue_url', f.github_issue_url,
        'created_at', f.created_at
      ) as row_json
    from public.user_feedback f
    where auth.uid() is not null
      and f.user_id = auth.uid()
    order by f.created_at desc
    limit 20
  ) sub;
$$;

revoke execute on function public.list_my_feedback() from public, anon;
grant execute on function public.list_my_feedback() to authenticated;
