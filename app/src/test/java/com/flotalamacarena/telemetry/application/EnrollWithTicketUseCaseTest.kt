package com.flotalamacarena.telemetry.application

import com.flotalamacarena.telemetry.application.usecases.EnrollWithTicketUseCase
import com.flotalamacarena.telemetry.domain.models.AdminAuthResult
import com.flotalamacarena.telemetry.domain.models.DeviceConfig
import com.flotalamacarena.telemetry.domain.models.EnrollmentTicketResult
import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.domain.models.TelemetryHeartbeat
import com.flotalamacarena.telemetry.domain.ports.ConfigRepository
import com.flotalamacarena.telemetry.domain.ports.TelemetryGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EnrollWithTicketUseCaseTest {

    private lateinit var useCase: EnrollWithTicketUseCase
    private lateinit var fakeRepo: FakeConfigRepository
    private lateinit var fakeGateway: FakeTelemetryGateway

    @Before
    fun setUp() {
        fakeRepo = FakeConfigRepository()
        fakeGateway = FakeTelemetryGateway()
        useCase = EnrollWithTicketUseCase(fakeRepo, fakeGateway)
    }

    @Test
    fun `canjear codigo corto valido debe guardar token individual dtv1 y marcar enrolado`() = runBlocking {
        fakeGateway.enrollResult = EnrollmentTicketResult.Enrolled(
            placa = "1528-003000",
            deviceToken = "dtv1.9f3a12bc.abcdef123456",
            tokenPrefix = "dtv1.9f3a12bc",
            issuedAt = "2026-12-09T17:00:00Z"
        )

        val result = useCase.execute(
            rawTicketOrQr = "ENR-8F3K-92PX",
            placaInput = "1528-003000",
            serverUrlInput = "https://inventario.flotalamacarena.com/",
            intervalMinutes = 60,
            requireHttps = true
        )

        assertTrue(result is EnrollWithTicketUseCase.Result.Success)
        val saved = fakeRepo.getConfig()
        assertEquals("1528-003000", saved.placa)
        assertEquals("https://inventario.flotalamacarena.com", saved.serverUrl)
        assertEquals("dtv1.9f3a12bc.abcdef123456", saved.apiKey)
        assertEquals("dtv1.9f3a12bc", saved.tokenPrefix)
        assertTrue(saved.usesIndividualToken)
        assertTrue(saved.isEnrolled)
    }

    @Test
    fun `pegar JSON de QR debe extraer placa, serverUrl y enrollmentCode automaticamente`() = runBlocking {
        val qrJson = """{"v":1,"serverUrl":"https://inventario.flotalamacarena.com","placa":"POS-100","enrollmentCode":"ENR-AA11-BB22"}"""
        fakeGateway.enrollResult = EnrollmentTicketResult.Enrolled(
            placa = "POS-100",
            deviceToken = "dtv1.00112233.secret",
            tokenPrefix = "dtv1.00112233"
        )

        val result = useCase.execute(
            rawTicketOrQr = qrJson,
            placaInput = "",
            serverUrlInput = "",
            requireHttps = true
        )

        assertTrue(result is EnrollWithTicketUseCase.Result.Success)
        assertEquals("POS-100", fakeGateway.lastPlaca)
        assertEquals("ENR-AA11-BB22", fakeGateway.lastCode)
        assertEquals("https://inventario.flotalamacarena.com", fakeGateway.lastUrl)
    }

    @Test
    fun `en modo release con requireHttps debe rechazar url http aunque venga en QR`() = runBlocking {
        val qrJson = """{"v":1,"serverUrl":"http://inventario.flotalamacarena.com","placa":"POS-100","enrollmentCode":"ENR-AA11-BB22"}"""
        val result = useCase.execute(
            rawTicketOrQr = qrJson,
            placaInput = "",
            serverUrlInput = "",
            requireHttps = true
        )

        assertTrue(result is EnrollWithTicketUseCase.Result.ValidationError)
        assertEquals("serverUrl", (result as EnrollWithTicketUseCase.Result.ValidationError).field)
        assertEquals(0, fakeGateway.calls)
    }

    @Test
    fun `en modo release con requireHttps debe rechazar host local o IP privada en QR (anti-SSRF)`() = runBlocking {
        val qrJson = """{"v":1,"serverUrl":"https://192.168.1.50:3000","placa":"POS-100","enrollmentCode":"ENR-AA11-BB22"}"""
        val result = useCase.execute(
            rawTicketOrQr = qrJson,
            placaInput = "",
            serverUrlInput = "",
            requireHttps = true
        )

        assertTrue(result is EnrollWithTicketUseCase.Result.ValidationError)
        assertEquals("serverUrl", (result as EnrollWithTicketUseCase.Result.ValidationError).field)
        assertEquals(0, fakeGateway.calls)
    }

    @Test
    fun `cuando servidor rechaza ticket expirado o usado debe retornar ServerRejected sin alterar config`() = runBlocking {
        fakeRepo.saveConfig(DeviceConfig(placa = "OLD-1", serverUrl = "https://a.com", apiKey = "old", isEnrolled = true))
        fakeGateway.enrollResult = EnrollmentTicketResult.Rejected(410, "Ticket expirado o ya consumido.")

        val result = useCase.execute(
            rawTicketOrQr = "ENR-EXPIRED",
            placaInput = "NEW-1",
            serverUrlInput = "https://inventario.flotalamacarena.com",
            requireHttps = true
        )

        assertTrue(result is EnrollWithTicketUseCase.Result.ServerRejected)
        assertEquals("OLD-1", fakeRepo.getConfig().placa)
    }

    class FakeConfigRepository : ConfigRepository {
        private var config = DeviceConfig()
        override fun getConfig(): DeviceConfig = config
        override fun saveConfig(newConfig: DeviceConfig): Boolean {
            config = newConfig
            return true
        }
        override fun isEnrolled(): Boolean = config.isEnrolled
        override fun clearConfig(): Boolean {
            config = DeviceConfig()
            return true
        }
        override fun saveLastKnownLocation(lat: Double, lng: Double, timestamp: Long) {}
        override fun getLastKnownCoordinates(): Pair<Double, Double>? = null
    }

    class FakeTelemetryGateway : TelemetryGateway {
        var enrollResult: EnrollmentTicketResult = EnrollmentTicketResult.NetworkUnavailable("Offline")
        var lastUrl: String? = null
        var lastPlaca: String? = null
        var lastCode: String? = null
        var calls: Int = 0

        override suspend fun sendHeartbeat(heartbeat: TelemetryHeartbeat, serverUrl: String, apiKey: String): HeartbeatResult {
            return HeartbeatResult.Success("OK", 201)
        }

        override suspend fun verifyAdminPassword(serverUrl: String, apiKey: String, placa: String, password: String): AdminAuthResult {
            return AdminAuthResult.Authorized
        }

        override suspend fun redeemEnrollmentTicket(
            serverUrl: String,
            placa: String,
            enrollmentCode: String,
            deviceFingerprint: String
        ): EnrollmentTicketResult {
            calls++
            lastUrl = serverUrl
            lastPlaca = placa
            lastCode = enrollmentCode
            return enrollResult
        }
    }
}
