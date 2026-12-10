package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.models.Sticker
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order

/** Каталог официальных стикеров. Только чтение. */
class StickerRepository(private val client: SupabaseClient) {

    suspend fun list(): Result<List<Sticker>> = runCatching {
        client.from("stickers")
            .select {
                filter { eq("is_active", true) }
                order("sort_order", Order.ASCENDING)
            }
            .decodeList<Sticker>()
    }
}
