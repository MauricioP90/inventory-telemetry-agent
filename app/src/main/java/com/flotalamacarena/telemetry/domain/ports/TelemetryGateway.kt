package com.flotalamacarena.telemetry.domain.ports

import com.flotalamacarena.telemetry.domain.models.AdminAuthResult
import com.flotalamacarena.telemetry.domain.models.EnrollmentTicketResult
import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.domain.models.TelemetryHeartbeat
import com.flotalamacarena.telemetry.domain.models.UnenrollResult

/**
 * Puerto de comunicación hacia el backend receptor de telemetría (inventory-node).
 */
interface TelemetryGateway {
    suspend fun sendHeartbeat(
        heartbeat: TelemetryHeartbeat,
        serverUrl: String,
        apiKey: String
    ): HeartbeatResult

    suspend fun verifyAdminPassword(
        serverUrl: String,
        apiKey: String,
        placa: String,
        password: String
    ): AdminAuthResult

    suspend fun redeemEnrollmentTicket(
        serverUrl: String,
        placa: String,
        enrollmentCode: String,
        deviceFingerprint: String
    ): EnrollmentTicketResult {
        return EnrollmentTicketResult.NetworkUnavailable("Canje de tickets no implementado en esta pasarela.")
    }

    suspend fun unenrollDevice(
        serverUrl: String,
        apiKey: String,
        reason: String = "DESVINCULADO_DESDE_MOVIL"
    ): UnenrollResult {
        return UnenrollResult.Success
    }
}
