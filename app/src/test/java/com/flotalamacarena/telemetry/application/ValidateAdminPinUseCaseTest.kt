package com.flotalamacarena.telemetry.application

import com.flotalamacarena.telemetry.application.usecases.ValidateAdminPinUseCase
import com.flotalamacarena.telemetry.domain.models.AdminAuthResult
import com.flotalamacarena.telemetry.domain.models.DeviceConfig
import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.domain.models.TelemetryHeartbeat
import com.flotalamacarena.telemetry.domain.ports.ConfigRepository
import com.flotalamacarena.telemetry.domain.ports.TelemetryGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ValidateAdminPinUseCaseTest {

    private lateinit var useCase: ValidateAdminPinUseCase
    private lateinit var fakeRepo: FakeConfigRepository
    private lateinit var fakeGateway: FakeTelemetryGateway

    @Before
    fun setUp() {
        fakeRepo = FakeConfigRepository()
        fakeGateway = FakeTelemetryGateway()
        useCase = ValidateAdminPinUseCase(
            configRepository = fakeRepo,
            telemetryGateway = fakeGateway
        )
    }

    @Test
    fun `cuando la clave es FLM#Admin2026 sin conexion debe retornar Success por fallback local`() = runBlocking {
        fakeRepo.setConfigData(DeviceConfig(isEnrolled = false)) // Sin enrolar
        val result = useCase.execute("FLM#Admin2026")
        assertTrue(result is ValidateAdminPinUseCase.AuthResult.Success)

        val resultWithSpaces = useCase.execute("  FLM#Admin2026  ")
        assertTrue(resultWithSpaces is ValidateAdminPinUseCase.AuthResult.Success)
    }

    @Test
    fun `cuando la clave es incorrecta debe retornar InvalidCredentials`() = runBlocking {
        fakeRepo.setConfigData(DeviceConfig(isEnrolled = false))
        val result = useCase.execute("2026")
        assertTrue(result is ValidateAdminPinUseCase.AuthResult.InvalidCredentials)

        val resultEmpty = useCase.execute("")
        assertTrue(resultEmpty is ValidateAdminPinUseCase.AuthResult.InvalidCredentials)
    }

    @Test
    fun `cuando el backend remoto autoriza 200 OK debe retornar Success`() = runBlocking {
        fakeRepo.setConfigData(
            DeviceConfig(
                placa = "POS-001",
                serverUrl = "http://localhost:3000",
                apiKey = "key123",
                isEnrolled = true
            )
        )
        fakeGateway.authResponseToReturn = AdminAuthResult.Authorized

        val result = useCase.execute("NuevaClaveRemota2027")
        assertTrue(result is ValidateAdminPinUseCase.AuthResult.Success)
        assertTrue(!(result as ValidateAdminPinUseCase.AuthResult.Success).isReadOnlyOffline)
        assertEquals("NuevaClaveRemota2027", fakeGateway.lastPasswordChecked)
    }

    @Test
    fun `en equipo enrolado cuando el backend remoto rechaza 401 no debe permitir bypass con clave local offline`() = runBlocking {
        fakeRepo.setConfigData(
            DeviceConfig(
                placa = "POS-001",
                serverUrl = "https://inventario.flotalamacarena.com",
                apiKey = "dtv1.abcd1234.secret",
                isEnrolled = true
            )
        )
        fakeGateway.authResponseToReturn = AdminAuthResult.Unauthorized("Credencial invalida")

        val wrongRemote = useCase.execute("clave-erronea")
        assertTrue(wrongRemote is ValidateAdminPinUseCase.AuthResult.InvalidCredentials)

        // Incluso intentando la clave de emergencia local estando en linea y enrolado, el servidor es autoridad unica
        val bypassAttempt = useCase.execute("FLM#Admin2026")
        assertTrue(bypassAttempt is ValidateAdminPinUseCase.AuthResult.InvalidCredentials)
    }

    @Test
    fun `cuando el token dtv1 fue revocado desde web debe limpiar config local y aceptar clave de aprovisionamiento`() = runBlocking {
        fakeRepo.setConfigData(
            DeviceConfig(
                placa = "1528-007885",
                serverUrl = "http://localhost:3000",
                apiKey = "dtv1.747a7772.revoked",
                isEnrolled = true
            )
        )
        fakeGateway.authResponseToReturn = AdminAuthResult.DeviceTokenRevoked(
            "Acceso denegado: token de dispositivo revocado o inexistente."
        )

        val wrongPw = useCase.execute("FLM#Admin2029")
        assertTrue(wrongPw is ValidateAdminPinUseCase.AuthResult.InvalidCredentials)
        assertTrue((wrongPw as ValidateAdminPinUseCase.AuthResult.InvalidCredentials).customMessage != null)
        assertTrue(!fakeRepo.isEnrolled())

        val provisionOk = useCase.execute("FLM#Admin2026")
        assertTrue(provisionOk is ValidateAdminPinUseCase.AuthResult.Success)
        assertTrue(!(provisionOk as ValidateAdminPinUseCase.AuthResult.Success).isReadOnlyOffline)
    }

    @Test
    fun `cuando el equipo enrolado esta sin red la clave local abre en modo solo lectura`() = runBlocking {
        fakeRepo.setConfigData(
            DeviceConfig(
                placa = "POS-001",
                serverUrl = "https://inventario.flotalamacarena.com",
                apiKey = "dtv1.abcd1234.secret",
                isEnrolled = true
            )
        )
        fakeGateway.authResponseToReturn = AdminAuthResult.NetworkUnavailable("Connection timed out")

        val result = useCase.execute("FLM#Admin2026")
        assertTrue(result is ValidateAdminPinUseCase.AuthResult.Success)
        assertTrue((result as ValidateAdminPinUseCase.AuthResult.Success).isReadOnlyOffline)
    }

    @Test
    fun `cuando se superan 3 intentos fallidos debe bloquear por 5 minutos`() = runBlocking {
        fakeRepo.setConfigData(DeviceConfig(isEnrolled = false))
        var baseTime = 1000000L

        // Intento 1
        val r1 = useCase.execute("wrong1", baseTime)
        assertTrue(r1 is ValidateAdminPinUseCase.AuthResult.InvalidCredentials)

        // Intento 2
        val r2 = useCase.execute("wrong2", baseTime + 1000)
        assertTrue(r2 is ValidateAdminPinUseCase.AuthResult.InvalidCredentials)

        // Intento 3: Debe disparar el bloqueo
        val r3 = useCase.execute("wrong3", baseTime + 2000)
        assertTrue(r3 is ValidateAdminPinUseCase.AuthResult.LockedOut)
        assertEquals(300L, (r3 as ValidateAdminPinUseCase.AuthResult.LockedOut).remainingSeconds)

        // Intento 4 incluso con la clave correcta durante el bloqueo: Debe permanecer bloqueado
        val r4 = useCase.execute("FLM#Admin2026", baseTime + 3000)
        assertTrue(r4 is ValidateAdminPinUseCase.AuthResult.LockedOut)

        // Tras pasar 5 minutos y 1 segundo: Debe permitir el acceso nuevamente
        val afterLockoutTime = baseTime + 2000 + (5 * 60 * 1000L) + 1000
        val r5 = useCase.execute("FLM#Admin2026", afterLockoutTime)
        assertTrue(r5 is ValidateAdminPinUseCase.AuthResult.Success)
    }

    @Test
    fun `cuando el backend responde HTTP 429 debe bloquear sin hacer fallback a clave local`() = runBlocking {
        fakeRepo.setConfigData(
            DeviceConfig(
                placa = "POS-001",
                serverUrl = "http://localhost:3000",
                apiKey = "key123",
                isEnrolled = true
            )
        )
        fakeGateway.authResponseToReturn = AdminAuthResult.RateLimited(
            retryAfterSeconds = 840L,
            message = "Demasiados intentos de autenticación técnica administrativa. Por favor espere 15 minutos."
        )

        val baseTime = 2_000_000L
        // Aunque se ingrese la clave maestra de emergencia local, si el backend respondió 429 NO debe hacer fallback
        val r1 = useCase.execute("FLM#Admin2026", baseTime)
        assertTrue(r1 is ValidateAdminPinUseCase.AuthResult.LockedOut)
        val locked = r1 as ValidateAdminPinUseCase.AuthResult.LockedOut
        assertTrue(locked.isRemoteRateLimit)
        assertEquals(840L, locked.remainingSeconds)

        // Un segundo intento durante el bloqueo remoto debe seguir reportando bloqueo remoto sin llamar de nuevo al servidor
        fakeGateway.callsCount = 0
        val r2 = useCase.execute("FLM#Admin2026", baseTime + 10_000L)
        assertTrue(r2 is ValidateAdminPinUseCase.AuthResult.LockedOut)
        val locked2 = r2 as ValidateAdminPinUseCase.AuthResult.LockedOut
        assertTrue(locked2.isRemoteRateLimit)
        assertEquals(830L, locked2.remainingSeconds)
        assertEquals(0, fakeGateway.callsCount)
    }

    @Test
    fun `cuando defaultApiKey esta vacia y no esta enrolado debe validar localmente sin consumir rate limit remoto`() = runBlocking {
        fakeRepo.setConfigData(
            DeviceConfig(
                placa = "",
                serverUrl = "https://inventario.flotalamacarena.com",
                apiKey = "",
                isEnrolled = false
            )
        )
        val releaseLikeUseCase = ValidateAdminPinUseCase(
            configRepository = fakeRepo,
            telemetryGateway = fakeGateway,
            defaultServerUrl = "https://inventario.flotalamacarena.com",
            defaultApiKey = ""
        )

        val result = releaseLikeUseCase.execute("FLM#Admin2026")
        assertTrue(result is ValidateAdminPinUseCase.AuthResult.Success)
        assertTrue(!(result as ValidateAdminPinUseCase.AuthResult.Success).isReadOnlyOffline)
        assertEquals(0, fakeGateway.callsCount)
    }

    @Test
    fun `flavor white-label generic debe autenticar con su propio salt, hash y fallback deviceId`() = runBlocking {
        fakeRepo.setConfigData(
            DeviceConfig(
                placa = "",
                serverUrl = "https://telemetry.empresa.com",
                apiKey = "corp-key",
                isEnrolled = false
            )
        )
        fakeGateway.authResponseToReturn = AdminAuthResult.NetworkUnavailable("Offline")

        val genericUseCase = ValidateAdminPinUseCase(
            configRepository = fakeRepo,
            telemetryGateway = fakeGateway,
            defaultServerUrl = "https://telemetry.empresa.com",
            defaultApiKey = "corp-key",
            defaultFallbackDeviceId = "CORP-DEVICE",
            salt = "CORP_TELEMETRY_SALT_2026",
            expectedHash = "ac95ff0e6cb34a0c6003a41648fc7dbc67b7eccf434a22e535e35a51f601eb8f"
        )

        val result = genericUseCase.execute("Admin#2026")
        assertTrue(result is ValidateAdminPinUseCase.AuthResult.Success)
        assertEquals("CORP-DEVICE", fakeGateway.lastPlacaChecked)
    }

    class FakeConfigRepository : ConfigRepository {
        private var storedConfig = DeviceConfig()

        fun setConfigData(config: DeviceConfig) {
            storedConfig = config
        }

        override fun getConfig(): DeviceConfig = storedConfig
        override fun saveConfig(newConfig: DeviceConfig): Boolean = true
        override fun isEnrolled(): Boolean = storedConfig.isEnrolled
        override fun clearConfig(): Boolean {
            storedConfig = DeviceConfig()
            return true
        }
        override fun saveLastKnownLocation(lat: Double, lng: Double, timestamp: Long) {}
        override fun getLastKnownCoordinates(): Pair<Double, Double>? = null
    }

    class FakeTelemetryGateway : TelemetryGateway {
        var authResponseToReturn: AdminAuthResult? = null
        var lastPasswordChecked: String? = null
        var lastPlacaChecked: String? = null
        var callsCount: Int = 0

        override suspend fun sendHeartbeat(
            heartbeat: TelemetryHeartbeat,
            serverUrl: String,
            apiKey: String
        ): HeartbeatResult = HeartbeatResult.Success("OK", 201)

        override suspend fun verifyAdminPassword(
            serverUrl: String,
            apiKey: String,
            placa: String,
            password: String
        ): AdminAuthResult {
            callsCount++
            lastPlacaChecked = placa
            lastPasswordChecked = password
            return authResponseToReturn ?: if (password == "NuevaClaveRemota2027") {
                AdminAuthResult.Authorized
            } else {
                AdminAuthResult.Unauthorized("Credencial invalida")
            }
        }
    }
}
