-- Cipher Talk 1.4.0 — аватарки профилей.
--
-- Bucket `avatars` публичный на чтение: аватар виден в списке чатов и шапке.
-- Запись разрешена только в собственный каталог user_{uid}/...
-- Размер ≤ 1 МБ, формат WebP.

do $$
begin
    if to_regclass('storage.buckets') is null then
        return;
    end if;

    insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
    values ('avatars', 'avatars', true, 1048576, array['image/webp'])
    on conflict (id) do update
    set public = true,
        file_size_limit = 1048576,
        allowed_mime_types = array['image/webp'];

    execute 'drop policy if exists avatars_public_read on storage.objects';
    execute $sql$
        create policy avatars_public_read on storage.objects
        for select using (bucket_id = 'avatars')
    $sql$;

    execute 'drop policy if exists avatars_user_insert on storage.objects';
    execute $sql$
        create policy avatars_user_insert on storage.objects
        for insert to authenticated
        with check (
            bucket_id = 'avatars'
            and (storage.foldername(name))[1] = 'user_' || (select auth.uid())::text
        )
    $sql$;

    execute 'drop policy if exists avatars_user_update on storage.objects';
    execute $sql$
        create policy avatars_user_update on storage.objects
        for update to authenticated
        using (
            bucket_id = 'avatars'
            and (storage.foldername(name))[1] = 'user_' || (select auth.uid())::text
        )
    $sql$;

    execute 'drop policy if exists avatars_user_delete on storage.objects';
    execute $sql$
        create policy avatars_user_delete on storage.objects
        for delete to authenticated
        using (
            bucket_id = 'avatars'
            and (storage.foldername(name))[1] = 'user_' || (select auth.uid())::text
        )
    $sql$;
end $$;

notify pgrst, 'reload schema';
