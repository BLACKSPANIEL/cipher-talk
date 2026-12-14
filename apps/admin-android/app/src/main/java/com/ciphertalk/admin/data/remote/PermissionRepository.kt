package com.ciphertalk.admin.data.remote

import com.ciphertalk.admin.domain.permissions.UserPermissions
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.JsonObject

/** Загружает права текущего администратора из roles.permissions. */
class PermissionRepository(private val client: SupabaseClient) {
    suspend fun load(): Result<Unit> = runCatching {
        val permissions = client.postgrest.rpc("user_permissions").decodeSingle<JsonObject>()
        UserPermissions.update(permissions)
        Unit
    }

    fun clear() = UserPermissions.clear()
}
