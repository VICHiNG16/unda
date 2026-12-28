-- Resolution queue atomic helpers, public service_role RPC wrappers, retention, ops monitoring, and guarded pg_cron jobs.

create or replace function catalog.claim_resolution_batch(
  p_raw_key bytea default null,
  p_limit int default 20
)
returns table (
  raw_key bytea,
  raw_artist text,
  raw_title text,
  duration_ms int,
  source_pkg text,
  attempts int
)
language sql
security definer
set search_path = ''
as $$
  with candidates as (
    select q.raw_key
    from catalog.resolution_queue q
    where (p_raw_key is null or q.raw_key = p_raw_key)
      and q.next_attempt_at <= now()
      and (q.status = 'pending' or (q.status = 'working' and q.locked_until < now()))
    order by q.seen_count desc, q.created_at asc
    limit greatest(1, least(p_limit, 50))
    for update skip locked
  )
  update catalog.resolution_queue q
  set status = 'working',
      locked_until = now() + interval '30 seconds',
      attempts = q.attempts + 1
  from candidates c
  where q.raw_key = c.raw_key
  returning q.raw_key, q.raw_artist, q.raw_title, q.duration_ms, q.source_pkg, q.attempts;
$$;

create or replace function catalog.apply_resolved_track(
  p_raw_key bytea,
  p_confidence real,
  p_source smallint,
  p_title text,
  p_title_norm text,
  p_duration_ms int,
  p_isrc text,
  p_explicit boolean,
  p_artist_name text,
  p_artist_norm text,
  p_artist_image_url text,
  p_artist_deezer_id bigint,
  p_artist_itunes_id bigint,
  p_album_title text,
  p_album_cover_url text,
  p_album_deezer_id bigint,
  p_album_itunes_id bigint,
  p_track_deezer_id bigint,
  p_track_itunes_id bigint,
  p_itunes_track_url text
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_artist_id uuid;
  v_album_id uuid;
  v_track_id uuid;
begin
  if p_artist_deezer_id is not null then
    insert into catalog.artists (name, name_norm, image_url, deezer_id, itunes_id)
    values (p_artist_name, p_artist_norm, p_artist_image_url, p_artist_deezer_id, p_artist_itunes_id)
    on conflict (deezer_id) do update set
      name = excluded.name,
      image_url = coalesce(excluded.image_url, catalog.artists.image_url)
    returning id into v_artist_id;
  elsif p_artist_itunes_id is not null then
    insert into catalog.artists (name, name_norm, image_url, itunes_id)
    values (p_artist_name, p_artist_norm, p_artist_image_url, p_artist_itunes_id)
    on conflict (itunes_id) do update set name = excluded.name
    returning id into v_artist_id;
  else
    insert into catalog.artists (name, name_norm, image_url)
    values (p_artist_name, p_artist_norm, p_artist_image_url)
    returning id into v_artist_id;
  end if;

  if p_album_title is not null then
    if p_album_deezer_id is not null then
      insert into catalog.albums (title, cover_url, deezer_id, itunes_id)
      values (p_album_title, p_album_cover_url, p_album_deezer_id, p_album_itunes_id)
      on conflict (deezer_id) do update set
        cover_url = coalesce(excluded.cover_url, catalog.albums.cover_url)
      returning id into v_album_id;
    elsif p_album_itunes_id is not null then
      insert into catalog.albums (title, cover_url, itunes_id)
      values (p_album_title, p_album_cover_url, p_album_itunes_id)
      on conflict (itunes_id) do update set
        cover_url = coalesce(excluded.cover_url, catalog.albums.cover_url)
      returning id into v_album_id;
    end if;
  end if;

  if p_isrc is not null then
    select id into v_track_id from catalog.tracks where isrc = p_isrc limit 1;
  end if;

  if v_track_id is not null then
    update catalog.tracks set
      deezer_id = coalesce(catalog.tracks.deezer_id, p_track_deezer_id),
      itunes_id = coalesce(catalog.tracks.itunes_id, p_track_itunes_id),
      itunes_track_url = coalesce(catalog.tracks.itunes_track_url, p_itunes_track_url)
    where id = v_track_id;
  elsif p_track_deezer_id is not null then
    insert into catalog.tracks (
      title, title_norm, duration_ms, isrc, explicit, album_id, primary_artist_id,
      deezer_id, itunes_id, itunes_track_url
    )
    values (
      p_title, p_title_norm, p_duration_ms, p_isrc, p_explicit, v_album_id, v_artist_id,
      p_track_deezer_id, p_track_itunes_id, p_itunes_track_url
    )
    on conflict (deezer_id) do update set
      isrc = coalesce(catalog.tracks.isrc, excluded.isrc),
      itunes_id = coalesce(catalog.tracks.itunes_id, excluded.itunes_id)
    returning id into v_track_id;
  elsif p_track_itunes_id is not null then
    insert into catalog.tracks (
      title, title_norm, duration_ms, isrc, explicit, album_id, primary_artist_id,
      itunes_id, itunes_track_url
    )
    values (
      p_title, p_title_norm, p_duration_ms, p_isrc, p_explicit, v_album_id, v_artist_id,
      p_track_itunes_id, p_itunes_track_url
    )
    on conflict (itunes_id) do update set
      isrc = coalesce(catalog.tracks.isrc, excluded.isrc)
    returning id into v_track_id;
  end if;

  insert into catalog.track_artists (track_id, artist_id, role, position)
  values (v_track_id, v_artist_id, 0, 0)
  on conflict do nothing;

  insert into catalog.track_aliases (raw_key, track_id, confidence, source)
  values (p_raw_key, v_track_id, p_confidence, p_source)
  on conflict (raw_key) do nothing;

  update public.now_playing set track_id = v_track_id
  where raw_key = p_raw_key and track_id is null;

  update public.listens
  set track_id = v_track_id, raw_key = null, raw_artist = null, raw_title = null
  where raw_key = p_raw_key and track_id is null;

  delete from catalog.resolution_queue where raw_key = p_raw_key;
  return v_track_id;
end;
$$;

create or replace function catalog.mark_resolution_failed(
  p_raw_key bytea,
  p_attempts int,
  p_error text,
  p_retryable boolean default false
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_delay interval;
begin
  if p_retryable then
    v_delay := interval '2 minutes' * least(p_attempts, 10);
    update catalog.resolution_queue
    set status = 'pending',
        locked_until = null,
        last_error = left(p_error, 300),
        next_attempt_at = now() + v_delay
    where raw_key = p_raw_key;
  else
    v_delay := case
      when p_attempts <= 1 then interval '1 hour'
      when p_attempts = 2 then interval '6 hours'
      when p_attempts = 3 then interval '24 hours'
      else interval '7 days'
    end;
    update catalog.resolution_queue
    set status = 'unresolved',
        locked_until = null,
        last_error = left(p_error, 300),
        next_attempt_at = now() + v_delay
    where raw_key = p_raw_key;
  end if;
end;
$$;

-- Public wrappers for Edge Functions (default PostgREST exposed schema = public).
-- Strictly locked down to service_role ONLY.
create or replace function public.service_claim_resolution_batch(
  p_raw_key bytea default null,
  p_limit int default 20
)
returns table (
  raw_key bytea,
  raw_artist text,
  raw_title text,
  duration_ms int,
  source_pkg text,
  attempts int
)
language sql
security definer
set search_path = ''
as $$
  select * from catalog.claim_resolution_batch(p_raw_key, p_limit);
$$;

create or replace function public.service_apply_resolved_track(
  p_raw_key bytea,
  p_confidence real,
  p_source smallint,
  p_title text,
  p_title_norm text,
  p_duration_ms int,
  p_isrc text,
  p_explicit boolean,
  p_artist_name text,
  p_artist_norm text,
  p_artist_image_url text,
  p_artist_deezer_id bigint,
  p_artist_itunes_id bigint,
  p_album_title text,
  p_album_cover_url text,
  p_album_deezer_id bigint,
  p_album_itunes_id bigint,
  p_track_deezer_id bigint,
  p_track_itunes_id bigint,
  p_itunes_track_url text
)
returns uuid
language sql
security definer
set search_path = ''
as $$
  select catalog.apply_resolved_track(
    p_raw_key, p_confidence, p_source, p_title, p_title_norm, p_duration_ms,
    p_isrc, p_explicit, p_artist_name, p_artist_norm, p_artist_image_url,
    p_artist_deezer_id, p_artist_itunes_id, p_album_title, p_album_cover_url,
    p_album_deezer_id, p_album_itunes_id, p_track_deezer_id, p_track_itunes_id,
    p_itunes_track_url
  );
$$;

create or replace function public.service_mark_resolution_failed(
  p_raw_key bytea,
  p_attempts int,
  p_error text,
  p_retryable boolean default false
)
returns void
language sql
security definer
set search_path = ''
as $$
  select catalog.mark_resolution_failed(p_raw_key, p_attempts, p_error, p_retryable);
$$;

revoke execute on function catalog.claim_resolution_batch(bytea, int) from public, authenticated, anon;
revoke execute on function catalog.apply_resolved_track(bytea, real, smallint, text, text, int, text, boolean, text, text, text, bigint, bigint, text, text, bigint, bigint, bigint, bigint, text) from public, authenticated, anon;
revoke execute on function catalog.mark_resolution_failed(bytea, int, text, boolean) from public, authenticated, anon;

revoke execute on function public.service_claim_resolution_batch(bytea, int) from public, authenticated, anon;
grant execute on function public.service_claim_resolution_batch(bytea, int) to service_role;

revoke execute on function public.service_apply_resolved_track(bytea, real, smallint, text, text, int, text, boolean, text, text, text, bigint, bigint, text, text, bigint, bigint, bigint, bigint, text) from public, authenticated, anon;
grant execute on function public.service_apply_resolved_track(bytea, real, smallint, text, text, int, text, boolean, text, text, text, bigint, bigint, text, text, bigint, bigint, bigint, bigint, text) to service_role;

revoke execute on function public.service_mark_resolution_failed(bytea, int, text, boolean) from public, authenticated, anon;
grant execute on function public.service_mark_resolution_failed(bytea, int, text, boolean) to service_role;

-- Ops view (security_invoker = true so RLS is respected).
create or replace view catalog.resolution_stats
with (security_invoker = true) as
select
  source_pkg,
  count(*) filter (where status = 'unresolved') as unresolved_count,
  count(*) filter (where status = 'pending') as pending_count,
  sum(seen_count) as total_misses
from catalog.resolution_queue
group by source_pkg;

-- Retention & cleanup functions (service_role / pg_cron only).
create or replace function public.run_listens_retention()
returns int
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_deleted int := 0;
begin
  insert into public.user_artist_daily (user_id, day, artist_id, plays)
  select l.user_id, (l.played_at at time zone 'UTC')::date, t.primary_artist_id, count(*)::int
  from public.listens l
  join public.profiles p on p.id = l.user_id
  join catalog.tracks t on t.id = l.track_id
  where l.played_at < now() - make_interval(days => p.history_days)
  group by 1, 2, 3
  on conflict (user_id, day, artist_id) do update
    set plays = public.user_artist_daily.plays + excluded.plays;

  with doomed as (
    select l.user_id, l.played_at
    from public.listens l
    join public.profiles p on p.id = l.user_id
    where l.played_at < now() - make_interval(days => p.history_days)
    limit 10000
  )
  delete from public.listens l
  using doomed d
  where l.user_id = d.user_id and l.played_at = d.played_at;

  get diagnostics v_deleted = row_count;
  return v_deleted;
end;
$$;

create or replace function public.cleanup_stale_now_playing()
returns int
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_count int;
begin
  update public.now_playing
  set state = 0, expected_end_at = null
  where state <> 0 and updated_at < now() - interval '6 hours';
  get diagnostics v_count = row_count;
  return v_count;
end;
$$;

create or replace function public.check_db_size_alert()
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_bytes bigint := pg_database_size(current_database());
  v_mb numeric := round(v_bytes / 1048576.0, 1);
begin
  if v_mb > 350 then
    insert into public.ops_alerts (kind, message, metadata)
    values (
      'db_size_warning',
      format('Database size is %s MB (threshold: 350 MB of 500 MB free tier).', v_mb),
      jsonb_build_object('size_mb', v_mb)
    );
  end if;
end;
$$;

revoke execute on function public.run_listens_retention() from public, authenticated, anon;
grant execute on function public.run_listens_retention() to service_role;
revoke execute on function public.cleanup_stale_now_playing() from public, authenticated, anon;
grant execute on function public.cleanup_stale_now_playing() to service_role;
revoke execute on function public.check_db_size_alert() from public, authenticated, anon;
grant execute on function public.check_db_size_alert() to service_role;

do $$
begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('retention_listens', '0 3 * * *', 'select public.run_listens_retention();');
    perform cron.schedule('stale_now_playing', '*/15 * * * *', 'select public.cleanup_stale_now_playing();');
    perform cron.schedule('db_size_alert', '0 6 * * *', 'select public.check_db_size_alert();');
  end if;
end;
$$;
