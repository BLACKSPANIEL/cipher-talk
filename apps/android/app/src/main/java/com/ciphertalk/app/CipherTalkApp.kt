package com.ciphertalk.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.ciphertalk.app.data.remote.AdminRepository
import com.ciphertalk.app.data.remote.AnnouncementRepository
import com.ciphertalk.app.data.remote.AuthRepository
import com.ciphertalk.app.data.remote.ChatRepository
import com.ciphertalk.app.data.remote.MfaRepository
import com.ciphertalk.app.data.remote.PermissionRepository
import com.ciphertalk.app.data.remote.ProfileRepository
import com.ciphertalk.app.data.remote.ReportRepository
import com.ciphertalk.app.data.remote.ServerRepository
import com.ciphertalk.app.data.remote.SessionRepository
import com.ciphertalk.app.data.remote.StorageRepository
import com.ciphertalk.app.data.remote.StickerRepository
import com.ciphertalk.app.data.remote.SupportRepository
import com.ciphertalk.app.data.remote.SupabaseProvider
import com.ciphertalk.app.data.remote.VersionRepository
import com.ciphertalk.app.ui.security.PinLockState
import com.ciphertalk.app.ui.security.PinLockStore
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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

    lateinit var sessionRepository: SessionRepository
        private set

    lateinit var storageRepository: StorageRepository
        private set

    lateinit var mfaRepository: MfaRepository
        private set

    lateinit var serverRepository: ServerRepository
        private set

    lateinit var adminRepository: AdminRepository
        private set

    lateinit var stickerRepository: StickerRepository
        private set

    lateinit var supportRepository: SupportRepository
        private set

    lateinit var permissionRepository: PermissionRepository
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
        sessionRepository = SessionRepository(supabase, this)
        storageRepository = StorageRepository(supabase)
        mfaRepository = MfaRepository(supabase)
        serverRepository = ServerRepository()
        adminRepository = AdminRepository(supabase)
        stickerRepository = StickerRepository(supabase)
        supportRepository = SupportRepository(supabase)
        permissionRepository = PermissionRepository(supabase)

        // Права из roles.permissions загружаются после восстановления сессии.
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { supabase.auth.awaitInitialization() }
            permissionRepository.load()
        }

        // Холодный старт с включённым PIN сразу показывает блокировку.
        PinLockState.locked = PinLockStore.isEnabled(this)

        // Как только всё приложение уходит в фон, экран блокируется.
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    if (PinLockStore.isEnabled(this@CipherTalkApp)) {
                        PinLockState.locked = true
                    }
                }
            }
        )
    }

    companion object {
        fun from(context: Context): CipherTalkApp =
            context.applicationContext as CipherTalkApp
    }
}
