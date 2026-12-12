package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Стикер: официальный или пользовательский (UGC).
 *
 * Официальный пак рендерится по `code` из локальных drawable. UGC-стикеры
 * приходят с `imageUrl` и грузятся через Coil. Поле `packId` связывает
 * стикер с паком, `status` показывает состояние модерации.
 */
@Serializable
data class Sticker(
    val id: String,
    val code: String? = null,
    val title: String? = null,
    @SerialName("pack_id") val packId: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    val status: String = "approved",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("review_note") val reviewNote: String? = null,
    @SerialName("author_id") val authorId: String? = null,
    @SerialName("author_username") val authorUsername: String? = null,
    @SerialName("pack_name") val packName: String? = null
) {
    val label: String
        get() = title?.takeIf { it.isNotBlank() } ?: "Стикер"

    val isPending: Boolean get() = status == "pending"
    val isRejected: Boolean get() = status == "rejected"
}

/** Пак стикеров из представления `sticker_pack_feed`. */
@Serializable
data class StickerPack(
    val id: String,
    val name: String,
    @SerialName("author_id") val authorId: String? = null,
    @SerialName("is_official") val isOfficial: Boolean = false,
    @SerialName("is_public") val isPublic: Boolean = true,
    @SerialName("is_approved") val isApproved: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("author_username") val authorUsername: String? = null,
    @SerialName("sticker_count") val stickerCount: Int = 0,
    @SerialName("pending_count") val pendingCount: Int = 0,
    @SerialName("is_subscribed") val isSubscribed: Boolean = false
) {
    companion object {
        /** Официальный пак с фиксированным id из миграции 1.4.0. */
        const val OFFICIAL_ID = "00000000-0000-4000-8000-000000000001"
    }
}

/** Уведомление автору об отклонении стикера или пака. */
@Serializable
data class StickerNotification(
    val id: String,
    @SerialName("sticker_id") val stickerId: String? = null,
    @SerialName("pack_id") val packId: String? = null,
    val kind: String = "sticker_rejected",
    val message: String,
    @SerialName("is_read") val isRead: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null
)
