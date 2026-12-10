package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.models.User
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Патч профиля: только те поля, которые пользователь вправе менять.
 *
 * `tier` и `is_admin` намеренно не входят в payload. Раньше клиент отправлял
 * весь `User`, и сохранение падало, если у профиля был тариф, не входящий в
 * CHECK-ограничение (например, `elite`). Теперь эти поля меняет только
 * серверная сторона или администратор.
 */
@Serializable
private data class ProfilePatch(
    @SerialName("display_name") val displayName: String,
    val username: String? = null,
    val status: String = "online",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("online_visibility") val onlineVisibility: String = "all",
    @SerialName("show_last_seen") val showLastSeen: Boolean = true,
    @SerialName("dm_policy") val dmPolicy: String = "all",
    @SerialName("auto_delete_hours") val autoDeleteHours: Int = 0
)

/** Вставка профиля, если строки ещё нет. `id` берётся из Auth. */
@Serializable
private data class ProfileInsert(
    val id: String,
    @SerialName("display_name") val displayName: String,
    val username: String? = null,
    val status: String = "online",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("online_visibility") val onlineVisibility: String = "all",
    @SerialName("show_last_seen") val showLastSeen: Boolean = true,
    @SerialName("dm_policy") val dmPolicy: String = "all",
    @SerialName("auto_delete_hours") val autoDeleteHours: Int = 0
)

/** Только поля приватности: их меняет экран «Приватность». */
@Serializable
private data class PrivacyPatch(
    @SerialName("online_visibility") val onlineVisibility: String,
    @SerialName("show_last_seen") val showLastSeen: Boolean,
    @SerialName("dm_policy") val dmPolicy: String,
    @SerialName("auto_delete_hours") val autoDeleteHours: Int
)

/**
 * Репозиторий профилей.
 *
 * Работа с сетью обёрнута в Result, чтобы UI мог показать понятную ошибку,
 * не разбирая внутренние исключения Supabase.
 */
class ProfileRepository(private val client: SupabaseClient) {

    suspend fun getProfile(id: String): Result<User?> = runCatching {
        client.from("profiles")
            .select {
                filter { eq("id", id) }
            }
            .decodeSingleOrNull<User>()
    }

    suspend fun getProfiles(ids: Collection<String>): Result<Map<String, User>> = runCatching {
        if (ids.isEmpty()) return@runCatching emptyMap()

        val users = client.from("profiles")
            .select {
                filter { isIn("id", ids.toList()) }
            }
            .decodeList<User>()

        users.associateBy { it.id }
    }

    suspend fun findByUsername(username: String): Result<User?> = runCatching {
        client.from("profiles")
            .select {
                filter { eq("username", username) }
            }
            .decodeSingleOrNull<User>()
    }

    /** Глобальный поиск профилей для строки поиска от 3 символов. */
    suspend fun search(query: String): Result<List<User>> = runCatching {
        val term = query.trim()
        if (term.length < 3) return@runCatching emptyList()

        val pattern = "%${term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")}%"
        client.from("profiles")
            .select {
                filter {
                    or {
                        ilike("username", pattern)
                        ilike("display_name", pattern)
                    }
                }
                limit(10)
            }
            .decodeList<User>()
    }

    /**
     * Свободен ли username. Работает без входа: RPC вызывает security definer
     * функция, поэтому не упирается в RLS на `profiles`.
     *
     * Прямой SELECT по `profiles` до авторизации возвращает 42501 — из-за
     * этого регистрация раньше падала с «недостаточно прав».
     */
    suspend fun usernameAvailable(username: String): Result<Boolean> = runCatching {
        client.postgrest.rpc(
            function = "username_available",
            parameters = buildJsonObject { put("p_username", username) }
        ).decodeAs<Boolean>()
    }

    /** Отмечает пользователя в сети. Вызывается при входе и раз в минуту. */
    suspend fun touchPresence(status: String = "online"): Result<Unit> = runCatching {
        client.postgrest.rpc(
            function = "touch_presence",
            parameters = buildJsonObject { put("p_status", status) }
        )
        Unit
    }

    /**
     * Сохраняет редактируемые поля профиля.
     *
     * UPDATE — основной путь (профиль создаётся при регистрации). INSERT
     * оставлен страховкой: если строки ещё нет, PostgREST вернёт пустой
     * результат, и мы создадим её. `tier`/`is_admin` при вставке получат
     * безопасные значения по умолчанию.
     */
    suspend fun save(user: User): Result<Unit> = runCatching {
        val status = user.status?.takeIf { it.isNotBlank() } ?: "online"
        val displayName = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.username?.takeIf { it.isNotBlank() }
            ?: "Пользователь"
        val safeDisplayName = displayName.take(64)

        val updated = client.from("profiles")
            .update(
                ProfilePatch(
                    displayName = safeDisplayName,
                    username = user.username,
                    status = status,
                    avatarUrl = user.avatarUrl,
                    onlineVisibility = user.onlineVisibility,
                    showLastSeen = user.showLastSeen,
                    dmPolicy = user.dmPolicy,
                    autoDeleteHours = user.autoDeleteHours
                )
            ) {
                filter { eq("id", user.id) }
                select()
            }
            .decodeList<User>()

        if (updated.isEmpty()) {
            client.from("profiles").insert(
                ProfileInsert(
                    id = user.id,
                    displayName = safeDisplayName,
                    username = user.username,
                    status = status,
                    avatarUrl = user.avatarUrl,
                    onlineVisibility = user.onlineVisibility,
                    showLastSeen = user.showLastSeen,
                    dmPolicy = user.dmPolicy,
                    autoDeleteHours = user.autoDeleteHours
                )
            )
        }
        Unit
    }

    /** Сохраняет только настройки приватности, не трогая имя и аватар. */
    suspend fun savePrivacy(
        userId: String,
        onlineVisibility: String,
        showLastSeen: Boolean,
        dmPolicy: String,
        autoDeleteHours: Int
    ): Result<Unit> = runCatching {
        client.from("profiles")
            .update(
                PrivacyPatch(
                    onlineVisibility = onlineVisibility,
                    showLastSeen = showLastSeen,
                    dmPolicy = dmPolicy,
                    autoDeleteHours = autoDeleteHours.coerceIn(0, 720)
                )
            ) {
                filter { eq("id", userId) }
            }
        Unit
    }
}
