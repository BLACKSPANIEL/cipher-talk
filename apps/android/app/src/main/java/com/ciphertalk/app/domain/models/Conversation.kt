package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Чат. `participants` приходит из вложенного ресурса
 * `conversation_participants` (алиас задаётся в запросе).
 */
@Serializable
data class Conversation(
    val id: String,
    @SerialName("is_group") val isGroup: Boolean = false,
    val title: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val participants: List<Participant> = emptyList(),
    @Transient val lastMessage: Message? = null,
    @Transient val displayTitle: String = "",
    /** id собеседника в личном чате — для перехода в профиль. */
    @Transient val peerId: String? = null,
    /** Аватар собеседника из profiles.avatar_url. */
    @Transient val peerAvatarUrl: String? = null
)

@Serializable
data class Participant(
    @SerialName("user_id") val userId: String,
    @SerialName("joined_at") val joinedAt: String? = null
)

/** Тело запроса на создание чата. */
@Serializable
data class NewConversation(
    @SerialName("is_group") val isGroup: Boolean,
    val title: String? = null
)

/** Тело запроса на добавление участника. */
@Serializable
data class NewParticipant(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("user_id") val userId: String
)
