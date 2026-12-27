-- OctoBot initial schema.
-- Identity model: real accounts (email/password) that are only ever addressed by
-- username. Emails live in auth.users and are never queryable through the public
-- schema; profiles carry only public fields.
-- Anonymity of questions is structural: `asker_id` exists for integrity but no
-- authenticated role is ever granted SELECT on it, and all reads go through views.

-- Anonymity of questions is structural: `asker_id` exists for integrity but no
-- authenticated role is ever granted SELECT on it, and all reads go through views.

-- ============================================================
-- Tables
-- ============================================================

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  username text not null,
  display_name text not null default '',
  emoji text not null default '🙂',
  color_hex text not null default '#6A4DF4',
  bio text not null default '',
  is_bot boolean not null default false,
  created_at timestamptz not null default now()
);
create unique index profiles_username_lower_idx on public.profiles (lower(username));

create table public.questions (
  id uuid primary key default gen_random_uuid(),
  -- Write-only: who asked is stored for integrity but never readable.
  asker_id uuid default auth.uid() references auth.users (id) on delete set null,
  to_user_id uuid not null references public.profiles (id) on delete cascade,
  text text not null check (char_length(text) between 1 and 500),
  asked_at timestamptz not null default now(),
  answer_text text not null default '',
  answered_at timestamptz,
  likes integer not null default 0,
  constraint answer_consistency check ((answered_at is null) = (answer_text = ''))
);

create index questions_inbox_idx on public.questions (to_user_id, asked_at desc);
create index questions_feed_idx on public.questions (answered_at desc)
  where answered_at is not null;

create table public.likes (
  user_id uuid not null references auth.users (id) on delete cascade,
  question_id uuid not null references public.questions (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, question_id)
);
create index likes_question_idx on public.likes (question_id);

-- ============================================================
-- Like counter kept in sync by trigger
-- ============================================================

create or replace function public.sync_question_likes()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if tg_op = 'INSERT' then
    update public.questions set likes = likes + 1 where id = new.question_id;
    return new;
  end if;
  update public.questions set likes = greatest(likes - 1, 0) where id = old.question_id;
  return old;
end;
$$;

create trigger likes_sync
after insert or delete on public.likes
for each row execute function public.sync_question_likes();

-- ============================================================
-- Read views (security_invoker: RLS of the base tables applies).
-- No view ever selects asker_id.
-- ============================================================

-- Answered Q&As for the public feed.
create view public.feed_questions with (security_invoker = on) as
select
  q.id,
  q.to_user_id,
  q.text,
  q.asked_at,
  q.answer_text,
  q.answered_at,
  q.likes,
  exists(
    select 1 from public.likes l
    where l.question_id = q.id and l.user_id = auth.uid()
  ) as liked_by_me
from public.questions q
where q.answered_at is not null;

-- A user's own inbox: both unanswered and answered.
create view public.inbox_questions with (security_invoker = on) as
select
  q.id,
  q.to_user_id,
  q.text,
  q.asked_at,
  q.answer_text,
  q.answered_at,
  q.likes,
  exists(
    select 1 from public.likes l
    where l.question_id = q.id and l.user_id = auth.uid()
  ) as liked_by_me
from public.questions q
where q.to_user_id = auth.uid();

-- ============================================================
-- Row Level Security
-- ============================================================

alter table public.profiles enable row level security;
alter table public.questions enable row level security;
alter table public.likes enable row level security;

-- Profiles: readable by every signed-in user (public fields only, by design);
-- each row is written only by its owner.
create policy profiles_select on public.profiles
  for select to authenticated using (true);
create policy profiles_insert on public.profiles
  for insert to authenticated with check (id = auth.uid());
create policy profiles_update on public.profiles
  for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

-- Questions: asker may ask anyone but themselves; the recipient answers.
create policy questions_insert on public.questions
  for insert to authenticated
  with check (asker_id = auth.uid() and to_user_id <> auth.uid());
create policy questions_update on public.questions
  for update to authenticated
  using (to_user_id = auth.uid());

-- Likes: users toggle only their own.
create policy likes_insert on public.likes
  for insert to authenticated with check (user_id = auth.uid());
create policy likes_delete on public.likes
  for delete to authenticated using (user_id = auth.uid());

-- ============================================================
-- Grants: the column-level part of the anonymity contract.
-- ============================================================

grant usage on schema public to authenticated;

grant select on public.profiles to authenticated;
grant insert (id, username, display_name, emoji, color_hex, bio)
  on public.profiles to authenticated;
grant update (username, display_name, emoji, color_hex, bio)
  on public.profiles to authenticated;

-- No SELECT at all on questions as a whole table; only the columns the
-- views surface. asker_id is deliberately absent from every grant.
grant select (id, to_user_id, text, asked_at, answer_text, answered_at, likes)
  on public.questions to authenticated;
grant insert (to_user_id, text) on public.questions to authenticated;
grant update (answer_text, answered_at) on public.questions to authenticated;

grant select on public.feed_questions to authenticated;
grant select on public.inbox_questions to authenticated;

grant select on public.likes to authenticated;
grant insert on public.likes to authenticated;
grant delete on public.likes to authenticated;

-- ============================================================
-- Demo community: four bot profiles with real auth.users rows so RLS
-- applies to them like anyone else.
-- ============================================================

