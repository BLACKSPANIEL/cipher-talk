package com.ciphertalk.app.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType

/** * Загрузка файлов в публичные bucket'ы `avatars`, `stickers` и `voice`.
 *
 * Путь всегда начинается с `user_{uid}/...`: политики Storage разрешают
 * запись только в свою папку, поэтому чужой файл перезаписать нельзя.
 */
class StorageRepository(private val client: SupabaseClient) {

    suspend fun uploadAvatar(userId: String, bytes: ByteArray): Result<String> = runCatching {
        require(bytes.isNotEmpty()) { "Файл пустой" }
        require(bytes.size <= 1024 * 1024) { "Аватар больше 1 МБ" }

        val path = "user_$userId/avatar-${System.currentTimeMillis()}.webp"
        val bucket = client.storage.from(AVATAR_BUCKET)
        bucket.upload(path, bytes) {
            upsert = true
            contentType = ContentType("image", "webp")
        }
        bucket.publicUrl(path)
    }

    suspend fun uploadVoice(
        userId: String,
        bytes: ByteArray,
        extension: String = "m4a"
    ): Result<String> = runCatching {
        require(bytes.isNotEmpty()) { "Запись пустая" }
        require(bytes.size <= 5 * 1024 * 1024) { "Голосовое больше 5 МБ" }

        val safe = extension.lowercase().takeIf { it in VOICE_EXTENSIONS } ?: "m4a"
        val path = "user_$userId/voice-${System.currentTimeMillis()}.$safe"
        val bucket = client.storage.from(VOICE_BUCKET)
        bucket.upload(path, bytes) {
            upsert = true
            contentType = ContentType("audio", "mp4")
        }
        bucket.publicUrl(path)
    }

    private companion object {
        const val AVATAR_BUCKET = "avatars"
        const val VOICE_BUCKET = "voice"
        val VOICE_EXTENSIONS = setOf("m4a", "mp4", "aac", "webm", "ogg", "mp3")
    }
}
