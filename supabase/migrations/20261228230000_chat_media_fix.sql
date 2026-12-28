-- Fixes from the chat_media E2E:
-- 1) Media messages carry an empty text body; the dms-migration constraint
--    (1..1000 chars) must not apply to non-text kinds.
-- 2) Reply quotes to media messages should show a label ("📷 Photo") instead
--    of the (empty) text of the replied-to message.

alter table public.messages drop constraint messages_text_check;
alter table public.messages add constraint messages_text_check
  check (char_length(text) between 1 and 1000 or media_kind <> 'text');

create or replace view public.conversation_messages with (security_invoker = on) as
select
  m.id,
  m.conversation_id,
  m.sender_id,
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
  rt.sender_id as reply_sender_id
from public.messages m
left join public.messages rt on rt.id = m.reply_to_id
where exists (
  select 1 from public.conversation_members cm
  where cm.conversation_id = m.conversation_id and cm.user_id = auth.uid()
)
and not exists (
  select 1 from public.message_deletions d
  where d.message_id = m.id and d.user_id = auth.uid()
);
