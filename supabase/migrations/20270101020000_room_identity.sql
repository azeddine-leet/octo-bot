-- Room identity: every post and comment is either attributed to the author's
-- REAL profile (their choice — is_self_post) or to a stable stranger handle
-- ("Unknown #4821", deterministic per user+room, the same convention as
-- anonymous DMs). Author ids remain write-only; identity appears ONLY when
-- the author opted in. Default stays anonymous.

alter table public.room_posts
  add column if not exists is_self_post boolean not null default false;

alter table public.room_comments
  add column if not exists is_self_post boolean not null default false;

-- Deterministic stranger handle: stable per (room, author), 1000-9999.
-- hashtext is a fixed-seed 32-bit hash, so the label never changes.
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
  ), false) as is_bot,
  case when p.is_self_post then author.username else null end as author_username,
  case when p.is_self_post then author.display_name else null end as author_display_name,
  case when p.is_self_post then author.emoji else null end as author_emoji,
  case when p.is_self_post then author.color_hex else null end as author_color_hex,
  case
    when p.is_self_post then null
    else ((hashtext(p.room_id::text || ':' || p.author_id::text) & 2147483647) % 9000) + 1000
  end as anon_handle
from public.room_posts p
left join public.profiles author on author.id = p.author_id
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
  coalesce(c.author_id = auth.uid(), false) as i_am_author,
  case when c.is_self_post then author.username else null end as author_username,
  case when c.is_self_post then author.display_name else null end as author_display_name,
  case when c.is_self_post then author.emoji else null end as author_emoji,
  case when c.is_self_post then author.color_hex else null end as author_color_hex,
  case
    when c.is_self_post then null
    else ((hashtext(p.room_id::text || ':' || c.author_id::text) & 2147483647) % 9000) + 1000
  end as anon_handle
from public.room_comments c
join public.room_posts p on p.id = c.post_id
left join public.profiles author on author.id = c.author_id
where not exists (
  select 1 from public.blocks b
  where b.blocker_id = auth.uid() and b.blocked_id = c.author_id
);

-- My own stranger handle in a room (for the composer's identity toggle).
create or replace function public.room_anon_handle(room uuid)
returns int
language sql
security definer
set search_path = public
as $$
  select ((hashtext(room::text || ':' || auth.uid()::text) & 2147483647) % 9000) + 1000;
$$;

revoke all on function public.room_anon_handle(uuid) from public;
grant execute on function public.room_anon_handle(uuid) to authenticated;
