package com.ciphertalk.admin.domain.permissions

import kotlinx.serialization.json.JsonObject

/**
 * Права из RPC `user_permissions()` (roles.permissions). Используется вместо
 * жёстких проверок `role == "admin"`.
 */
object UserPermissions {
    @Volatile
    private var values: Map<String, Boolean> = emptyMap()

    fun has(key: String): Boolean = values[key] == true

    internal fun update(values: JsonObject) {
        this.values = values.entries.associate { (key, value) ->
            key to value.toString().equals("true", ignoreCase = true)
        }
    }

    fun clear() {
        values = emptyMap()
    }
}

fun hasPermission(key: String): Boolean = UserPermissions.has(key)
