package com.ciphertalk.app.data.remote

import com.ciphertalk.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Проверка доступности сервера.
 *
 * Реальный адрес Supabase никогда не показывается пользователю: наружу
 * отдаётся только «Cipher Talk» и время ответа. URL используется внутри
 * приложения и не попадает в интерфейс.
 */
class ServerRepository {

    suspend fun ping(): Long? = withContext(Dispatchers.IO) {
        val base = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
        if (base.isEmpty()) return@withContext null

        val started = System.nanoTime()
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$base/auth/v1/health").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4_000
                readTimeout = 4_000
                setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
            }
            val code = connection.responseCode
            if (code in 200..399) {
                (System.nanoTime() - started) / 1_000_000
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
