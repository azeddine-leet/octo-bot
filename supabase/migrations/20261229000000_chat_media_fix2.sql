-- chat_media follow-up: the conversation_messages view filters "delete for me"
-- via a subquery on message_deletions. With security_invoker, that subquery
-- runs as the authenticated role, which needs a SELECT grant (permission
-- denied otherwise) AND an RLS policy that shows exactly its own rows
-- (otherwise the filter sees nothing and delete-for-me stops working).

grant select (message_id, user_id) on public.message_deletions to authenticated;

create policy message_deletions_select on public.message_deletions
  for select to authenticated
  using (user_id = auth.uid());
