package com.flotalamacarena.telemetry.domain.models

/**
 * Resultado de la solicitud de desvinculación enviada al servidor central (ADR-011).
 */
sealed class UnenrollResult {
    object Success : UnenrollResult()
    data class NotSupported(val message: String) : UnenrollResult()
    data class Rejected(val statusCode: Int, val message: String) : UnenrollResult()
    data class NetworkUnavailable(val reason: String) : UnenrollResult()
}
