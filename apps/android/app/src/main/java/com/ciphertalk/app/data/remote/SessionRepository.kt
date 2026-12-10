package com.ciphertalk.app.data.remote

import android.content.Context
import android.os.Build
import com.ciphertalk.app.domain.models.UserSession
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Активные сессии устройства.
 *
 * Идентификатор сессии генерируется на телефоне и хранится локально.
 * Сервер сам подставляет IP и время входа через RPC, поэтому подделать
 * чужую сессию из клиента нельзя.
 */
class SessionRepository(
    private val client: SupabaseClient,
    context: Context
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Идентификатор текущей сессии; создаётся при первом обращении. */
    fun currentId(): String {
        val existing = prefs.getString(KEY_SESSION_ID, null)
        if (!existing.isNullOrBlank()) return existing

        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_SESSION_ID, created).apply()
        return created
    }

    fun deviceName(): String {
        val manufacturer = Build.MANUFACTURER.trim()
        val model = Build.MODEL.trim()
        return when {
            model.isBlank() -> "Android"
            manufacturer.isBlank() -> model
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }.take(80)
    }

    fun osVersion(): String = "Android ${Build.VERSION.RELEASE}"

    suspend fun register(): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "register_session",
            parameters = buildJsonObject {
                put("p_id", currentId())
                put("p_device_name", deviceName())
                put("p_platform", "android")
                put("p_os", osVersion())
            }
        )
        Unit
    }

    suspend fun touch(): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "touch_session",
            parameters = buildJsonObject { put("p_id", currentId()) }
        )
        Unit
    }

    suspend fun list(): Result<List<UserSession>> = runCatching {
        client.postgrest.rpc("list_sessions").decodeList<UserSession>()
    }

    suspend fun revoke(id: String): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "revoke_session",
            parameters = buildJsonObject { put("p_id", id) }
        )
        Unit
    }

    suspend fun revokeOthers(): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "revoke_other_sessions",
            parameters = buildJsonObject { put("p_keep", currentId()) }
        )
        Unit
    }

    fun reset() {
        prefs.edit().remove(KEY_SESSION_ID).apply()
    }

    private companion object {
        const val PREFS = "cipher_sessions"
        const val KEY_SESSION_ID = "session_id"
    }
}
