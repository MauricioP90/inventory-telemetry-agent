package com.flotalamacarena.telemetry.infrastructure

import com.flotalamacarena.telemetry.domain.models.AdminAuthResult
import com.flotalamacarena.telemetry.domain.models.TelemetryHeartbeat
import com.flotalamacarena.telemetry.infrastructure.network.DeviceIpResolver
import com.flotalamacarena.telemetry.infrastructure.network.HttpTelemetryGateway
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTelemetryGatewayTest {

    @Test
    fun `resolucion de IP debe retornar una direccion no nula`() {
        val resolver = DeviceIpResolver()
        val ip = resolver.resolveIpAddress()
        assertNotNull(ip)
        assertTrue(ip.isNotBlank())
    }

    @Test
    fun `construccion de payload de latido debe ser consistente`() {
        val heartbeat = TelemetryHeartbeat(
            placa = "POS-BOG-01",
            latitud = 4.653421,
            longitud = -74.083712,
            ipAddress = "192.168.1.50"
        )

        assertEquals("POS-BOG-01", heartbeat.placa)
        assertEquals(4.653421, heartbeat.latitud, 0.000001)
        assertEquals(-74.083712, heartbeat.longitud, 0.000001)
        assertEquals("192.168.1.50", heartbeat.ipAddress)
    }

    @Test
    fun `parseRateLimitResponse debe extraer Retry-After y mensaje del servidor`() {
        val body = """{"statusCode":429,"error":"Too Many Requests","message":"Espere 15 minutos.","retryAfterSeconds":720}"""
        val result: AdminAuthResult.RateLimited = HttpTelemetryGateway.parseRateLimitResponse(body, "720")

        assertEquals(720L, result.retryAfterSeconds)
        assertEquals("Espere 15 minutos.", result.message)
    }

    @Test
    fun `parseRateLimitResponse debe usar retryAfterSeconds del cuerpo o valor por defecto si falta header`() {
        val body = """{"statusCode":429,"retryAfterSeconds":615}"""
        val fromBody = HttpTelemetryGateway.parseRateLimitResponse(body, null)
        assertEquals(615L, fromBody.retryAfterSeconds)

        val fallback = HttpTelemetryGateway.parseRateLimitResponse("", null)
        assertEquals(900L, fallback.retryAfterSeconds)
    }

    @Test
    fun `buildHeartbeatJsonString debe serializar diagnostico opcional y escapar comillas`() {
        val heartbeat = TelemetryHeartbeat(
            placa = "POS-CS30-02",
            latitud = 4.1420,
            longitud = -73.6266,
            ipAddress = "10.0.0.12",
            isMock = false,
            tamperingAlert = "TEST\"QUOTE",
            precisionMetros = 18.5f,
            gpsProveedor = "fused",
            bateriaNivel = 76,
            bateriaCargando = false,
            redTipo = "WIFI"
        )

        val json = HttpTelemetryGateway.buildHeartbeatJsonString(heartbeat)
        assertTrue(json.contains("\"placa\":\"POS-CS30-02\""))
        assertTrue(json.contains("\"isMock\":false"))
        assertTrue(json.contains("\"tamperingAlert\":\"TEST\\\"QUOTE\""))
        assertTrue(json.contains("\"precisionMetros\":18.5"))
        assertTrue(json.contains("\"gpsProveedor\":\"fused\""))
        assertTrue(json.contains("\"bateriaNivel\":76"))
        assertTrue(json.contains("\"bateriaCargando\":false"))
        assertTrue(json.contains("\"redTipo\":\"WIFI\""))
    }

    @Test
    fun `parseEnrollmentSuccessResponse debe extraer deviceToken y tokenPrefix`() {
        val body = """{"placa":"1528-003000","deviceToken":"dtv1.abcd1234.secret999","tokenPrefix":"dtv1.abcd1234","issuedAt":"2026-12-09T17:00:00Z"}"""
        val enrolled = HttpTelemetryGateway.parseEnrollmentSuccessResponse(body, "FALLBACK")

        assertNotNull(enrolled)
        assertEquals("1528-003000", enrolled?.placa)
        assertEquals("dtv1.abcd1234.secret999", enrolled?.deviceToken)
        assertEquals("dtv1.abcd1234", enrolled?.tokenPrefix)
    }

    @Test
    fun `isDeviceTokenRevokedMessage debe distinguir token revocado de clave TI invalida`() {
        assertTrue(
            HttpTelemetryGateway.isDeviceTokenRevokedMessage(
                "Acceso denegado: token de dispositivo revocado o inexistente."
            )
        )
        assertTrue(
            HttpTelemetryGateway.isDeviceTokenRevokedMessage(
                "Acceso denegado: formato de token dtv1 inválido."
            )
        )
        assertTrue(
            !HttpTelemetryGateway.isDeviceTokenRevokedMessage(
                "Credencial administrativa inválida."
            )
        )
    }
}
