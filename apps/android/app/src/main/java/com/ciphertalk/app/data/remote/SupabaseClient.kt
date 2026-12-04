package com.ciphertalk.app.data.remote

import android.content.Context
import com.ciphertalk.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime

/**
 * Единственная точка создания Supabase-клиента.
 *
 * URL и anon key приходят из BuildConfig: их подставляет Gradle из
 * local.properties. Пустые значения означают, что проект не настроен,
 * и приложение покажет экран с инструкцией вместо падения.
 */
object SupabaseProvider {

    fun isConfigured(): Boolean =
        BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    fun create(context: Context): SupabaseClient =
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY
        ) {
            install(Auth) {
                // Сессия хранится в EncryptedSharedPreferences, а не в обычных prefs.
                sessionManager = EncryptedSessionManager(context)
                alwaysAutoRefresh = true
            }
            install(Postgrest)
            install(Realtime)
        }
}
