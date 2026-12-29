insert into public.family_music_tracks (family_id,storage_path,title,mime_type,size_bytes,uploaded_by,created_at)
select family_id,storage_path,
       regexp_replace(original_name,'\.[A-Za-z0-9]{2,5}$',''),
       mime_type,greatest(size_bytes,0),uploaded_by,created_at
from public.family_files
where lower(coalesce(mime_type,'')) like 'audio/%'
on conflict (storage_path) do nothing;
