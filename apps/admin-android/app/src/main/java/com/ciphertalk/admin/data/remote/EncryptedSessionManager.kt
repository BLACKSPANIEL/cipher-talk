package com.ciphertalk.admin.data.remote

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json

/**
 * Хранит сессию Supabase (access + refresh token) в зашифрованных prefs.
 *
 * MasterKey создаётся в Android Keystore, поэтому файл prefs бесполезен
 * без разблокированного устройства.
 */
class EncryptedSessionManager(context: Context) : SessionManager {

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "cipher_admin_session",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun saveSession(session: UserSession) {
        prefs.edit()
            .putString(KEY_SESSION, json.encodeToString(UserSession.serializer(), session))
            .apply()
    }

    override suspend fun loadSession(): UserSession? {
        val raw = prefs.getString(KEY_SESSION, null) ?: return null
        return runCatching {
            json.decodeFromString(UserSession.serializer(), raw)
        }.getOrNull()
    }

    override suspend fun deleteSession() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    private companion object {
        const val KEY_SESSION = "session"
    }
}
