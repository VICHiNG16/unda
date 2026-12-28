-- Additive migration: lightweight 1-tap emoji vibes on friends' feed tracks.
-- Uses SECURITY INVOKER + RLS with (select auth.uid()) and avoids DELETE by toggling emoji = ''.

create table if not exists public.feed_reactions (
  sender_id uuid not null references public.profiles(id) on delete cascade,
  target_user_id uuid not null references public.profiles(id) on delete cascade,
  raw_key_hex text not null check (char_length(raw_key_hex) between 1 and 128),
  emoji text not null default '' check (emoji in ('', '🔥', '❤️', '🎧', '✨')),
  updated_at timestamptz not null default now(),
  primary key (sender_id, target_user_id, raw_key_hex)
);

create index if not exists idx_feed_reactions_target_key
  on public.feed_reactions (target_user_id, raw_key_hex)
  where emoji <> '';

alter table public.feed_reactions enable row level security;

revoke all on public.feed_reactions from public, anon;
grant select, insert, update on public.feed_reactions to authenticated;

do $$
begin
  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'feed_reactions' and policyname = 'feed_reactions_select'
  ) then
    create policy feed_reactions_select on public.feed_reactions
      for select to authenticated
      using (
        sender_id = (select auth.uid())
        or target_user_id = (select auth.uid())
        or public.are_friends((select auth.uid()), target_user_id)
      );
  end if;

  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'feed_reactions' and policyname = 'feed_reactions_insert'
  ) then
    create policy feed_reactions_insert on public.feed_reactions
      for insert to authenticated
      with check (
        sender_id = (select auth.uid())
        and sender_id <> target_user_id
        and public.are_friends((select auth.uid()), target_user_id)
      );
  end if;

  if not exists (
    select 1 from pg_policies
    where schemaname = 'public' and tablename = 'feed_reactions' and policyname = 'feed_reactions_update'
  ) then
    create policy feed_reactions_update on public.feed_reactions
      for update to authenticated
      using (sender_id = (select auth.uid()))
      with check (
        sender_id = (select auth.uid())
        and sender_id <> target_user_id
        and public.are_friends((select auth.uid()), target_user_id)
      );
  end if;
end $$;

create or replace function public.toggle_feed_reaction(
  p_target_user uuid,
  p_raw_key_hex text,
  p_emoji text
)
returns text
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_key text := lower(btrim(coalesce(p_raw_key_hex, '')));
  v_cur text;
  v_next text;
begin
  if v_uid is null then
    raise exception 'unauthenticated' using errcode = '28000';
  end if;
  if p_target_user is null or p_target_user = v_uid then
    raise exception 'invalid_target' using errcode = '22023';
  end if;
  if char_length(v_key) < 1 or char_length(v_key) > 128 then
    raise exception 'invalid_track_key' using errcode = '22023';
  end if;
  if p_emoji not in ('🔥', '❤️', '🎧', '✨') then
    raise exception 'invalid_emoji' using errcode = '22023';
  end if;

  select r.emoji into v_cur
  from public.feed_reactions r
  where r.sender_id = v_uid
    and r.target_user_id = p_target_user
    and r.raw_key_hex = v_key;

  if v_cur = p_emoji then
    v_next := '';
  else
    v_next := p_emoji;
  end if;

  insert into public.feed_reactions (sender_id, target_user_id, raw_key_hex, emoji, updated_at)
  values (v_uid, p_target_user, v_key, v_next, now())
  on conflict (sender_id, target_user_id, raw_key_hex) do update set
    emoji = excluded.emoji,
    updated_at = now();

  return v_next;
end;
$$;

revoke execute on function public.toggle_feed_reaction(uuid, text, text) from public, anon;
grant execute on function public.toggle_feed_reaction(uuid, text, text) to authenticated;

create or replace function public.get_feed_reactions(p_target_users uuid[])
returns table (
  target_user_id uuid,
  raw_key_hex text,
  sender_id uuid,
  sender_username text,
  emoji text,
  updated_at timestamptz
)
language sql
stable
security invoker
set search_path = ''
as $$
  select
    r.target_user_id,
    r.raw_key_hex,
    r.sender_id,
    p.username as sender_username,
    r.emoji,
    r.updated_at
  from public.feed_reactions r
  join public.profiles p on p.id = r.sender_id
  where auth.uid() is not null
    and r.target_user_id = any(coalesce(p_target_users, '{}'::uuid[]))
    and r.emoji <> ''
    and r.updated_at > now() - interval '7 days';
$$;

revoke execute on function public.get_feed_reactions(uuid[]) from public, anon;
grant execute on function public.get_feed_reactions(uuid[]) to authenticated;
