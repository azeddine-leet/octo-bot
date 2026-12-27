-- Fix: reads through the security_invoker views were silently returning zero
-- rows because RLS was enabled on questions/likes without SELECT policies
-- (RLS default-deny). The views themselves scope visibility (answered-only /
-- recipient-only); the policies mirror that at the row level. Column-level
-- grants from the init migration still hide asker_id.
create policy questions_select on public.questions
  for select to authenticated
  using (answered_at is not null or to_user_id = auth.uid());

-- Like rows are (user_id, question_id) pairs on already-public feed content;
-- needed so the views' liked_by_me subquery can see them.
create policy likes_select on public.likes
  for select to authenticated
  using (true);
