package com.flotalamacarena.telemetry.application.usecases

import com.flotalamacarena.telemetry.domain.models.AdminAuthResult
import com.flotalamacarena.telemetry.domain.ports.ConfigRepository
import com.flotalamacarena.telemetry.domain.ports.TelemetryGateway
import java.security.MessageDigest

/**
 * Caso de uso para autenticar al Administrador de TI:
 * 1. Prioridad: Consulta remota centralizada en el backend (POST /api/telemetry/admin-auth).
 * 2. Fallback resiliente: Si no hay red o el servidor está inalcanzable, valida mediante
 *    hashing local SHA-256 + Salt corporativo.
 * 3. Protección activa anti-fuerza bruta (Rate Limiting de 3 intentos / 300 segundos).
 * 
 * Capa Application: 100% Kotlin puro sin dependencias de android.*.
 */
class ValidateAdminPinUseCase(
    private val configRepository: ConfigRepository? = null,
    private val telemetryGateway: TelemetryGateway? = null,
    private val defaultServerUrl: String = com.flotalamacarena.telemetry.domain.models.DeviceConfig.DEFAULT_SERVER_URL,
    private val defaultApiKey: String = com.flotalamacarena.telemetry.domain.models.DeviceConfig.DEFAULT_API_KEY,
    private val defaultFallbackDeviceId: String = "CORP-DEVICE",
    private val salt: String = DEFAULT_SALT,
    private val expectedHash: String = DEFAULT_HASHED_PASSWORD
) {

    sealed class AuthResult {
        data class Success(val isReadOnlyOffline: Boolean = false) : AuthResult()
        data class InvalidCredentials(val customMessage: String? = null) : AuthResult()
        data class LockedOut(
            val remainingSeconds: Long,
            val isRemoteRateLimit: Boolean = false,
            val serverMessage: String? = null
        ) : AuthResult()
    }

    private var failedAttempts = 0
    private var lockoutUntilTimestamp = 0L
    private var isRemoteLockout = false
    private var lastServerMessage: String? = null

    suspend fun execute(
        enteredSecret: String,
        currentTimeMillis: Long = System.currentTimeMillis()
    ): AuthResult {
        // Verificar si se encuentra bloqueado por exceder intentos (local o remoto 429)
        if (currentTimeMillis < lockoutUntilTimestamp) {
            val remainingSec = ((lockoutUntilTimestamp - currentTimeMillis + 999L) / 1000L).coerceAtLeast(1L)
            return AuthResult.LockedOut(
                remainingSeconds = remainingSec,
                isRemoteRateLimit = isRemoteLockout,
                serverMessage = lastServerMessage
            )
        } else if (lockoutUntilTimestamp > 0L) {
            // El bloqueo expiró: limpiar estado previo
            resetLockout()
        }

        if (enteredSecret.isBlank()) {
            return registerFailedAttempt(currentTimeMillis)
        }

        // Intento 1: Validación remota contra el backend (tanto enrolado como con endpoint por defecto)
        if (configRepository != null && telemetryGateway != null) {
            val config = configRepository.getConfig()
            val serverUrl = if (config.serverUrl.isNotBlank() && config.serverUrl != "http://10.0.2.2:3000") {
                config.serverUrl
            } else {
                defaultServerUrl
            }
            val apiKey = if (config.apiKey.isNotBlank()) config.apiKey else defaultApiKey
            val placa = if (config.placa.isNotBlank()) config.placa else defaultFallbackDeviceId

            if (apiKey.isBlank()) {
                // Primer arranque sin enrolar (Zero-Secrets): permite acceso completo para leer QR
                return validateLocalHash(enteredSecret, currentTimeMillis, isReadOnlyOffline = false)
            }

            when (val remoteResult = telemetryGateway.verifyAdminPassword(
                serverUrl = serverUrl,
                apiKey = apiKey,
                placa = placa,
                password = enteredSecret.trim()
            )) {
                is AdminAuthResult.Authorized -> {
                    resetLockout()
                    return AuthResult.Success(isReadOnlyOffline = false)
                }
                is AdminAuthResult.Unauthorized -> {
                    // Autoridad Única Online: en dispositivos ya enrolados no se permite bypass con la clave offline
                    if (!config.isEnrolled && validateLocalHashDirect(enteredSecret)) {
                        resetLockout()
                        return AuthResult.Success(isReadOnlyOffline = false)
                    }
                    return registerFailedAttempt(currentTimeMillis)
                }
                is AdminAuthResult.DeviceTokenRevoked -> {
                    // Si el token dtv1 fue revocado desde la web, limpiar estado local para permitir re-enrolamiento por QR
                    configRepository.clearConfig()
                    if (validateLocalHashDirect(enteredSecret)) {
                        resetLockout()
                        return AuthResult.Success(isReadOnlyOffline = false)
                    }
                    resetLockout()
                    return AuthResult.InvalidCredentials(
                        customMessage = "Este dispositivo fue revocado desde el portal web. Ingrese la clave local de aprovisionamiento para volver a vincularlo."
                    )
                }
                is AdminAuthResult.RateLimited -> {
                    // HTTP 429: No hacer fallback silencioso al hash local cuando hubo conectividad.
                    val retrySeconds = remoteResult.retryAfterSeconds.coerceAtLeast(1L)
                    isRemoteLockout = true
                    lastServerMessage = remoteResult.message
                    lockoutUntilTimestamp = currentTimeMillis + (retrySeconds * 1000L)
                    return AuthResult.LockedOut(
                        remainingSeconds = retrySeconds,
                        isRemoteRateLimit = true,
                        serverMessage = remoteResult.message
                    )
                }
                is AdminAuthResult.NetworkUnavailable -> {
                    // Respaldo offline: si el equipo ya está enrolado entra únicamente en Modo Diagnóstico (Solo Lectura)
                    return validateLocalHash(
                        enteredSecret = enteredSecret,
                        currentTimeMillis = currentTimeMillis,
                        isReadOnlyOffline = config.isEnrolled
                    )
                }
            }
        }

        // Intento 2 (Fallback si no hay pasarela inyectada): Validación con Hash SHA-256 local
        return validateLocalHash(enteredSecret, currentTimeMillis, isReadOnlyOffline = false)
    }

    private fun validateLocalHashDirect(enteredSecret: String): Boolean {
        val calculatedHash = computeSha256(salt + enteredSecret.trim())
        val calcBytes = calculatedHash.lowercase().toByteArray(Charsets.UTF_8)
        val expectedBytes = expectedHash.lowercase().toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(calcBytes, expectedBytes)
    }

    private fun validateLocalHash(
        enteredSecret: String,
        currentTimeMillis: Long,
        isReadOnlyOffline: Boolean
    ): AuthResult {
        return if (validateLocalHashDirect(enteredSecret)) {
            resetLockout()
            AuthResult.Success(isReadOnlyOffline = isReadOnlyOffline)
        } else {
            registerFailedAttempt(currentTimeMillis)
        }
    }

    private fun registerFailedAttempt(currentTimeMillis: Long): AuthResult {
        failedAttempts++
        if (failedAttempts >= MAX_ATTEMPTS) {
            isRemoteLockout = false
            lastServerMessage = null
            lockoutUntilTimestamp = currentTimeMillis + (LOCKOUT_DURATION_MINUTES * 60 * 1000L)
            val remainingSec = LOCKOUT_DURATION_MINUTES * 60L
            return AuthResult.LockedOut(remainingSeconds = remainingSec, isRemoteRateLimit = false)
        }
        return AuthResult.InvalidCredentials()
    }

    fun resetLockout() {
        failedAttempts = 0
        lockoutUntilTimestamp = 0L
        isRemoteLockout = false
        lastServerMessage = null
    }

    companion object {
        const val MAX_ATTEMPTS = 3
        const val LOCKOUT_DURATION_MINUTES = 5L
        private const val DEFAULT_SALT = "FLM_TELEMETRY_SALT_2026_MACARENA"

        // Hash SHA-256 por defecto para fallback offline (personalizable vía secrets.properties)
        const val DEFAULT_HASHED_PASSWORD = "85f7c912e02e64abe758c264adaa3140cfd57f18e20ec71ee3777c1b2770472c"

        fun computeSha256(input: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
