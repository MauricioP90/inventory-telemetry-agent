package com.flotalamacarena.telemetry.domain.models

/**
 * Representa la configuración de identidad y conexión del agente en el dispositivo.
 * Esta información se almacena de forma cifrada en hardware.
 */
data class DeviceConfig(
    val placa: String = "",
    val serverUrl: String = DEFAULT_SERVER_URL,
    val apiKey: String = "",
    val syncIntervalMinutes: Int = DEFAULT_INTERVAL_MINUTES,
    val isEnrolled: Boolean = false,
    val tokenPrefix: String? = null
) {
    val isValid: Boolean
        get() = placa.isNotBlank() && serverUrl.isNotBlank() && apiKey.isNotBlank()

    val usesIndividualToken: Boolean
        get() = apiKey.startsWith(DEVICE_TOKEN_PREFIX)

    companion object {
        const val DEVICE_TOKEN_PREFIX = "dtv1."
        const val DEFAULT_SERVER_URL = "http://localhost:3000"
        const val DEFAULT_API_KEY = "flm-telemetry-secret-key-2026"
        const val DEFAULT_INTERVAL_MINUTES = 60
        const val MIN_INTERVAL_MINUTES = 15
        const val MAX_INTERVAL_MINUTES = 480
    }
}
