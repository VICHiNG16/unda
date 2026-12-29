-- Admin Dashboard & Shareable Profile Links Migration
-- 1. public.admin_users + public.is_admin()
-- 2. Admin RPCs: get_admin_dashboard, admin_update_feedback_status,
--    admin_resolve_ops_alert, admin_update_app_config
-- 3. Public shareable profile RPC: get_profile_by_username
--
-- Purely additive schema changes. Pinned search_path = '', SECURITY DEFINER,
-- strict admin authorization checked against auth.users.email and public.admin_users.

-- =========================================================================
-- 1. Admin Users Registry & Helper
-- =========================================================================
create table if not exists public.admin_users (
  user_id uuid primary key references auth.users(id),
  email text not null,
  note text not null default '',
  created_at timestamptz not null default now()
);

alter table public.admin_users enable row level security;
revoke all on public.admin_users from public, anon, authenticated;

insert into public.admin_users (user_id, email, note)
select u.id, lower(u.email), 'Primary owner admin'
from auth.users u
where lower(u.email) = 'caluianu.andrei123@gmail.com'
on conflict (user_id) do update
  set email = excluded.email;

create or replace function public.is_admin()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select (select auth.uid()) is not null
    and (
      exists (
        select 1
        from public.admin_users au
        where au.user_id = (select auth.uid())
      )
      or exists (
        select 1
        from auth.users u
        where u.id = (select auth.uid())
          and lower(coalesce(u.email, '')) = 'caluianu.andrei123@gmail.com'
      )
    );
$$;

revoke execute on function public.is_admin() from public, anon;
grant execute on function public.is_admin() to authenticated;

-- =========================================================================
-- 2. Admin Dashboard RPCs
-- =========================================================================
create or replace function public.get_admin_dashboard()
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_metrics jsonb;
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
    'active_24h', (
      select count(*)::int
      from public.now_playing np
      where np.updated_at >= now() - interval '24 hours'
    ),
    'active_7d', (
      select count(distinct l.user_id)::int
      from public.listens l
      where l.played_at >= now() - interval '7 days'
    ),
    'live_now', (
      select count(*)::int
      from public.now_playing np
      where np.state = 1
        and np.updated_at >= now() - interval '5 minutes'
    ),
    'total_listens', (select count(*)::int from public.listens),
    'total_rooms', (select count(*)::int from public.chat_rooms),
    'total_groups', (select count(*)::int from public.chat_rooms where kind = 1),
    'total_messages', (select count(*)::int from public.chat_messages),
    'total_posts', (
      select count(*)::int
      from public.feed_posts fp
      where fp.deleted_at is null
    ),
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
    limit 60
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
    limit 40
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
    limit 40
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
        'created_at', p.created_at
      ) as row_json
    from public.profiles p
    left join auth.users u on u.id = p.id
    order by p.created_at desc
    limit 30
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

