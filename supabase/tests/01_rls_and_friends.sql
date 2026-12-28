begin;
select plan(6);

-- Create 3 test auth users
insert into auth.users (id, email) values
  ('00000000-0000-0000-0000-000000000001', 'alice@example.test'),
  ('00000000-0000-0000-0000-000000000002', 'bob@example.test'),
  ('00000000-0000-0000-0000-000000000003', 'charlie@example.test');

insert into public.profiles (id, username) values
  ('00000000-0000-0000-0000-000000000001', 'alice'),
  ('00000000-0000-0000-0000-000000000002', 'bob'),
  ('00000000-0000-0000-0000-000000000003', 'charlie');

-- Alice sends request to Bob
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000001', true);
set local role authenticated;
select is(public.send_friend_request('bob'), 'pending', 'Alice -> Bob request starts pending');

-- Bob sends request to Alice -> mutual request auto-accepts!
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000002', true);
select is(public.send_friend_request('alice'), 'accepted', 'Mutual request auto-accepts');
select ok(public.are_friends('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000002'), 'Symmetric edge created');

-- Alice publishes a track
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000001', true);
select public.publish_now_playing('God''s Plan', 'Drake', 199000, 1000, 1.0, 1::smallint, 'spotify', 'com.spotify.music', '11111111-1111-1111-1111-111111111111', 1);

-- Charlie (stranger) must NOT see Alice's now_playing
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000003', true);
select is((select count(*)::int from public.now_playing where user_id = '00000000-0000-0000-0000-000000000001'), 0, 'Stranger cannot read now_playing');

-- Bob (friend) sees Alice's now_playing
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000002', true);
select is((select count(*)::int from public.now_playing where user_id = '00000000-0000-0000-0000-000000000001'), 1, 'Friend can read now_playing');

-- Ghost mode hides Alice from Bob immediately
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000001', true);
update public.profiles set ghost_until = now() + interval '1 hour' where id = auth.uid();
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000002', true);
select is((select count(*)::int from public.now_playing where user_id = '00000000-0000-0000-0000-000000000001'), 0, 'Ghost mode hides now_playing from friends');

select * from finish();
rollback;
