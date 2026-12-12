package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.models.Sticker
import com.ciphertalk.app.domain.models.StickerNotification
import com.ciphertalk.app.domain.models.StickerPack
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Каталог стикеров и UGC-паки.
 *
 * Запись в `stickers` / `sticker_packs` закрыта прямыми правами: создание,
 * загрузка и подписка идут через SECURITY DEFINER RPC, которые проверяют
 * лимиты (5 паков, 20 стикеров в паке, 5 стикеров в сутки) и пишут аудит.
 */
class StickerRepository(private val client: SupabaseClient) {

    /** Официальные стикеры + стикеры из паков, на которые подписан пользователь. */
    suspend fun listPickerStickers(userId: String): Result<List<Sticker>> = runCatching {
        val packs = packFeed()
            .filter { it.isActive && (it.isOfficial || it.isSubscribed) }
            .map { it.id }
            .distinct()

        if (packs.isEmpty()) return@runCatching emptyList()

        client.from("stickers")
            .select {
                filter {
                    isIn("pack_id", packs)
                    eq("status", "approved")
                }
                order("sort_order", Order.ASCENDING)
            }
            .decodeList<Sticker>()
    }

    /** Все видимые паки: официальные, публичные и собственные. */
    suspend fun packFeed(): List<StickerPack> =
        client.from("sticker_pack_feed")
            .select {
                order("is_official", Order.DESCENDING)
                order("created_at", Order.DESCENDING)
            }
            .decodeList<StickerPack>()

    suspend fun myPacks(userId: String): Result<List<StickerPack>> = runCatching {
        client.from("sticker_pack_feed")
            .select {
                filter { eq("author_id", userId) }
                order("created_at", Order.DESCENDING)
            }
            .decodeList<StickerPack>()
    }

    /** Стикеры пака. Автор и staff видят также pending/rejected. */
    suspend fun stickersForPack(packId: String, includeAll: Boolean = false): Result<List<Sticker>> =
        runCatching {
            client.from("stickers")
                .select {
                    filter {
                        eq("pack_id", packId)
                        if (!includeAll) eq("status", "approved")
                    }
                    order("sort_order", Order.ASCENDING)
                }
                .decodeList<Sticker>()
        }

    suspend fun notifications(): Result<List<StickerNotification>> = runCatching {
        client.from("sticker_notifications")
            .select {
                order("created_at", Order.DESCENDING)
                limit(50)
            }
            .decodeList<StickerNotification>()
    }

    suspend fun markNotificationsRead(): Result<Unit> = runCatching {
        client.postgrest.rpc("mark_sticker_notifications_read")
        Unit
    }

    suspend fun createPack(name: String): Result<StickerPack> = runCatching {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Укажите название пака" }
        client.postgrest.rpc(
            function = "create_user_sticker_pack",
            parameters = buildJsonObject { put("p_name", clean) }
        ).decodeSingle()
    }

    suspend fun deletePack(packId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "delete_sticker_pack",
            parameters = buildJsonObject { put("p_pack", packId) }
        )
        Unit
    }

    suspend fun addSticker(packId: String, imageUrl: String, title: String?): Result<Sticker> =
        runCatching {
            client.postgrest.rpc(
                function = "add_sticker_to_pack",
                parameters = buildJsonObject {
                    put("p_pack", packId)
                    put("p_image_url", imageUrl)
                    put("p_title", title?.trim()?.takeIf { it.isNotEmpty() })
                }
            ).decodeSingle()
        }

    suspend fun subscribe(packId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "subscribe_sticker_pack",
            parameters = buildJsonObject { put("p_pack", packId) }
        )
        Unit
    }

    suspend fun unsubscribe(packId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "unsubscribe_sticker_pack",
            parameters = buildJsonObject { put("p_pack", packId) }
        )
        Unit
    }

    /** Отправляет карточку пака в чат: сервер добавляет маркер cipher://sticker-pack/<id>. */
    suspend fun sharePack(packId: String, conversationId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "share_sticker_pack",
            parameters = buildJsonObject {
                put("p_pack", packId)
                put("p_conversation", conversationId)
            }
        )
        Unit
    }

    /**
     * Загружает WebP в bucket `stickers` и возвращает публичный URL.
     * Путь обязан начинаться с `user_{uid}/` — это проверяет политика Storage.
     */
    suspend fun uploadSticker(userId: String, bytes: ByteArray): Result<String> = runCatching {
        require(bytes.isNotEmpty()) { "Файл пустой" }
        require(bytes.size <= 512 * 1024) { "Стикер больше 512 КБ" }

        val path = "user_$userId/${UUID.randomUUID()}.webp"
        val bucket = client.storage.from(BUCKET)
        bucket.upload(path, bytes) {
            upsert = true
            contentType = ContentType("image", "webp")
        }
        bucket.publicUrl(path)
    }

    private companion object {
        const val BUCKET = "stickers"
    }
}
