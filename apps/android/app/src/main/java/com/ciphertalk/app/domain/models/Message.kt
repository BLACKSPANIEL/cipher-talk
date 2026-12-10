package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Сообщение из таблицы `messages`.
 *
 * `senderName`, `pending` и `failed` — локальное состояние UI, в базу не пишутся.
 */
@Serializable
data class Message(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val content: String,
    @SerialName("sticker_id") val stickerId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @Transient val senderName: String? = null,
    @Transient val pending: Boolean = false,
    @Transient val failed: Boolean = false
)

/** Тело запроса на отправку сообщения. */
@Serializable
data class NewMessage(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val content: String,
    @SerialName("sticker_id") val stickerId: String? = null
)
