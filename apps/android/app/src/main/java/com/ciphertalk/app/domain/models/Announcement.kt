package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Сервисное объявление из таблицы `announcements`.
 *
 * RLS отдаёт обычному пользователю только активные объявления в окне показа,
 * поэтому клиент дополнительно проверяет окно на случай рассинхрона часов.
 */
@Serializable
data class Announcement(
    val id: String,
    val title: String,
    val body: String,
    val kind: String = "info",
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("starts_at") val startsAt: String? = null,
    @SerialName("ends_at") val endsAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

/** Активно ли объявление в указанный момент. */
fun Announcement.isLive(now: Instant = Instant.now()): Boolean {
    if (!isActive) return false

    val start = startsAt.toInstantOrNull() ?: Instant.EPOCH
    val end = endsAt.toInstantOrNull()
    return !now.isBefore(start) && (end == null || now.isBefore(end))
}

/** Приоритет для полосы сверху: инциденты важнее новостей. */
fun Announcement.priority(): Int = when (kind) {
    "incident" -> 0
    "maintenance" -> 1
    "update" -> 2
    else -> 3
}

private fun String?.toInstantOrNull(): Instant? {
    if (this.isNullOrBlank()) return null
    return runCatching { OffsetDateTime.parse(this).toInstant() }
        .recoverCatching { Instant.parse(this) }
        .getOrNull()
}
