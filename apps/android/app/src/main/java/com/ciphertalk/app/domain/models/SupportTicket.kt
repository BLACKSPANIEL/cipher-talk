package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Обращение в поддержку из `public.support_tickets`. */
@Serializable
data class SupportTicket(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val subject: String = "",
    val message: String = "",
    val status: String = "open",
    @SerialName("admin_reply") val adminReply: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
)

/** Уведомление об ответе администратора из RPC `my_support_notifications`. */
@Serializable
data class SupportNotification(
    val id: String,
    @SerialName("ticket_id") val ticketId: String = "",
    val subject: String? = null,
    val message: String = "",
    @SerialName("is_read") val isRead: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null
)
