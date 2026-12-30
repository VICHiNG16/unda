-- Enable Supabase Realtime postgres_changes on public.now_playing for instant live presence updates.
-- Purely additive and idempotent.

do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    if not exists (
      select 1
      from pg_publication_tables
      where pubname = 'supabase_realtime'
        and schemaname = 'public'
        and tablename = 'now_playing'
    ) then
      alter publication supabase_realtime add table public.now_playing;
    end if;
  end if;
end;
$$;
