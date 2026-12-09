package com.flotalamacarena.telemetry.domain.ports

import com.flotalamacarena.telemetry.domain.models.DeviceHealthSnapshot

/**
 * Puerto para consultar telemetría complementaria de hardware y conectividad del dispositivo.
 */
interface DeviceHealthProvider {
    fun captureHealthSnapshot(): DeviceHealthSnapshot
}
