package com.ciphertalk.app.domain

/**
 * Правила username. Совпадают с CHECK-ограничением profiles.username
 * и с валидацией на сайте.
 */
val USERNAME_REGEX = Regex("^[a-z0-9_]{3,32}$")

/** Приводит ввод пользователя к каноническому виду. */
fun normalizeUsername(raw: String): String = raw.trim().lowercase()
