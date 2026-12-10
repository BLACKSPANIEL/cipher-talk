package com.ciphertalk.app.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.mfa.FactorType
import io.github.jan.supabase.auth.mfa.MfaFactor
import io.github.jan.supabase.auth.mfa.MfaStatus
import io.github.jan.supabase.auth.user.UserMfaFactor

/**
 * Двухфакторная аутентификация через Supabase Auth (TOTP).
 *
 * QR-код и секрет выдаёт сервер, проверку кода тоже делает он.
 * Клиент только показывает QR и отправляет введённые шесть цифр.
 */
class MfaRepository(private val client: SupabaseClient) {

    fun status(): MfaStatus = client.auth.mfa.status

    suspend fun factors(): Result<List<UserMfaFactor>> = runCatching {
        client.auth.mfa.retrieveFactorsForCurrentUser()
    }

    suspend fun verifiedFactors(): Result<List<UserMfaFactor>> = runCatching {
        client.auth.mfa.retrieveFactorsForCurrentUser().filter { it.isVerified }
    }

    /**
     * Создаёт неверифицированный TOTP-фактор и возвращает секрет и QR.
     * Фактор начнёт действовать после успешного [verify].
     */
    suspend fun enrollTotp(): Result<MfaFactor<FactorType.TOTP.Response>> = runCatching {
        client.auth.mfa.enroll(FactorType.TOTP, "Cipher Talk") {
            issuer = "Cipher Talk"
        }
    }

    suspend fun verify(factorId: String, code: String): Result<Unit> = runCatching {
        val clean = code.filter { it.isDigit() }
        require(clean.length == 6) { "Введите 6 цифр из приложения" }

        client.auth.mfa.createChallengeAndVerify(
            factorId = factorId,
            code = clean
        )
        Unit
    }

    suspend fun unenroll(factorId: String): Result<Unit> = runCatching {
        client.auth.mfa.unenroll(factorId)
        Unit
    }
}
