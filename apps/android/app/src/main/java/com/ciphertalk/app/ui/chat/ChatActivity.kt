package com.ciphertalk.app.ui.chat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.domain.models.Message
import com.ciphertalk.app.domain.models.Sticker
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.theme.BrandGradient
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Экран переписки.
 *
 * Загружает историю, подписывается на Realtime и отправляет сообщения.
 * Оптимистичная вставка: сообщение появляется сразу с пометкой «отправка…»,
 * при ошибке помечается как неотправленное.
 */
class ChatActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Чат"
        val peerId = intent.getStringExtra(EXTRA_PEER_ID)

        if (conversationId.isNullOrBlank()) {
            finish()
            return
        }

        setContent {
            CipherTalkTheme {
                ChatScreen(
                    conversationId = conversationId,
                    title = title,
                    peerId = peerId,
                    onBack = { finish() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "conversation_id"
        const val EXTRA_TITLE = "conversation_title"
        const val EXTRA_PEER_ID = "peer_id"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    conversationId: String,
    title: String,
    peerId: String?,
    onBack: () -> Unit
) {
    val app = LocalContext.current.applicationContext as CipherTalkApp
    val scope = rememberCoroutineScope()

    val myId = remember { app.authRepository.currentUserId }
    val messages = remember { mutableStateListOf<Message>() }
    val listState = rememberLazyListState()

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }

    // Официальный пак стикеров: каталог read-only, картинки локальные.
    var stickers by remember { mutableStateOf<List<Sticker>>(emptyList()) }
    var showStickers by remember { mutableStateOf(false) }
    val stickerCodes = stickers.associate { it.id to it.code }

    // Жалоба на собеседника: причина и свободный комментарий.
    var showReport by remember { mutableStateOf(false) }
    var reportReason by remember { mutableStateOf("spam") }
    var reportDetails by remember { mutableStateOf("") }
    var reportBusy by remember { mutableStateOf(false) }
    var reportDone by remember { mutableStateOf(false) }
    var reportError by remember { mutableStateOf<String?>(null) }
    var reportConfirmed by remember { mutableStateOf(false) }

    // Кнопка «вниз» появляется, когда пользователь отлистал от конца.
    val atBottom by remember {
        derivedStateOf {
            if (messages.isEmpty()) {
                true
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= messages.lastIndex
            }
        }
    }

    // Добавляет сообщение, убирая оптимистичную копию и возможный дубль.
    val mergeIncoming: (Message) -> Unit = { incoming ->
        messages.removeAll { it.id == incoming.id }
        val optimistic = messages.indexOfFirst {
            it.pending &&
                it.senderId == incoming.senderId &&
                it.content == incoming.content &&
                it.stickerId == incoming.stickerId
        }
        if (optimistic >= 0) messages.removeAt(optimistic)
        messages.add(incoming)
    }

    // Сначала подключаем Realtime, потом грузим историю. Сообщения,
    // пришедшие во время загрузки, буферизуются и добавляются после неё —
    // так они не теряются и не дублируются.
    LaunchedEffect(conversationId, reloadKey) {
        loading = true
        error = null

        var ready = false
        val pending = mutableListOf<Message>()
        val subscribed = CompletableDeferred<Unit>()

        val subscription = launch {
            try {
                app.chatRepository.observeMessages(
                    conversationId = conversationId,
                    onSubscribed = { subscribed.complete(Unit) }
                ).collect { incoming ->
                    if (ready) mergeIncoming(incoming) else pending += incoming
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Realtime может быть недоступен — история всё равно загрузится.
            } finally {
                subscribed.complete(Unit)
            }
        }

        // Страховка на случай, если канал не отвечает.
        withTimeoutOrNull(5_000) { subscribed.await() }

        app.chatRepository.messages(conversationId)
            .onSuccess { history ->
                messages.clear()
                messages.addAll(history)
            }
            .onFailure {
                error = friendlyError(it, "Не удалось загрузить сообщения")
            }

        ready = true
        pending.forEach(mergeIncoming)
        loading = false

        subscription.join()
    }

    // Официальный пак неизменяем и общий для всех: грузим один раз.
    LaunchedEffect(Unit) {
        app.stickerRepository.list().onSuccess { stickers = it }
    }

    // После загрузки истории сразу показываем конец переписки.
    LaunchedEffect(loading) {
        if (!loading && messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
        }
    }

    // Новое сообщение прокручивает вниз, только если пользователь уже внизу.
    LaunchedEffect(messages.size) {
        if (!loading && messages.isNotEmpty()) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (lastVisible >= messages.size - 3) {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }
    }

    val send: () -> Unit = {
        val text = draft.trim()
        val senderId = myId

        when {
            text.isEmpty() -> Unit
            senderId == null -> error = "Сессия истекла, войдите заново"
            else -> {
                draft = ""
                sending = true

                val local = Message(
                    id = "local-${System.nanoTime()}",
                    conversationId = conversationId,
                    senderId = senderId,
                    content = text,
                    pending = true
                )
                messages.add(local)

                scope.launch {
                    app.chatRepository.sendMessage(conversationId, senderId, text)
                        .onSuccess { saved ->
                            val index = messages.indexOfFirst { it.id == local.id }
                            if (index >= 0) {
                                messages[index] = saved
                            } else if (messages.none { it.id == saved.id }) {
                                // Realtime уже доставил сообщение раньше ответа.
                                messages.add(saved)
                            }
                        }
                        .onFailure {
                            val index = messages.indexOfFirst { it.id == local.id }
                            if (index >= 0) {
                                messages[index] = messages[index].copy(
                                    pending = false,
                                    failed = true
                                )
                            }
                        }
                    sending = false
                }
            }
        }
    }

    // Отправка стикера: текст пустой, в базе остаётся sticker_id.
    val sendSticker: (Sticker) -> Unit = { sticker ->
        val senderId = myId
        if (senderId == null) {
            error = "Сессия истекла, войдите заново"
        } else if (!sending) {
            sending = true

            val local = Message(
                id = "local-${System.nanoTime()}",
                conversationId = conversationId,
                senderId = senderId,
                content = "",
                stickerId = sticker.id,
                pending = true
            )
            messages.add(local)

            scope.launch {
                app.chatRepository.sendSticker(conversationId, senderId, sticker.id)
                    .onSuccess { saved ->
                        val index = messages.indexOfFirst { it.id == local.id }
                        if (index >= 0) {
                            messages[index] = saved
                        } else if (messages.none { it.id == saved.id }) {
                            messages.add(saved)
                        }
                    }
                    .onFailure {
                        val index = messages.indexOfFirst { it.id == local.id }
                        if (index >= 0) {
                            messages[index] = messages[index].copy(pending = false, failed = true)
                        }
                    }
                sending = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF08120F),
                        MaterialTheme.colorScheme.background,
                        Color(0xFF081018)
                    )
                )
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Назад"
                            )
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(BrandGradient)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = title.firstOrNull()?.uppercase() ?: "?",
                                    color = Color(0xFF052015),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(Modifier.width(10.dp))

                            Column {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Realtime подключён",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    actions = {
                        if (!peerId.isNullOrBlank()) {
                            TextButton(
                                onClick = {
                                    showReport = true
                                    reportDone = false
                                    reportError = null
                                    reportConfirmed = false
                                }
                            ) {
                                Text(
                                    "Жалоба",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                val canSend = draft.isNotBlank() && !sending

                Surface(color = Color.Transparent) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { showStickers = true },
                            enabled = stickers.isNotEmpty()
                        ) {
                            Icon(
                                Icons.Default.EmojiEmotions,
                                contentDescription = "Стикеры",
                                tint = if (stickers.isEmpty()) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }

                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = {
                                Text(
                                    "Сообщение",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            maxLines = 5,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                unfocusedBorderColor = CipherLine,
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                cursorColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .shadow(
                                    elevation = if (canSend) 10.dp else 0.dp,
                                    shape = CircleShape,
                                    ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                    spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                )
                                .clip(CircleShape)
                                .background(
                                    if (canSend) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                                .clickable(enabled = canSend, onClick = send),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Отправить",
                                tint = if (canSend) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                when {
                    loading -> CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.primary
                    )

                    error != null && messages.isEmpty() -> Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EmptyArt(84.dp)
                        Text(
                            text = error ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Проверьте соединение и попробуйте снова.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { reloadKey++ }) {
                            Text("Повторить")
                        }
                    }

                    messages.isEmpty() -> Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        EmptyArt(84.dp)
                        Spacer(Modifier.size(16.dp))
                        Text(
                            text = "Здесь пока пусто",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = "Напишите первое сообщение — оно появится у собеседника сразу.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                            val day = formatDayLabel(message.createdAt)
                            val previousDay = formatDayLabel(messages.getOrNull(index - 1)?.createdAt)

                            if (day.isNotEmpty() && day != previousDay) {
                                DayDivider(day)
                            }

                            MessageBubble(
                                message = message,
                                isMine = message.senderId == myId,
                                stickerRes = message.stickerId
                                    ?.let { stickerCodes[it] }
                                    ?.let(::stickerDrawable)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !atBottom && messages.isNotEmpty(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 18.dp, bottom = 14.dp),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            scope.launch {
                                if (messages.isNotEmpty()) {
                                    listState.animateScrollToItem(messages.lastIndex)
                                }
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "Прокрутить вниз"
                        )
                    }
                }
            }
        }
    }

    if (showReport && !peerId.isNullOrBlank()) {
        val reasons = listOf(
            "spam" to "Спам и реклама",
            "abuse" to "Оскорбления и угрозы",
            "fraud" to "Мошенничество",
            "other" to "Другое"
        )

        AlertDialog(
            onDismissRequest = { if (!reportBusy) showReport = false },
            title = { Text(if (reportDone) "Жалоба отправлена" else "Пожаловаться") },
            text = {
                if (reportDone) {
                    Text(
                        "Спасибо. Жалоба попала в очередь на проверку — " +
                            "администраторы увидят её в панели.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Что не так с пользователем $title?",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        reasons.forEach { (value, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !reportBusy) {
                                        reportReason = value
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = reportReason == value,
                                    onClick = { reportReason = value },
                                    enabled = !reportBusy
                                )
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }

                        OutlinedTextField(
                            value = reportDetails,
                            onValueChange = { reportDetails = it.take(2000) },
                            label = { Text("Комментарий (необязательно)") },
                            minLines = 2,
                            maxLines = 4,
                            enabled = !reportBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        )

                        reportError?.let {
                            Text(
                                text = it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .clickable(enabled = !reportBusy) {
                                    reportConfirmed = !reportConfirmed
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = reportConfirmed,
                                onCheckedChange = { reportConfirmed = it },
                                enabled = !reportBusy
                            )
                            Text(
                                "Подтверждаю: жалоба добросовестная, а не способ " +
                                    "досадить собеседнику.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (reportDone) {
                    TextButton(onClick = { showReport = false }) { Text("Закрыть") }
                } else {
                    TextButton(
                        enabled = !reportBusy && reportConfirmed,
                        onClick = {
                            val reporterId = myId
                            if (reporterId == null) {
                                reportError = "Сессия истекла, войдите заново"
                            } else {
                                reportBusy = true
                                reportError = null
                                scope.launch {
                                    app.reportRepository.submit(
                                        reporterId = reporterId,
                                        reportedId = peerId,
                                        conversationId = conversationId,
                                        reason = reportReason,
                                        details = reportDetails.trim().ifBlank { null }
                                    )
                                        .onSuccess { reportDone = true }
                                        .onFailure {
                                            reportError = friendlyError(
                                                it,
                                                "Не удалось отправить жалобу"
                                            )
                                        }
                                    reportBusy = false
                                }
                            }
                        }
                    ) {
                        Text(if (reportBusy) "Отправляем…" else "Отправить")
                    }
                }
            },
            dismissButton = {
                if (!reportDone) {
                    TextButton(
                        enabled = !reportBusy,
                        onClick = { showReport = false }
                    ) {
                        Text("Отмена")
                    }
                }
            }
        )
    }

    if (showStickers) {
        AlertDialog(
            onDismissRequest = { showStickers = false },
            title = { Text("Стикеры") },
            text = {
                if (stickers.isEmpty()) {
                    Text(
                        "Официальный пак загружается. Проверьте соединение.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Официальный пак Cipher Talk · только чтение",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        stickers.chunked(4).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { sticker ->
                                    val drawable = stickerDrawable(sticker.code)
                                    Box(
                                        modifier = Modifier
                                            .size(58.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                            .clickable {
                                                showStickers = false
                                                sendSticker(sticker)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (drawable != null) {
                                            Image(
                                                painter = painterResource(drawable),
                                                contentDescription = sticker.title,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                sticker.title,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStickers = false }) { Text("Закрыть") }
            }
        )
    }
}
