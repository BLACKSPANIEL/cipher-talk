package com.ciphertalk.app.domain.permissions

import kotlinx.serialization.json.JsonObject

/**
 * Клиентская проверка прав по роли пользователя.
 *
 * Вместо `role == "admin"` используйте `hasPermission("can_ban")`.
 * Значения приходят с сервера (RPC `user_permissions()`), поэтому роль
 * нельзя «повысить» на устройстве.
 */
object UserPermissions {
    @Volatile
    private var permissions: Map<String, Boolean> = emptyMap()

    fun has(key: String): Boolean = permissions[key] == true

    internal fun update(values: JsonObject) {
        permissions = values.entries.associate { (key, value) ->
            key to value.toString().equals("true", ignoreCase = true)
        }
    }

    fun clear() {
        permissions = emptyMap()
    }
}

/** Удобный вызов: hasPermission("can_ban"). */
fun hasPermission(key: String): Boolean = UserPermissions.has(key)
