package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.models.Announcement
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order

/**
 * Сервисные объявления: тех. работы, обновления, инциденты.
 *
 * Права проверяет RLS: обычный пользователь получает только активные записи
 * в окне показа, администратор — все. Экран «Обновления» дополнительно
 * фильтрует по окну, чтобы черновики не попадали в клиентский список.
 */
class AnnouncementRepository(private val client: SupabaseClient) {

    suspend fun list(): Result<List<Announcement>> = runCatching {
        client.from("announcements")
            .select {
                order("starts_at", Order.DESCENDING)
            }
            .decodeList<Announcement>()
    }
}
