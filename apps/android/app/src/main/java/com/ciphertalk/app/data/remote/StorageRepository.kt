package com.ciphertalk.app.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.storage.storage

/** Загрузка аватарок в публичный bucket `avatars`. */
class StorageRepository(private val client: SupabaseClient) {

    /**
     * Загружает файл и возвращает публичный URL.
     *
     * Путь начинается с id пользователя: политики Storage разрешают запись
     * только в свою папку, поэтому чужой аватар перезаписать нельзя.
     */
    suspend fun uploadAvatar(
        userId: String,
        bytes: ByteArray,
        extension: String
    ): Result<String> = runCatching {
        require(bytes.isNotEmpty()) { "Файл пустой" }
        require(bytes.size <= 5 * 1024 * 1024) { "Аватар больше 5 МБ" }

        val safeExtension = extension.lowercase().takeIf { it in ALLOWED } ?: "jpg"
        val path = "$userId/avatar-${System.currentTimeMillis()}.$safeExtension"
        val bucket = client.storage.from(BUCKET)

        bucket.upload(path, bytes) { upsert = true }
        bucket.publicUrl(path)
    }

    private companion object {
        const val BUCKET = "avatars"
        val ALLOWED = setOf("jpg", "jpeg", "png", "webp")
    }
}
