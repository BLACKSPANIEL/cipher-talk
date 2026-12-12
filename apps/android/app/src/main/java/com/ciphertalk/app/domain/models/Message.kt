package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonElement

/**
 * Сообщение из таблицы `messages`.
 *
 * `senderName`, `pending` и `failed` — локальное состояние UI, в базу не пишутся.
 * `replyTo` хранит id цитируемого сообщения, `audioUrl`/`waveform` — голосовое.
 */
@Serializable
data class Message(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val content: String = "",
    @SerialName("sticker_id") val stickerId: String? = null,
    @SerialName("reply_to") val replyTo: String? = null,
    @SerialName("audio_url") val audioUrl: String? = null,
    @SerialName("audio_duration_ms") val audioDurationMs: Int? = null,
    val waveform: JsonElement? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @Transient val senderName: String? = null,
    @Transient val pending: Boolean = false,
    @Transient val failed: Boolean = false
) {
    val isVoice: Boolean get() = !audioUrl.isNullOrBlank()
}

/** Тело запроса на отправку сообщения. */
@Serializable
data class NewMessage(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val content: String,
    @SerialName("sticker_id") val stickerId: String? = null,
    @SerialName("reply_to") val replyTo: String? = null
)

/** Тело запроса на отправку голосового сообщения. */
@Serializable
data class NewVoiceMessage(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val content: String = "",
    @SerialName("audio_url") val audioUrl: String,
    @SerialName("audio_duration_ms") val audioDurationMs: Int,
    val waveform: JsonElement? = null,
    @SerialName("reply_to") val replyTo: String? = null
)
