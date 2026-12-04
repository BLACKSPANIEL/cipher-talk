package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.models.Conversation
import com.ciphertalk.app.domain.models.Message
import com.ciphertalk.app.domain.models.NewConversation
import com.ciphertalk.app.domain.models.NewMessage
import com.ciphertalk.app.domain.models.NewParticipant
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Чаты и сообщения.
 *
 * Список чатов строится из `conversations` + вложенных участников.
 * Последнее сообщение и имена участников подтягиваются отдельными
 * запросами: для MVP это проще и предсказуемее, чем сложный embed.
 */
class ChatRepository(
    private val client: SupabaseClient,
    private val profiles: ProfileRepository
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun listConversations(userId: String): Result<List<Conversation>> = runCatching {
        // RLS уже отдаёт только чаты, где пользователь — участник,
        // поэтому фильтр по user_id здесь не нужен.
        val rows = client.from("conversations")
            .select(
                Columns.raw(
                    "id,is_group,title,created_at," +
                        "participants:conversation_participants!inner(user_id,joined_at)"
                )
            ) {
                order("created_at", Order.DESCENDING)
            }
            .decodeList<Conversation>()

        val participantIds = rows
            .flatMap { conversation -> conversation.participants.map { it.userId } }
            .toSet()

        val names = profiles.getProfiles(participantIds).getOrDefault(emptyMap())

        rows.map { conversation ->
            val last = lastMessage(conversation.id).getOrNull()
            val otherId = conversation.participants
                .map { it.userId }
                .firstOrNull { it != userId }

            val title = when {
                conversation.isGroup -> conversation.title ?: "Группа"
                otherId != null -> names[otherId]?.username ?: "Без имени"
                else -> conversation.title ?: "Чат"
            }

            conversation.copy(
                lastMessage = last,
                displayTitle = title
            )
        }
    }

    private suspend fun lastMessage(conversationId: String): Result<Message?> = runCatching {
        client.from("messages")
            .select {
                filter { eq("conversation_id", conversationId) }
                order("created_at", Order.DESCENDING)
                limit(1)
            }
            .decodeSingleOrNull<Message>()
    }

    suspend fun messages(conversationId: String): Result<List<Message>> = runCatching {
        // Берём последние 500 сообщений, а не первые: в долгом чате
        // пользователю нужен актуальный конец переписки.
        val list = client.from("messages")
            .select {
                filter { eq("conversation_id", conversationId) }
                order("created_at", Order.DESCENDING)
                limit(500)
            }
            .decodeList<Message>()
            .reversed()

        withSenderNames(list)
    }

    private suspend fun withSenderNames(list: List<Message>): List<Message> {
        if (list.isEmpty()) return list

        val names = profiles
            .getProfiles(list.map { it.senderId }.toSet())
            .getOrDefault(emptyMap())

        return list.map { message ->
            message.copy(senderName = names[message.senderId]?.username ?: "Участник")
        }
    }

    suspend fun sendMessage(
        conversationId: String,
        senderId: String,
        content: String
    ): Result<Message> = runCatching {
        val text = content.trim()
        require(text.isNotEmpty()) { "Сообщение пустое" }

        client.from("messages")
            .insert(
                NewMessage(
                    conversationId = conversationId,
                    senderId = senderId,
                    content = text
                )
            ) {
                select()
            }
            .decodeSingle<Message>()
    }

    /**
     * Ищет личный чат с пользователем по username или создаёт новый.
     * Групповые чаты в этой версии не создаются из UI.
     */
    suspend fun startDirectConversation(
        myId: String,
        username: String
    ): Result<Conversation> = runCatching {
        val clean = username.trim().removePrefix("@").lowercase()
        val target = profiles.findByUsername(clean).getOrThrow()
            ?: error("Пользователь @$clean не найден")

        if (target.id == myId) error("Нельзя начать чат с самим собой")

        val mine = listConversations(myId).getOrThrow()
        val existing = mine.firstOrNull { conversation ->
            !conversation.isGroup &&
                conversation.participants.map { it.userId }.toSet() == setOf(myId, target.id)
        }
        if (existing != null) return@runCatching existing

        val created = client.from("conversations")
            .insert(NewConversation(isGroup = false, title = null)) {
                select()
            }
            .decodeSingle<Conversation>()

        client.from("conversation_participants").insert(
            listOf(
                NewParticipant(created.id, myId),
                NewParticipant(created.id, target.id)
            )
        )

        created.copy(displayTitle = target.username ?: "Чат")
    }

    /**
     * Подписка на новые сообщения через Supabase Realtime.
     *
     * RLS и так отдаёт только строки из чатов пользователя, поэтому
     * фильтр по conversation_id применяется на клиенте.
     *
     * [onSubscribed] вызывается после подключения канала: экран чата
     * загружает историю уже после подписки и не теряет сообщения,
     * пришедшие в процессе загрузки.
     */
    fun observeMessages(
        conversationId: String,
        onSubscribed: () -> Unit = {}
    ): Flow<Message> = flow {
        val channel = client.channel("messages:$conversationId:${System.nanoTime()}")

        val changes = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }

        channel.subscribe()
        onSubscribed()

        val names = mutableMapOf<String, String>()

        try {
            changes.collect { action ->
                val message = runCatching {
                    json.decodeFromJsonElement<Message>(action.record)
                }.getOrNull() ?: return@collect

                if (message.conversationId != conversationId) return@collect

                val senderName = names[message.senderId] ?: (
                    profiles.getProfile(message.senderId).getOrNull()?.username ?: "Участник"
                    ).also { names[message.senderId] = it }

                emit(message.copy(senderName = senderName))
            }
        } finally {
            runCatching { channel.unsubscribe() }
        }
    }

    /**
     * Подписка на новые сообщения, доступные пользователю.
     *
     * Поток отдаёт сами сообщения: список чатов обновляет превью,
     * порядок и локальный счётчик непрочитанных без полной перезагрузки.
     * RLS ограничивает поток чатами, в которых пользователь участвует.
     */
    fun observeInbox(): Flow<Message> = flow {
        val channel = client.channel("inbox:${System.nanoTime()}")

        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }

        channel.subscribe()

        try {
            inserts.collect { action ->
                val message = runCatching {
                    json.decodeFromJsonElement<Message>(action.record)
                }.getOrNull() ?: return@collect

                emit(message)
            }
        } finally {
            runCatching { channel.unsubscribe() }
        }
    }
}
