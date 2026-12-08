package com.ciphertalk.app

import android.app.Application
import android.content.Context
import com.ciphertalk.app.data.remote.AnnouncementRepository
import com.ciphertalk.app.data.remote.AuthRepository
import com.ciphertalk.app.data.remote.ChatRepository
import com.ciphertalk.app.data.remote.ProfileRepository
import com.ciphertalk.app.data.remote.ReportRepository
import com.ciphertalk.app.data.remote.SupabaseProvider
import com.ciphertalk.app.data.remote.VersionRepository
import io.github.jan.supabase.SupabaseClient

/**
 * Точка входа приложения.
 *
 * Здесь создаются Supabase-клиент и репозитории. DI-фреймворк для MVP
 * избыточен: одного Service Locator достаточно, а зависимости видны явно.
 */
class CipherTalkApp : Application() {

    /** Заполняется, если не хватает SUPABASE_URL/SUPABASE_ANON_KEY. */
    var bootstrapError: String? = null
        private set

    lateinit var supabase: SupabaseClient
        private set

    lateinit var authRepository: AuthRepository
        private set

    lateinit var chatRepository: ChatRepository
        private set

    lateinit var profileRepository: ProfileRepository
        private set

    lateinit var announcementRepository: AnnouncementRepository
        private set

    lateinit var reportRepository: ReportRepository
        private set

    lateinit var versionRepository: VersionRepository
        private set

    override fun onCreate() {
        super.onCreate()

        if (!SupabaseProvider.isConfigured()) {
            bootstrapError = """
                Не заданы SUPABASE_URL и SUPABASE_ANON_KEY.

                1. Скопируйте apps/android/local.properties.example
                   в apps/android/local.properties.
                2. Вставьте anon key из Supabase Dashboard →
                   Project Settings → API.
                3. Пересоберите приложение.
            """.trimIndent()
            return
        }

        supabase = SupabaseProvider.create(this)
        announcementRepository = AnnouncementRepository(supabase)
        profileRepository = ProfileRepository(supabase)
        authRepository = AuthRepository(supabase, profileRepository)
        chatRepository = ChatRepository(supabase, profileRepository)
        reportRepository = ReportRepository(supabase)
        versionRepository = VersionRepository(supabase)
    }

    companion object {
        fun from(context: Context): CipherTalkApp =
            context.applicationContext as CipherTalkApp
    }
}
