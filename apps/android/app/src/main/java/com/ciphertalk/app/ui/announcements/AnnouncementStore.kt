package com.ciphertalk.app.ui.announcements

import android.content.Context

/**
 * Локально скрытые объявления.
 *
 * Пользователь может закрыть полосу сверху; решение хранится на устройстве
 * и не покидает телефон. При выходе из аккаунта сбрасывается вместе
 * с остальными локальными настройками.
 */
object AnnouncementStore {
    private const val PREFS = "cipher_announcements"
    private const val DISMISSED = "dismissed"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun dismissed(context: Context): Set<String> =
        prefs(context).getStringSet(DISMISSED, emptySet()).orEmpty().toSet()

    fun dismiss(context: Context, id: String) {
        if (id.isBlank()) return
        val store = prefs(context)
        val next = dismissed(context).toMutableSet().apply { add(id) }

        // Не даём множеству расти бесконечно: храним последние 100 записей.
        val trimmed = if (next.size > 100) next.toList().takeLast(100).toSet() else next
        store.edit().putStringSet(DISMISSED, trimmed).apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
