package com.ciphertalk.admin

import android.app.Application
import android.content.Context
import com.ciphertalk.admin.data.remote.AdminRepository
import com.ciphertalk.admin.data.remote.AuthRepository
import com.ciphertalk.admin.data.remote.PermissionRepository
import com.ciphertalk.admin.data.remote.SupabaseProvider
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Точка входа административного приложения.
 *
 * Здесь создаются Supabase-клиент и репозитории. DI-фреймворк для такого
 * небольшого приложения избыточен: одного Service Locator достаточно.
 */
class AdminApp : Application() {

    /** Заполняется, если не хватает SUPABASE_URL/SUPABASE_ANON_KEY. */
    var bootstrapError: String? = null
        private set

    lateinit var supabase: SupabaseClient
        private set

    lateinit var authRepository: AuthRepository
        private set

    lateinit var adminRepository: AdminRepository
        private set

    lateinit var permissionRepository: PermissionRepository
        private set

    override fun onCreate() {
        super.onCreate()

        if (!SupabaseProvider.isConfigured()) {
            bootstrapError = """
                Не заданы SUPABASE_URL и SUPABASE_ANON_KEY.

                1. Скопируйте apps/admin-android/local.properties.example
                   в apps/admin-android/local.properties.
                2. Вставьте publishable/anon key из Supabase Dashboard →
                   Project Settings → API.
                3. Пересоберите приложение.
            """.trimIndent()
            return
        }

        supabase = SupabaseProvider.create(this)
        authRepository = AuthRepository(supabase)
        adminRepository = AdminRepository(supabase)
        permissionRepository = PermissionRepository(supabase)

        CoroutineScope(Dispatchers.IO).launch {
            runCatching { supabase.auth.awaitInitialization() }
            permissionRepository.load()
        }
    }

    companion object {
        fun from(context: Context): AdminApp =
            context.applicationContext as AdminApp
    }
}
