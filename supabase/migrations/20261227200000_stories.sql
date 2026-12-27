-- Stories: ephemeral 24h text statuses on a profile.
-- Users click the ring around an avatar to read, react, or send a message.
--
-- Expiry is enforced at read time by the SELECT policy (rows older than 24h
-- are invisible to everyone); the bot-answer cron deletes expired rows so the
-- table doesn't grow forever. "One active story per user" is enforced by the
-- client's delete-then-insert (a partial unique index would need an immutable
-- predicate, which now() is not).

create table if not exists public.stories (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles (id) on delete cascade,
  text text not null check (char_length(text) between 1 and 200),
  created_at timestamptz not null default now()
);

create index if not exists stories_user_idx on public.stories (user_id, created_at desc);

-- Stories are public content (like the feed): any signed-in user may read,
-- but only the owner writes or deletes their own.
drop policy if exists stories_select on public.stories;
create policy stories_select on public.stories
  for select to authenticated
  using (created_at > now() - interval '24 hours');
drop policy if exists stories_insert on public.stories;
create policy stories_insert on public.stories
  for insert to authenticated
  with check (user_id = auth.uid());
drop policy if exists stories_delete on public.stories;
create policy stories_delete on public.stories
  for delete to authenticated
  using (user_id = auth.uid());

-- Reactions: a user may like a story once.
create table if not exists public.story_likes (
  story_id uuid not null references public.stories (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (story_id, user_id)
);

drop policy if exists story_likes_select on public.story_likes;
create policy story_likes_select on public.story_likes
  for select to authenticated using (true);
drop policy if exists story_likes_insert on public.story_likes;
create policy story_likes_insert on public.story_likes
  for insert to authenticated with check (user_id = auth.uid());
drop policy if exists story_likes_delete on public.story_likes;
create policy story_likes_delete on public.story_likes
  for delete to authenticated using (user_id = auth.uid());

grant select, insert, delete on public.stories to authenticated;
grant select, insert, delete on public.story_likes to authenticated;

-- Demo story so the feature is visible right away.
insert into public.stories (user_id, text)
  select p.id, 'Baking cookies for the chaos gremlins 🍪' from public.profiles p
  where p.username = 'nova'
    and not exists (
      select 1 from public.stories s
      where s.user_id = p.id and s.created_at > now() - interval '24 hours'
    );
