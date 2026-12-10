package com.flotalamacarena.telemetry.application.usecases

import com.flotalamacarena.telemetry.domain.models.DeviceConfig
import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.domain.models.LocationPoint
import com.flotalamacarena.telemetry.domain.models.TelemetryHeartbeat
import com.flotalamacarena.telemetry.domain.ports.ConfigRepository
import com.flotalamacarena.telemetry.domain.ports.DeviceHealthProvider
import com.flotalamacarena.telemetry.domain.ports.IpResolver
import com.flotalamacarena.telemetry.domain.ports.LocationProvider
import com.flotalamacarena.telemetry.domain.ports.TelemetryGateway

/**
 * Caso de uso principal para orquestar la emisión del latido de telemetría:
 * 1. Verifica si el equipo está enrolado con placa y credenciales válidas.
 * 2. Captura coordenadas satelitales / red (o recurre a última ubicación conocida).
 * 3. Resuelve la IP local y diagnóstico ligero de hardware (batería, red, precisión GPS).
 * 4. Construye el payload exacto para TelemetryController.ts.
 * 5. Envía la solicitud HTTP a inventory-node con cabecera X-Device-Api-Key.
 */
class SendHeartbeatUseCase(
    private val configRepository: ConfigRepository,
    private val locationProvider: LocationProvider,
    private val telemetryGateway: TelemetryGateway,
    private val ipResolver: IpResolver,
    private val deviceHealthProvider: DeviceHealthProvider? = null
) {

    suspend fun execute(): HeartbeatResult {
        val config = configRepository.getConfig()
        if (!config.isEnrolled || !config.isValid) {
            return HeartbeatResult.Skipped("Dispositivo no enrolado o configuración incompleta.")
        }

        // 1. Detección Activa de Sabotaje (Anti-Tampering)
        val hasPermission = locationProvider.hasLocationPermission()
        val isGpsEnabled = locationProvider.isLocationEnabled()

        var tamperingAlert: String? = when {
            !hasPermission -> "PERMISOS_UBICACION_REVOCADOS"
            !isGpsEnabled -> "GPS_DESACTIVADO"
            else -> null
        }

        // Si los permisos fueron revocados o el GPS está apagado, emite reporte inmediato con la última ubicación
        if (tamperingAlert != null) {
            val lastCoords = configRepository.getLastKnownCoordinates()
            val ipAddress = ipResolver.resolveIpAddress()
            val health = deviceHealthProvider?.captureHealthSnapshot()

            val alertHeartbeat = TelemetryHeartbeat(
                placa = config.placa,
                latitud = lastCoords?.first ?: 0.0,
                longitud = lastCoords?.second ?: 0.0,
                ipAddress = ipAddress,
                timestamp = System.currentTimeMillis(),
                tamperingAlert = tamperingAlert,
                bateriaNivel = health?.batteryLevel,
                bateriaCargando = health?.isCharging,
                redTipo = health?.networkType
            )

            val result = telemetryGateway.sendHeartbeat(
                heartbeat = alertHeartbeat,
                serverUrl = config.serverUrl,
                apiKey = config.apiKey
            )
            handlePostSendSideEffects(config, result, null)
            return result
        }

        // 2. Obtener ubicación actual con timeout o recurrir a la última registrada
        val location: LocationPoint? = resolveBestLocation(timeoutMillis = 15000L)

        if (location == null || !location.isValidCoordinates) {
            return HeartbeatResult.Error(
                reason = "No se pudo obtener coordenadas válidas de GPS ni Red.",
                canRetry = true,
                isNetworkError = false
            )
        }

        // 3. Detección de Suplantación de Coordenadas (Mock GPS)
        if (location.isMock) {
            tamperingAlert = "MOCK_LOCATION_DETECTED"
        }

        val result = buildAndSendHeartbeat(
            config = config,
            location = location,
            tamperingAlert = tamperingAlert
        )
        handlePostSendSideEffects(config, result, location)
        return result
    }

    /**
     * Emite un latido inmediato de auditoría (por ejemplo, al desvincular el equipo manualmente)
     * reutilizando las mejores coordenadas disponibles o las últimas almacenadas.
     */
    suspend fun sendAuditEvent(
        alertCode: String,
        locationTimeoutMillis: Long = 5000L
    ): HeartbeatResult {
        val config = configRepository.getConfig()
        if (!config.isEnrolled || !config.isValid) {
            return HeartbeatResult.Skipped("Dispositivo no enrolado o configuración incompleta.")
        }

        val resolvedLocation = if (locationProvider.hasLocationPermission() && locationProvider.isLocationEnabled()) {
            resolveBestLocation(timeoutMillis = locationTimeoutMillis)
        } else {
            null
        } ?: configRepository.getLastKnownCoordinates()?.let { coords ->
            LocationPoint(latitude = coords.first, longitude = coords.second, provider = "cache")
        } ?: LocationPoint(latitude = 0.0, longitude = 0.0, provider = "none")

        return buildAndSendHeartbeat(
            config = config,
            location = resolvedLocation,
            tamperingAlert = alertCode
        )
    }

    private suspend fun resolveBestLocation(timeoutMillis: Long): LocationPoint? {
        return locationProvider.getCurrentLocation(timeoutMillis = timeoutMillis)
            ?: locationProvider.getLastKnownLocation()
            ?: configRepository.getLastKnownCoordinates()?.let { lastCoords ->
                LocationPoint(
                    latitude = lastCoords.first,
                    longitude = lastCoords.second,
                    provider = "cache"
                )
            }
    }

    private suspend fun buildAndSendHeartbeat(
        config: DeviceConfig,
        location: LocationPoint,
        tamperingAlert: String?
    ): HeartbeatResult {
        val ipAddress = ipResolver.resolveIpAddress()
        val health = deviceHealthProvider?.captureHealthSnapshot()

        val heartbeat = TelemetryHeartbeat(
            placa = config.placa,
            latitud = location.latitude,
            longitud = location.longitude,
            ipAddress = ipAddress,
            timestamp = System.currentTimeMillis(),
            tamperingAlert = tamperingAlert,
            isMock = location.isMock,
            precisionMetros = location.accuracyMeters.takeIf { it > 0f },
            gpsProveedor = location.provider.takeIf { it.isNotBlank() },
            bateriaNivel = health?.batteryLevel,
            bateriaCargando = health?.isCharging,
            redTipo = health?.networkType
        )

        return telemetryGateway.sendHeartbeat(
            heartbeat = heartbeat,
            serverUrl = config.serverUrl,
            apiKey = config.apiKey
        )
    }

    private fun handlePostSendSideEffects(
        config: DeviceConfig,
        result: HeartbeatResult,
        location: LocationPoint?
    ) {
        if (result is HeartbeatResult.Success && location != null && location.isValidCoordinates) {
            configRepository.saveLastKnownLocation(
                lat = location.latitude,
                lng = location.longitude,
                timestamp = System.currentTimeMillis()
            )
        } else if (config.usesIndividualToken && result is HeartbeatResult.Error && result.statusCode == 401) {
            // Si el token individual dtv1 fue revocado desde el portal web, sincroniza el estado local
            configRepository.clearConfig()
        }
    }
}
