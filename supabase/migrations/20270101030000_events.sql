-- Product events: the instrumentation behind the strategy gates (answer
-- rate, activation, D7, k). WRITE-ONLY for authenticated users — several
-- event names are identity-bearing (e.g. question_asked = the asker), so
-- the same structural rule as asker_id applies: insert only, no SELECT,
-- metrics run exclusively with the service role / postgres.
-- No content is stored — names and timestamps only.

create table public.events (
  id bigint generated always as identity primary key,
  user_id uuid not null references auth.users (id) on delete cascade,
  name text not null check (name in (
    'app_open', 'signup', 'question_asked', 'question_answered',
    'dm_sent', 'room_joined', 'room_posted', 'answer_card_shared'
  )),
  occurred_at timestamptz not null default now()
);

create index events_user_idx on public.events (user_id, occurred_at desc);
create index events_name_idx on public.events (name, occurred_at desc);

alter table public.events enable row level security;
create policy events_insert on public.events
  for insert to authenticated with check (user_id = auth.uid());
-- Intentionally NO select policy and NO select grant: authenticated can
-- write their own events and never read anyone's.

grant insert on public.events to authenticated;
grant all on public.events to service_role;
