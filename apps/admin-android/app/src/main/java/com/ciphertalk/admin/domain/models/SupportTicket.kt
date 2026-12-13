package com.ciphertalk.admin.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Обращение пользователя в поддержку из RPC `admin_support_tickets`. */
@Serializable
data class AdminSupportTicket(
    val id: String,
    @SerialName("user_id") val userId: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    val subject: String = "",
    val message: String = "",
    val status: String = "open",
    @SerialName("admin_reply") val adminReply: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
)
