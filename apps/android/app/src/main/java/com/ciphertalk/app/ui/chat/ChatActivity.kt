package com.ciphertalk.app.ui.chat

import com.ciphertalk.app.ui.common.LocalizedActivity
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Forward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.domain.models.Conversation
import com.ciphertalk.app.domain.models.Message
import com.ciphertalk.app.domain.models.Sticker
import com.ciphertalk.app.domain.models.StickerPack
import com.ciphertalk.app.domain.models.User
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.profile.ProfileActivity
import com.ciphertalk.app.ui.theme.BrandGradient
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.security.PinLockGate
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Экран переписки.
 *
 * Загружает историю, подписывается на Realtime и отправляет сообщения.
 * Поддерживает ответы, удаление автором, стикеры/GIF, голосовые и меню
 * действий по долгому нажатию на сообщение.
 */
class ChatActivity : LocalizedActivity() {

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
                PinLockGate {
                    ChatScreen(
                        conversationId = conversationId,
                        title = title,
                        peerId = peerId,
                        onBack = { finish() }
                    )
                }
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
    val context = LocalContext.current
    val app = context.applicationContext as CipherTalkApp
    val scope = rememberCoroutineScope()

    val myId = remember { app.authRepository.currentUserId }
    val messages = remember { mutableStateListOf<Message>() }
    val listState = rememberLazyListState()

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }

    var replyTo by remember { mutableStateOf<Message?>(null) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var forwardSource by remember { mutableStateOf<Message?>(null) }
    var forwardTarget by remember { mutableStateOf("") }
    var forwardBusy by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf<Message?>(null) }

    // Стикеры: официальные + подписки.
    var packs by remember { mutableStateOf<List<StickerPack>>(emptyList()) }
    val packStickers = remember { mutableStateMapOf<String, List<Sticker>>() }
    var showPicker by remember { mutableStateOf(false) }
    var pickerTab by remember { mutableIntStateOf(0) }
    var gifUrlInput by remember { mutableStateOf("") }

    // Голосовые.
    var recording by remember { mutableStateOf(false) }
    var recordElapsed by remember { mutableIntStateOf(0) }
    var recordFile by remember { mutableStateOf<File?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordStart by remember { mutableLongStateOf(0L) }
    val amplitudes = remember { mutableStateListOf<Float>() }
    var playingId by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    var peerProfile by remember { mutableStateOf<User?>(null) }

    fun stopPlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        playingId = null
    }

    fun toggleVoice(message: Message) {
        val source = message.audioUrl ?: return
        if (playingId == message.id) {
            stopPlayer()
            return
        }
        stopPlayer()
        val mp = MediaPlayer()
        runCatching {
            mp.setDataSource(source)
            mp.prepare()
            mp.start()
            player = mp
            playingId = message.id
            mp.setOnCompletionListener {
                runCatching { it.release() }
                if (player === it) player = null
                playingId = null
            }
        }.onFailure {
            runCatching { mp.release() }
            player = null
            playingId = null
            error = "Не удалось воспроизвести запись"
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            recorder = null
            runCatching { player?.release() }
            player = null
        }
    }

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
                it.stickerId == incoming.stickerId &&
                it.audioUrl == incoming.audioUrl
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

    LaunchedEffect(peerId) {
        val id = peerId ?: return@LaunchedEffect
        app.profileRepository.getProfile(id).onSuccess { peerProfile = it }
    }

    // Паки для панели стикеров: официальные и подписки.
    LaunchedEffect(Unit) {
        runCatching {
            val feed = app.stickerRepository.packFeed()
            packs = feed.filter { it.isActive && (it.isOfficial || it.isSubscribed) }
            packs.forEach { pack ->
                app.stickerRepository.stickersForPack(pack.id)
                    .onSuccess { packStickers[pack.id] = it }
            }
        }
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
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastIndex
            if (lastVisible >= messages.size - 4) {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }
    }

    fun sendText(text: String) {
        val senderId = myId
        if (senderId == null) {
            error = "Сессия истекла, войдите заново"
            return
        }
        val clean = text.trim()
        if (clean.isEmpty() || sending) return

        val replyId = replyTo?.id
        replyTo = null
        draft = ""
        sending = true

        val local = Message(
            id = "local-${System.nanoTime()}",
            conversationId = conversationId,
            senderId = senderId,
            content = clean,
            replyTo = replyId,
            pending = true,
            senderName = "Вы"
        )
        messages.add(local)

        scope.launch {
            app.chatRepository.sendMessage(conversationId, senderId, clean, replyId)
                .onSuccess { saved ->
                    val index = messages.indexOfFirst { it.id == local.id }
                    if (index >= 0) messages[index] = saved.copy(senderName = "Вы")
                    else if (messages.none { it.id == saved.id }) messages.add(saved)
                }
                .onFailure {
                    val index = messages.indexOfFirst { it.id == local.id }
                    if (index >= 0) {
                        messages[index] = messages[index].copy(pending = false, failed = true)
                    }
                    error = friendlyError(it, "Не удалось отправить сообщение")
                }
            sending = false
        }
    }

    val send: () -> Unit = { sendText(draft) }

    fun sendSticker(sticker: Sticker) {
        val senderId = myId
        if (senderId == null) {
            error = "Сессия истекла, войдите заново"
        } else if (!sending) {
            sending = true
            showPicker = false
            val replyId = replyTo?.id
            replyTo = null

            val local = Message(
                id = "local-${System.nanoTime()}",
                conversationId = conversationId,
                senderId = senderId,
                content = "",
                stickerId = sticker.id,
                replyTo = replyId,
                pending = true,
                senderName = "Вы"
            )
            messages.add(local)

            scope.launch {
                app.chatRepository.sendSticker(conversationId, senderId, sticker.id, replyId)
                    .onSuccess { saved ->
                        val index = messages.indexOfFirst { it.id == local.id }
                        if (index >= 0) messages[index] = saved.copy(senderName = "Вы")
                        else if (messages.none { it.id == saved.id }) messages.add(saved)
                    }
                    .onFailure {
                        val index = messages.indexOfFirst { it.id == local.id }
                        if (index >= 0) {
                            messages[index] = messages[index].copy(pending = false, failed = true)
                        }
                        error = friendlyError(it, "Не удалось отправить стикер")
                    }
                sending = false
            }
        }
    }

    fun sendGif(url: String) {
        val clean = url.trim()
        if (clean.isBlank()) {
            error = "Вставьте ссылку на GIF"
            return
        }
        showPicker = false
        gifUrlInput = ""
        sendText(clean)
    }

    lateinit var stopRecording: (Boolean) -> Unit

    fun startRecording() {
        if (recording) return
        error = null
        amplitudes.clear()
        recordElapsed = 0
        val file = File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
        val next = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        runCatching {
            next.setAudioSource(MediaRecorder.AudioSource.MIC)
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setAudioSamplingRate(44_100)
            next.setAudioEncodingBitRate(64_000)
            next.setOutputFile(file.absolutePath)
            next.prepare()
            next.start()
        }.onSuccess {
            recorder = next
            recordFile = file
            recordStart = SystemClock.elapsedRealtime()
            recording = true
            scope.launch {
                while (recording) {
                    delay(90)
                    val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    amplitudes.add((amp / 32767f).coerceIn(0.04f, 1f))
                    recordElapsed = (SystemClock.elapsedRealtime() - recordStart).toInt()
                    if (recordElapsed >= 600_000) stopRecording(true)
                }
            }
        }.onFailure {
            runCatching { next.release() }
            recorder = null
            recordFile = null
            recording = false
            error = "Микрофон недоступен"
        }
    }

    stopRecording = fun(withSend: Boolean) {
        if (!recording) return
        recording = false
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null

        val file = recordFile
        val duration = (SystemClock.elapsedRealtime() - recordStart).toInt().coerceIn(0, 600_000)
        recordFile = null
        recordElapsed = 0

        if (file == null) return

        if (!withSend || duration < 400) {
            file.delete()
            if (duration < 400 && withSend) error = "Слишком короткая запись"
            return
        }

        val senderId = myId
        if (senderId == null) {
            file.delete()
            error = "Сессия истекла, войдите заново"
            return
        }

        val replyId = replyTo?.id
        replyTo = null
        val bars = amplitudes.toList().let { raw ->
            if (raw.size <= 40) raw else {
                val step = raw.size.toFloat() / 40f
                (0 until 40).map { raw[(it * step).toInt().coerceIn(0, raw.lastIndex)] }
            }
        }
        val waveform = JsonArray(bars.map { JsonPrimitive(it.toDouble()) })

        val local = Message(
            id = "local-voice-${System.nanoTime()}",
            conversationId = conversationId,
            senderId = senderId,
            content = "",
            replyTo = replyId,
            audioUrl = file.absolutePath,
            audioDurationMs = duration,
            waveform = waveform,
            pending = true,
            senderName = "Вы"
        )
        messages.add(local)

        scope.launch {
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes == null) {
                val index = messages.indexOfFirst { it.id == local.id }
                if (index >= 0) messages[index] = local.copy(pending = false, failed = true)
                error = "Не удалось прочитать запись"
                return@launch
            }

            val upload = app.storageRepository.uploadVoice(senderId, bytes, "m4a")
            upload.onFailure {
                val index = messages.indexOfFirst { it.id == local.id }
                if (index >= 0) messages[index] = local.copy(pending = false, failed = true)
                error = friendlyError(it, "Не удалось загрузить голосовое")
            }

            val url = upload.getOrNull() ?: return@launch
            app.chatRepository.sendVoice(
                conversationId = conversationId,
                senderId = senderId,
                audioUrl = url,
                durationMs = duration,
                waveform = waveform,
                replyTo = replyId
            ).onSuccess { saved ->
                val index = messages.indexOfFirst { it.id == local.id }
                if (index >= 0) messages[index] = saved.copy(senderName = "Вы")
                else if (messages.none { it.id == saved.id }) messages.add(saved)
            }.onFailure {
                val index = messages.indexOfFirst { it.id == local.id }
                if (index >= 0) messages[index] = local.copy(pending = false, failed = true)
                error = friendlyError(it, "Не удалось отправить голосовое")
            }
        }
    }

    val recordPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startRecording() else error = "Разрешите доступ к микрофону"
    }

    fun requestRecord() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startRecording() else recordPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun copyMessage(message: Message) {
        val text = when {
            message.isVoice -> "Голосовое сообщение"
            message.stickerId != null -> "Стикер"
            else -> message.content
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Cipher Talk", text))
        selected = null
    }

    fun openForward(message: Message) {
        selected = null
        forwardSource = message
        forwardTarget = ""
        scope.launch {
            app.chatRepository.listConversations(myId ?: "")
                .onSuccess { conversations = it.filter { chat -> chat.id != conversationId } }
                .onFailure { error = friendlyError(it, "Не удалось загрузить чаты") }
        }
    }

    fun forwardNow() {
        val source = forwardSource ?: return
        if (forwardTarget.isBlank() || forwardBusy) return
        val senderId = myId ?: return
        forwardBusy = true
        scope.launch {
            val result = when {
                source.stickerId != null ->
                    app.chatRepository.sendSticker(forwardTarget, senderId, source.stickerId)
                source.isVoice ->
                    app.chatRepository.sendVoice(
                        forwardTarget,
                        senderId,
                        source.audioUrl!!,
                        source.audioDurationMs ?: 0,
                        source.waveform
                    )
                else -> app.chatRepository.sendMessage(forwardTarget, senderId, source.content)
            }
            result.onSuccess {
                forwardSource = null
                forwardTarget = ""
            }.onFailure { error = friendlyError(it, "Не удалось переслать сообщение") }
            forwardBusy = false
        }
    }

    fun removeMessage(message: Message) {
        confirmDelete = null
        selected = null
        scope.launch {
            app.chatRepository.deleteMessage(message.id)
                .onSuccess {
                    messages.removeAll { it.id == message.id }
                    if (playingId == message.id) stopPlayer()
                }
                .onFailure { error = friendlyError(it, "Не удалось удалить сообщение") }
        }
    }

    fun addPack(packId: String) {
        scope.launch {
            app.stickerRepository.subscribe(packId)
                .onSuccess {
                    runCatching {
                        val feed = app.stickerRepository.packFeed()
                        packs = feed.filter { it.isActive && (it.isOfficial || it.isSubscribed) }
                        val pack = packs.firstOrNull { it.id == packId }
                        if (pack != null) {
                            app.stickerRepository.stickersForPack(pack.id)
                                .onSuccess { packStickers[pack.id] = it }
                        }
                    }
                    error = null
                }
                .onFailure { error = friendlyError(it, "Не удалось добавить пак") }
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                if (!peerId.isNullOrBlank()) {
                                    context.startActivity(
                                        Intent(context, ProfileActivity::class.java)
                                            .putExtra(ProfileActivity.EXTRA_USER_ID, peerId)
                                    )
                                }
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(BrandGradient)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!peerProfile?.avatarUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = peerProfile?.avatarUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = title.firstOrNull()?.uppercase() ?: "?",
                                        color = Color(0xFF052015),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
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
                                        text = peerProfile?.status ?: "Realtime",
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
                Surface(color = Color.Transparent) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        replyTo?.let { quoted ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                                    .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        quoted.senderName ?: "Сообщение",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        when {
                                            quoted.isVoice -> "Голосовое"
                                            quoted.stickerId != null -> "Стикер"
                                            else -> quoted.content.take(80)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { replyTo = null }) {
                                    Icon(Icons.Default.Close, contentDescription = "Отменить ответ")
                                }
                            }
                        }

                        if (recording) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFEF4444))
                                )
                                Text(
                                    formatDuration(recordElapsed),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Запись…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { stopRecording(false) }) { Text("Отмена") }
                                IconButton(
                                    onClick = { stopRecording(true) },
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                ) {
                                    Icon(
                                        Icons.Default.Stop,
                                        contentDescription = "Отправить запись",
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconButton(
                                    onClick = { showPicker = true },
                                    enabled = !loading
                                ) {
                                    Icon(
                                        Icons.Default.EmojiEmotions,
                                        contentDescription = "Эмодзи, стикеры и GIF",
                                        tint = MaterialTheme.colorScheme.primary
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

                                val canSend = draft.isNotBlank() && !sending
                                val sendEnabled = canSend || (!canSend && draft.isBlank())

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
                                        .clickable(enabled = !recording) {
                                            if (canSend) send() else requestRecord()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (canSend) {
                                            Icons.AutoMirrored.Filled.Send
                                        } else {
                                            Icons.Default.Mic
                                        },
                                        contentDescription = if (canSend) "Отправить" else "Голосовое",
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

                            val sticker = message.stickerId?.let { id ->
                                packs.firstNotNullOfOrNull { pack ->
                                    packStickers[pack.id]?.firstOrNull { it.id == id }
                                }
                            }
                            val quoted = message.replyTo?.let { id ->
                                messages.firstOrNull { it.id == id }
                            }

                            MessageBubble(
                                message = message,
                                isMine = message.senderId == myId,
                                sticker = sticker,
                                quoted = quoted,
                                isPlaying = playingId == message.id,
                                onLongPress = { selected = message },
                                onPlayVoice = { toggleVoice(message) },
                                onAddPack = { packId -> addPack(packId) }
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

    if (showPicker) {
        ModalBottomSheet(
            onDismissRequest = { showPicker = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(430.dp)
                    .padding(horizontal = 8.dp)
            ) {
                TabRow(selectedTabIndex = pickerTab) {
                    listOf("Эмодзи", "Стикеры", "GIF").forEachIndexed { index, label ->
                        Tab(
                            selected = pickerTab == index,
                            onClick = { pickerTab = index },
                            text = { Text(label) }
                        )
                    }
                }

                when (pickerTab) {
                    0 -> EmojiPanel { emoji ->
                        draft += emoji
                        showPicker = false
                    }

                    1 -> StickerPanel(
                        packs = packs,
                        stickers = packStickers,
                        onPick = ::sendSticker,
                        onAddPack = ::addPack
                    )

                    else -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Вставьте прямую ссылку на GIF (Tenor, Giphy или другой хостинг).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = gifUrlInput,
                            onValueChange = { gifUrlInput = it },
                            label = { Text("https://…/animation.gif") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { sendGif(gifUrlInput) },
                            enabled = gifUrlInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Отправить GIF")
                        }
                    }
                }
            }
        }
    }

    selected?.let { message ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Сообщение") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        onClick = {
                            replyTo = message
                            selected = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Reply, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Ответить", modifier = Modifier.weight(1f))
                    }
                    TextButton(
                        onClick = { copyMessage(message) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Копировать", modifier = Modifier.weight(1f))
                    }
                    TextButton(
                        onClick = { openForward(message) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Forward, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Переслать", modifier = Modifier.weight(1f))
                    }
                    if (message.senderId == myId && !message.pending) {
                        TextButton(
                            onClick = {
                                confirmDelete = message
                                selected = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Удалить",
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selected = null }) { Text("Закрыть") }
            }
        )
    }

    confirmDelete?.let { message ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Удалить сообщение?") },
            text = { Text("Сообщение исчезнет у всех участников чата. Отменить это нельзя.") },
            confirmButton = {
                TextButton(onClick = { removeMessage(message) }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Отмена") }
            }
        )
    }

    forwardSource?.let { source ->
        AlertDialog(
            onDismissRequest = { if (!forwardBusy) forwardSource = null },
            title = { Text("Переслать сообщение") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        when {
                            source.isVoice -> "Голосовое сообщение"
                            source.stickerId != null -> "Стикер"
                            else -> source.content.take(140)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (conversations.isEmpty()) {
                        Text(
                            "Других чатов пока нет.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        conversations.forEach { chat ->
                            val selectedChat = forwardTarget == chat.id
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selectedChat) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { forwardTarget = chat.id }
                            ) {
                                Text(
                                    chat.displayTitle.ifBlank { "Чат" },
                                    modifier = Modifier.padding(10.dp),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::forwardNow,
                    enabled = !forwardBusy && forwardTarget.isNotBlank()
                ) {
                    Text(if (forwardBusy) "Пересылаем…" else "Переслать")
                }
            },
            dismissButton = {
                TextButton(onClick = { forwardSource = null }, enabled = !forwardBusy) {
                    Text("Отмена")
                }
            }
        )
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
                                androidx.compose.material3.RadioButton(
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
                            androidx.compose.material3.Checkbox(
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
}

@Composable
private fun EmojiPanel(onPick: (String) -> Unit) {
    val emojis = listOf(
        "😀", "😄", "😁", "😂", "🤣", "😊", "😍", "🥰",
        "😘", "😎", "🤔", "😅", "😉", "🙃", "😇", "🥳",
        "😢", "😭", "😤", "😡", "🤯", "😴", "🤗", "🤝",
        "👍", "👎", "👏", "🙏", "💪", "✌️", "👌", "🤞",
        "❤️", "💚", "💙", "🔥", "✨", "🎉", "💯", "⭐",
        "☕", "🍕", "🎮", "🎧", "🚀", "🌙", "☀️", "🌈"
    )

    LazyVerticalGrid(
        columns = GridCells.Fixed(8),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(10.dp)
    ) {
        gridItems(emojis) { emoji ->
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onPick(emoji) },
                contentAlignment = Alignment.Center
            ) {
                Text(emoji, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun StickerPanel(
    packs: List<StickerPack>,
    stickers: Map<String, List<Sticker>>,
    onPick: (Sticker) -> Unit,
    onAddPack: (String) -> Unit
) {
    if (packs.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "Стикеры загружаются. Проверьте соединение.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        packs.forEach { pack ->
            item(key = pack.id) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pack.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (pack.isOfficial) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "официальный",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (!pack.isOfficial && !pack.isSubscribed) {
                            TextButton(onClick = { onAddPack(pack.id) }) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Добавить")
                            }
                        }
                    }

                    val rows = (stickers[pack.id] ?: emptyList()).chunked(5)
                    if (rows.isEmpty()) {
                        Text(
                            "В паке пока нет стикеров.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { sticker ->
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                        .clickable { onPick(sticker) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val local = stickerDrawable(sticker.code)
                                    if (local != null) {
                                        androidx.compose.foundation.Image(
                                            painter = androidx.compose.ui.res.painterResource(local),
                                            contentDescription = sticker.label,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        AsyncImage(
                                            model = sticker.imageUrl,
                                            contentDescription = sticker.label,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
