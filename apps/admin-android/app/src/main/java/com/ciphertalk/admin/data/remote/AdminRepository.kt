package com.ciphertalk.admin.data.remote

import com.ciphertalk.admin.domain.models.AdminAuditEntry
import com.ciphertalk.admin.domain.models.AdminCapabilities
import com.ciphertalk.admin.domain.models.AdminReport
import com.ciphertalk.admin.domain.models.AdminSupportTicket
import com.ciphertalk.admin.domain.models.User
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Административные операции.
 *
 * Права проверяет сервер: `admin_capabilities` возвращает матрицу, а все
 * изменяющие действия идут через security definer RPC. Прямой UPDATE
 * `profiles` для роли/бана/мута заблокирован триггером и RLS.
 */
class AdminRepository(private val client: SupabaseClient) {

    /**
     * `admin_capabilities` возвращает один объект jsonb, поэтому здесь
     * используется decodeSingle, а не decodeList.
     */
    suspend fun capabilities(): Result<AdminCapabilities> = runCatching {
        client.postgrest.rpc("admin_capabilities").decodeSingle<AdminCapabilities>()
    }

    suspend fun reports(): Result<List<AdminReport>> = runCatching {
        client.from("user_reports")
            .select {
                order("created_at", Order.DESCENDING)
                limit(200)
            }
            .decodeList<AdminReport>()
    }

    /** Переносит жалобу в другой статус. Проверяющего ставит триггер. */
    suspend fun setReportStatus(
        reportId: String,
        status: String,
        resolution: String? = null
    ): Result<Unit> = runCatching {
        require(status in REPORT_STATUSES) { "Неизвестный статус жалобы" }
        client.from("user_reports").update(
            ReportPatch(
                status = status,
                resolution = resolution?.trim()?.takeIf { it.isNotEmpty() }
            )
        ) {
            filter { eq("id", reportId) }
        }
        Unit
    }

    suspend fun users(): Result<List<User>> = runCatching {
        client.from("profiles")
            .select {
                order("created_at", Order.DESCENDING)
                limit(500)
            }
            .decodeList<User>()
    }

    suspend fun setBan(userId: String, banned: Boolean, reason: String?): Result<Unit> =
        runCatching {
            client.postgrest.rpc(
                function = "admin_set_ban",
                parameters = buildJsonObject {
                    put("p_user", userId)
                    put("p_banned", banned)
                    put("p_reason", reason?.trim()?.takeIf { it.isNotEmpty() })
                }
            )
            Unit
        }

    /** minutes = 0 снимает мут, -1 — бессрочный, иначе срок в минутах. */
    suspend fun setMute(userId: String, minutes: Int, reason: String?): Result<Unit> =
        runCatching {
            client.postgrest.rpc(
                function = "admin_set_mute",
                parameters = buildJsonObject {
                    put("p_user", userId)
                    put("p_minutes", minutes)
                    put("p_reason", reason?.trim()?.takeIf { it.isNotEmpty() })
                }
            )
            Unit
        }

    suspend fun warn(userId: String, reason: String): Result<Unit> = runCatching {
        require(reason.isNotBlank()) { "Укажите причину предупреждения" }
        client.postgrest.rpc(
            function = "admin_warn_user",
            parameters = buildJsonObject {
                put("p_user", userId)
                put("p_reason", reason.trim())
            }
        )
        Unit
    }

    suspend fun audit(limit: Int = 200): Result<List<AdminAuditEntry>> = runCatching {
        client.postgrest.rpc(
            function = "admin_audit_feed",
            parameters = buildJsonObject { put("p_limit", limit) }
        ).decodeList<AdminAuditEntry>()
    }

    /** Тикеты поддержки. Один RPC отдаёт только доступные staff записи. */
    suspend fun supportTickets(status: String? = null): Result<List<AdminSupportTicket>> =
        runCatching {
            client.postgrest.rpc(
                function = "admin_support_tickets",
                parameters = buildJsonObject { put("p_status", status) }
            ).decodeList<AdminSupportTicket>()
        }

    /** Статус и/или ответ по тикету. Изменение создаёт уведомление пользователю. */
    suspend fun updateSupportTicket(
        ticketId: String,
        status: String? = null,
        reply: String? = null
    ): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "admin_support_ticket_update",
            parameters = buildJsonObject {
                put("p_ticket_id", ticketId)
                put("p_status", status)
                put("p_reply", reply)
            }
        )
        Unit
    }

    @Serializable
    private data class ReportPatch(
        val status: String,
        val resolution: String? = null,
        @SerialName("reviewed_by") val reviewedBy: String? = null
    )

    private companion object {
        val REPORT_STATUSES = setOf("open", "reviewing", "resolved", "dismissed")
    }
}
