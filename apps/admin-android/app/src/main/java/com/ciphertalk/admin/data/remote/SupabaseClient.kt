package com.ciphertalk.admin.data.remote

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.ciphertalk.admin.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header

/**
 * Единственная точка создания Supabase-клиента.
 *
 * URL и anon key приходят из BuildConfig: их подставляет Gradle из
 * local.properties.
 */
object SupabaseProvider {

    fun isConfigured(): Boolean =
        BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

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

            httpConfig {
                defaultRequest {
                    header("X-Client-Version", BuildConfig.VERSION_NAME)
                    header("X-Client-Platform", "android-admin")
                }
            }
        }
}
