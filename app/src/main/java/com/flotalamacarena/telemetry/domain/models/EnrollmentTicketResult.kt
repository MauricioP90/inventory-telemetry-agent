package com.flotalamacarena.telemetry.domain.models

/**
 * Resultado del canje de un ticket efímero de enrolamiento por un token individual de dispositivo.
 */
sealed class EnrollmentTicketResult {
    data class Enrolled(
        val placa: String,
        val deviceToken: String,
        val tokenPrefix: String,
        val issuedAt: String? = null
    ) : EnrollmentTicketResult()

    data class Rejected(
        val statusCode: Int,
        val message: String
    ) : EnrollmentTicketResult()

    data class RateLimited(
        val retryAfterSeconds: Long,
        val message: String? = null
    ) : EnrollmentTicketResult()

    data class NetworkUnavailable(val reason: String) : EnrollmentTicketResult()
}
