-- Interest tags: up to 15 per profile, searchable in the app's people search.
-- Tags are public profile flavor (profiles are already readable by any signed-in
-- user), but writes stay owner-only via the column-level UPDATE grant below.

alter table public.profiles add column tags text[] not null default '{}';

alter table public.profiles
  add constraint profiles_tags_max check (cardinality(tags) <= 15);

-- GIN index so `tags @> '{...}'` / contains lookups stay fast as profiles grow.
create index profiles_tags_idx on public.profiles using gin (tags);

-- Write access: only the profile owner may change their tags.
grant update (tags) on public.profiles to authenticated;

-- Demo tags for the seeded bots so tag search has something to find.
update public.profiles set tags = '{chaos, memes, baking}' where username = 'nova';
update public.profiles set tags = '{pixel-art, gaming, lo-fi}' where username = 'pixel';
update public.profiles set tags = '{writing, coffee, books}' where username = 'zara';
update public.profiles set tags = '{plants, science, puns}' where username = 'milo';
