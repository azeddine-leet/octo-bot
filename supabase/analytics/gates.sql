-- The strategy gates, as runnable queries (service role / SQL editor only —
-- the events table is write-only for users). Section 8 of docs/STRATEGY.md.

-- 1. Answer rate (all-time and last 30 days): answered / asked.
select
  count(*) filter (where answered_at is not null)::float / nullif(count(*), 0) as answer_rate_all_time,
  count(*) filter (where answered_at is not null and asked_at > now() - interval '30 days')::float
    / nullif(count(*) filter (where asked_at > now() - interval '30 days'), 0) as answer_rate_30d
from public.questions;

-- 2. Activation: users whose first ask/DM/room-join happened within 24h of
--    signing up. Target: ≥35% ask or share within 24h.
with first_action as (
  select distinct on (user_id) user_id, occurred_at
  from public.events
  where name in ('question_asked', 'dm_sent', 'room_joined', 'room_posted')
  order by user_id, occurred_at asc
)
select
  count(*) filter (where fa.occurred_at < p.created_at + interval '24 hours')::float
    / nullif(count(*), 0) as activation_24h
from public.profiles p
left join first_action fa on fa.user_id = p.id;

-- 3. D7 proxy: activated users who opened the app between day 6 and day 8
--    after signup. Target: ≥10%.
with activated as (
  select distinct user_id
  from public.events
  where name in ('question_asked', 'dm_sent', 'room_joined', 'room_posted')
)
select
  count(distinct e.user_id)::float / nullif(count(distinct a.user_id), 0) as d7_proxy
from activated a
join public.profiles p on p.id = a.user_id
join public.events e on e.user_id = a.user_id
  and e.name = 'app_open'
  and e.occurred_at > p.created_at + interval '6 days'
  and e.occurred_at < p.created_at + interval '8 days';

-- 4. k proxy: answer-card shares per user (true k needs link attribution —
--    comes with the octobot.me domain).
select
  count(*) filter (where name = 'answer_card_shared')::float
    / nullif(count(distinct user_id), 0) as shares_per_user
from public.events;

-- 5. DAU / WAU.
select
  count(distinct user_id) filter (where occurred_at > now() - interval '1 day') as dau,
  count(distinct user_id) filter (where occurred_at > now() - interval '7 days') as wau
from public.events
where name = 'app_open';