create or replace function public.admin_update_feedback_status(
  p_feedback_id bigint,
  p_status text
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_status text := lower(btrim(coalesce(p_status, '')));
begin
  if (select auth.uid()) is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if not public.is_admin() then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  if v_status not in ('new', 'reviewed', 'planned', 'resolved') then
    raise exception 'invalid_status' using errcode = '22023';
  end if;

  update public.user_feedback
  set status = v_status
  where id = p_feedback_id;

  if not found then
    return false;
  end if;

  if v_status = 'resolved' then
    update public.ops_alerts
    set resolved = true
    where kind = 'user_feedback'
      and resolved = false
      and (
        (metadata ->> 'feedback_id') = p_feedback_id::text
        or (metadata ->> 'id') = p_feedback_id::text
      );
  end if;

  return true;
end;
$$;

revoke execute on function public.admin_update_feedback_status(bigint, text) from public, anon;
grant execute on function public.admin_update_feedback_status(bigint, text) to authenticated;

create or replace function public.admin_resolve_ops_alert(p_alert_id bigint)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
begin
  if (select auth.uid()) is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if not public.is_admin() then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  update public.ops_alerts
  set resolved = true
  where id = p_alert_id;

  return found;
end;
$$;

revoke execute on function public.admin_resolve_ops_alert(bigint) from public, anon;
grant execute on function public.admin_resolve_ops_alert(bigint) to authenticated;

create or replace function public.admin_update_app_config(
  p_min_supported_version int,
  p_kill_switch boolean,
  p_kill_switch_message text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_min int := greatest(1, coalesce(p_min_supported_version, 1));
  v_kill boolean := coalesce(p_kill_switch, false);
  v_msg text := nullif(left(btrim(coalesce(p_kill_switch_message, '')), 300), '');
  v_id int;
begin
  if (select auth.uid()) is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if not public.is_admin() then
    raise exception 'forbidden' using errcode = '42501';
  end if;

  select ac.id into v_id
  from public.app_config ac
  order by ac.id asc
  limit 1;

  if v_id is null then
    insert into public.app_config (id, min_supported_version, kill_switch, kill_switch_message, updated_at)
    values (1, v_min, v_kill, v_msg, now())
    returning id into v_id;
  else
    update public.app_config
    set min_supported_version = v_min,
        kill_switch = v_kill,
        kill_switch_message = v_msg,
        updated_at = now()
    where id = v_id;
  end if;

  return jsonb_build_object(
    'min_supported_version', v_min,
    'kill_switch', v_kill,
    'kill_switch_message', v_msg
  );
end;
$$;

revoke execute on function public.admin_update_app_config(int, boolean, text) from public, anon;
grant execute on function public.admin_update_app_config(int, boolean, text) to authenticated;

-- =========================================================================
-- 3. Shareable Profile Card RPC (no private listening history exposed)
-- =========================================================================
create or replace function public.get_profile_by_username(p_username text)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_clean text := lower(btrim(regexp_replace(coalesce(p_username, ''), '^@+', '')));
  v_profile public.profiles;
  v_is_self boolean := false;
  v_is_friend boolean := false;
  v_req_status text := 'none';
  v_low uuid;
  v_high uuid;
  v_req_by uuid;
begin
  if v_clean = '' then
    raise exception 'user_not_found' using errcode = 'P0002';
  end if;

  select *
  into v_profile
  from public.profiles p
  where lower(p.username::text) = v_clean
  limit 1;

  if not found then
    raise exception 'user_not_found' using errcode = 'P0002';
  end if;

  if v_uid is not null then
    if exists (
      select 1
      from public.blocks b
      where b.blocker = v_profile.id and b.blocked = v_uid
    ) then
      raise exception 'user_not_found' using errcode = 'P0002';
    end if;

    v_is_self := (v_uid = v_profile.id);
    if not v_is_self then
      v_is_friend := public.are_friends(v_uid, v_profile.id);
      if not v_is_friend then
        v_low := least(v_uid, v_profile.id);
        v_high := greatest(v_uid, v_profile.id);
        select fr.requested_by
        into v_req_by
        from public.friend_requests fr
        where fr.user_low = v_low and fr.user_high = v_high
        limit 1;
        if found then
          v_req_status := case when v_req_by = v_uid then 'outgoing' else 'incoming' end;
        end if;
      end if;
    end if;
  end if;

  return jsonb_build_object(
    'id', v_profile.id,
    'username', v_profile.username::text,
    'display_name', v_profile.display_name,
    'bio', coalesce(v_profile.bio, ''),
    'anthem_track', v_profile.anthem_track,
    'favorite_tracks', coalesce(v_profile.favorite_tracks, '[]'::jsonb),
    'is_self', v_is_self,
    'is_friend', v_is_friend,
    'request_status', v_req_status
  );
end;
$$;

revoke execute on function public.get_profile_by_username(text) from public;
grant execute on function public.get_profile_by_username(text) to anon, authenticated;
