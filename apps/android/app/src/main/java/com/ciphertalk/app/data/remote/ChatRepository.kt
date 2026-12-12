package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.models.Conversation
import com.ciphertalk.app.domain.models.Message
import com.ciphertalk.app.domain.models.NewConversation
import com.ciphertalk.app.domain.models.NewMessage
import com.ciphertalk.app.domain.models.NewParticipant
import com.ciphertalk.app.domain.models.NewVoiceMessage
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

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
                otherId != null -> displayLabel(names[otherId]) ?: "Без имени"
                else -> conversation.title ?: "Чат"
            }

            conversation.copy(
                lastMessage = last,
                displayTitle = title,
                peerId = if (conversation.isGroup) null else otherId,
                peerAvatarUrl = if (conversation.isGroup) null else names[otherId ?: ""]?.avatarUrl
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
            message.copy(senderName = displayLabel(names[message.senderId]) ?: "Участник")
        }
    }

    /** Имя собеседника: display_name, иначе @username. */
    private fun displayLabel(user: com.ciphertalk.app.domain.models.User?): String? {
        if (user == null) return null
        val name = user.displayName?.trim()
        if (!name.isNullOrEmpty()) return name
        return user.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
    }

    suspend fun sendMessage(
        conversationId: String,
        senderId: String,
        content: String,
        replyTo: String? = null
    ): Result<Message> = runCatching {
        val text = content.trim()
        require(text.isNotEmpty()) { "Сообщение пустое" }

        client.from("messages")
            .insert(
                NewMessage(
                    conversationId = conversationId,
                    senderId = senderId,
                    content = text,
                    replyTo = replyTo
                )
            ) {
                select()
            }
            .decodeSingle<Message>()
    }

    /** Отправляет стикер: текст пустой, ссылка указывает на каталог. */
    suspend fun sendSticker(
        conversationId: String,
        senderId: String,
        stickerId: String,
        replyTo: String? = null
    ): Result<Message> = runCatching {
        require(stickerId.isNotBlank()) { "Стикер не выбран" }

        client.from("messages")
            .insert(
                NewMessage(
                    conversationId = conversationId,
                    senderId = senderId,
                    content = "",
                    stickerId = stickerId,
                    replyTo = replyTo
                )
            ) {
                select()
            }
            .decodeSingle<Message>()
    }

    /** Отправляет голосовое сообщение с длительностью и waveform. */
    suspend fun sendVoice(
        conversationId: String,
        senderId: String,
        audioUrl: String,
        durationMs: Int,
        waveform: JsonElement? = null,
        replyTo: String? = null
    ): Result<Message> = runCatching {
        require(audioUrl.isNotBlank()) { "Запись не загрузилась" }

        client.from("messages")
            .insert(
                NewVoiceMessage(
                    conversationId = conversationId,
                    senderId = senderId,
                    audioUrl = audioUrl,
                    audioDurationMs = durationMs.coerceIn(0, 600_000),
                    waveform = waveform,
                    replyTo = replyTo
                )
            ) {
                select()
            }
            .decodeSingle<Message>()
    }

    /** Удалить сообщение может только автор: проверяет SECURITY DEFINER RPC. */
    suspend fun deleteMessage(messageId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "delete_message",
            parameters = buildJsonObject { put("p_message", messageId) }
        )
        Unit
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

        created.copy(displayTitle = displayLabel(target) ?: "Чат")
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
                    displayLabel(profiles.getProfile(message.senderId).getOrNull()) ?: "Участник"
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

    /**
     * Очищает историю только для текущего пользователя:
     * сервер ставит cleared_at в его строке участника.
     */
    suspend fun clearConversation(conversationId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "clear_conversation",
            parameters = buildJsonObject { put("p_conversation", conversationId) }
        )
        Unit
    }

    /** Удаляет чат из списка текущего пользователя, не затрагивая собеседника. */
    suspend fun leaveConversation(conversationId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "leave_conversation",
            parameters = buildJsonObject { put("p_conversation", conversationId) }
        )
        Unit
    }

    suspend fun blockUser(userId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "block_user",
            parameters = buildJsonObject { put("p_user", userId) }
        )
        Unit
    }

    suspend fun unblockUser(userId: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "unblock_user",
            parameters = buildJsonObject { put("p_user", userId) }
        )
        Unit
    }
}
