-- Indie Developer Console Telemetry Migration
-- 1. public.admin_resolve_all_ops_alerts()
-- 2. Expanded public.get_admin_dashboard() with:
--    - Extended growth/activity metrics (7d/30d/24h, friendships)
--    - Real Postgres storage telemetry (500 MB free-tier limit, per-table bytes & row counts, catalog queue health)
--    - 14-day daily activity series
--    - Platform listening breakdown
--    - Live right now sessions inspector
--    - Enriched recent users (last_active_at, listen_count)
--
-- Purely additive function updates. Pinned search_path = '', SECURITY DEFINER,
-- strict admin authorization via public.is_admin().

create or replace function public.admin_resolve_all_ops_alerts()
returns int
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_count int := 0;
begin
  if (select auth.uid()) is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if not public.is_admin() then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  update public.ops_alerts
  set resolved = true
  where resolved = false;

  get diagnostics v_count = row_count;
  return v_count;
end;
$$;

revoke execute on function public.admin_resolve_all_ops_alerts() from public, anon;
grant execute on function public.admin_resolve_all_ops_alerts() to authenticated;

create or replace function public.get_admin_dashboard()
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_metrics jsonb;
  v_storage jsonb;
  v_tables jsonb;
  v_catalog jsonb;
  v_daily_activity jsonb;
  v_platform_split jsonb;
  v_live_sessions jsonb;
  v_feedback jsonb;
  v_match_reports jsonb;
  v_ops_alerts jsonb;
  v_recent_users jsonb;
  v_app_config jsonb;
