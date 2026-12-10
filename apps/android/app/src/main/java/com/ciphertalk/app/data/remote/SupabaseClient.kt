package com.ciphertalk.app.data.remote

import android.content.Context
import com.ciphertalk.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header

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

    // httpConfig помечен в supabase-kt как внутренний API. Это единственный
    // способ добавить заголовки клиента ко всем запросам: иначе версию
    // пришлось бы дублировать в каждом вызове PostgREST.
    @OptIn(SupabaseInternal::class)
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
            install(Storage)

            // Версия и платформа нужны серверу для проверки обновлений
            // и сохранения последнего клиента в профиле.
            httpConfig {
                defaultRequest {
                    header("X-Client-Version", BuildConfig.VERSION_NAME)
                    header("X-Client-Platform", "android")
                }
            }
        }
}
