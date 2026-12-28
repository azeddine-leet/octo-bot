-- Chat media, replies, and deletion semantics.
--
-- Deletion model (per product spec):
--   * "Delete for everyone": sender-only, and only while UNSEEN — i.e. the
--     peer's read cursor has not passed the message. Enforced by definer
--     trigger (needs to read the PEER's member row, invisible via RLS).
--     Deleted-for-everyone messages render as a tombstone ("Message deleted").
--   * "Delete for me": any participant, any time, hides the message from
--     their own view only (message_deletions row).
--
-- Media: private-by-URL (public bucket, unguessable uuid paths, uploads
-- restricted to conversation participants + known extensions). Rendering is
-- by direct URL — anyone holding a URL can view it; acceptable for chat
-- media at this scale (paths are never shared outside participants).

-- ---------------------------------------------------------------------------
-- Message columns: deletion, reply links, media
-- ---------------------------------------------------------------------------

alter table public.messages
  add column deleted_at timestamptz,
  add column reply_to_id uuid references public.messages (id),
  add column media_kind text not null default 'text'
    check (media_kind in ('text', 'image', 'video', 'audio')),
  add column media_path text;

-- Per-user "delete for me".
create table public.message_deletions (
  message_id uuid not null references public.messages (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (message_id, user_id)
);

alter table public.message_deletions enable row level security;
create policy message_deletions_insert on public.message_deletions
  for insert to authenticated with check (user_id = auth.uid());
grant insert on public.message_deletions to authenticated;

-- Sender may mark their own message deleted_for_everyone (visibility is
-- handled by the view); the unseen check happens in the trigger below.
create policy messages_update on public.messages
  for update to authenticated
  using (sender_id = auth.uid())
  with check (sender_id = auth.uid());
grant update (deleted_at) on public.messages to authenticated;

-- Enforce "delete for everyone only while unseen" (and only the sender).
create or replace function public.enforce_message_delete()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if new.deleted_at is not null and old.deleted_at is null then
    if old.sender_id <> auth.uid() then
      raise exception 'Only the sender can delete this message';
    end if;
    if exists (
      select 1 from public.conversation_members cm
      where cm.conversation_id = old.conversation_id
        and cm.user_id <> old.sender_id
        and cm.last_read_at >= old.sent_at
    ) then
      raise exception 'Already seen — you can only delete it for yourself now';
    end if;
  end if;
  return new;
end;
$$;

create trigger messages_delete_guard before update on public.messages
  for each row execute function public.enforce_message_delete();

-- ---------------------------------------------------------------------------
-- Thread read surface (updated): tombstones, delete-for-me filtering,
-- reply context, media columns.
-- ---------------------------------------------------------------------------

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

-- ---------------------------------------------------------------------------
-- Storage: chat-media bucket (public URLs, restricted uploads)
-- ---------------------------------------------------------------------------

insert into storage.buckets (id, name, public)
values ('chat-media', 'chat-media', true)
on conflict (id) do nothing;

-- Uploads: only conversation participants, known extensions only.
create policy chat_media_insert on storage.objects
  for insert to authenticated
  with check (
    bucket_id = 'chat-media'
    and (storage.foldername(name))[1] in (
      select c.id::text from public.conversations c
      where auth.uid() in (c.user_a, c.user_b)
    )
    and storage.extension(name) in ('jpg', 'jpeg', 'png', 'webp', 'gif', 'mp4', 'm4a', 'aac', 'mp3')
  );

-- Public bucket: readable by anyone holding the URL (chat media is
-- effectively link-shared; paths are unguessable uuids).
create policy chat_media_select on storage.objects
  for select to anon, authenticated
  using (bucket_id = 'chat-media');
