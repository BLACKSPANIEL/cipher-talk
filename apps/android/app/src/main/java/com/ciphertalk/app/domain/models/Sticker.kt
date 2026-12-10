package com.ciphertalk.app.domain.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Стикер официального пака Cipher Talk.
 *
 * Каталог read-only: `code` — стабильный ключ, по нему клиент подбирает
 * локальную картинку. Свои паки и редактор не поддерживаются.
 */
@Serializable
data class Sticker(
    val id: String,
    val code: String,
    val title: String,
    val pack: String = "cipher_official",
    @SerialName("sort_order") val sortOrder: Int = 0
)
