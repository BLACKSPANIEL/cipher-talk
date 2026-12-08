package com.ciphertalk.app.data.remote

import com.ciphertalk.app.BuildConfig
import com.ciphertalk.app.domain.models.VersionCheck
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Проверка обновлений.
 *
 * Клиент отправляет собственную версию из BuildConfig, сервер отвечает
 * статусом ok / soft / critical и ссылкой на загрузку. Ошибка сети не
 * блокирует мессенджер: это не критический ответ сервера.
 */
class VersionRepository(private val client: SupabaseClient) {

    suspend fun check(): Result<VersionCheck> = runCatching {
        client.postgrest.rpc(
            function = "check_version",
            parameters = buildJsonObject {
                put("p_platform", "android")
                put("p_current_version", BuildConfig.VERSION_NAME)
            }
        ).decodeAs<VersionCheck>()
    }
}
