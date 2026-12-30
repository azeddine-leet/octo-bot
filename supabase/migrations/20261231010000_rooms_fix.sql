-- The rooms views were missing their own SELECT grants (the tables had them,
-- the views didn't) — authenticated got "permission denied for view".

grant select on public.rooms_feed to authenticated;
grant select on public.room_posts_view to authenticated;
grant select on public.room_comments_view to authenticated;

grant select on public.rooms_feed to service_role;
grant select on public.room_posts_view to service_role;
grant select on public.room_comments_view to service_role;
