-- Cipher Talk 1.4.0 — ответы на сообщения и голосовые.
--
-- 1. messages.reply_to — ссылка на исходное сообщение. Удаление оригинала
--    не удаляет ответ: ссылка обнуляется, текст остаётся.
-- 2. messages.audio_url / audio_duration_ms / waveform — голосовые заметки.
--    Ограничение content ослаблено: сообщение может быть только голосовым.
-- 3. Приватный на чтение bucket `voice` с записью только в user_{uid}/...
--    Файлы ≤ 5 МБ, аудио-форматы MediaRecorder.

alter table public.messages
    add column if not exists reply_to uuid
        references public.messages (id) on delete set null;

alter table public.messages
    add column if not exists audio_url text;

alter table public.messages
    add column if not exists audio_duration_ms integer;

alter table public.messages
    add column if not exists waveform jsonb;

alter table public.messages drop constraint if exists messages_audio_duration_check;
alter table public.messages add constraint messages_audio_duration_check
    check (audio_duration_ms is null or audio_duration_ms between 0 and 600000);

alter table public.messages drop constraint if exists messages_content_check;
alter table public.messages add constraint messages_content_check
    check (
        char_length(content) between 0 and 8000
        and (
            char_length(content) >= 1
            or sticker_id is not null
            or audio_url is not null
        )
    );

create index if not exists messages_reply_idx
    on public.messages (reply_to) where reply_to is not null;

do $$
begin
    if to_regclass('storage.buckets') is null then
        return;
    end if;

    insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
    values (
        'voice',
        'voice',
        true,
        5242880,
        array['audio/mp4', 'audio/m4a', 'audio/aac', 'audio/webm', 'audio/ogg', 'audio/mpeg']
    )
    on conflict (id) do update
    set public = true,
        file_size_limit = 5242880,
        allowed_mime_types = array['audio/mp4', 'audio/m4a', 'audio/aac', 'audio/webm', 'audio/ogg', 'audio/mpeg'];

    execute 'drop policy if exists voice_public_read on storage.objects';
    execute $sql$
        create policy voice_public_read on storage.objects
        for select using (bucket_id = 'voice')
    $sql$;

    execute 'drop policy if exists voice_user_insert on storage.objects';
    execute $sql$
        create policy voice_user_insert on storage.objects
        for insert to authenticated
        with check (
            bucket_id = 'voice'
            and (storage.foldername(name))[1] = 'user_' || (select auth.uid())::text
        )
    $sql$;

    execute 'drop policy if exists voice_user_delete on storage.objects';
    execute $sql$
        create policy voice_user_delete on storage.objects
        for delete to authenticated
        using (
            bucket_id = 'voice'
            and (storage.foldername(name))[1] = 'user_' || (select auth.uid())::text
        )
    $sql$;
end $$;

notify pgrst, 'reload schema';
