-- Table-level DELETE can't work for authenticated: evaluating the RLS using()
-- clause requires SELECT privilege on the table, which must stay revoked
-- (author columns). Route deletes through definer functions instead — same
-- pattern as the DM delete guards. Authorship checks happen inside the
-- definer; no author data ever leaves.

create or replace function public.delete_room_post(post_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  delete from public.room_posts
  where id = post_id
    and (
      author_id = auth.uid()
      or exists (
        select 1 from public.rooms r
        where r.id = room_posts.room_id and r.creator_id = auth.uid()
      )
    );
end;
$$;

create or replace function public.delete_room_comment(comment_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  delete from public.room_comments
  where id = comment_id
    and (
      author_id = auth.uid()
      or exists (
        select 1 from public.room_posts p
        join public.rooms r on r.id = p.room_id
        where p.id = room_comments.post_id and r.creator_id = auth.uid()
      )
    );
end;
$$;

revoke all on function public.delete_room_post(uuid) from public;
revoke all on function public.delete_room_comment(uuid) from public;
grant execute on function public.delete_room_post(uuid) to authenticated;
grant execute on function public.delete_room_comment(uuid) to authenticated;

-- The RLS delete policies are unreachable now; drop them and the delete grants.
drop policy room_posts_delete on public.room_posts;
drop policy room_comments_delete on public.room_comments;
revoke delete on public.room_posts, public.room_comments from authenticated;
