package com.ciphertalk.app.ui.common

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

        message.contains("already registered", ignoreCase = true) ||
            message.contains("already been registered", ignoreCase = true) ->
            "Аккаунт с таким email уже существует. Войдите."

        message.contains("duplicate key", ignoreCase = true) &&
            message.contains("username", ignoreCase = true) ->
            "Этот username уже занят."

        message.contains("null value in column", ignoreCase = true) ->
            "Сервер не принял профиль: не хватает обязательного поля. Примените миграции Supabase."

        message.contains("violates check constraint", ignoreCase = true) ||
            message.contains("profiles_tier_check", ignoreCase = true) ||
            message.contains("profiles_status_check", ignoreCase = true) ->
            "Сервер не принял значение профиля. Проверьте, что миграции Supabase применены."

        message.contains("row-level security", ignoreCase = true) ||
            message.contains("42501", ignoreCase = true) ||
            message.contains("permission denied", ignoreCase = true) ->
            "Недостаточно прав для этого действия. Войдите в аккаунт и повторите."

        message.contains("PGRST202", ignoreCase = true) ||
            message.contains("username_available", ignoreCase = true) ||
            message.contains("could not find the function", ignoreCase = true) ->
            "Сервер не знает функцию проверки. Примените миграции Supabase."

        message.contains("PGRST204", ignoreCase = true) ||
            message.contains("does not exist", ignoreCase = true) ->
            "Сервер не знает нужную колонку. Примените миграции Supabase."

        message.contains("Password should be", ignoreCase = true) ||
            message.contains("weak password", ignoreCase = true) ->
            "Пароль слишком простой. Используйте не менее 6 символов."

        message.contains("rate limit", ignoreCase = true) ||
            message.contains("too many requests", ignoreCase = true) ->
            "Слишком много попыток. Подождите минуту и повторите."

        message.contains("invalid email", ignoreCase = true) ||
            message.contains("email address is invalid", ignoreCase = true) ->
            "Похоже, email указан неверно."

        message.contains("JWT expired", ignoreCase = true) ->
            "Сессия истекла, войдите заново."

        message.isBlank() -> fallback
        else -> message
    }
}
