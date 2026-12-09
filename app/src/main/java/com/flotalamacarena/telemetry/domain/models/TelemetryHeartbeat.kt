package com.flotalamacarena.telemetry.domain.models

/**
 * Carga útil (Payload) del latido de telemetría enviado a inventory-node.
 * Incluye coordenadas, IP, alertas anti-sabotaje y diagnóstico opcional del dispositivo.
 */
data class TelemetryHeartbeat(
    val placa: String,
    val latitud: Double,
    val longitud: Double,
    val ipAddress: String,
    val timestamp: Long = System.currentTimeMillis(),
    val tamperingAlert: String? = null,
    val isMock: Boolean = false,
    val precisionMetros: Float? = null,
    val gpsProveedor: String? = null,
    val bateriaNivel: Int? = null,
    val bateriaCargando: Boolean? = null,
    val redTipo: String? = null
)
