package com.flotalamacarena.telemetry.application.usecases

import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.domain.models.UnenrollResult
import com.flotalamacarena.telemetry.domain.ports.ConfigRepository
import com.flotalamacarena.telemetry.domain.ports.TelemetryGateway

/**
 * Orquesta la desvinculación controlada del dispositivo (ADR-011):
 * 1. Emite un latido final de auditoría (`DISPOSITIVO_DESVINCULADO`) para registrar el evento
 *    y disparar la notificación hacia TI.
 * 2. Notifica al servidor (`POST /api/telemetry/devices/unenroll`) para revocar el token `dtv1.` activo.
 * 3. Limpia la configuración cifrada local.
 */
class UnenrollDeviceUseCase(
    private val configRepository: ConfigRepository,
    private val sendHeartbeatUseCase: SendHeartbeatUseCase,
    private val telemetryGateway: TelemetryGateway
) {
    sealed class Result {
        data class SyncedSuccess(val auditHeartbeatSent: Boolean) : Result()
        data class PartialBackendMissing(val auditHeartbeatSent: Boolean, val message: String) : Result()
        data class NetworkBlocked(val reason: String, val auditHeartbeatSent: Boolean) : Result()
        data class LocalOnlyCleared(val reason: String) : Result()
    }

    suspend fun execute(forceLocalOnly: Boolean = false): Result {
        val config = configRepository.getConfig()
        if (!config.isEnrolled || !config.isValid) {
            configRepository.clearConfig()
            return Result.SyncedSuccess(auditHeartbeatSent = false)
        }

        if (forceLocalOnly) {
            configRepository.clearConfig()
            return Result.LocalOnlyCleared("Dispositivo desvinculado únicamente de forma local.")
        }

        val auditResult = sendHeartbeatUseCase.sendAuditEvent(ALERT_CODE_UNENROLLED)
        val auditSent = auditResult is HeartbeatResult.Success

        return when (
            val unenrollResult = telemetryGateway.unenrollDevice(
                serverUrl = config.serverUrl,
                apiKey = config.apiKey,
                reason = UNENROLL_REASON
            )
        ) {
            is UnenrollResult.Success -> {
                configRepository.clearConfig()
                Result.SyncedSuccess(auditHeartbeatSent = auditSent)
            }
            is UnenrollResult.Rejected -> {
                // El token ya había sido revocado o invalidado en el servidor; podemos limpiar local con seguridad
                configRepository.clearConfig()
                Result.SyncedSuccess(auditHeartbeatSent = auditSent)
            }
            is UnenrollResult.NotSupported -> {
                configRepository.clearConfig()
                Result.PartialBackendMissing(
                    auditHeartbeatSent = auditSent,
                    message = unenrollResult.message
                )
            }
            is UnenrollResult.NetworkUnavailable -> {
                Result.NetworkBlocked(
                    reason = unenrollResult.reason,
                    auditHeartbeatSent = auditSent
                )
            }
        }
    }

    companion object {
        const val ALERT_CODE_UNENROLLED = "DISPOSITIVO_DESVINCULADO"
        const val UNENROLL_REASON = "DESVINCULADO_DESDE_MOVIL"
    }
}
