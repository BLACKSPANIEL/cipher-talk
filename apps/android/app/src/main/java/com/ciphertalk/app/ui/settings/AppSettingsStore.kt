package com.ciphertalk.app.ui.settings

import android.content.Context

/**
 * Локальные настройки интерфейса.
 *
 * Хранятся на устройстве и не синхронизируются: это осознанный MVP-компромисс,
 * чтобы не добавлять ещё одну таблицу и лишние сетевые запросы.
 */
object AppSettingsStore {
    private const val PREFS = "cipher_settings"
    private const val COMPACT_CHATS = "compact_chats"
    private const val HIDE_PREVIEWS = "hide_previews"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun compactChats(context: Context): Boolean =
        prefs(context).getBoolean(COMPACT_CHATS, false)

    fun setCompactChats(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(COMPACT_CHATS, value).apply()
    }

    fun hidePreviews(context: Context): Boolean =
        prefs(context).getBoolean(HIDE_PREVIEWS, false)

    fun setHidePreviews(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(HIDE_PREVIEWS, value).apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
