package com.ciphertalk.app.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ciphertalk.app.R
import com.ciphertalk.app.domain.models.Message
import com.ciphertalk.app.domain.models.Sticker
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherOwnBubble
import com.ciphertalk.app.ui.theme.CipherOwnBubbleLine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.absoluteValue
import androidx.compose.ui.res.painterResource

/**
 * Визуальные элементы переписки: пузырь сообщения, разделитель дней,
 * заглушка пустого состояния.
 */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: Message,
    isMine: Boolean,
    sticker: Sticker? = null,
    quoted: Message? = null,
    isPlaying: Boolean = false,
    onLongPress: () -> Unit = {},
    onPlayVoice: () -> Unit = {},
    onAddPack: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val shape = if (isMine) {
        RoundedCornerShape(
            topStart = 18.dp,
            topEnd = 18.dp,
            bottomStart = 18.dp,
            bottomEnd = 6.dp
        )
    } else {
        RoundedCornerShape(
            topStart = 18.dp,
            topEnd = 18.dp,
            bottomStart = 6.dp,
            bottomEnd = 18.dp
        )
    }

    val packId = stickerPackId(message.content)
    val gifUrl = gifUrl(message.content)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp),
        contentAlignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            color = if (isMine) CipherOwnBubble else MaterialTheme.colorScheme.surfaceVariant,
            shape = shape,
            border = BorderStroke(
                1.dp,
                if (isMine) CipherOwnBubbleLine else CipherLine.copy(alpha = 0.9f)
            ),
            modifier = Modifier
                .widthIn(max = 322.dp)
                .combinedClickable(
                    onClick = {},
                    onLongClick = onLongPress
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
                if (!isMine && !message.senderName.isNullOrBlank()) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.size(2.dp))
                }

                quoted?.let {
                    QuotePreview(quoted = it, isMine = isMine)
                    Spacer(Modifier.size(5.dp))
                }

                when {
                    sticker != null -> StickerContent(sticker)
                    message.isVoice -> VoiceContent(
                        message = message,
                        isMine = isMine,
                        isPlaying = isPlaying,
                        onPlay = onPlayVoice
                    )
                    packId != null -> StickerPackCard(packId = packId, onAddPack = onAddPack)
                    gifUrl != null -> AsyncImage(
                        model = gifUrl,
                        contentDescription = "GIF",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .height(180.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    else -> Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isMine) Color(0xFFE6FBEE) else MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(Modifier.size(4.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        message.failed -> {
                            Text(
                                text = "не отправлено",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.size(5.dp))
                        }

                        message.pending -> {
                            Text(
                                text = "отправка…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.size(5.dp))
                        }

                        isMine -> {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Доставлено",
                                modifier = Modifier.size(12.dp),
                                tint = Color(0xFF86EFAC)
                            )
                            Spacer(Modifier.size(4.dp))
                        }
                    }

                    Text(
                        text = formatTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMine) {
                            Color(0xFFA7D8B9)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuotePreview(quoted: Message, isMine: Boolean) {
    val preview = when {
        quoted.stickerId != null -> "Стикер"
        quoted.isVoice -> "Голосовое сообщение"
        stickerPackId(quoted.content) != null -> "Пак стикеров"
        else -> quoted.content.take(90)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isMine) Color(0xFF0F2E1F).copy(alpha = 0.7f)
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
            )
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = quoted.senderName ?: if (isMine) "Вы" else "Собеседник",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = preview,
                style = MaterialTheme.typography.labelSmall,
                color = if (isMine) Color(0xFFA7D8B9) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StickerContent(sticker: Sticker) {
    val local = stickerDrawable(sticker.code)
    if (local != null) {
        Image(
            painter = painterResource(local),
            contentDescription = sticker.label,
            modifier = Modifier
                .size(132.dp)
                .clip(RoundedCornerShape(16.dp))
        )
    } else if (!sticker.imageUrl.isNullOrBlank()) {
        AsyncImage(
            model = sticker.imageUrl,
            contentDescription = sticker.label,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(140.dp)
                .clip(RoundedCornerShape(16.dp))
        )
    } else {
        Text(sticker.label, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VoiceContent(
    message: Message,
    isMine: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit
) {
    val bars = waveformBars(message)
    val tint = if (isMine) Color(0xFFE6FBEE) else MaterialTheme.colorScheme.onSurface

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.widthIn(min = 170.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (isMine) Color(0xFF0F3D28) else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                )
                .combinedClickable(onClick = onPlay, onLongClick = {}),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                tint = if (isMine) Color(0xFF86EFAC) else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(Modifier.width(8.dp))

        Row(
            modifier = Modifier.height(28.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            bars.forEach { value ->
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height((6 + value * 20).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (isPlaying) MaterialTheme.colorScheme.primary
                            else tint.copy(alpha = 0.55f)
                        )
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        Text(
            text = formatDuration(message.audioDurationMs ?: 0),
            style = MaterialTheme.typography.labelSmall,
            color = if (isMine) Color(0xFFA7D8B9) else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StickerPackCard(packId: String, onAddPack: ((String) -> Unit)?) {
    Column(
        modifier = Modifier
            .widthIn(min = 200.dp, max = 260.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .border(1.dp, CipherLine, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF22C55E), Color(0xFF0EA5E9)))),
                contentAlignment = Alignment.Center
            ) {
                Text("S", fontWeight = FontWeight.Black, color = Color(0xFF052015))
            }
            Spacer(Modifier.width(9.dp))
            Column {
                Text(
                    "Пак стикеров",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "cipher://sticker-pack",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (onAddPack != null) {
            TextButton(
                onClick = { onAddPack(packId) },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Добавить себе")
            }
        }
    }
}

@Composable
fun DayDivider(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = CipherLine.copy(alpha = 0.7f)
        )
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = CipherLine.copy(alpha = 0.7f)
        )
    }
}

/** Декоративная заглушка для пустых списков. */
@Composable
fun EmptyArt(size: Dp = 96.dp) {
    val shape = RoundedCornerShape(size * 0.31f)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.10f)
                    )
                )
            )
            .border(1.dp, CipherLine, shape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size * 0.62f)
                .clip(CircleShape)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.30f)
            )
        }
    }
}

