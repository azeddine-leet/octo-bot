-- Direct messages: private 1:1 chat between signed-in users.
-- NOTE: DM sender identity is VISIBLE to the recipient (by design — the
-- anonymity promise covers the ASK flow only; DMs are a named channel).
--
-- Scale-minded design:
--   * conversations use a canonical (user_a < user_b) unique pair — no duplicate
--     conversations for the same pair, one lookup form regardless of direction
--   * conversation_members is a members table (group-chat-ready later)
--   * messages keyed by (conversation_id, sent_at desc) for keyset pagination
--   * my_conversations view computes peer + last message + unread in one query
--   * conversation_messages view is the paginated read surface for a thread

create table public.conversations (
  id uuid primary key default gen_random_uuid(),
  user_a uuid not null references public.profiles (id) on delete cascade,
  user_b uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now(),
  constraint conversations_pair unique (user_a, user_b),
  constraint conversations_order check (user_a < user_b),
  constraint conversations_no_self check (user_a <> user_b)
);
create index conversations_participant_idx on public.conversations (user_a, created_at desc);

create table public.conversation_members (
  conversation_id uuid not null references public.conversations (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  last_read_at timestamptz not null default now(),
  primary key (conversation_id, user_id)
);
create index members_user_idx on public.conversation_members (user_id, conversation_id);

create table public.messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations (id) on delete cascade,
  sender_id uuid not null default auth.uid() references public.profiles (id) on delete cascade,
  text text not null check (char_length(text) between 1 and 1000),
  sent_at timestamptz not null default now()
);
create index messages_thread_idx on public.messages (conversation_id, sent_at desc);
create index messages_sender_idx on public.messages (sender_id, sent_at desc);

-- ---------------------------------------------------------------------------
-- Row Level Security
-- ---------------------------------------------------------------------------

alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;

create policy conversations_select on public.conversations
  for select to authenticated using (auth.uid() in (user_a, user_b));
create policy conversations_insert on public.conversations
  for insert to authenticated with check (auth.uid() in (user_a, user_b));

create policy members_select on public.conversation_members
  for select to authenticated using (user_id = auth.uid());
create policy members_update on public.conversation_members
  for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy messages_select on public.messages
  for select to authenticated
  using (exists (
    select 1 from public.conversation_members cm
    where cm.conversation_id = conversation_id and cm.user_id = auth.uid()
  ));
create policy messages_insert on public.messages
  for insert to authenticated
  with check (
    sender_id = auth.uid()
    and exists (
      select 1 from public.conversation_members cm
      where cm.conversation_id = conversation_id and cm.user_id = auth.uid()
    )
  );

-- ---------------------------------------------------------------------------
-- Guard: blocks (both directions) + DM rate limit. The block check runs as
-- definer so it can see the PEER's blocks (blocks are owner-only via RLS).
-- ---------------------------------------------------------------------------

create or replace function public.enforce_dm_guard()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  a uuid;
  b uuid;
begin
  if tg_table_name = 'conversations' then
    a := new.user_a;
    b := new.user_b;
  else -- messages
    select c.user_a, c.user_b into a, b
    from public.conversations c
    where c.id = new.conversation_id;
    -- Rate limit: 60 messages per sender per hour.
    if (select count(*) from public.messages m
        where m.sender_id = new.sender_id
          and m.sent_at > now() - interval '1 hour') >= 60 then
      raise exception 'You are sending too many messages — take a break';
    end if;
  end if;

  if exists (
    select 1 from public.blocks bl
    where (bl.blocker_id = a and bl.blocked_id = b)
       or (bl.blocker_id = b and bl.blocked_id = a)
  ) then
    raise exception 'You cannot message this person';
  end if;

  return new;
end;
$$;

create trigger conversations_dm_guard before insert on public.conversations
  for each row execute function public.enforce_dm_guard();
create trigger messages_dm_guard before insert on public.messages
  for each row execute function public.enforce_dm_guard();

-- Seed both member rows server-side when a conversation is created.
create or replace function public.conversation_seed_members()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.conversation_members (conversation_id, user_id)
  values (new.id, new.user_a), (new.id, new.user_b);
  return new;
end;
$$;

create trigger conversations_seed_members after insert on public.conversations
  for each row execute function public.conversation_seed_members();

-- ---------------------------------------------------------------------------
-- Read surfaces
-- ---------------------------------------------------------------------------

-- One row per conversation I'm in: peer profile, last message, unread count.
create view public.my_conversations with (security_invoker = on) as
select
  c.id as conversation_id,
  peer.id as peer_id,
  peer.username as peer_username,
  peer.display_name as peer_display_name,
  peer.emoji as peer_emoji,
  peer.color_hex as peer_color_hex,
  lm.text as last_message_text,
  lm.sent_at as last_message_at,
  (
    select count(*) from public.messages m
    where m.conversation_id = c.id
      and m.sender_id <> auth.uid()
      and m.sent_at > cm.last_read_at
  )::int as unread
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
order by coalesce(lm.sent_at, c.created_at) desc;

-- Paginated thread read surface (keyset on sent_at via the client).
create view public.conversation_messages with (security_invoker = on) as
select
  m.id,
  m.conversation_id,
  m.sender_id,
  m.text,
  m.sent_at
from public.messages m
where exists (
  select 1 from public.conversation_members cm
  where cm.conversation_id = m.conversation_id and cm.user_id = auth.uid()
);

-- ---------------------------------------------------------------------------
-- Grants
-- ---------------------------------------------------------------------------

grant select, insert on public.conversations to authenticated;
grant select, update (last_read_at) on public.conversation_members to authenticated;
grant select, insert on public.messages to authenticated;
grant select on public.my_conversations to authenticated;
grant select on public.conversation_messages to authenticated;
