package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Активная сессия из `public.user_sessions`.
 *
 * Строку создаёт RPC `register_session`, поэтому IP и время входа
 * подставляет сервер, а не клиент.
 */
@Serializable
data class UserSession(
    val id: String,
    @SerialName("device_name") val deviceName: String = "Устройство",
    val platform: String = "android",
    @SerialName("os_version") val osVersion: String? = null,
    val ip: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null
) {
    val isPhone: Boolean
        get() = platform.equals("android", ignoreCase = true) ||
            platform.equals("ios", ignoreCase = true)
}
