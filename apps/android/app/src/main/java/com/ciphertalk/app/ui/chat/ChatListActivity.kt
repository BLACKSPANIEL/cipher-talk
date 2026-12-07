package com.ciphertalk.app.ui.chat

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.domain.models.Announcement
import com.ciphertalk.app.domain.models.Conversation
import com.ciphertalk.app.domain.models.isLive
import com.ciphertalk.app.domain.models.priority
import com.ciphertalk.app.ui.announcements.AnnouncementStore
import com.ciphertalk.app.ui.announcements.UpdatesActivity
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.profile.ProfileActivity
import com.ciphertalk.app.ui.settings.AppSettingsStore
import com.ciphertalk.app.ui.theme.BrandGradient
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Список чатов текущего пользователя.
 *
 * Экран перезагружает данные при возврате из чата (onResume),
 * чтобы последнее сообщение было актуальным без ручного pull-to-refresh.
 */
class ChatListActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = CipherTalkApp.from(this)
        if (app.bootstrapError != null) {
            startActivity(Intent(this, com.ciphertalk.app.ui.auth.LoginActivity::class.java))
            finish()
            return
        }

        if (!app.authRepository.isSignedIn()) {
            startActivity(Intent(this, com.ciphertalk.app.ui.auth.LoginActivity::class.java))
            finish()
            return
        }

        setContent {
            CipherTalkTheme {
                ChatListScreen(
                    onOpenChat = { conversation ->
                        // Открытый чат сразу считается прочитанным.
                        InboxStore.clear(this, conversation.id)
                        // Жалоба имеет смысл только в личном чате: в группе
                        // непонятно, на кого именно жалуются.
                        val peerId = if (conversation.isGroup) {
                            null
                        } else {
                            conversation.participants
                                .firstOrNull { it.userId != app.authRepository.currentUserId }
                                ?.userId
                        }
                        startActivity(
                            Intent(this, ChatActivity::class.java)
                                .putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversation.id)
                                .putExtra(ChatActivity.EXTRA_TITLE, conversation.displayTitle)
                                .putExtra(ChatActivity.EXTRA_PEER_ID, peerId)
                        )
                    },
                    onOpenProfile = {
                        startActivity(Intent(this, ProfileActivity::class.java))
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reloadTick += 1
    }

    companion object {
        /** Меняется при каждом возврате на экран — триггер перезагрузки. */
        var reloadTick by mutableStateOf(0)
    }
}

@Composable
private fun ChatListScreen(
    onOpenChat: (Conversation) -> Unit,
    onOpenProfile: () -> Unit
) {
    val app = LocalContext.current.applicationContext as CipherTalkApp
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userId = app.authRepository.currentUserId

    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showNewChat by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var unread by remember { mutableStateOf(InboxStore.unread(context)) }
    var pinned by remember { mutableStateOf(InboxStore.pinned(context)) }
    var announcements by remember { mutableStateOf<List<Announcement>>(emptyList()) }
    var dismissed by remember { mutableStateOf(AnnouncementStore.dismissed(context)) }
    var compactChats by remember { mutableStateOf(AppSettingsStore.compactChats(context)) }
    var hidePreviews by remember { mutableStateOf(AppSettingsStore.hidePreviews(context)) }

    val reload: () -> Unit = {
        unread = InboxStore.unread(context)
        pinned = InboxStore.pinned(context)
        compactChats = AppSettingsStore.compactChats(context)
        hidePreviews = AppSettingsStore.hidePreviews(context)

        if (userId == null) {
            error = "Сессия истекла, войдите заново"
            loading = false
        } else {
            loading = true
            error = null
            scope.launch {
                app.chatRepository.listConversations(userId)
                    .onSuccess { conversations = it }
                    .onFailure { error = friendlyError(it, "Не удалось загрузить чаты") }
                loading = false
            }
        }
    }

    LaunchedEffect(ChatListActivity.reloadTick) { reload() }


    // Объявления обновляются при каждом возврате на экран: администратор
    // мог включить тех. работы, пока чат был открыт.
    LaunchedEffect(ChatListActivity.reloadTick) {
        dismissed = AnnouncementStore.dismissed(context)
        app.announcementRepository.list().onSuccess { announcements = it }
    }

    val banner = remember(announcements, dismissed) {
        announcements
            .filter { it.isLive() && it.id !in dismissed }
            .minByOrNull { it.priority() }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val currentReload by rememberUpdatedState(reload)

    // Отметка присутствия: пока экран на переднем плане, раз в минуту
    // обновляем last_seen_at. После закрытия приложения отметка стареет,
    // и другие клиенты перестают показывать «в сети».
    LaunchedEffect(userId, lifecycleOwner) {
        if (userId == null) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                app.profileRepository.touchPresence()
                delay(60_000)
            }
        }
    }

    // Новое сообщение в любом чате обновляет превью, порядок и счётчик.
    // Пока экран не на переднем плане, подписка не держится.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                app.chatRepository.observeInbox().collect { message ->
                    val known = conversations.any { it.id == message.conversationId }

                    if (!known) {
                        // Чат создан на другом устройстве — перечитываем список.
                        delay(400)
                        currentReload()
                    } else {
                        conversations = conversations.map { conversation ->
                            if (conversation.id == message.conversationId) {
                                conversation.copy(lastMessage = message)
                            } else {
                                conversation
                            }
                        }

                        if (message.senderId != userId) {
                            InboxStore.bump(context, message.conversationId)
                            unread = InboxStore.unread(context)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Realtime недоступен — остаётся ручное обновление.
            }
        }
    }

    val visible = remember(conversations, pinned, query) {
        val needle = query.trim()
        val filtered = if (needle.isEmpty()) {
            conversations
        } else {
            conversations.filter { conversation ->
                conversation.displayTitle.contains(needle, ignoreCase = true) ||
                    conversation.lastMessage?.content?.contains(needle, ignoreCase = true) == true
            }
        }

        filtered.sortedWith(
            compareByDescending<Conversation> { if (it.id in pinned) 1 else 0 }
                .thenByDescending { it.lastMessage?.createdAt ?: it.createdAt ?: "" }
        )
    }

    val subtitle = if (query.isNotBlank()) {
        "Найдено: ${visible.size}"
    } else {
        chatsLabel(conversations.size)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A1512), MaterialTheme.colorScheme.background)
                )
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ChatListHeader(
                initial = (app.authRepository.currentEmail?.firstOrNull() ?: '?')
                    .uppercase(),
                subtitle = subtitle,
                onRefresh = reload,
                onProfile = onOpenProfile
            )

            banner?.let { announcement ->
                AnnouncementBanner(
                    announcement = announcement,
                    onOpen = {
                        context.startActivity(Intent(context, UpdatesActivity::class.java))
                    },
                    onDismiss = {
                        AnnouncementStore.dismiss(context, announcement.id)
                        dismissed = AnnouncementStore.dismissed(context)
                    }
                )
                Spacer(Modifier.height(8.dp))
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text("Поиск по чатам", style = MaterialTheme.typography.bodySmall)
                },
                leadingIcon = {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Очистить поиск",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                    unfocusedBorderColor = CipherLine.copy(alpha = 0.9f),
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )

            Spacer(Modifier.height(10.dp))

            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    loading && conversations.isEmpty() -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    error != null && conversations.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = error ?: "",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center
                            )
                            Button(onClick = reload) { Text("Повторить") }
                        }
                    }

                    conversations.isEmpty() -> {
                        EmptyState(
                            title = "Пока тихо",
                            text = "Нажмите «Новый чат» и введите username собеседника — переписка появится здесь."
                        )
                    }

                    visible.isEmpty() -> {
                        EmptyState(
                            title = "Ничего не найдено",
                            text = "Попробуйте другой запрос: имя или текст последнего сообщения."
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 4.dp,
                                bottom = 104.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(visible, key = { it.id }) { conversation ->
                                ConversationCard(
                                    conversation = conversation,
                                    unread = unread[conversation.id] ?: 0,
                                    pinned = conversation.id in pinned,
                                    compact = compactChats,
                                    hidePreviews = hidePreviews,
                                    onClick = { onOpenChat(conversation) },
                                    onTogglePin = {
                                        InboxStore.togglePin(context, conversation.id)
                                        pinned = InboxStore.pinned(context)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showNewChat = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(20.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            text = { Text("Новый чат", fontWeight = FontWeight.SemiBold) }
        )
    }

    if (showNewChat) {
        NewChatDialog(
            onDismiss = { showNewChat = false },
            onCreated = { conversation ->
                showNewChat = false
                InboxStore.clear(context, conversation.id)
                reload()
                onOpenChat(conversation)
            }
        )
    }
}

@Composable
private fun AnnouncementBanner(
    announcement: Announcement,
    onOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = when (announcement.kind) {
        "maintenance" -> Color(0xFFFBBF24)
        "update" -> Color(0xFF4ADE80)
        "incident" -> Color(0xFFF87171)
        else -> Color(0xFF60A5FA)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent)
            )

            Spacer(Modifier.width(9.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bannerKindLabel(announcement.kind),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
                Text(
                    text = announcement.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            TextButton(onClick = onOpen) {
                Text("Подробнее", style = MaterialTheme.typography.labelMedium)
            }

            IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Скрыть объявление",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

private fun bannerKindLabel(kind: String): String = when (kind) {
    "maintenance" -> "ТЕХ. РАБОТЫ"
    "update" -> "ОБНОВЛЕНИЕ"
    "incident" -> "ИНЦИДЕНТ"
    else -> "НОВОСТЬ"
}

@Composable
private fun ChatListHeader(
    initial: String,
    subtitle: String,
    onRefresh: () -> Unit,
    onProfile: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(BrandGradient)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "C",
                color = Color(0xFF052015),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Cipher Talk",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        IconButton(onClick = onRefresh) {
            Icon(
                Icons.Default.Refresh,
                contentDescription = "Обновить",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .clickable(onClick = onProfile),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ConversationCard(
    conversation: Conversation,
    unread: Int,
    pinned: Boolean,
    compact: Boolean,
    hidePreviews: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit
) {
    val title = conversation.displayTitle.ifBlank { "Чат" }
    val preview = if (hidePreviews) {
        "Текст сообщения скрыт"
    } else {
        conversation.lastMessage?.content ?: "Нет сообщений"
    }
    val avatarSize = if (compact) 44.dp else 54.dp
    val verticalPadding = if (compact) 8.dp else 12.dp

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, CipherLine.copy(alpha = 0.85f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(
                start = 14.dp,
                end = 6.dp,
                top = verticalPadding,
                bottom = verticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(BrandGradient)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title.firstOrNull()?.uppercase() ?: "?",
                    color = Color(0xFF052015),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatListTime(
                            conversation.lastMessage?.createdAt ?: conversation.createdAt
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.size(3.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (unread > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .height(20.dp)
                                .widthIn(min = 20.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (unread > 99) "99+" else unread.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onTogglePin,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Default.Star,
                    contentDescription = if (pinned) "Открепить чат" else "Закрепить чат",
                    modifier = Modifier.size(17.dp),
                    tint = if (pinned) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
                    }
                )
            }
        }
    }
}

@Composable
private fun EmptyState(title: String, text: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EmptyArt()
        Spacer(Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun NewChatDialog(
    onDismiss: () -> Unit,
    onCreated: (Conversation) -> Unit
) {
    val app = LocalContext.current.applicationContext as CipherTalkApp
    val scope = rememberCoroutineScope()

    var username by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        shape = RoundedCornerShape(26.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        icon = {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(BrandGradient)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = null,
                    tint = Color(0xFF052015)
                )
            }
        },
        title = { Text("Новый чат", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Введите username пользователя Cipher Talk.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    enabled = !loading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !loading && username.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    val myId = app.authRepository.currentUserId ?: return@Button
                    loading = true
                    error = null
                    scope.launch {
                        app.chatRepository.startDirectConversation(myId, username)
                            .onSuccess { onCreated(it) }
                            .onFailure { error = friendlyError(it, "Не удалось создать чат") }
                        loading = false
                    }
                }
            ) {
                Text(if (loading) "Создаём…" else "Создать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !loading) { Text("Отмена") }
        }
    )
}

private fun chatsLabel(count: Int): String = when {
    count % 10 == 1 && count % 100 != 11 -> "$count чат"
    count % 10 in 2..4 && count % 100 !in 12..14 -> "$count чата"
    else -> "$count чатов"
}
