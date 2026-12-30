-- Push notifications: device tokens + database webhooks -> notify function.
--
-- The notify Edge Function receives webhook payloads for question/message/
-- like events, resolves recipients via the service role, and sends FCM
-- data-only messages. The app decides what to SHOW locally (respecting the
-- user's notification toggles) — data-only keeps identity out of payloads.
--
-- NOTE: the webhook registration part runs only when Database Webhooks are
-- enabled on the project (dashboard: Database -> Webhooks -> Enable). The
-- guard keeps this migration safe either way.

create table if not exists public.push_tokens (
  user_id uuid not null references public.profiles (id) on delete cascade,
  fcm_token text not null,
  platform text not null default 'android',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (fcm_token)
);

alter table public.push_tokens enable row level security;
drop policy if exists push_tokens_insert on public.push_tokens;
create policy push_tokens_insert on public.push_tokens
  for insert to authenticated with check (user_id = auth.uid());
drop policy if exists push_tokens_update on public.push_tokens;
create policy push_tokens_update on public.push_tokens
  for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
drop policy if exists push_tokens_delete on public.push_tokens;
create policy push_tokens_delete on public.push_tokens
  for delete to authenticated using (user_id = auth.uid());
grant select, insert, update, delete on public.push_tokens to authenticated;

-- Database webhooks: invoke the notify function on the events that matter.
-- (Webhook payloads include old_record for updates; the function diffs.)
do $$
begin
  if exists (select 1 from pg_namespace where nspname = 'supabase_functions')
     and exists (select 1 from information_schema.tables
                 where table_schema = 'supabase_functions' and table_name = 'hooks') then
    insert into supabase_functions.hooks (hook_table_id, hook_name, function_name)
    values
      (('public.questions'::regclass)::oid, 'after insert', 'notify'),
      (('public.questions'::regclass)::oid, 'after update', 'notify'),
      (('public.messages'::regclass)::oid, 'after insert', 'notify'),
      (('public.likes'::regclass)::oid, 'after insert', 'notify')
    on conflict do nothing;
  end if;
end;
$$;
