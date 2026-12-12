package com.ciphertalk.admin.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Профиль из таблицы `profiles`.
 *
 * Поля названы так же, как колонки в Supabase, поэтому модель декодируется
 * напрямую из PostgREST.
 */
@Serializable
data class User(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val status: String? = null,
    val tier: String = "free",
    val role: String = "user",
    @SerialName("is_admin") val isAdmin: Boolean = false,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("is_banned") val isBanned: Boolean = false,
    @SerialName("muted_until") val mutedUntil: String? = null
) {
    /** Отображаемое имя: display_name, иначе @username. */
    val label: String
        get() = displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: username?.takeIf { it.isNotBlank() }?.let { "@$it" }
            ?: "Без имени"

    /** Первая буква для заглушки аватарки. */
    val initial: String
        get() = label.removePrefix("@").firstOrNull()?.uppercase() ?: "?"
}
