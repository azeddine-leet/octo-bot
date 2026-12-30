-- Rooms v1: public interest clubs. The host (creator) is public on the room
-- header; every post and comment inside is ANONYMOUS — author ids are
-- write-only, the same structural contract as questions.asker_id.

create table public.rooms (
  id uuid primary key default gen_random_uuid(),
  creator_id uuid not null references public.profiles (id) on delete cascade,
  name text not null check (char_length(name) between 3 and 60),
  description text not null default '' check (char_length(description) <= 300),
  tags text[] not null default '{}',
  -- null = open room; otherwise the membership ceiling (clubs feel exclusive).
  member_cap int check (member_cap is null or member_cap between 2 and 5000),
  created_at timestamptz not null default now()
);

create table public.room_members (
  room_id uuid not null references public.rooms (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (room_id, user_id)
);

create table public.room_posts (
  id uuid primary key default gen_random_uuid(),
  room_id uuid not null references public.rooms (id) on delete cascade,
  -- WRITE-ONLY: never in a select grant, never in a view.
  author_id uuid not null references public.profiles (id) on delete cascade,
  text text not null check (char_length(text) between 1 and 1000),
  created_at timestamptz not null default now()
);

create table public.room_comments (
  id uuid primary key default gen_random_uuid(),
  post_id uuid not null references public.room_posts (id) on delete cascade,
  -- WRITE-ONLY: same contract.
  author_id uuid not null references public.profiles (id) on delete cascade,
  text text not null check (char_length(text) between 1 and 500),
  created_at timestamptz not null default now()
);

create index room_members_user_idx on public.room_members (user_id);
create index room_posts_room_idx on public.room_posts (room_id, created_at desc);
create index room_comments_post_idx on public.room_comments (post_id, created_at);

-- ---------------------------------------------------------------------------
-- Triggers (definer, same pattern as enforce_ask_guard)
-- ---------------------------------------------------------------------------

-- The creator is the first member of their own room.
create or replace function public.room_seed_members()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.room_members (room_id, user_id)
  values (new.id, new.creator_id);
  return new;
end;
$$;

create trigger rooms_seed_members after insert on public.rooms
  for each row execute function public.room_seed_members();

-- Join guard: membership cap + block enforcement (either direction).
create or replace function public.guard_room_join()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  cap int;
  cnt int;
  host uuid;
begin
  select r.member_cap, r.creator_id into cap, host from public.rooms r where r.id = new.room_id;
  if cap is not null then
    select count(*) into cnt from public.room_members m where m.room_id = new.room_id;
    if cnt >= cap then
      raise exception 'This room is full';
    end if;
  end if;
  if exists (
    select 1 from public.blocks b
    where (b.blocker_id = new.user_id and b.blocked_id = host)
       or (b.blocker_id = host and b.blocked_id = new.user_id)
  ) then
    raise exception 'You cannot join this room';
  end if;
  return new;
end;
$$;

create trigger room_members_join_guard before insert on public.room_members
  for each row execute function public.guard_room_join();

-- Post guard: members only + rate caps (anonymous broadcast needs brakes).
create or replace function public.guard_room_post()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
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

create trigger room_posts_guard before insert on public.room_posts
  for each row execute function public.guard_room_post();

-- Comment guard: member of the post's room + rate caps.
create or replace function public.guard_room_comment()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if not exists (
    select 1 from public.room_members m
    join public.room_posts p on p.room_id = m.room_id
    where p.id = new.post_id and m.user_id = new.author_id
  ) then
    raise exception 'Join the room to comment';
  end if;
  if (select count(*) from public.room_comments c
      where c.author_id = new.author_id
        and c.created_at > now() - interval '1 minute') >= 5 then
    raise exception 'You are commenting too fast — take a breath';
  end if;
  if (select count(*) from public.room_comments c
      where c.author_id = new.author_id
        and c.created_at > now() - interval '1 hour') >= 60 then
    raise exception 'You are commenting too fast — take a break';
  end if;
  return new;
end;
$$;

create trigger room_comments_guard before insert on public.room_comments
  for each row execute function public.guard_room_comment();

-- ---------------------------------------------------------------------------
-- Views (definer): block-filtered, author ids never exposed. "Mine/host"
-- booleans leak authorship only to the author themself (and host status to
-- the host) — the covenant forbids revealing WHO to OTHERS.
-- ---------------------------------------------------------------------------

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
  ), false) as i_am_member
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
  ), false) as i_am_host
from public.room_posts p
where not exists (
  select 1 from public.blocks b
  where b.blocker_id = auth.uid() and b.blocked_id = p.author_id
);

create or replace view public.room_comments_view as
select
  c.id,
  c.post_id,
  c.text,
  c.created_at,
  coalesce(c.author_id = auth.uid(), false) as i_am_author
from public.room_comments c
where not exists (
  select 1 from public.blocks b
  where b.blocker_id = auth.uid() and b.blocked_id = c.author_id
);

-- ---------------------------------------------------------------------------
-- RLS
-- ---------------------------------------------------------------------------

alter table public.rooms enable row level security;
alter table public.room_members enable row level security;
alter table public.room_posts enable row level security;
alter table public.room_comments enable row level security;

-- Rooms: open read; the host creates / edits / deletes their own.
create policy rooms_select on public.rooms
  for select to authenticated using (true);
create policy rooms_insert on public.rooms
  for insert to authenticated with check (creator_id = auth.uid());
create policy rooms_update on public.rooms
  for update to authenticated using (creator_id = auth.uid()) with check (creator_id = auth.uid());
create policy rooms_delete on public.rooms
  for delete to authenticated using (creator_id = auth.uid());

-- Memberships: open read; join as self; leave as self.
create policy room_members_select on public.room_members
  for select to authenticated using (true);
create policy room_members_insert on public.room_members
  for insert to authenticated with check (user_id = auth.uid());
create policy room_members_delete on public.room_members
  for delete to authenticated using (user_id = auth.uid());

-- Posts/comments: SELECT intentionally NOT granted — the views are the only
-- read path and they have no author columns. Insert as self (guards run),
-- delete as author or room host.
create policy room_posts_insert on public.room_posts
  for insert to authenticated with check (author_id = auth.uid());
create policy room_posts_delete on public.room_posts
  for delete to authenticated using (
    author_id = auth.uid()
    or exists (select 1 from public.rooms r where r.id = room_id and r.creator_id = auth.uid())
  );

create policy room_comments_insert on public.room_comments
  for insert to authenticated with check (author_id = auth.uid());
create policy room_comments_delete on public.room_comments
  for delete to authenticated using (
    author_id = auth.uid()
    or exists (
      select 1 from public.room_posts p
      join public.rooms r on r.id = p.room_id
      where p.id = post_id and r.creator_id = auth.uid()
    )
  );

-- ---------------------------------------------------------------------------
-- Grants
-- ---------------------------------------------------------------------------

grant select, insert, delete on public.rooms to authenticated;
grant update (name, description, tags, member_cap) on public.rooms to authenticated;
grant select, insert, delete on public.room_members to authenticated;
grant insert, delete on public.room_posts to authenticated;
grant insert, delete on public.room_comments to authenticated;

-- Reports must cover room posts (Phase 0: no anonymous broadcast without
-- moderation).
alter table public.reports drop constraint reports_content_type_check;
alter table public.reports add constraint reports_content_type_check
  check (content_type in ('question', 'story', 'profile', 'room_post'));

-- service_role keeps full access (bots, edge functions, triage).
grant all on public.rooms, public.room_members, public.room_posts, public.room_comments to service_role;
