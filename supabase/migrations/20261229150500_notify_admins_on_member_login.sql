-- Notify family owners and admins when an approved member opens GZ Family.
create or replace function private.notify_family_member_login()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
  insert into public.family_notifications(family_id, user_id, title, message)
  select new.family_id,
         fm.user_id,
         'ورود عضو به برنامه',
         left(coalesce(new.display_name, 'عضو خانواده') || ' وارد برنامه GZ Family شد.', 500)
  from public.family_members fm
  where fm.family_id = new.family_id
    and fm.member_status = 'approved'
    and fm.role in ('owner', 'admin')
    and fm.user_id <> new.user_id;

  return new;
end;
$function$;

drop trigger if exists family_member_login_notify_admins on public.family_login_events;
create trigger family_member_login_notify_admins
after insert on public.family_login_events
for each row
execute function private.notify_family_member_login();
