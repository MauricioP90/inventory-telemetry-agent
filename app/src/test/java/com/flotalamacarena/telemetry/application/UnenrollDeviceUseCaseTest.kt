package com.flotalamacarena.telemetry.application

import com.flotalamacarena.telemetry.application.usecases.SendHeartbeatUseCase
import com.flotalamacarena.telemetry.application.usecases.UnenrollDeviceUseCase
import com.flotalamacarena.telemetry.domain.models.AdminAuthResult
import com.flotalamacarena.telemetry.domain.models.DeviceConfig
import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.domain.models.LocationPoint
import com.flotalamacarena.telemetry.domain.models.TelemetryHeartbeat
import com.flotalamacarena.telemetry.domain.models.UnenrollResult
import com.flotalamacarena.telemetry.domain.ports.TelemetryGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UnenrollDeviceUseCaseTest {

    private lateinit var configRepo: SendHeartbeatUseCaseTest.FakeConfigRepository
    private lateinit var locationProvider: SendHeartbeatUseCaseTest.FakeLocationProvider
    private lateinit var ipResolver: SendHeartbeatUseCaseTest.FakeIpResolver
    private lateinit var gateway: FakeUnenrollGateway
    private lateinit var sendHeartbeatUseCase: SendHeartbeatUseCase
    private lateinit var unenrollUseCase: UnenrollDeviceUseCase

    @Before
    fun setUp() {
        configRepo = SendHeartbeatUseCaseTest.FakeConfigRepository()
        locationProvider = SendHeartbeatUseCaseTest.FakeLocationProvider()
        ipResolver = SendHeartbeatUseCaseTest.FakeIpResolver()
        gateway = FakeUnenrollGateway()
        sendHeartbeatUseCase = SendHeartbeatUseCase(
            configRepository = configRepo,
            locationProvider = locationProvider,
            telemetryGateway = gateway,
            ipResolver = ipResolver
        )
        unenrollUseCase = UnenrollDeviceUseCase(
            configRepository = configRepo,
            sendHeartbeatUseCase = sendHeartbeatUseCase,
            telemetryGateway = gateway
        )

        configRepo.setConfigData(
            DeviceConfig(
                placa = "1528-007885",
                serverUrl = "http://localhost:3000",
                apiKey = "dtv1.tokenid.secret",
                isEnrolled = true,
                tokenPrefix = "dtv1.tokenid"
            )
        )
        locationProvider.currentLocationPoint = LocationPoint(4.7095, -74.0617, provider = "fused")
    }

    @Test
    fun `desvincular conectado debe emitir latido de auditoria, revocar en backend y limpiar local`() = runBlocking {
        gateway.nextUnenrollResult = UnenrollResult.Success

        val result = unenrollUseCase.execute()

        assertTrue(result is UnenrollDeviceUseCase.Result.SyncedSuccess)
        assertTrue((result as UnenrollDeviceUseCase.Result.SyncedSuccess).auditHeartbeatSent)
        assertEquals(1, gateway.sentHeartbeats.size)
        assertEquals("DISPOSITIVO_DESVINCULADO", gateway.sentHeartbeats.single().tamperingAlert)
        assertEquals("DESVINCULADO_DESDE_MOVIL", gateway.lastUnenrollReason)
        assertFalse(configRepo.isEnrolled())
        assertEquals("", configRepo.getConfig().apiKey)
    }

    @Test
    fun `desvincular cuando backend retorna 404 debe informar PartialBackendMissing y limpiar local`() = runBlocking {
        gateway.nextUnenrollResult = UnenrollResult.NotSupported("HTTP 404")

        val result = unenrollUseCase.execute()

        assertTrue(result is UnenrollDeviceUseCase.Result.PartialBackendMissing)
        assertTrue((result as UnenrollDeviceUseCase.Result.PartialBackendMissing).auditHeartbeatSent)
        assertFalse(configRepo.isEnrolled())
    }

    @Test
    fun `desvincular sin red debe bloquear borrado hasta confirmar forceLocalOnly`() = runBlocking {
        gateway.nextHeartbeatResult = HeartbeatResult.Error("Timeout", null, true, true)
        gateway.nextUnenrollResult = UnenrollResult.NetworkUnavailable("Sin internet")

        val blocked = unenrollUseCase.execute(forceLocalOnly = false)
        assertTrue(blocked is UnenrollDeviceUseCase.Result.NetworkBlocked)
        assertTrue(configRepo.isEnrolled())

        val forced = unenrollUseCase.execute(forceLocalOnly = true)
        assertTrue(forced is UnenrollDeviceUseCase.Result.LocalOnlyCleared)
        assertFalse(configRepo.isEnrolled())
    }

    class FakeUnenrollGateway : TelemetryGateway {
        val sentHeartbeats = mutableListOf<TelemetryHeartbeat>()
        var nextHeartbeatResult: HeartbeatResult = HeartbeatResult.Success("OK", 201)
        var nextUnenrollResult: UnenrollResult = UnenrollResult.Success
        var lastUnenrollReason: String? = null

        override suspend fun sendHeartbeat(
            heartbeat: TelemetryHeartbeat,
            serverUrl: String,
            apiKey: String
        ): HeartbeatResult {
            sentHeartbeats.add(heartbeat)
            return nextHeartbeatResult
        }

        override suspend fun verifyAdminPassword(
            serverUrl: String,
            apiKey: String,
            placa: String,
            password: String
        ): AdminAuthResult = AdminAuthResult.Authorized

        override suspend fun unenrollDevice(
            serverUrl: String,
            apiKey: String,
            reason: String
        ): UnenrollResult {
            lastUnenrollReason = reason
            return nextUnenrollResult
        }
    }
}
