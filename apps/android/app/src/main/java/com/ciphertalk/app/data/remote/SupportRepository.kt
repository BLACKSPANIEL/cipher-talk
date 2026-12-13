package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.models.SupportNotification
import com.ciphertalk.app.domain.models.SupportTicket
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Обращения в поддержку.
 *
 * INSERT разрешён RLS только от имени текущего пользователя: подставить
 * чужой `user_id` нельзя. Статус и ответ меняет только серверный RPC с
 * проверкой веса, поэтому клиент работает только с чтением и вставкой.
 */
class SupportRepository(private val client: SupabaseClient) {

    suspend fun submit(userId: String, subject: String, message: String): Result<Unit> =
        runCatching {
            val cleanSubject = subject.trim().take(120)
            val cleanMessage = message.trim().take(8000)
            require(cleanSubject.isNotEmpty()) { "Укажите тему обращения" }
            require(cleanMessage.isNotEmpty()) { "Напишите сообщение" }

            client.from("support_tickets").insert(
                NewSupportTicket(
                    userId = userId,
                    subject = cleanSubject,
                    message = cleanMessage
                )
            )
            Unit
        }

    /** Свои тикеты. RPC — setof, поэтому decodeList. */
    suspend fun myTickets(): Result<List<SupportTicket>> = runCatching {
        client.postgrest.rpc("my_support_tickets").decodeList<SupportTicket>()
    }

    /** Ответы администраторов. RPC тоже возвращает setof. */
    suspend fun myNotifications(): Result<List<SupportNotification>> = runCatching {
        client.postgrest.rpc("my_support_notifications").decodeList<SupportNotification>()
    }

    @Serializable
    private data class NewSupportTicket(
        @SerialName("user_id") val userId: String,
        val subject: String,
        val message: String
    )
}
