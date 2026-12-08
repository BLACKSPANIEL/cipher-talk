package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Ответ публичной функции public.check_version().
 *
 * Проверка работает до входа: RPC доступна anon-ключу, поэтому устаревший
 * клиент узнаёт о критическом обновлении сразу после запуска.
 */
@Serializable
data class VersionCheck(
    val status: String = "ok",
    val latest: String = "",
    @SerialName("min_version") val minVersion: String = "",
    @SerialName("download_url") val downloadUrl: String = "",
    val notes: String = "",
    val title: String = "",
    val platform: String = "android",
    @SerialName("current_version") val currentVersion: String = "",
    val forced: Boolean = false,
    @SerialName("checked_at") val checkedAt: String? = null
) {
    val isSoft: Boolean get() = status == "soft"
    val isCritical: Boolean get() = status == "critical" || forced
}
