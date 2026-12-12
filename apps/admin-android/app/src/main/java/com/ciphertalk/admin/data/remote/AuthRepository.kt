package com.ciphertalk.admin.data.remote

import com.ciphertalk.admin.domain.models.User
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Авторизация административного приложения через Supabase Auth.
 *
 * После входа профиль создаётся, только если его ещё нет: штатные
 * администраторы обычно заведены через Dashboard/миграции.
 */
class AuthRepository(private val client: SupabaseClient) {

    val currentUserId: String?
        get() = client.auth.currentSessionOrNull()?.user?.id

    val currentEmail: String?
        get() = client.auth.currentSessionOrNull()?.user?.email

    fun isSignedIn(): Boolean = client.auth.currentSessionOrNull() != null

    /**
     * Ждёт, пока supabase-kt прочитает сохранённую сессию из
     * EncryptedSharedPreferences. Без этого на холодном старте
     * `currentSessionOrNull()` какое-то время возвращает null.
     */
    suspend fun awaitInitialization() {
        client.auth.awaitInitialization()
    }

    suspend fun signIn(email: String, password: String): Result<Unit> = runCatching {
        client.auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
        // Профиль не влияет на права: их выдаёт admin_capabilities.
        ensureProfile()
        Unit
    }

    /**
     * Гарантирует наличие строки в `profiles`. Ошибку вставки вызывающий
     * код может игнорировать: доступ к панели от неё не зависит.
     */
    suspend fun ensureProfile(): Result<Unit> = runCatching {
        val userId = currentUserId ?: error("Нет активной сессии")

        val existing = client.from("profiles")
            .select {
                filter { eq("id", userId) }
            }
            .decodeSingleOrNull<User>()

        if (existing != null) return@runCatching

        val metadata = client.auth.currentSessionOrNull()?.user?.userMetadata
        val fromMetadata = metadata?.get("username")?.jsonPrimitive?.contentOrNull
        val displayFromMetadata = metadata?.get("display_name")?.jsonPrimitive?.contentOrNull

        val base = sanitizeUsername(
            fromMetadata?.takeIf { it.isNotBlank() }
                ?: currentEmail?.substringBefore("@")
                ?: "staff"
        )
        val display = (
            displayFromMetadata?.takeIf { it.isNotBlank() }
                ?: base
            ).take(64)

        var lastError: Throwable? = null
        repeat(5) { attempt ->
            val candidate = if (attempt == 0) base else "${base.take(27)}_${(1000..9999).random()}"
            val result = runCatching {
                client.from("profiles").insert(
                    ProfileInsert(
                        id = userId,
                        displayName = display,
                        username = candidate
                    )
                )
            }
            if (result.isSuccess) return@runCatching
            lastError = result.exceptionOrNull()
        }

        throw lastError ?: error("Не удалось создать профиль")
    }

    /** Выходит из аккаунта только на этом устройстве. */
    suspend fun signOut(): Result<Unit> = runCatching {
        client.auth.signOut(SignOutScope.LOCAL)
        Unit
    }

    private fun sanitizeUsername(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9_]"), "_")
            .trim('_')
            .take(32)
        return if (cleaned.length >= 3) cleaned else "staff_${(1000..9999).random()}"
    }

    /** Вставка профиля, если строки ещё нет. `id` берётся из Auth. */
    @Serializable
    private data class ProfileInsert(
        val id: String,
        @SerialName("display_name") val displayName: String,
        val username: String? = null,
        val status: String = "online",
        @SerialName("online_visibility") val onlineVisibility: String = "all",
        @SerialName("show_last_seen") val showLastSeen: Boolean = true,
        @SerialName("dm_policy") val dmPolicy: String = "all",
        @SerialName("auto_delete_hours") val autoDeleteHours: Int = 0
    )
}
