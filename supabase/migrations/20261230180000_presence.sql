-- Read receipts + presence for DMs.
-- * profiles.last_active_at: heartbeat updated by the app while in use.
-- * my_conversations gains peer_last_read_at (read receipts on MY messages)
--   and peer_last_active_at (presence — hidden for masked anonymous peers).

alter table public.profiles add column if not exists last_active_at timestamptz;
grant update (last_active_at) on public.profiles to authenticated;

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
  (c.anonymous_initiator_id = auth.uid()) as i_am_initiator,
  (lm.sender_id = auth.uid()) as last_message_mine,
  peer_member.last_read_at as peer_last_read_at,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id <> auth.uid()
       then null else peer.last_active_at end as peer_last_active_at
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
