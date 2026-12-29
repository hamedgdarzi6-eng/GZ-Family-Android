drop policy if exists "family members can view their family" on public.families;
create policy "family members can view their family" on public.families
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and (created_by = (select auth.uid()) or private.is_family_member(id))
);

drop policy if exists "owners update their family" on public.families;
create policy "owners update their family" on public.families
for update to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and created_by = (select auth.uid())
)
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and created_by = (select auth.uid())
);

drop policy if exists "users create their own family" on public.families;
create policy "users create their own family" on public.families
for insert to authenticated
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and created_by = (select auth.uid())
);

drop policy if exists "admins read family activity logs" on public.family_activity_logs;
create policy "admins read family activity logs" on public.family_activity_logs
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and private.is_family_admin(family_id)
);

drop policy if exists "members record own activity" on public.family_activity_logs;
create policy "members record own activity" on public.family_activity_logs
for insert to authenticated
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and user_id = (select auth.uid())
  and private.is_family_member(family_id)
);

drop policy if exists "family members add file records" on public.family_files;
create policy "family members add file records" on public.family_files
for insert to authenticated
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and uploaded_by = (select auth.uid())
  and private.is_family_member(family_id)
);

drop policy if exists "family members delete file records" on public.family_files;
create policy "family members delete file records" on public.family_files
for delete to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and uploaded_by = (select auth.uid())
  and private.is_family_member(family_id)
);

drop policy if exists "family members read file records" on public.family_files;
create policy "family members read file records" on public.family_files
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and private.is_family_member(family_id)
);

drop policy if exists "owners and applicants read family join requests" on public.family_join_requests;
create policy "owners and applicants read family join requests" on public.family_join_requests
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and (user_id = (select auth.uid()) or private.is_family_admin(family_id))
);

drop policy if exists "family admins read visit history" on public.family_login_events;
create policy "family admins read visit history" on public.family_login_events
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and private.is_family_admin(family_id)
);

drop policy if exists "members record their own visits" on public.family_login_events;
create policy "members record their own visits" on public.family_login_events
for insert to authenticated
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and user_id = (select auth.uid())
  and private.is_family_member(family_id)
);

drop policy if exists "members and owners read family roster" on public.family_members;
create policy "members and owners read family roster" on public.family_members
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and (user_id = (select auth.uid()) or private.is_family_member(family_id))
);

drop policy if exists "users create own family owner membership" on public.family_members;
create policy "users create own family owner membership" on public.family_members
for insert to authenticated
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and user_id = (select auth.uid())
  and role = 'owner'
  and member_status = 'approved'
  and exists (
    select 1 from public.families f
    where f.id = family_members.family_id
      and f.created_by = (select auth.uid())
  )
);

drop policy if exists "users mark own notifications read" on public.family_notifications;
create policy "users mark own notifications read" on public.family_notifications
for update to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and user_id = (select auth.uid())
)
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and user_id = (select auth.uid())
);

drop policy if exists "users read own family notifications" on public.family_notifications;
create policy "users read own family notifications" on public.family_notifications
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and user_id = (select auth.uid())
  and private.is_family_member(family_id)
);

drop policy if exists "family admins insert settings" on public.family_settings;
create policy "family admins insert settings" on public.family_settings
for insert to authenticated
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and private.is_family_admin(family_id)
  and updated_by = (select auth.uid())
);

drop policy if exists "family admins update settings" on public.family_settings;
create policy "family admins update settings" on public.family_settings
for update to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and private.is_family_admin(family_id)
)
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and private.is_family_admin(family_id)
  and updated_by = (select auth.uid())
);

drop policy if exists "family members read settings" on public.family_settings;
create policy "family members read settings" on public.family_settings
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and private.is_family_member(family_id)
);

drop policy if exists "family members delete their media" on storage.objects;
create policy "family members delete their media" on storage.objects
for delete to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and bucket_id = 'family-media'
  and exists (
    select 1 from public.family_files ff
    where ff.storage_path = objects.name
      and ff.family_id::text = (storage.foldername(objects.name))[1]
      and ff.uploaded_by = (select auth.uid())
      and private.is_family_member(ff.family_id)
  )
);

drop policy if exists "family members read their media" on storage.objects;
create policy "family members read their media" on storage.objects
for select to authenticated
using (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and bucket_id = 'family-media'
  and private.is_family_member(((storage.foldername(name))[1])::uuid)
);

drop policy if exists "family members upload their media" on storage.objects;
create policy "family members upload their media" on storage.objects
for insert to authenticated
with check (
  (select auth.jwt() ->> 'is_anonymous') = 'false'
  and bucket_id = 'family-media'
  and private.is_family_member(((storage.foldername(name))[1])::uuid)
  and (storage.foldername(name))[2] = ((select auth.uid()))::text
);
