create index if not exists family_activity_logs_user_id_idx
  on public.family_activity_logs(user_id);
create index if not exists family_join_requests_reviewed_by_idx
  on public.family_join_requests(reviewed_by);
create index if not exists family_join_requests_user_id_idx
  on public.family_join_requests(user_id);
create index if not exists family_notifications_family_id_idx
  on public.family_notifications(family_id);
create index if not exists family_settings_updated_by_idx
  on public.family_settings(updated_by);
