package com.ciphertalk.app.ui.chat

import android.content.Context

/**
 * Локальные непрочитанные и закреплённые чаты.
 *
 * Сервер пока не хранит last_read, поэтому счётчики живут на устройстве.
 * Это осознанный MVP-компромисс: данные не покидают телефон и сбрасываются
 * при выходе из аккаунта.
 */
object InboxStore {
    private const val PREFS = "cipher_inbox"
    private const val UNREAD = "u:"
    private const val PINNED = "p:"
    private const val MUTED = "m:"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun unread(context: Context): Map<String, Int> = prefs(context).all
        .mapNotNull { (key, value) ->
            if (key.startsWith(UNREAD) && value is Int && value > 0) {
                key.removePrefix(UNREAD) to value
            } else {
                null
            }
        }
        .toMap()

    fun pinned(context: Context): Set<String> = prefs(context).all
        .mapNotNull { (key, value) ->
            if (key.startsWith(PINNED) && value == true) key.removePrefix(PINNED) else null
        }
        .toSet()

    fun bump(context: Context, conversationId: String) {
        if (conversationId.isBlank()) return
        val store = prefs(context)
        val key = UNREAD + conversationId
        val next = (store.getInt(key, 0) + 1).coerceAtMost(99)
        store.edit().putInt(key, next).apply()
    }

    fun clear(context: Context, conversationId: String) {
        if (conversationId.isBlank()) return
        prefs(context).edit().remove(UNREAD + conversationId).apply()
    }

    fun togglePin(context: Context, conversationId: String) {
        if (conversationId.isBlank()) return
        val store = prefs(context)
        val key = PINNED + conversationId
        if (store.getBoolean(key, false)) {
            store.edit().remove(key).apply()
        } else {
            store.edit().putBoolean(key, true).apply()
        }
    }

    fun muted(context: Context): Set<String> = prefs(context).all
        .mapNotNull { (key, value) ->
            if (key.startsWith(MUTED) && value == true) key.removePrefix(MUTED) else null
        }
        .toSet()

    fun isMuted(context: Context, conversationId: String): Boolean =
        prefs(context).getBoolean(MUTED + conversationId, false)

    fun toggleMute(context: Context, conversationId: String) {
        if (conversationId.isBlank()) return
        val store = prefs(context)
        val key = MUTED + conversationId
        if (store.getBoolean(key, false)) {
            store.edit().remove(key).apply()
        } else {
            store.edit().putBoolean(key, true).apply()
        }
    }

    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
