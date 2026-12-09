package com.flotalamacarena.telemetry.application.usecases

import com.flotalamacarena.telemetry.domain.models.DeviceConfig
import com.flotalamacarena.telemetry.domain.models.EnrollmentTicketResult
import com.flotalamacarena.telemetry.domain.ports.ConfigRepository
import com.flotalamacarena.telemetry.domain.ports.TelemetryGateway

/**
 * Caso de uso para enrolar el dispositivo canjeando un ticket efímero de un solo uso
 * (código corto ENR-... o payload JSON pegado desde el código QR del portal web)
 * por un token criptográfico individual ligado exclusivamente a esa placa (`dtv1...`).
 *
 * Capa Application: 100% Kotlin puro sin dependencias de android.*.
 */
class EnrollWithTicketUseCase(
    private val configRepository: ConfigRepository,
    private val telemetryGateway: TelemetryGateway
) {

    data class ParsedQrPayload(
        val serverUrl: String? = null,
        val placa: String? = null,
        val enrollmentCode: String
    )

    sealed class Result {
        data class Success(val config: DeviceConfig) : Result()
        data class ValidationError(val field: String, val message: String) : Result()
        data class ServerRejected(val message: String) : Result()
        data class RateLimited(val retryAfterSeconds: Long, val message: String? = null) : Result()
        data class NetworkError(val reason: String) : Result()
        data class StorageError(val message: String) : Result()
    }

    suspend fun execute(
        rawTicketOrQr: String,
        placaInput: String,
        serverUrlInput: String,
        intervalMinutes: Int = DeviceConfig.DEFAULT_INTERVAL_MINUTES,
        deviceFingerprint: String = "Android-Device",
        requireHttps: Boolean = false
    ): Result {
        val parsed = parseTicketOrQr(rawTicketOrQr)
        val cleanCode = parsed.enrollmentCode.trim()
        if (cleanCode.isBlank()) {
            return Result.ValidationError(
                "enrollmentCode",
                "Ingrese el código de enrolamiento o pegue el contenido del QR."
            )
        }

        val cleanPlaca = (parsed.placa?.takeIf { it.isNotBlank() } ?: placaInput)
            .trim()
            .uppercase()
        if (cleanPlaca.isBlank()) {
            return Result.ValidationError(
                "placa",
                "La placa del activo es obligatoria para canjear el ticket."
            )
        }

        val cleanServerUrl = (parsed.serverUrl?.takeIf { it.isNotBlank() } ?: serverUrlInput)
            .trim()
            .removeSuffix("/")
        if (requireHttps) {
            if (!cleanServerUrl.startsWith("https://")) {
                return Result.ValidationError(
                    "serverUrl",
                    "En producción la URL del servidor debe comenzar con https://"
                )
            }
        } else if (!cleanServerUrl.startsWith("http://") && !cleanServerUrl.startsWith("https://")) {
            return Result.ValidationError(
                "serverUrl",
                "La URL del servidor debe comenzar con http:// o https://"
            )
        }

        val validInterval = intervalMinutes.coerceIn(
            DeviceConfig.MIN_INTERVAL_MINUTES,
            DeviceConfig.MAX_INTERVAL_MINUTES
        )

        return when (
            val gatewayResult = telemetryGateway.redeemEnrollmentTicket(
                serverUrl = cleanServerUrl,
                placa = cleanPlaca,
                enrollmentCode = cleanCode,
                deviceFingerprint = deviceFingerprint
            )
        ) {
            is EnrollmentTicketResult.Enrolled -> {
                val newConfig = DeviceConfig(
                    placa = gatewayResult.placa.trim().uppercase().ifBlank { cleanPlaca },
                    serverUrl = cleanServerUrl,
                    apiKey = gatewayResult.deviceToken,
                    syncIntervalMinutes = validInterval,
                    isEnrolled = true,
                    tokenPrefix = gatewayResult.tokenPrefix
                )
                if (configRepository.saveConfig(newConfig)) {
                    Result.Success(newConfig)
                } else {
                    Result.StorageError("Ticket canjeado, pero falló el almacenamiento cifrado local.")
                }
            }
            is EnrollmentTicketResult.Rejected -> Result.ServerRejected(gatewayResult.message)
            is EnrollmentTicketResult.RateLimited -> Result.RateLimited(
                gatewayResult.retryAfterSeconds,
                gatewayResult.message
            )
            is EnrollmentTicketResult.NetworkUnavailable -> Result.NetworkError(gatewayResult.reason)
        }
    }

    companion object {
        private val JSON_CODE_REGEX = Regex(""""enrollmentCode"\s*:\s*"([^"]+)"""")
        private val JSON_PLACA_REGEX = Regex(""""placa"\s*:\s*"([^"]+)"""")
        private val JSON_URL_REGEX = Regex(""""serverUrl"\s*:\s*"([^"]+)"""")

        fun parseTicketOrQr(rawInput: String): ParsedQrPayload {
            val trimmed = rawInput.trim()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val code = JSON_CODE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim() ?: ""
                val placa = JSON_PLACA_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
                val url = JSON_URL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
                return ParsedQrPayload(
                    serverUrl = url,
                    placa = placa,
                    enrollmentCode = code
                )
            }
            return ParsedQrPayload(enrollmentCode = trimmed)
        }
    }
}
