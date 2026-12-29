create table if not exists public.family_music_tracks (
 id uuid primary key default gen_random_uuid(),
 family_id uuid not null references public.families(id) on delete cascade,
 storage_path text not null unique,
 title text not null,
 mime_type text not null default 'audio/mpeg',
 size_bytes bigint not null default 0,
 uploaded_by uuid not null references auth.users(id) on delete cascade,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
alter table public.family_music_tracks enable row level security;
grant select,insert,update,delete on public.family_music_tracks to authenticated;
drop policy if exists "family members read music tracks" on public.family_music_tracks;
create policy "family members read music tracks" on public.family_music_tracks for select to authenticated using (private.is_permanent_user() and private.is_family_member(family_id));
drop policy if exists "family admins add music tracks" on public.family_music_tracks;
create policy "family admins add music tracks" on public.family_music_tracks for insert to authenticated with check (private.is_permanent_user() and private.is_family_admin(family_id) and uploaded_by=(select auth.uid()));
drop policy if exists "family admins update music tracks" on public.family_music_tracks;
create policy "family admins update music tracks" on public.family_music_tracks for update to authenticated using (private.is_permanent_user() and private.is_family_admin(family_id)) with check (private.is_permanent_user() and private.is_family_admin(family_id));
drop policy if exists "family admins delete music tracks" on public.family_music_tracks;
create policy "family admins delete music tracks" on public.family_music_tracks for delete to authenticated using (private.is_permanent_user() and private.is_family_admin(family_id));
drop policy if exists "family admins delete music objects" on storage.objects;
create policy "family admins delete music objects" on storage.objects for delete to authenticated using (bucket_id='family-media' and private.is_permanent_user() and private.is_family_admin(((storage.foldername(name))[1])::uuid));
