package com.ciphertalk.app.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.Image
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ciphertalk.app.domain.models.Message
import com.ciphertalk.app.domain.models.Sticker
import com.ciphertalk.app.R
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherOwnBubble
import com.ciphertalk.app.ui.theme.CipherOwnBubbleLine
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Визуальные элементы переписки: пузырь сообщения, разделитель дней,
 * заглушка пустого состояния.
 */

@Composable
fun MessageBubble(
    message: Message,
    isMine: Boolean,
    stickerRes: Int? = null,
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
            modifier = Modifier.widthIn(max = 322.dp)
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

                if (stickerRes != null) {
                    Image(
                        painter = painterResource(stickerRes),
                        contentDescription = "Стикер",
                        modifier = Modifier
                            .size(132.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                } else {
                    Text(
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
