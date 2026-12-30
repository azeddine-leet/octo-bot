-- Anonymous DMs (C2M-style): start a chat where the recipient doesn't know
-- who you are; you can reveal yourself later (retroactively).
--
-- Identity protection: anonymous_initiator_id is NEVER readable by the
-- recipient. The table's SELECT grant drops to a column list without it,
-- and the read surfaces (my_conversations, conversation_messages) become
-- SECURITY DEFINER views that mask the initiator's identity — while still
-- evaluating auth.uid() per request, so participant filters stay explicit.

alter table public.conversations
  add column if not exists anonymous boolean not null default false,
  add column if not exists revealed boolean not null default false,
  add column if not exists anonymous_initiator_id uuid references public.profiles (id) on delete set null;

-- The recipient must not read the initiator's identity via the table.
revoke select on public.conversations from authenticated;
grant select (id, user_a, user_b, created_at) on public.conversations to authenticated;

-- Only the initiator may reveal the chat.
drop policy if exists conversations_reveal on public.conversations;
create policy conversations_reveal on public.conversations
  for update to authenticated
  using (anonymous_initiator_id = auth.uid())
  with check (anonymous_initiator_id = auth.uid());
grant update (revealed) on public.conversations to authenticated;

-- ---------------------------------------------------------------------------
-- Chats list: mask the peer for the non-initiator while anonymous.
-- (CREATE OR REPLACE VIEW keeps the existing column order; new columns
-- must be appended at the end.)
-- ---------------------------------------------------------------------------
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
  (c.anonymous_initiator_id = auth.uid()) as i_am_initiator
from public.conversations c
join public.conversation_members cm
  on cm.conversation_id = c.id and cm.user_id = auth.uid()
join public.profiles peer
  on peer.id = case when c.user_a = auth.uid() then c.user_b else c.user_a end
left join lateral (
  select m.text, m.sent_at
  from public.messages m
  where m.conversation_id = c.id
  order by m.sent_at desc
  limit 1
) lm on true
where auth.uid() in (c.user_a, c.user_b)
order by coalesce(lm.sent_at, c.created_at) desc;

-- ---------------------------------------------------------------------------
-- Thread read surface: mask the initiator's sender_id while anonymous.
-- ---------------------------------------------------------------------------
create or replace view public.conversation_messages as
select
  m.id,
  m.conversation_id,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id = m.sender_id
       then null else m.sender_id end as sender_id,
  case when m.deleted_at is not null then '' else m.text end as text,
  m.sent_at,
  (m.deleted_at is not null) as deleted_for_everyone,
  m.media_kind,
  m.media_path,
  m.reply_to_id,
  case
    when rt.id is null then null
    when rt.deleted_at is not null then ''
    when rt.media_kind = 'image' then '📷 Photo'
    when rt.media_kind = 'video' then '🎬 Video'
    when rt.media_kind = 'audio' then '🎤 Voice message'
    else rt.text
  end as reply_text,
  (rt.deleted_at is not null) as reply_deleted,
  case when c.anonymous and not c.revealed and c.anonymous_initiator_id = rt.sender_id
       then null else rt.sender_id end as reply_sender_id
from public.messages m
join public.conversations c on c.id = m.conversation_id
left join public.messages rt on rt.id = m.reply_to_id
where exists (
  select 1 from public.conversation_members cm
  where cm.conversation_id = m.conversation_id and cm.user_id = auth.uid()
)
and not exists (
  select 1 from public.message_deletions d
  where d.message_id = m.id and d.user_id = auth.uid()
);
