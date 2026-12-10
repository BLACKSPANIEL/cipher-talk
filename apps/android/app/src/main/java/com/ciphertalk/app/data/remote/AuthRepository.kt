package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.models.User
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Авторизация через Supabase Auth.
 *
 * После входа профиль создаётся автоматически, если его ещё нет:
 * это защищает от пользователей, заведённых вручную в Dashboard.
 */
class AuthRepository(
    private val client: SupabaseClient,
    private val profiles: ProfileRepository
) {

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
        ensureProfile().getOrThrow()
        Unit
    }

    /**
     * @return true, если сессия активна; false, если Supabase требует
     *         подтвердить email (тогда профиль создастся после первого входа).
     */
    suspend fun signUp(
        email: String,
        password: String,
        username: String,
        displayName: String,
        newsletter: Boolean = false
    ): Result<Boolean> = runCatching {
        val name = username.trim().lowercase()
        val display = displayName.trim().take(64).ifBlank { name }

        client.auth.signUpWith(Email) {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject {
                put("username", name)
                put("display_name", display)
                // Триггер в базе подпишет email на новости, если флаг включён.
                put("newsletter", newsletter)
            }
        }

        // При включённом подтверждении email сессии ещё нет.
        if (client.auth.currentSessionOrNull() == null) {
            return@runCatching false
        }

        ensureProfile(fallbackUsername = name, fallbackDisplayName = display).getOrThrow()
        true
    }

    /** Повторная отправка письма с подтверждением регистрации. */
    suspend fun resendConfirmation(email: String): Result<Unit> = runCatching {
        client.auth.resendEmail(OtpType.Email.SIGNUP, email.trim())
        Unit
    }

    suspend fun ensureProfile(
        fallbackUsername: String? = null,
        fallbackDisplayName: String? = null
    ): Result<User> = runCatching {
        val userId = currentUserId ?: error("Нет активной сессии")

        val existing = profiles.getProfile(userId).getOrThrow()
        if (existing != null && !existing.username.isNullOrBlank()) {
            return@runCatching existing
        }

        // Username, выбранный при регистрации, сохраняется в метаданных
        // auth-пользователя. Он нужен, если профиль создал триггер,
        // а клиент ещё не успел записать username.
        val metadata = client.auth.currentSessionOrNull()?.user?.userMetadata
        val fromMetadata = metadata?.get("username")?.jsonPrimitive?.contentOrNull
        val displayFromMetadata = metadata?.get("display_name")?.jsonPrimitive?.contentOrNull

        val base = sanitizeUsername(
            fallbackUsername?.takeIf { it.isNotBlank() }
                ?: fromMetadata?.takeIf { it.isNotBlank() }
                ?: currentEmail?.substringBefore("@")
                ?: "user"
        )
        val display = (
            fallbackDisplayName?.takeIf { it.isNotBlank() }
                ?: displayFromMetadata?.takeIf { it.isNotBlank() }
                ?: existing?.displayName?.takeIf { it.isNotBlank() }
                ?: base
            ).take(64)

        // Username уникален. Если базовый занят, пробуем суффикс.
        var lastError: Throwable? = null
        repeat(5) { attempt ->
            val candidate = if (attempt == 0) {
                base
            } else {
                "${base.take(27)}_${(1000..9999).random()}"
            }

            val user = User(
                id = userId,
                displayName = display,
                username = candidate,
                avatarUrl = existing?.avatarUrl,
                status = existing?.status ?: "online",
                tier = existing?.tier ?: "free",
                isAdmin = existing?.isAdmin ?: false,
                onlineVisibility = existing?.onlineVisibility ?: "all",
                showLastSeen = existing?.showLastSeen ?: true,
                dmPolicy = existing?.dmPolicy ?: "all",
                autoDeleteHours = existing?.autoDeleteHours ?: 0
            )

            val result = profiles.save(user)
            if (result.isSuccess) return@runCatching user
            lastError = result.exceptionOrNull()
        }

        throw lastError ?: error("Не удалось создать профиль")
    }

    private fun sanitizeUsername(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9_]"), "_")
            .trim('_')
            .take(32)
        return if (cleaned.length >= 3) cleaned else "user_${(1000..9999).random()}"
    }

    /**
     * Выходит из аккаунта.
     *
     * `LOCAL` очищает только это устройство, `OTHERS` завершает все остальные
     * сессии на сервере, `GLOBAL` — вообще все.
     */
    suspend fun signOut(scope: SignOutScope = SignOutScope.LOCAL): Result<Unit> = runCatching {
        client.auth.signOut(scope)
        Unit
    }

    /** Завершает все другие сессии, оставляя текущую активной. */
    suspend fun signOutOthers(): Result<Unit> = signOut(SignOutScope.OTHERS)

    /**
     * Меняет пароль.
     *
     * Сначала повторно входим со старым паролем: Supabase требует свежую
     * аутентификацию для смены пароля. После этого обновляем пароль.
     */
    suspend fun changePassword(currentPassword: String, newPassword: String): Result<Unit> =
        runCatching {
            val email = currentEmail ?: error("Нет активной сессии")
            require(currentPassword.isNotBlank()) { "Введите текущий пароль" }
            require(newPassword.length >= 6) { "Новый пароль должен быть не короче 6 символов" }

            client.auth.signInWith(Email) {
                this.email = email.trim()
                this.password = currentPassword
            }

            client.auth.updateUser {
                password = newPassword
            }
            Unit
        }
}
