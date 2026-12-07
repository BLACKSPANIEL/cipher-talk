package com.ciphertalk.app.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Жалоба на пользователя.
 *
 * `reporter_id` всегда равен текущему пользователю, `reported_id` — тому,
 * на кого жалуются. Реальную проверку прав делает RLS: подставить чужой id
 * нельзя, сервер отклонит вставку.
 */
@Serializable
private data class NewUserReport(
    @SerialName("reporter_id") val reporterId: String,
    @SerialName("reported_id") val reportedId: String,
    @SerialName("conversation_id") val conversationId: String? = null,
    val reason: String,
    val details: String? = null
)

class ReportRepository(private val client: SupabaseClient) {

    suspend fun submit(
        reporterId: String,
        reportedId: String,
        conversationId: String?,
        reason: String,
        details: String?
    ): Result<Unit> = runCatching {
        require(reporterId != reportedId) { "Нельзя пожаловаться на себя" }

        client.from("user_reports").insert(
            NewUserReport(
                reporterId = reporterId,
                reportedId = reportedId,
                conversationId = conversationId,
                reason = reason,
                details = details
            )
        )
        Unit
    }
}
