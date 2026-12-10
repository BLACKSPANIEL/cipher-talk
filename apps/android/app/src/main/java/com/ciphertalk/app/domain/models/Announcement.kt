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
    val severity: String = "news",
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("starts_at") val startsAt: String? = null,
    @SerialName("ends_at") val endsAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("target_version") val targetVersion: String? = null,
    @SerialName("min_version") val minVersion: String? = null,
    @SerialName("download_url") val downloadUrl: String? = null,
    val platform: String = "all"
)

/** Активно ли объявление в указанный момент. */
fun Announcement.isLive(now: Instant = Instant.now()): Boolean {
    if (!isActive) return false

    val start = startsAt.toInstantOrNull() ?: Instant.EPOCH
    val end = endsAt.toInstantOrNull()
    return !now.isBefore(start) && (end == null || now.isBefore(end))
}

/** Приоритет для полосы сверху: инциденты и критичные обновления важнее. */
fun Announcement.priority(): Int = when {
    severity == "critical" -> 0
    kind == "incident" -> 1
    kind == "maintenance" -> 2
    severity == "soft" || kind == "update" -> 3
    else -> 4
}

/** Это объявление о релизе клиента, а не просто новость. */
val Announcement.isRelease: Boolean
    get() = severity == "soft" || severity == "critical" ||
        (kind == "update" && !targetVersion.isNullOrBlank())

private fun String?.toInstantOrNull(): Instant? {
    if (this.isNullOrBlank()) return null
    return runCatching { OffsetDateTime.parse(this).toInstant() }
        .recoverCatching { Instant.parse(this) }
        .getOrNull()
}