// Локальные картинки официального пака. Соответствие по стабильному code.
fun stickerDrawable(code: String?): Int? = when (code) {
    "hi" -> R.drawable.sticker_hi
    "ok" -> R.drawable.sticker_ok
    "love" -> R.drawable.sticker_love
    "lol" -> R.drawable.sticker_lol
    "sad" -> R.drawable.sticker_sad
    "angry" -> R.drawable.sticker_angry
    "think" -> R.drawable.sticker_think
    "party" -> R.drawable.sticker_party
    else -> null
}

private val PACK_MARKER = Regex("cipher://sticker-pack/([0-9a-fA-F-]{36})")
private val GIF_URL = Regex("https?://\\S+\\.(gif|webp|mp4)(\\?\\S*)?", RegexOption.IGNORE_CASE)

fun stickerPackId(content: String): String? =
    PACK_MARKER.find(content)?.groupValues?.getOrNull(1)

fun gifUrl(content: String): String? =
    GIF_URL.find(content.trim())?.value

fun formatDuration(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

private fun waveformBars(message: Message): List<Float> {
    val raw = (message.waveform as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.content?.toFloatOrNull() }
        ?.filter { it.isFinite() }
        .orEmpty()

    if (raw.size >= 8) {
        // Прореживаем до 26 столбиков, чтобы пузырь не распухал.
        val step = raw.size.toFloat() / 26f
        return (0 until 26).map { index ->
            raw[(index * step).toInt().coerceIn(0, raw.lastIndex)].coerceIn(0.05f, 1f)
        }
    }

    val seed = message.id.hashCode().absoluteValue
    return (0 until 22).map { index ->
        val value = ((seed shr (index % 15)) + index * 37) % 100
        0.18f + value / 130f
    }
}

private fun parseDateTime(value: String?): ZonedDateTime? {
    if (value.isNullOrBlank()) return null

    return runCatching {
        OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault())
    }.recoverCatching {
        Instant.parse(value).atZone(ZoneId.systemDefault())
    }.getOrNull()
}

fun formatTime(value: String?): String =
    parseDateTime(value)?.format(DateTimeFormatter.ofPattern("HH:mm")) ?: ""

fun formatListTime(value: String?): String {
    val dateTime = parseDateTime(value) ?: return ""
    val date = dateTime.toLocalDate()
    return if (date == LocalDate.now()) {
        dateTime.format(DateTimeFormatter.ofPattern("HH:mm"))
    } else {
        dateTime.format(DateTimeFormatter.ofPattern("dd.MM"))
    }
}

/** Подпись для разделителя дней: «Сегодня», «Вчера» или дата. */
fun formatDayLabel(value: String?): String {
    val dateTime = parseDateTime(value) ?: return ""
    val date = dateTime.toLocalDate()
    val today = LocalDate.now()
    val locale = Locale.forLanguageTag("ru")

    return when {
        date == today -> "Сегодня"
        date == today.minusDays(1) -> "Вчера"
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("d MMMM", locale))
        else -> date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))
    }
}
