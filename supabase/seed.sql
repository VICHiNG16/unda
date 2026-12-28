-- Optional local seed data for testing with `supabase db reset`.
insert into catalog.artists (name, name_norm, deezer_id)
values
  ('Daft Punk', 'daft punk', 27),
  ('The Weeknd', 'the weeknd', 4050205),
  ('Subcarpați', 'subcarpati', 1353762)
on conflict (deezer_id) do nothing;
