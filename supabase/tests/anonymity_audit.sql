-- Anonymity contract assertions, run against production by scripts/anonymity_check.py
-- (and in CI). Every key must be false — any true value means the asker identity
-- could leak to the authenticated role.
select json_build_object(
  'asker_id_selectable',
    has_column_privilege('authenticated', 'public.questions', 'asker_id', 'SELECT'),
  'questions_table_select',
    has_table_privilege('authenticated', 'public.questions', 'SELECT'),
  'feed_view_leaks_asker',
    exists (select 1 from information_schema.columns
            where table_schema = 'public' and table_name = 'feed_questions'
              and column_name = 'asker_id'),
  'inbox_view_leaks_asker',
    exists (select 1 from information_schema.columns
            where table_schema = 'public' and table_name = 'inbox_questions'
              and column_name = 'asker_id'),
  'reports_readable',
    has_table_privilege('authenticated', 'public.reports', 'SELECT'),
  'blocks_readable_by_others',
    exists (select 1 from pg_policies
            where schemaname = 'public' and tablename = 'blocks'
              and policyname = 'blocks_select' and cmd = 'SELECT'
              and qual <> '(blocker_id = auth.uid())'),
  -- Rooms: author ids are write-only, same contract as asker_id.
  'room_posts_author_selectable',
    has_column_privilege('authenticated', 'public.room_posts', 'author_id', 'SELECT'),
  'room_comments_author_selectable',
    has_column_privilege('authenticated', 'public.room_comments', 'author_id', 'SELECT'),
  'room_posts_table_select',
    has_table_privilege('authenticated', 'public.room_posts', 'SELECT'),
  'room_comments_table_select',
    has_table_privilege('authenticated', 'public.room_comments', 'SELECT'),
  'room_views_leak_author',
    exists (select 1 from information_schema.columns
            where table_schema = 'public'
              and table_name in ('room_posts_view', 'room_comments_view')
              and column_name = 'author_id'),
  -- Events are identity-bearing (e.g. question_asked = the asker) — write-only.
  'events_readable',
    has_table_privilege('authenticated', 'public.events', 'SELECT')
) as result;
