begin;
select plan(4);

insert into auth.users (id, email) values ('00000000-0000-0000-0000-000000000010', 'dave@example.test');
insert into public.profiles (id, username) values ('00000000-0000-0000-0000-000000000010', 'dave');

select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000010', true);
set local role authenticated;

-- raw_key matches fixtures/matching-vectors.json
select is(
  encode(public.raw_key('Drake', 'God''s Plan'), 'hex'),
  'a1002eace03f21fefeb0b2d72ea934b6909a1b57a3e230c238ced337b7278a3a',
  'SQL raw_key matches shared vector'
);

-- Monotonic device_seq prevents stale out-of-order overwrites
select public.publish_now_playing('New Track', 'Artist', 200000, 0, 1.0, 1::smallint, 'spotify', 'com.spotify.music', '22222222-2222-2222-2222-222222222222', 10);
select public.publish_now_playing('Stale Track', 'Artist', 200000, 0, 1.0, 1::smallint, 'spotify', 'com.spotify.music', '22222222-2222-2222-2222-222222222222', 9);
select is(
  (select raw_title from public.now_playing where user_id = '00000000-0000-0000-0000-000000000010'),
  'New Track',
  'Stale device_seq must not overwrite newer now_playing'
);

-- p_state = 0 updates state without adding to resolution_queue
select public.publish_now_playing('', '', 0, 0, 0.0, 0::smallint, 'spotify', 'com.spotify.music', '22222222-2222-2222-2222-222222222222', 11);
select is(
  (select state::int from public.now_playing where user_id = '00000000-0000-0000-0000-000000000010'),
  0,
  'Stopped state clears now_playing cleanly'
);

-- report_listens is idempotent on retry
select is(
  public.report_listens(jsonb_build_array(
    jsonb_build_object('played_at', (now() - interval '5 minutes')::text, 'artist', 'Daft Punk', 'title', 'One More Time', 'duration_ms', 320000, 'played_ms', 180000, 'source_app', 'spotify'),
    jsonb_build_object('played_at', (now() - interval '5 minutes')::text, 'artist', 'Daft Punk', 'title', 'One More Time', 'duration_ms', 320000, 'played_ms', 180000, 'source_app', 'spotify')
  )),
  1,
  'Duplicate played_at in report_listens is ignored idempotently'
);

select * from finish();
rollback;
