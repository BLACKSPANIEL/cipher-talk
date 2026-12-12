package com.ciphertalk.app.ui.stickers

import com.ciphertalk.app.ui.common.LocalizedActivity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.domain.models.Sticker
import com.ciphertalk.app.domain.models.StickerNotification
import com.ciphertalk.app.domain.models.StickerPack
import com.ciphertalk.app.ui.chat.stickerDrawable
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.security.PinLockGate
import com.ciphertalk.app.ui.theme.BrandGradient
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * «Мои стикеры»: создание UGC-паков, загрузка WebP, статусы модерации
 * и уведомления об отклонении.
 *
 * Всё изменяющее идёт через RPC: прямые INSERT/DELETE в `stickers`
 * и `sticker_packs` закрыты правами. Сервер проверяет лимиты
 * (5 паков, 20 стикеров в паке, 5 стикеров в сутки).
 */
class StickerManagerActivity : LocalizedActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CipherTalkTheme {
                PinLockGate {
                    StickerManagerScreen(onBack = { finish() })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StickerManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as CipherTalkApp
    val scope = rememberCoroutineScope()
    val myId = app.authRepository.currentUserId

    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    var packs by remember { mutableStateOf<List<StickerPack>>(emptyList()) }
    var stickers by remember { mutableStateOf<Map<String, List<Sticker>>>(emptyMap()) }
    var notifications by remember { mutableStateOf<List<StickerNotification>>(emptyList()) }

    var showCreate by remember { mutableStateOf(false) }
    var packName by remember { mutableStateOf("") }

    var targetPack by remember { mutableStateOf<StickerPack?>(null) }
    var confirmDelete by remember { mutableStateOf<StickerPack?>(null) }
    var uploadingNotice by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        loading = true
        error = null
        val userId = myId
        if (userId == null) {
            error = "Сессия истекла, войдите заново"
            loading = false
            return
        }

        app.stickerRepository.myPacks(userId)
            .onSuccess { list ->
                packs = list
                val map = mutableMapOf<String, List<Sticker>>()
                list.forEach { pack ->
                    app.stickerRepository.stickersForPack(pack.id, includeAll = true)
                        .onSuccess { map[pack.id] = it }
                }
                stickers = map
            }
            .onFailure { error = friendlyError(it, "Не удалось загрузить паки") }

        app.stickerRepository.notifications()
            .onSuccess { notifications = it }
        loading = false
    }

    LaunchedEffect(Unit) {
        refresh()
        app.stickerRepository.notifications()
            .onSuccess { list ->
                if (list.any { !it.isRead }) {
                    app.stickerRepository.markNotificationsRead()
                }
            }
    }

