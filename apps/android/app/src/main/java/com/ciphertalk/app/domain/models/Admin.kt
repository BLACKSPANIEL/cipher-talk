package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Матрица прав, которую возвращает серверный RPC `admin_capabilities`.
 *
 * Клиент никогда не выводит права из `role` самостоятельно: сервер —
 * единственный источник истины. Клиентские проверки нужны только для
 * того, чтобы вовремя показать подсказку и не отправлять заведомо
 * отклоняемый запрос.
 */
@Serializable
data class AdminCapabilities(
    val role: String = "user",
    val weight: Int = 0,
    val badge: String = "User",
    @SerialName("is_owner") val isOwner: Boolean = false,
    @SerialName("is_staff") val isStaff: Boolean = false,
    @SerialName("read_only") val readOnly: Boolean = false,
    @SerialName("can_view_admin") val canViewAdmin: Boolean = false,
    @SerialName("can_view_users") val canViewUsers: Boolean = false,
    @SerialName("can_manage_users") val canManageUsers: Boolean = false,
    @SerialName("can_ban") val canBan: Boolean = false,
    @SerialName("can_mute") val canMute: Boolean = false,
    @SerialName("can_warn") val canWarn: Boolean = false,
    @SerialName("can_change_roles") val canChangeRoles: Boolean = false,
    @SerialName("can_manage_sessions") val canManageSessions: Boolean = false,
    @SerialName("can_manage_announcements") val canManageAnnouncements: Boolean = false,
    @SerialName("can_critical_announcements") val canCriticalAnnouncements: Boolean = false,
    @SerialName("can_manage_reports") val canManageReports: Boolean = false,
    @SerialName("can_delete_reports") val canDeleteReports: Boolean = false,
    @SerialName("can_settings") val canSettings: Boolean = false,
    @SerialName("can_kill_switch") val canKillSwitch: Boolean = false,
    @SerialName("can_view_audit") val canViewAudit: Boolean = false,
    @SerialName("can_transfer_owner") val canTransferOwner: Boolean = false
) {
    /** Может ли актор действовать против цели с указанным весом. */
    fun canActOn(targetRole: String, targetWeight: Int): Boolean =
        targetRole != "owner" && weight > targetWeight
}

/** Жалоба из `public.user_reports`. */
@Serializable
data class AdminReport(
    val id: String,
    @SerialName("reporter_id") val reporterId: String,
    @SerialName("reported_id") val reportedId: String,
    @SerialName("conversation_id") val conversationId: String? = null,
    val reason: String = "other",
    val details: String? = null,
    val status: String = "open",
    val resolution: String? = null,
    @SerialName("reviewed_by") val reviewedBy: String? = null,
    @SerialName("reviewed_at") val reviewedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

/** Строка человекочитаемого журнала из `public.admin_audit_feed`. */
@Serializable
data class AdminAuditEntry(
    val id: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("admin_id") val adminId: String? = null,
    @SerialName("admin_username") val adminUsername: String? = null,
    @SerialName("action_type") val actionType: String = "",
    @SerialName("action_label") val actionLabel: String? = null,
    @SerialName("target_user") val targetUser: String? = null,
    @SerialName("target_username") val targetUsername: String? = null,
    @SerialName("target_id") val targetId: String? = null,
    val details: String? = null
)

/** Веса ролей для клиентской подсказки. Сервер проверяет их сам. */
val ROLE_WEIGHT = mapOf(
    "owner" to 100,
    "super_admin" to 80,
    "admin" to 60,
    "moderator" to 40,
    "helper" to 20,
    "user" to 0
)

val ROLE_LABEL = mapOf(
    "owner" to "Владелец",
    "super_admin" to "Гл. админ",
    "admin" to "Админ",
    "moderator" to "Модератор",
    "helper" to "Помощник",
    "user" to "User"
)

fun roleWeight(role: String?): Int = ROLE_WEIGHT[role ?: "user"] ?: 0