begin
  if (select auth.uid()) is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if not public.is_admin() then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  select jsonb_build_object(
    'total_users', (select count(*)::int from public.profiles),
    'new_users_7d', (
      select count(*)::int
      from public.profiles p
      where p.created_at >= now() - interval '7 days'
    ),
    'active_24h', (
      select count(*)::int
      from public.now_playing np
      where np.updated_at >= now() - interval '24 hours'
    ),
    'active_7d', (
      select count(distinct user_id)::int
      from (
        select l.user_id
        from public.listens l
        where l.played_at >= now() - interval '7 days'
        union
        select np.user_id
        from public.now_playing np
        where np.updated_at >= now() - interval '7 days'
      ) u7
    ),
    'active_30d', (
      select count(distinct user_id)::int
      from (
        select l.user_id
        from public.listens l
        where l.played_at >= now() - interval '30 days'
        union
        select np.user_id
        from public.now_playing np
        where np.updated_at >= now() - interval '30 days'
        union
        select p.id as user_id
        from public.profiles p
        where p.created_at >= now() - interval '30 days'
      ) u30
    ),
    'live_now', (
      select count(*)::int
      from public.now_playing np
      where np.state = 1
        and np.updated_at >= now() - interval '5 minutes'
    ),
    'total_listens', (select count(*)::int from public.listens),
    'listens_24h', (
      select count(*)::int
      from public.listens l
      where l.played_at >= now() - interval '24 hours'
    ),
    'listens_7d', (
      select count(*)::int
      from public.listens l
      where l.played_at >= now() - interval '7 days'
    ),
    'total_rooms', (select count(*)::int from public.chat_rooms),
    'total_groups', (select count(*)::int from public.chat_rooms where kind = 1),
    'total_messages', (select count(*)::int from public.chat_messages),
    'messages_24h', (
      select count(*)::int
      from public.chat_messages cm
      where cm.created_at >= now() - interval '24 hours'
    ),
    'messages_7d', (
      select count(*)::int
      from public.chat_messages cm
      where cm.created_at >= now() - interval '7 days'
    ),
    'total_posts', (
      select count(*)::int
      from public.feed_posts fp
      where fp.deleted_at is null
    ),
    'posts_7d', (
      select count(*)::int
      from public.feed_posts fp
      where fp.deleted_at is null
        and fp.created_at >= now() - interval '7 days'
    ),
    'friendships_count', (select (count(*) / 2)::int from public.friend_edges),
    'open_feedback', (
      select count(*)::int
      from public.user_feedback uf
      where uf.status <> 'resolved'
    ),
    'open_alerts', (
      select count(*)::int
      from public.ops_alerts oa
      where oa.resolved = false
    ),
    'match_reports_count', (select count(*)::int from public.match_reports)
  )
  into v_metrics;

  select coalesce(jsonb_agg(jsonb_build_object(
    'name', rel,
    'bytes', bytes,
    'row_count', row_count
  ) order by bytes desc, rel asc), '[]'::jsonb)
  into v_tables
  from (
    select
      rel,
      pg_catalog.pg_total_relation_size(rel::regclass)::bigint as bytes,
      case rel
        when 'public.listens' then (select count(*)::int from public.listens)
        when 'public.chat_messages' then (select count(*)::int from public.chat_messages)
        when 'public.now_playing' then (select count(*)::int from public.now_playing)
        when 'catalog.tracks' then (select count(*)::int from catalog.tracks)
        when 'catalog.track_aliases' then (select count(*)::int from catalog.track_aliases)
        when 'catalog.artists' then (select count(*)::int from catalog.artists)
        when 'catalog.albums' then (select count(*)::int from catalog.albums)
        when 'catalog.resolution_queue' then (select count(*)::int from catalog.resolution_queue)
        when 'public.feed_posts' then (select count(*)::int from public.feed_posts)
        when 'public.profiles' then (select count(*)::int from public.profiles)
        when 'public.user_feedback' then (select count(*)::int from public.user_feedback)
        when 'public.ops_alerts' then (select count(*)::int from public.ops_alerts)
        when 'public.rate_limits' then (select count(*)::int from public.rate_limits)
        else 0
      end as row_count
    from unnest(array[
      'public.listens',
      'public.chat_messages',
      'public.now_playing',
      'catalog.tracks',
      'catalog.track_aliases',
      'catalog.artists',
      'catalog.albums',
      'catalog.resolution_queue',
      'public.feed_posts',
      'public.profiles',
      'public.user_feedback',
      'public.ops_alerts',
      'public.rate_limits'
    ]) as rel
  ) tq;

  select jsonb_build_object(
    'tracks', (select count(*)::int from catalog.tracks),
    'artists', (select count(*)::int from catalog.artists),
    'albums', (select count(*)::int from catalog.albums),
    'aliases', (select count(*)::int from catalog.track_aliases),
    'queue_pending', (
      select count(*)::int
      from catalog.resolution_queue rq
      where rq.status = 'pending'
    ),
    'queue_failed', (
      select count(*)::int
      from catalog.resolution_queue rq
      where rq.status not in ('pending', 'resolved', 'done')
        and coalesce(rq.last_error, '') <> ''
    ),
    'last_error', (
      select rq.last_error
      from catalog.resolution_queue rq
      where coalesce(rq.last_error, '') <> ''
      order by rq.created_at desc
      limit 1
    )
  )
  into v_catalog;

  select jsonb_build_object(
    'db_size_bytes', pg_catalog.pg_database_size(pg_catalog.current_database())::bigint,
    'db_limit_bytes', 524288000::bigint,
    'mau_limit', 50000,
    'realtime_limit', 200,
    'tables', v_tables,
    'catalog', v_catalog
  )
  into v_storage;

  select coalesce(jsonb_agg(jsonb_build_object(
    'day', to_char(d::date, 'MM-DD'),
    'listens', coalesce(ld.cnt, 0),
    'active_users', coalesce(ld.users, 0),
    'new_users', coalesce(nu.cnt, 0)
  ) order by d asc), '[]'::jsonb)
  into v_daily_activity
  from generate_series(current_date - 13, current_date, interval '1 day') as d
  left join (
    select
      (l.played_at at time zone 'UTC')::date as day_key,
      count(*)::int as cnt,
      count(distinct l.user_id)::int as users
    from public.listens l
    where l.played_at >= (current_date - 13)::timestamptz
    group by 1
  ) ld on ld.day_key = d::date
  left join (
    select
      (p.created_at at time zone 'UTC')::date as day_key,
      count(*)::int as cnt
    from public.profiles p
    where p.created_at >= (current_date - 13)::timestamptz
    group by 1
  ) nu on nu.day_key = d::date;

  select coalesce(jsonb_agg(jsonb_build_object(
    'source_app', source_app,
    'plays', plays
  ) order by plays desc), '[]'::jsonb)
  into v_platform_split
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
    group by 1
    order by plays desc
    limit 8
  ) ps;

  select coalesce(jsonb_agg(row_json order by updated_at desc), '[]'::jsonb)
  into v_live_sessions
  from (
    select
      np.updated_at,
      jsonb_build_object(
        'user_id', np.user_id,
        'username', p.username::text,
        'display_name', p.display_name,
        'title', coalesce(t.title, np.raw_title, ''),
        'artist', coalesce(a.name, np.raw_artist, ''),
        'source_app', coalesce(np.source_app, 'other'),
        'state', np.state,
        'updated_at', np.updated_at
      ) as row_json
    from public.now_playing np
    join public.profiles p on p.id = np.user_id
    left join catalog.tracks t on t.id = np.track_id
    left join catalog.artists a on a.id = t.primary_artist_id
    where coalesce(t.title, np.raw_title, '') <> ''
    order by np.updated_at desc
    limit 20
  ) ls;

  select coalesce(jsonb_agg(row_json order by created_at desc), '[]'::jsonb)
  into v_feedback
  from (
    select
      uf.created_at,
      jsonb_build_object(
        'id', uf.id,
        'user_id', uf.user_id,
        'username', coalesce(uf.username, p.username::text, 'unknown'),
        'category', uf.category,
        'rating', uf.rating,
        'message', uf.message,
        'platform', uf.platform,
        'app_version', uf.app_version,
        'status', uf.status,
        'github_issue_url', uf.github_issue_url,
        'created_at', uf.created_at
      ) as row_json
    from public.user_feedback uf
    left join public.profiles p on p.id = uf.user_id
    order by uf.created_at desc
    limit 80
  ) fb;

  select coalesce(jsonb_agg(row_json order by created_at desc), '[]'::jsonb)
  into v_match_reports
  from (
    select
      mr.created_at,
      jsonb_build_object(
        'id', mr.id,
        'reporter_username', coalesce(p.username::text, 'unknown'),
        'raw_artist', coalesce(mr.raw_artist, ''),
        'raw_title', coalesce(mr.raw_title, ''),
        'note', coalesce(mr.note, ''),
        'created_at', mr.created_at
      ) as row_json
    from public.match_reports mr
    left join public.profiles p on p.id = mr.reporter_id
    order by mr.created_at desc
    limit 50
  ) mrq;

  select coalesce(jsonb_agg(row_json order by resolved asc, created_at desc), '[]'::jsonb)
  into v_ops_alerts
  from (
    select
      oa.resolved,
      oa.created_at,
      jsonb_build_object(
        'id', oa.id,
        'kind', oa.kind,
        'message', oa.message,
        'metadata', coalesce(oa.metadata, '{}'::jsonb),
        'resolved', oa.resolved,
        'created_at', oa.created_at
      ) as row_json
    from public.ops_alerts oa
    order by oa.resolved asc, oa.created_at desc
    limit 60
  ) oaq;

  select coalesce(jsonb_agg(row_json order by created_at desc), '[]'::jsonb)
  into v_recent_users
  from (
    select
      p.created_at,
      jsonb_build_object(
        'id', p.id,
        'username', p.username::text,
        'display_name', p.display_name,
        'email', coalesce(u.email, ''),
        'sharing', p.sharing,
        'created_at', p.created_at,
        'last_active_at', np.updated_at,
        'listen_count', (select count(*)::int from public.listens l where l.user_id = p.id)
      ) as row_json
    from public.profiles p
    left join auth.users u on u.id = p.id
    left join public.now_playing np on np.user_id = p.id
    order by p.created_at desc
    limit 100
  ) ru;

  select coalesce((
    select jsonb_build_object(
      'min_supported_version', ac.min_supported_version,
      'kill_switch', ac.kill_switch,
      'kill_switch_message', ac.kill_switch_message
    )
    from public.app_config ac
    order by ac.id asc
    limit 1
  ), jsonb_build_object(
    'min_supported_version', 1,
    'kill_switch', false,
    'kill_switch_message', null
  ))
  into v_app_config;

  return jsonb_build_object(
    'metrics', v_metrics,
    'storage', v_storage,
    'daily_activity', v_daily_activity,
    'platform_split', v_platform_split,
    'live_sessions', v_live_sessions,
    'feedback', v_feedback,
    'match_reports', v_match_reports,
    'ops_alerts', v_ops_alerts,
    'recent_users', v_recent_users,
    'app_config', v_app_config
  );
end;
$$;

revoke execute on function public.get_admin_dashboard() from public, anon;
grant execute on function public.get_admin_dashboard() to authenticated;
