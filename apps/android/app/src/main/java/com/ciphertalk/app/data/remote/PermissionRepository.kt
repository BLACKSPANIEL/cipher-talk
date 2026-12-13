package com.ciphertalk.app.data.remote

import com.ciphertalk.app.domain.permissions.UserPermissions
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.JsonObject

/**
 * Права текущего пользователя берутся из `roles.permissions` через RPC
 * `user_permissions()`. Это единый источник для клиента и админки.
 */
class PermissionRepository(private val client: SupabaseClient) {
    suspend fun load(): Result<Unit> = runCatching {
        val permissions = client.postgrest.rpc("user_permissions").decodeSingle<JsonObject>()
        UserPermissions.update(permissions)
        Unit
    }

    fun clear() = UserPermissions.clear()
}
