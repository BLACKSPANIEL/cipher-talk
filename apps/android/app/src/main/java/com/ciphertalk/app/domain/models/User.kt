package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Профиль пользователя из таблицы `profiles`.
 *
 * Поля названы так же, как колонки в Supabase, поэтому модель можно
 * декодировать напрямую из PostgREST без промежуточного DTO.
 */
@Serializable
data class User(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val status: String? = null,
    val tier: String = "free",
    @SerialName("is_admin") val isAdmin: Boolean = false
)
