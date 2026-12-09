package com.flotalamacarena.telemetry.domain.models

/**
 * Instantánea ligera del estado físico y de conectividad del dispositivo móvil.
 * Capa Domain: 100% Kotlin puro.
 */
data class DeviceHealthSnapshot(
    val batteryLevel: Int? = null,
    val isCharging: Boolean? = null,
    val networkType: String? = null
)