    fun uploadSticker(uri: Uri, pack: StickerPack) {
        val userId = myId ?: run {
            error = "Сессия истекла, войдите заново"
            return
        }
        busy = true
        uploadingNotice = "Готовим WebP…"
        error = null
        scope.launch {
            val bytes = runCatching { compressToWebp(context, uri) }.getOrNull()
            if (bytes == null) {
                busy = false
                uploadingNotice = null
                error = "Не удалось прочитать картинку"
                return@launch
            }

            uploadingNotice = "Загружаем стикер…"
            val upload = app.stickerRepository.uploadSticker(userId, bytes)
            val url = upload.getOrNull()
            if (url == null) {
                busy = false
                uploadingNotice = null
                error = friendlyError(upload.exceptionOrNull(), "Не удалось загрузить стикер")
                return@launch
            }

            app.stickerRepository.addSticker(pack.id, url, null)
                .onSuccess {
                    notice = "Стикер отправлен на проверку"
                    refresh()
                }
                .onFailure { error = friendlyError(it, "Стикер не добавлен") }

            busy = false
            uploadingNotice = null
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val pack = targetPack
        targetPack = null
        if (uri != null && pack != null) uploadSticker(uri, pack)
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = { Text("Мои стикеры", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF08120F), MaterialTheme.colorScheme.background)
                    )
                )
        ) {
            when {
                loading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 108.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    error?.let {
                        item {
                            NoticeCard(
                                text = it,
                                danger = true,
                                onRetry = { scope.launch { refresh() } }
                            )
                        }
                    }

                    notice?.let {
                        item { NoticeCard(text = it, onDismiss = { notice = null }) }
                    }

                    if (notifications.isNotEmpty()) {
                        item {
                            Text(
                                "Уведомления",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        items(notifications.size) { index ->
                            val item = notifications[index]
                            NoticeCard(text = item.message)
                        }
                    }

                    if (packs.isEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, CipherLine)
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Своих паков пока нет",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "Создайте пак и загрузите до 20 WebP-стикеров. " +
                                            "Каждый стикер проходит проверку перед публикацией.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    items(packs.size) { index ->
                        val pack = packs[index]
                        PackCard(
                            pack = pack,
                            stickers = stickers[pack.id].orEmpty(),
                            onAddSticker = {
                                if (!busy) {
                                    targetPack = pack
                                    picker.launch("image/*")
                                }
                            },
                            onDelete = { confirmDelete = pack }
                        )
                    }
                }
            }

            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Новый пак", fontWeight = FontWeight.SemiBold) }
            )

            uploadingNotice?.let { text ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CipherLine),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 92.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { if (!busy) showCreate = false },
            title = { Text("Новый пак стикеров") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = packName,
                        onValueChange = { packName = it.take(50) },
                        label = { Text("Название") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Text(
                        "Пак уйдёт на проверку. Лимит — 5 активных паков.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = packName.isNotBlank() && !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            app.stickerRepository.createPack(packName)
                                .onSuccess {
                                    showCreate = false
                                    packName = ""
                                    notice = "Пак создан и отправлен на проверку"
                                    refresh()
                                }
                                .onFailure { error = friendlyError(it, "Не удалось создать пак") }
                            busy = false
                        }
                    }
                ) { Text(if (busy) "Создаём…" else "Создать") }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }, enabled = !busy) { Text("Отмена") }
            }
        )
    }

    confirmDelete?.let { pack ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Удалить пак?") },
            text = {
                Text(
                    "Пак «${pack.name}» и все его стикеры исчезнут. " +
                        "Сообщения с уже отправленными стикерами останутся."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = null
                        scope.launch {
                            app.stickerRepository.deletePack(pack.id)
                                .onSuccess {
                                    notice = "Пак удалён"
                                    refresh()
                                }
                                .onFailure { error = friendlyError(it, "Не удалось удалить пак") }
                        }
                    }
                ) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun PackCard(
    pack: StickerPack,
    stickers: List<Sticker>,
    onAddSticker: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, CipherLine)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(BrandGradient)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        pack.name.firstOrNull()?.uppercase() ?: "?",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF052015)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        pack.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusChip(
                            when {
                                pack.isOfficial -> "официальный"
                                pack.isApproved -> "одобрен"
                                else -> "на проверке"
                            },
                            good = pack.isApproved || pack.isOfficial
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${stickers.size}/${20} · ${pack.pendingCount} на модерации",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!pack.isOfficial) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Удалить пак",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (stickers.isEmpty()) {
                Text(
                    "Стикеров пока нет.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((((stickers.size + 4) / 5) * 62).dp.coerceAtMost(310.dp)),
                    userScrollEnabled = false
                ) {
                    gridItems(stickers, key = { it.id }) { sticker ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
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
                            if (sticker.isPending) {
                                Text(
                                    "проверка",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (sticker.isRejected) {
                                Text(
                                    "отклонён",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            if (stickers.any { it.isRejected && !it.reviewNote.isNullOrBlank() }) {
                stickers.filter { it.isRejected && !it.reviewNote.isNullOrBlank() }.forEach {
                    Text(
                        "Отклонено: ${it.reviewNote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (!pack.isOfficial && pack.isActive) {
                Button(
                    onClick = onAddSticker,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить стикер")
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, good: Boolean) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (good) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else Color(0xFFF59E0B).copy(alpha = 0.16f)
            )
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = if (good) MaterialTheme.colorScheme.primary else Color(0xFFF59E0B)
        )
    }
}

@Composable
private fun NoticeCard(
    text: String,
    danger: Boolean = false,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    Surface(
        color = if (danger) {
            MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
        },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (danger) MaterialTheme.colorScheme.error.copy(alpha = 0.4f) else CipherLine
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!danger && onDismiss == null) {
                Icon(
                    Icons.Default.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            onRetry?.let {
                TextButton(onClick = it) { Text("Повторить") }
            }
            onDismiss?.let {
                TextButton(onClick = it) { Text("Ок") }
            }
        }
    }
}

/**
 * Декодирует картинку, ужимает до 512 px по длинной стороне и кодирует WebP.
 * Качество понижается, пока файл не влезет в лимит bucket'а (512 КБ).
 */
private fun compressToWebp(context: android.content.Context, uri: Uri): ByteArray? {
    val input = context.contentResolver.openInputStream(uri) ?: return null
    val original = input.use { BitmapFactory.decodeStream(it) } ?: return null

    val maxSide = 512
    val scale = minOf(1f, maxSide.toFloat() / maxOf(original.width, original.height))
    val scaled = if (scale < 1f) {
        Bitmap.createScaledBitmap(
            original,
            (original.width * scale).toInt().coerceAtLeast(1),
            (original.height * scale).toInt().coerceAtLeast(1),
            true
        )
    } else {
        original
    }

    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION")
        Bitmap.CompressFormat.WEBP
    }

    var quality = 88
    var bytes: ByteArray
    do {
        val out = ByteArrayOutputStream()
        scaled.compress(format, quality, out)
        bytes = out.toByteArray()
        quality -= 10
    } while (bytes.size > 512 * 1024 && quality >= 40)

    if (scaled !== original) scaled.recycle()
    original.recycle()

    return bytes.takeIf { it.size <= 512 * 1024 }
}