insert into auth.users
  (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at,
   created_at, updated_at, raw_app_meta_data, raw_user_meta_data)
values
  ('00000000-0000-0000-0000-000000000000', '11111111-1111-1111-1111-111111111101',
   'authenticated', 'authenticated', 'nova@octobot.internal',
   gen_random_uuid()::text, now(), now(), now(),
   '{"provider":"email","providers":["email"]}', '{}'),
  ('00000000-0000-0000-0000-000000000000', '11111111-1111-1111-1111-111111111102',
   'authenticated', 'authenticated', 'pixel@octobot.internal',
   gen_random_uuid()::text, now(), now(), now(),
   '{"provider":"email","providers":["email"]}', '{}'),
  ('00000000-0000-0000-0000-000000000000', '11111111-1111-1111-1111-111111111103',
   'authenticated', 'authenticated', 'zara@octobot.internal',
   gen_random_uuid()::text, now(), now(), now(),
   '{"provider":"email","providers":["email"]}', '{}'),
  ('00000000-0000-0000-0000-000000000000', '11111111-1111-1111-1111-111111111104',
   'authenticated', 'authenticated', 'milo@octobot.internal',
   gen_random_uuid()::text, now(), now(), now(),
   '{"provider":"email","providers":["email"]}', '{}')
on conflict (id) do nothing;

insert into public.profiles (id, username, display_name, emoji, color_hex, bio, is_bot)
values
  ('11111111-1111-1111-1111-111111111101', 'nova',  'Nova Reyes', '🦊', '#E84C7B', 'Chaos gremlin. Ask me anything 🌪️', true),
  ('11111111-1111-1111-1111-111111111102', 'pixel', 'Pixel Wu',   '🐼', '#00A896', 'Pixel art, lo-fi and late-night thoughts 🎨', true),
  ('11111111-1111-1111-1111-111111111103', 'zara',  'Zara Moon',  '🌙', '#6A4DF4', 'Writer, daydreamer, coffee addict ☕', true),
  ('11111111-1111-1111-1111-111111111104', 'milo',  'Milo Reed',  '🐸', '#2FA95C', 'Plants, physics and terrible puns 🌿', true)
on conflict (id) do nothing;

-- Seed answered feed content so the feed isn't empty on day one.
-- Seeded askers are anonymous (null).
insert into public.questions (asker_id, to_user_id, text, asked_at, answer_text, answered_at, likes)
values
  (null, '11111111-1111-1111-1111-111111111101', 'What''s the weirdest thing you believed as a kid?',
   now() - interval '6 days', 'That quicksand would be a much bigger problem in adult life. It is not. 🦊',
   now() - interval '6 days' + interval '2 hours', 128),
  (null, '11111111-1111-1111-1111-111111111102', 'What''s your go-to comfort game?',
   now() - interval '5 days', 'Stardew Valley, every time. The soundtrack alone fixes me.',
   now() - interval '5 days' + interval '3 hours', 96),
  (null, '11111111-1111-1111-1111-111111111103', 'What are you writing right now?',
   now() - interval '4 days', 'A short story about a lighthouse keeper who starts getting letters from the future.',
   now() - interval '4 days' + interval '1 hour', 214),
  (null, '11111111-1111-1111-1111-111111111101', 'How do you deal with bad days?',
   now() - interval '3 days', 'Loud music, something freshly baked, and treating the bad day like a side quest.',
   now() - interval '3 days' + interval '1 hour', 75),
  (null, '11111111-1111-1111-1111-111111111104', 'Best pun you know?',
   now() - interval '2 days', 'I''d tell you a chemistry joke, but I know I wouldn''t get a reaction.',
   now() - interval '2 days' + interval '5 hours', 312),
  (null, '11111111-1111-1111-1111-111111111102', 'Why the name Pixel?',
   now() - interval '1 day', 'Because I count every pixel and still lose my cursor on screen.',
   now() - interval '1 day' + interval '2 hours', 44),
  (null, '11111111-1111-1111-1111-111111111103', 'Favorite time to write?',
   now() - interval '12 hours', '2 AM, when the world goes quiet and my brain finally shows up.',
   now() - interval '11 hours', 61),
  (null, '11111111-1111-1111-1111-111111111104', 'One piece of advice you live by?',
   now() - interval '5 hours', 'Water your plants, stretch your back, never trust a man who owns three umbrellas.',
   now() - interval '4 hours', 187)
on conflict do nothing;

-- ============================================================
-- Welcome questions for every new real profile (server-side replacement
-- for the old LocalRepository welcome flow).
-- ============================================================

create or replace function public.welcome_questions()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if new.is_bot then
    return new;
  end if;
  insert into public.questions (asker_id, to_user_id, text, asked_at)
  values
    ('11111111-1111-1111-1111-111111111101', new.id,
     'Welcome to OctoBot! First question: why the name ' || new.display_name || '? 👀',
     now() - interval '1 hour'),
    ('11111111-1111-1111-1111-111111111104', new.id,
     'If your life had a theme song, what would it be?',
     now() - interval '30 minutes');
  return new;
end;
$$;

create trigger profiles_welcome
after insert on public.profiles
for each row execute function public.welcome_questions();
