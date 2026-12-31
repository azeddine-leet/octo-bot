-- Anonymous chats become SEPARATE threads: a named chat and an anonymous
-- chat between the same two people coexist, and anonymous chats never merge
-- into the named thread. Each anon thread carries a random handle
-- ("Unknown #4821") so recipients can tell strangers apart — the handle is
-- a random label with no link to any profile or identity.

-- 1. Replace the per-pair uniqueness:
--    * named: one per pair
--    * anonymous: one per (pair, initiator)
alter table public.conversations drop constraint conversations_pair;
create unique index conversations_named_pair
  on public.conversations (user_a, user_b) where not anonymous;
create unique index conversations_anon_pair
  on public.conversations (user_a, user_b, anonymous_initiator_id) where anonymous;

-- 2. Random stranger handle, generated server-side on insert.
alter table public.conversations
  add column if not exists anon_handle int
  default (floor(random() * 9000) + 1000);

update public.conversations
set anon_handle = floor(random() * 9000) + 1000
where anonymous and anon_handle is null;

-- 3. Find-or-create as a definer function: the app cannot filter the table
--    on `anonymous` (table SELECT is revoked to a column list — the flag
--    lives only in views), and the server-side lookup is race-safe.
create or replace function public.get_or_create_conversation(peer uuid, want_anon boolean)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  me uuid := auth.uid();
  a uuid;
  b uuid;
  conv uuid;
begin
  if peer = me then
    raise exception 'You can''t message yourself';
  end if;
  if me < peer then a := me; b := peer; else a := peer; b := me; end if;

  if want_anon then
    select id into conv from public.conversations
    where user_a = a and user_b = b and anonymous and anonymous_initiator_id = me;
  else
    select id into conv from public.conversations
    where user_a = a and user_b = b and not anonymous;
  end if;

  if conv is null then
    begin
      insert into public.conversations (user_a, user_b, anonymous, anonymous_initiator_id)
      values (a, b, want_anon, case when want_anon then me else null end)
      returning id into conv;
    exception when unique_violation then
      -- Lost a create race — take the winner's conversation.
      if want_anon then
        select id into conv from public.conversations
        where user_a = a and user_b = b and anonymous and anonymous_initiator_id = me;
      else
        select id into conv from public.conversations
        where user_a = a and user_b = b and not anonymous;
      end if;
    end;
  end if;

  return conv;
end;
$$;

revoke all on function public.get_or_create_conversation(uuid, boolean) from public;
grant execute on function public.get_or_create_conversation(uuid, boolean) to authenticated;

-- 4. my_conversations exposes the handle for anonymous threads (appended —
--    create-or-replace views cannot reorder columns).
create or replace view public.my_conversations as
select
  c.id as conversation_id,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id <> auth.uid()
       then null else peer.id end as peer_id,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id <> auth.uid()
       then null else peer.username end as peer_username,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id <> auth.uid()
       then null else peer.display_name end as peer_display_name,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id <> auth.uid()
       then null else peer.emoji end as peer_emoji,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id <> auth.uid()
       then null else peer.color_hex end as peer_color_hex,
  lm.text as last_message_text,
  lm.sent_at as last_message_at,
  (
    select count(*) from public.messages m
    where m.conversation_id = c.id
      and m.sender_id <> auth.uid()
      and m.sent_at > cm.last_read_at
  )::int as unread,
  c.anonymous,
  c.revealed,
  coalesce(c.anonymous_initiator_id = auth.uid(), false) as i_am_initiator,
  coalesce(lm.sender_id = auth.uid(), false) as last_message_mine,
  peer_member.last_read_at as peer_last_read_at,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id <> auth.uid()
       then null else peer.last_active_at end as peer_last_active_at,
  case when c.anonymous then c.anon_handle else null end as anon_handle
from public.conversations c
join public.conversation_members cm
  on cm.conversation_id = c.id and cm.user_id = auth.uid()
join public.conversation_members peer_member
  on peer_member.conversation_id = c.id and peer_member.user_id <> auth.uid()
join public.profiles peer
  on peer.id = case when c.user_a = auth.uid() then c.user_b else c.user_a end
left join lateral (
  select m.text, m.sent_at, m.sender_id
  from public.messages m
  where m.conversation_id = c.id
  order by m.sent_at desc
  limit 1
) lm on true
where auth.uid() in (c.user_a, c.user_b)
order by coalesce(lm.sent_at, c.created_at) desc;
