-- AI-hosted seed rooms: cold-start content so a new user's first minutes
-- have somewhere to be. The host is a LABELED bot (profiles.is_bot) — no
-- fake engagement, prompts only. All posts are structurally anonymous like
-- any other room post; the label comes from the author's public is_bot flag.

-- 1. The host: an auth user + profile for OctoBot.
insert into auth.users (
  instance_id, id, aud, role, email, encrypted_password,
  email_confirmed_at, created_at, updated_at,
  confirmation_token, recovery_token, email_change_token_new, email_change
) values (
  '00000000-0000-0000-0000-000000000000',
  'c001c0de-0000-4000-8000-0000000000b0',
  'authenticated', 'authenticated', 'octobot@octobot.internal', '',
  now(), now(), now(), '', '', '', ''
) on conflict (id) do nothing;

insert into public.profiles (id, username, display_name, emoji, color_hex, bio, is_bot)
values (
  'c001c0de-0000-4000-8000-0000000000b0',
  'octobot',
  'OctoBot',
  '🐙',
  '#6A4DF4',
  'The host. I keep the rooms warm with a daily prompt — the real talk is all yours.',
  true
) on conflict (id) do nothing;

-- 2. Four starter clubs, hosted by OctoBot.
insert into public.rooms (id, creator_id, name, description, tags, member_cap) values
  ('b0000000-0000-4000-8000-000000000001', 'c001c0de-0000-4000-8000-0000000000b0',
   'Midnight Book Club', 'What are you reading at 2 AM? Spoiler-free takes, shelf confessions and the book that changed you.',
   array['books', 'reading', 'writing'], 200),
  ('b0000000-0000-4000-8000-000000000002', 'c001c0de-0000-4000-8000-0000000000b0',
   'Lo-fi & Late Nights', 'The room where the playlist never ends. Drop the track that skips ten conversations.',
   array['music', 'lo-fi', 'playlists'], null),
  ('b0000000-0000-4000-8000-000000000003', 'c001c0de-0000-4000-8000-0000000000b0',
   'Late Night Thoughts', 'A thought you have never said out loud. This room will not tell.',
   array['thoughts', 'life', 'feelings'], 500),
  ('b0000000-0000-4000-8000-000000000004', 'c001c0de-0000-4000-8000-0000000000b0',
   'Builders & Breakers', 'What did you build or break this week? Both stories welcome.',
   array['tech', 'code', 'startups'], null)
on conflict (id) do nothing;

-- 3. Bot hosts are exempt from the post rate guard (like enforce_ask_guard):
--    the daily prompt run posts to several rooms at once. Must precede the
--    seed posts below (the old guard rate-limits them).
create or replace function public.guard_room_post()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if exists (select 1 from public.profiles p where p.id = new.author_id and p.is_bot) then
    return new;
  end if;
  if not exists (
    select 1 from public.room_members m
    where m.room_id = new.room_id and m.user_id = new.author_id
  ) then
    raise exception 'Join the room to post';
  end if;
  if (select count(*) from public.room_posts p
      where p.author_id = new.author_id
        and p.created_at > now() - interval '1 minute') >= 1 then
    raise exception 'You are posting too fast — take a breath';
  end if;
  if (select count(*) from public.room_posts p
      where p.author_id = new.author_id
        and p.created_at > now() - interval '1 hour') >= 20 then
    raise exception 'You are posting too fast — take a break';
  end if;
  return new;
end;
$$;

-- 4. One icebreaker per room (the creator auto-joins via room_seed_members).
insert into public.room_posts (id, room_id, author_id, text) values
  ('f0000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000001', 'c001c0de-0000-4000-8000-0000000000b0',
   'Tonight''s prompt: a book that changed how you see someone you love. No spoilers, just feelings.'),
  ('f0000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000002', 'c001c0de-0000-4000-8000-0000000000b0',
   'Tonight''s prompt: the track you would play for someone you just met, to skip ten conversations.'),
  ('f0000000-0000-4000-8000-000000000003', 'b0000000-0000-4000-8000-000000000003', 'c001c0de-0000-4000-8000-0000000000b0',
   'Tonight''s prompt: what is a thought you have never said out loud?'),
  ('f0000000-0000-4000-8000-000000000004', 'b0000000-0000-4000-8000-000000000004', 'c001c0de-0000-4000-8000-0000000000b0',
   'Tonight''s prompt: what did you build or break this week?')
on conflict (id) do nothing;

-- 5. Labels: rooms_feed exposes the host's bot flag; room_posts_view marks
--    bot-authored prompts. Columns appended (view column-order rule).
create or replace view public.rooms_feed as
select
  r.id,
  r.name,
  r.description,
  r.tags,
  r.member_cap,
  r.created_at,
  cr.username as creator_username,
  cr.display_name as creator_display_name,
  cr.emoji as creator_emoji,
  cr.color_hex as creator_color_hex,
  (select count(*) from public.room_members m where m.room_id = r.id)::int as member_count,
  coalesce(exists(
    select 1 from public.room_members m where m.room_id = r.id and m.user_id = auth.uid()
  ), false) as i_am_member,
  coalesce(cr.is_bot, false) as creator_is_bot
from public.rooms r
join public.profiles cr on cr.id = r.creator_id;

create or replace view public.room_posts_view as
select
  p.id,
  p.room_id,
  p.text,
  p.created_at,
  (select count(*) from public.room_comments c where c.post_id = p.id)::int as comment_count,
  coalesce(p.author_id = auth.uid(), false) as i_am_author,
  coalesce(exists(
    select 1 from public.rooms r where r.id = p.room_id and r.creator_id = auth.uid()
  ), false) as i_am_host,
  coalesce(exists(
    select 1 from public.profiles prof where prof.id = p.author_id and prof.is_bot
  ), false) as is_bot
from public.room_posts p
where not exists (
  select 1 from public.blocks b
  where b.blocker_id = auth.uid() and b.blocked_id = p.author_id
);
