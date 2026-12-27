-- Phase 0 safety: blocks, ask guard (rate limits + inbox pause), and reports.
-- All enforcement is server-side; the app only reads its own state.

-- ---------------------------------------------------------------------------
-- 1) Blocks: profile-to-profile. Blocking (either direction) silently drops
--    inbound questions — the asker learns nothing, so there is no oracle.
-- ---------------------------------------------------------------------------
create table public.blocks (
  blocker_id uuid not null references public.profiles (id) on delete cascade,
  blocked_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  constraint blocks_no_self check (blocker_id <> blocked_id)
);

alter table public.blocks enable row level security;
create policy blocks_select on public.blocks
  for select to authenticated using (blocker_id = auth.uid());
create policy blocks_insert on public.blocks
  for insert to authenticated with check (blocker_id = auth.uid());
create policy blocks_delete on public.blocks
  for delete to authenticated using (blocker_id = auth.uid());
grant select, insert, delete on public.blocks to authenticated;

-- ---------------------------------------------------------------------------
-- 2) Inbox pause: profile owner may stop accepting anonymous questions.
-- ---------------------------------------------------------------------------
alter table public.profiles add column if not exists allow_questions boolean not null default true;
grant update (allow_questions) on public.profiles to authenticated;

-- ---------------------------------------------------------------------------
-- 3) Reports: insert-only for users; triage happens with the service role
--    (dashboard / SQL editor). Reporter identity is never readable by users.
-- ---------------------------------------------------------------------------
create table public.reports (
  id uuid primary key default gen_random_uuid(),
  reporter_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  content_type text not null check (content_type in ('question', 'story', 'profile')),
  content_id uuid not null,
  content_text text not null default '',
  reason text not null check (char_length(reason) between 2 and 300),
  status text not null default 'open' check (status in ('open', 'actioned', 'dismissed')),
  created_at timestamptz not null default now()
);

alter table public.reports enable row level security;
create policy reports_insert on public.reports
  for insert to authenticated with check (reporter_id = auth.uid());
grant insert on public.reports to authenticated;

-- Cap report spam: max 10 reports per reporter per day.
create or replace function public.guard_report_rate()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if (select count(*) from public.reports r
      where r.reporter_id = new.reporter_id
        and r.created_at > now() - interval '1 day') >= 10 then
    raise exception 'Too many reports — please slow down';
  end if;
  return new;
end;
$$;

create trigger reports_rate_guard before insert on public.reports
  for each row execute function public.guard_report_rate();

-- ---------------------------------------------------------------------------
-- 4) Ask guard: runs before every question insert.
--    - blocked (either direction)  -> silently dropped
--    - recipient paused           -> silently dropped
--    - inbox / rate caps exceeded -> generic error (client surfaces it)
--    security definer so the block lookup sees rows owned by the recipient.
-- ---------------------------------------------------------------------------
create or replace function public.enforce_ask_guard()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  -- Server loops (welcome questions, bots) are exempt.
  if exists (select 1 from public.profiles p where p.id = new.asker_id and p.is_bot) then
    return new;
  end if;

  -- Blocked, either direction: silent drop.
  if exists (
    select 1 from public.blocks b
    where (b.blocker_id = new.asker_id and b.blocked_id = new.to_user_id)
       or (b.blocker_id = new.to_user_id and b.blocked_id = new.asker_id)
  ) then
    return null;
  end if;

  -- Recipient paused questions: silent drop.
  if not exists (
    select 1 from public.profiles p
    where p.id = new.to_user_id and p.allow_questions
  ) then
    return null;
  end if;

  -- Recipient inbox cap: 50 unanswered.
  if (select count(*) from public.questions q
      where q.to_user_id = new.to_user_id and q.answer_text = '') >= 50 then
    raise exception 'This inbox is full right now — try again later';
  end if;

  -- Per-asker global: 15 per hour.
  if (select count(*) from public.questions q
      where q.asker_id = new.asker_id
        and q.asked_at > now() - interval '1 hour') >= 15 then
    raise exception 'You are asking too fast — take a break';
  end if;

  -- Per-asker per-recipient: 2 per 24h.
  if (select count(*) from public.questions q
      where q.asker_id = new.asker_id
        and q.to_user_id = new.to_user_id
        and q.asked_at > now() - interval '24 hours') >= 2 then
    raise exception 'You have already asked this person recently';
  end if;

  return new;
end;
$$;

create trigger questions_ask_guard before insert on public.questions
  for each row execute function public.enforce_ask_guard();
