package com.ciphertalk.admin.ui.common

import java.io.IOException

/**
 * Переводит технические ошибки Supabase/Ktor в понятный текст.
 *
 * Неизвестные сообщения показываем как есть: скрывать детали хуже,
 * чем показать технический текст.
 */
fun friendlyError(error: Throwable?, fallback: String): String {
    if (error == null) return fallback

    val message = error.message.orEmpty()

    return when {
        error is IOException ->
            "Нет соединения с интернетом. Проверьте сеть и повторите."

        message.contains("Invalid login credentials", ignoreCase = true) ->
            "Неверный email или пароль."

        message.contains("Email not confirmed", ignoreCase = true) ->
            "Подтвердите email по ссылке из письма, затем войдите."

        message.contains("row-level security", ignoreCase = true) ||
            message.contains("42501", ignoreCase = true) ||
            message.contains("permission denied", ignoreCase = true) ->
            "Недостаточно прав для этого действия. Проверьте роль аккаунта."

        message.contains("PGRST202", ignoreCase = true) ||
            message.contains("could not find the function", ignoreCase = true) ->
            "Сервер не знает нужную функцию. Примените миграции Supabase."

        message.contains("PGRST204", ignoreCase = true) ||
            message.contains("does not exist", ignoreCase = true) ->
            "Сервер не знает нужную колонку. Примените миграции Supabase."

        message.contains("rate limit", ignoreCase = true) ||
            message.contains("too many requests", ignoreCase = true) ->
            "Слишком много попыток. Подождите минуту и повторите."

        message.contains("JWT expired", ignoreCase = true) ->
            "Сессия истекла, войдите заново."

        message.isBlank() -> fallback
        else -> message
    }
}

/** Короткий идентификатор для карточек. */
fun shortId(id: String): String = if (id.length <= 8) id else id.take(8)

/** Приводит ISO-время Supabase к виду `2026-01-01 12:00`. */
fun formatTime(value: String?): String {
    if (value.isNullOrBlank()) return "—"
    return value.replace('T', ' ').take(16)
}
