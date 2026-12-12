package com.ciphertalk.app.ui.common

import android.content.Context
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import java.util.Locale

/**
 * Язык интерфейса: «Системный», русский или английский.
 *
 * Выбор хранится в SharedPreferences и применяется через
 * [attachBaseContext] каждой activity — без AppCompat и внешних
 * зависимостей. Смена языка пересоздаёт текущий экран.
 */
object AppLanguage {
    const val SYSTEM = "system"
    const val RU = "ru"
    const val EN = "en"

    private const val PREFS = "cipher_language"
    private const val KEY = "language"

    fun current(context: Context): String =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, SYSTEM) ?: SYSTEM

    fun set(context: Context, value: String) {
        val safe = if (value in setOf(RU, EN)) value else SYSTEM
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, safe)
            .apply()

        Locale.setDefault(if (safe == SYSTEM) Locale.getDefault() else Locale.forLanguageTag(safe))
    }

    fun label(context: Context): String = when (current(context)) {
        RU -> "Русский"
        EN -> "English"
        else -> "Системный"
    }

    /** Оборачивает контекст выбранной локалью. */
    fun wrap(base: Context): Context {
        val language = current(base)
        if (language == SYSTEM) return base

        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}

/** Базовая activity, применяющая выбранный язык до создания ресурсов. */
open class LocalizedActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }
}
