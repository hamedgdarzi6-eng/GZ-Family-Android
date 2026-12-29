create table if not exists private.family_passcodes (
  family_id uuid primary key references public.families(id) on delete cascade,
  passcode_hash text not null,
  updated_at timestamptz not null default now()
);

alter table private.family_passcodes enable row level security;
revoke all on table private.family_passcodes from public, anon, authenticated;

create or replace function private.set_family_join_passcode(
  p_family_id uuid,
  p_passcode text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
begin
  if not private.is_permanent_user() then
    raise exception 'Authentication required';
  end if;
  if p_passcode is null or char_length(p_passcode) < 10 or char_length(p_passcode) > 128 then
    raise exception 'Family access code must be 10 to 128 characters';
  end if;
  if not exists (
    select 1 from public.family_members fm
    where fm.family_id = p_family_id
      and fm.user_id = auth.uid()
      and fm.role = 'owner'
      and fm.member_status = 'approved'
  ) then
    raise exception 'Only the family owner can set the family access code';
  end if;

  insert into private.family_passcodes(family_id, passcode_hash, updated_at)
  values (
    p_family_id,
    extensions.crypt(p_passcode, extensions.gen_salt('bf')),
    now()
  )
  on conflict (family_id) do update
    set passcode_hash = excluded.passcode_hash,
        updated_at = excluded.updated_at;

  return jsonb_build_object('success', true);
end;
$function$;

create or replace function private.create_family_join_request(
  p_invite_code text,
  p_display_name text,
  p_invite_method text,
  p_access_code text
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_user_id uuid := auth.uid();
  v_family_id uuid;
  v_request_id uuid;
begin
  if not private.is_permanent_user() then
    raise exception 'A verified permanent account is required';
  end if;
  if p_invite_method not in ('code','link') then
    raise exception 'Invalid invite method';
  end if;
  if p_display_name is null or char_length(trim(p_display_name)) < 1
     or char_length(trim(p_display_name)) > 80 then
    raise exception 'Enter a valid display name';
  end if;
  if p_access_code is null or char_length(p_access_code) < 10
     or char_length(p_access_code) > 128 then
    raise exception 'Family access code must be 10 to 128 characters';
  end if;

  select f.id into v_family_id
  from public.families f
  where f.invite_code = trim(p_invite_code)
  limit 1;

  if v_family_id is null then
    raise exception 'Invitation code was not found';
  end if;

  if not exists (
    select 1 from private.family_passcodes fp
    where fp.family_id = v_family_id
      and extensions.crypt(p_access_code, fp.passcode_hash) = fp.passcode_hash
  ) then
    raise exception 'Invalid family access code';
  end if;

  if exists (
    select 1 from public.family_members fm
    where fm.family_id = v_family_id and fm.user_id = v_user_id
      and fm.member_status = 'approved'
  ) then
    raise exception 'You are already a family member';
  end if;
  if exists (
    select 1 from public.family_members fm
    where fm.family_id = v_family_id and fm.user_id = v_user_id
      and fm.member_status = 'blocked'
  ) then
    raise exception 'This account is blocked from this family';
  end if;

  select r.id into v_request_id
  from public.family_join_requests r
  where r.family_id = v_family_id and r.user_id = v_user_id
    and r.status = 'pending'
  limit 1;
  if v_request_id is not null then
    return v_request_id;
  end if;

  insert into public.family_join_requests(
    family_id, user_id, display_name, invite_method, status
  ) values (
    v_family_id, v_user_id, trim(p_display_name), p_invite_method, 'pending'
  ) returning id into v_request_id;

  insert into public.family_activity_logs(family_id, user_id, event_type, details)
  values (
    v_family_id, v_user_id, 'join_requested',
    jsonb_build_object('method', p_invite_method)
  );
  return v_request_id;
end;
$function$;
