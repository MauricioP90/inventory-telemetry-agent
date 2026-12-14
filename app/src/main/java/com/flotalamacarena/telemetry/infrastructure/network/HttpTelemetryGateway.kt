package com.flotalamacarena.telemetry.infrastructure.network

import android.util.Log
import com.flotalamacarena.telemetry.BuildConfig
import com.flotalamacarena.telemetry.domain.models.AdminAuthResult
import com.flotalamacarena.telemetry.domain.models.EnrollmentTicketResult
import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.domain.models.TelemetryHeartbeat
import com.flotalamacarena.telemetry.domain.models.UnenrollResult
import com.flotalamacarena.telemetry.domain.ports.TelemetryGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP ultra-ligero basado en OkHttp para enviar el latido de telemetría hacia inventory-node.
 * Cumple estrictamente con el contrato esperado en TelemetryController.ts.
 */
class HttpTelemetryGateway(
    private val client: OkHttpClient = defaultClient()
) : TelemetryGateway {

    override suspend fun sendHeartbeat(
        heartbeat: TelemetryHeartbeat,
        serverUrl: String,
        apiKey: String
    ): HeartbeatResult = withContext(Dispatchers.IO) {
        val endpoint = buildEndpoint(serverUrl)

        val jsonBody = buildHeartbeatJsonString(heartbeat)

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = jsonBody.toRequestBody(mediaType)

        val request = Request.Builder()
            .url(endpoint)
            .addHeader(HEADER_API_KEY, apiKey)
            .addHeader("Accept", "application/json")
            .post(requestBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val responseBody = response.body?.string() ?: ""
                val statusCode = response.code

                if (response.isSuccessful) {
                    if (BuildConfig.DEBUG) {
                        Log.i(TAG, "✅ Latido enviado exitosamente ($statusCode): $responseBody")
                    } else {
                        Log.i(TAG, "✅ Latido enviado exitosamente ($statusCode).")
                    }
                    HeartbeatResult.Success(
                        message = "Latido recibido correctamente por el servidor ($statusCode).",
                        statusCode = statusCode,
                        rawResponse = responseBody
                    )
                } else if (statusCode == 401 || statusCode == 403) {
                    val authError = "Token de dispositivo inválido, revocado o sin permiso para esta placa (HTTP $statusCode)."
                    Log.w(TAG, if (BuildConfig.DEBUG) "⛔ $authError $responseBody" else "⛔ $authError")
                    HeartbeatResult.Error(
                        reason = authError,
                        statusCode = statusCode,
                        canRetry = false,
                        isNetworkError = false
                    )
                } else {
                    val safeBody = extractJsonMessage(responseBody) ?: "HTTP $statusCode"
                    val errorMessage = "El servidor rechazó el latido con código HTTP $statusCode: $safeBody"
                    Log.w(TAG, "⚠️ $errorMessage")
                    HeartbeatResult.Error(
                        reason = errorMessage,
                        statusCode = statusCode,
                        canRetry = statusCode in 500..599,
                        isNetworkError = false
                    )
                }
            }
        } catch (e: IOException) {
            val netError = "Fallo de conexión o servidor inalcanzable (${e.javaClass.simpleName}): ${e.message}"
            Log.w(TAG, "📡 $netError")
            HeartbeatResult.Error(
                reason = netError,
                statusCode = null,
                canRetry = true,
                isNetworkError = true
            )
        } catch (e: Exception) {
            val generalError = "Error inesperado al enviar latido: ${e.message}"
            Log.e(TAG, "❌ $generalError", e)
            HeartbeatResult.Error(
                reason = generalError,
                statusCode = null,
                canRetry = false,
                isNetworkError = false
            )
        }
    }

    override suspend fun verifyAdminPassword(
        serverUrl: String,
        apiKey: String,
        placa: String,
        password: String
    ): AdminAuthResult = withContext(Dispatchers.IO) {
        val endpoint = buildAdminAuthEndpoint(serverUrl)

        val jsonBody = JSONObject().apply {
            put("placa", placa)
            put("password", password)
        }.toString()

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = jsonBody.toRequestBody(mediaType)

        val request = Request.Builder()
            .url(endpoint)
            .addHeader(HEADER_API_KEY, apiKey)
            .addHeader("Accept", "application/json")
            .post(requestBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val statusCode = response.code
                val responseBody = response.body?.string() ?: ""

                when (statusCode) {
                    200 -> {
                        Log.i(TAG, "🔑 Autenticación administrativa aprobada por el servidor ($statusCode).")
                        AdminAuthResult.Authorized
                    }
                    401 -> {
                        val serverMsg = extractJsonMessage(responseBody) ?: ""
                        if (isDeviceTokenRevokedMessage(serverMsg)) {
                            Log.w(TAG, "🔒 Token de dispositivo revocado o inválido al autenticar TI (401).")
                            AdminAuthResult.DeviceTokenRevoked(
                                serverMsg.ifBlank { "Token de dispositivo revocado o inexistente." }
                            )
                        } else {
                            Log.w(
                                TAG,
                                if (BuildConfig.DEBUG) "⛔ Credencial administrativa rechazada (401): $responseBody"
                                else "⛔ Credencial administrativa rechazada por el servidor (401)."
                            )
                            AdminAuthResult.Unauthorized("Credencial rechazada por el servidor central.")
                        }
                    }
                    429 -> {
                        val retryAfterHeader = response.header("Retry-After")
                        val rateLimited = parseRateLimitResponse(responseBody, retryAfterHeader)
                        Log.w(TAG, "🛑 Servidor bloqueó autenticación por exceso de intentos (429). Reintentar en ${rateLimited.retryAfterSeconds}s.")
                        rateLimited
                    }
                    else -> {
                        Log.w(TAG, "⚠️ Respuesta inesperada del servidor ($statusCode): $responseBody")
                        AdminAuthResult.NetworkUnavailable("Código de respuesta inesperado: $statusCode")
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "📡 Servidor central inalcanzable para validar clave (${e.javaClass.simpleName}): ${e.message}")
            AdminAuthResult.NetworkUnavailable(e.message ?: "Servidor inalcanzable")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error al verificar clave de administración con el servidor: ${e.message}", e)
            AdminAuthResult.NetworkUnavailable(e.message ?: "Error desconocido")
        }
    }

    override suspend fun redeemEnrollmentTicket(
        serverUrl: String,
        placa: String,
        enrollmentCode: String,
        deviceFingerprint: String
    ): EnrollmentTicketResult = withContext(Dispatchers.IO) {
        val endpoint = buildPathEndpoint(serverUrl, ENDPOINT_ENROLL)

        val jsonBody = JSONObject().apply {
            put("placa", placa)
            put("enrollmentCode", enrollmentCode)
            put("deviceFingerprint", deviceFingerprint)
        }.toString()

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Accept", "application/json")
            .post(jsonBody.toRequestBody(mediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val statusCode = response.code
                val responseBody = response.body?.string() ?: ""

                when {
                    statusCode in 200..299 -> {
                        parseEnrollmentSuccessResponse(responseBody, placa)
                            ?: EnrollmentTicketResult.Rejected(
                                statusCode,
                                "El servidor no devolvió un deviceToken válido."
                            )
                    }
                    statusCode == 429 -> {
                        val rateLimited = parseRateLimitResponse(
                            responseBody,
                            response.header("Retry-After")
                        )
                        EnrollmentTicketResult.RateLimited(
                            retryAfterSeconds = rateLimited.retryAfterSeconds,
                            message = rateLimited.message
                        )
                    }
                    statusCode in 400..499 -> {
                        val serverMsg = extractJsonMessage(responseBody)
                            ?: "Ticket inválido, expirado o ya utilizado (HTTP $statusCode)."
                        Log.w(TAG, "⛔ Ticket de enrolamiento rechazado ($statusCode): $serverMsg")
                        EnrollmentTicketResult.Rejected(statusCode, serverMsg)
                    }
                    else -> {
                        EnrollmentTicketResult.NetworkUnavailable("Error temporal del servidor ($statusCode).")
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "📡 Servidor inalcanzable al canjear ticket (${e.javaClass.simpleName}): ${e.message}")
            EnrollmentTicketResult.NetworkUnavailable(e.message ?: "Servidor inalcanzable")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error inesperado al canjear ticket: ${e.message}", e)
            EnrollmentTicketResult.NetworkUnavailable(e.message ?: "Error desconocido")
        }
    }

    override suspend fun unenrollDevice(
        serverUrl: String,
        apiKey: String,
        reason: String
    ): UnenrollResult = withContext(Dispatchers.IO) {
        val endpoint = buildPathEndpoint(serverUrl, ENDPOINT_UNENROLL)
        val jsonBody = JSONObject().apply {
            put("reason", reason)
        }.toString()

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val request = Request.Builder()
            .url(endpoint)
            .addHeader(HEADER_API_KEY, apiKey)
            .addHeader("Accept", "application/json")
            .post(jsonBody.toRequestBody(mediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val statusCode = response.code
                val responseBody = response.body?.string() ?: ""

                when {
                    statusCode in 200..299 -> {
                        Log.i(TAG, "🔓 Desvinculación confirmada por el servidor ($statusCode).")
                        UnenrollResult.Success
                    }
                    statusCode == 404 || statusCode == 405 -> {
                        Log.w(TAG, "ℹ️ Endpoint de desvinculación aún no disponible en servidor ($statusCode).")
                        UnenrollResult.NotSupported("El servidor aún no soporta revocación remota desde móvil (HTTP $statusCode).")
                    }
                    statusCode == 401 || statusCode == 403 -> {
                        val msg = extractJsonMessage(responseBody)
                            ?: "Token ya revocado o sin permiso (HTTP $statusCode)."
                        Log.w(TAG, "⛔ Desvinculación con credencial inválida ($statusCode): $msg")
                        UnenrollResult.Rejected(statusCode, msg)
                    }
                    else -> {
                        UnenrollResult.NetworkUnavailable("Error temporal del servidor al desvincular (HTTP $statusCode).")
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "📡 Servidor inalcanzable al desvincular (${e.javaClass.simpleName}): ${e.message}")
            UnenrollResult.NetworkUnavailable(e.message ?: "Servidor inalcanzable")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error inesperado al desvincular dispositivo: ${e.message}", e)
            UnenrollResult.NetworkUnavailable(e.message ?: "Error desconocido")
        }
    }

    private fun buildEndpoint(baseUrl: String): String = buildPathEndpoint(baseUrl, ENDPOINT_PATH)

    private fun buildAdminAuthEndpoint(baseUrl: String): String = buildPathEndpoint(baseUrl, ENDPOINT_ADMIN_AUTH)

    private fun buildPathEndpoint(baseUrl: String, pathSuffix: String): String {
        val cleanBase = baseUrl.trim().removeSuffix("/")
        return if (cleanBase.endsWith(pathSuffix)) {
            cleanBase
        } else {
            "$cleanBase$pathSuffix"
        }
    }

    companion object {
        private const val TAG = "HttpTelemetryGateway"
        private const val ENDPOINT_PATH = "/api/telemetry/heartbeat"
        private const val ENDPOINT_ADMIN_AUTH = "/api/telemetry/admin-auth"
        private const val ENDPOINT_ENROLL = "/api/telemetry/devices/enroll"
        private const val ENDPOINT_UNENROLL = "/api/telemetry/devices/unenroll"
        private const val HEADER_API_KEY = "X-Device-Api-Key"
        private const val DEFAULT_RATE_LIMIT_SECONDS = 900L

        private val RETRY_AFTER_JSON_REGEX = Regex(""""retryAfterSeconds"\s*:\s*(\d+)""")
        private val MESSAGE_JSON_REGEX = Regex(""""message"\s*:\s*"([^"]+)"""")
        private val DEVICE_TOKEN_JSON_REGEX = Regex(""""deviceToken"\s*:\s*"([^"]+)"""")
        private val TOKEN_PREFIX_JSON_REGEX = Regex(""""tokenPrefix"\s*:\s*"([^"]+)"""")
        private val PLACA_JSON_REGEX = Regex(""""placa"\s*:\s*"([^"]+)"""")
        private val ISSUED_AT_JSON_REGEX = Regex(""""issuedAt"\s*:\s*"([^"]+)"""")

        internal fun buildHeartbeatJsonString(heartbeat: TelemetryHeartbeat): String {
            return buildString {
                append("{")
                append("\"placa\":\"").append(escapeJsonString(heartbeat.placa)).append("\",")
                append("\"latitud\":").append(heartbeat.latitud).append(",")
                append("\"longitud\":").append(heartbeat.longitud).append(",")
                append("\"ipAddress\":\"").append(escapeJsonString(heartbeat.ipAddress)).append("\",")
                append("\"isMock\":").append(heartbeat.isMock)
                heartbeat.tamperingAlert?.let {
                    append(",\"tamperingAlert\":\"").append(escapeJsonString(it)).append("\"")
                }
                heartbeat.precisionMetros?.let {
                    append(",\"precisionMetros\":").append(it)
                }
                heartbeat.gpsProveedor?.let {
                    append(",\"gpsProveedor\":\"").append(escapeJsonString(it)).append("\"")
                }
                heartbeat.bateriaNivel?.let {
                    append(",\"bateriaNivel\":").append(it)
                }
                heartbeat.bateriaCargando?.let {
                    append(",\"bateriaCargando\":").append(it)
                }
                heartbeat.redTipo?.let {
                    append(",\"redTipo\":\"").append(escapeJsonString(it)).append("\"")
                }
                append("}")
            }
        }

        private fun escapeJsonString(value: String): String {
            return buildString(value.length) {
                for (ch in value) {
                    when (ch) {
                        '\\' -> append("\\\\")
                        '"' -> append("\\\"")
                        '\b' -> append("\\b")
                        '\u000C' -> append("\\f")
                        '\n' -> append("\\n")
                        '\r' -> append("\\r")
                        '\t' -> append("\\t")
                        else -> if (ch < ' ') {
                            append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                        } else {
                            append(ch)
                        }
                    }
                }
            }
        }

        internal fun parseRateLimitResponse(
            responseBody: String,
            retryAfterHeader: String?
        ): AdminAuthResult.RateLimited {
            var retrySeconds = retryAfterHeader?.trim()?.toLongOrNull()
            var serverMessage: String? = null

            if (responseBody.isNotBlank()) {
                try {
                    val json = JSONObject(responseBody)
                    if (retrySeconds == null && json.has("retryAfterSeconds")) {
                        retrySeconds = json.optLong("retryAfterSeconds", 0L).takeIf { it > 0L }
                    }
                    if (json.has("message")) {
                        serverMessage = json.optString("message").takeIf { it.isNotBlank() }
                    }
                } catch (_: Throwable) {
                    // Fallback seguro para entornos JVM sin implementación de org.json o cuerpos no JSON
                    if (retrySeconds == null) {
                        retrySeconds = RETRY_AFTER_JSON_REGEX.find(responseBody)
                            ?.groupValues?.getOrNull(1)?.toLongOrNull()
                    }
                    serverMessage = MESSAGE_JSON_REGEX.find(responseBody)
                        ?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                }
            }

            val resolvedSeconds = (retrySeconds ?: DEFAULT_RATE_LIMIT_SECONDS).coerceAtLeast(1L)
            return AdminAuthResult.RateLimited(
                retryAfterSeconds = resolvedSeconds,
                message = serverMessage
            )
        }

        internal fun isDeviceTokenRevokedMessage(serverMessage: String): Boolean {
            val normalized = serverMessage.lowercase()
            return normalized.contains("token de dispositivo") ||
                normalized.contains("token dtv1") ||
                normalized.contains("x-device-api-key")
        }

        internal fun extractJsonMessage(responseBody: String): String? {
            if (responseBody.isBlank()) return null
            return try {
                JSONObject(responseBody).optString("message").takeIf { it.isNotBlank() }
            } catch (_: Throwable) {
                MESSAGE_JSON_REGEX.find(responseBody)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            }
        }

        internal fun parseEnrollmentSuccessResponse(
            responseBody: String,
            fallbackPlaca: String
        ): EnrollmentTicketResult.Enrolled? {
            if (responseBody.isBlank()) return null
            var deviceToken: String? = null
            var tokenPrefix: String? = null
            var placa: String? = null
            var issuedAt: String? = null

            try {
                val json = JSONObject(responseBody)
                deviceToken = json.optString("deviceToken").takeIf { it.isNotBlank() }
                tokenPrefix = json.optString("tokenPrefix").takeIf { it.isNotBlank() }
                placa = json.optString("placa").takeIf { it.isNotBlank() }
                issuedAt = json.optString("issuedAt").takeIf { it.isNotBlank() }
            } catch (_: Throwable) {
                deviceToken = DEVICE_TOKEN_JSON_REGEX.find(responseBody)?.groupValues?.getOrNull(1)
                tokenPrefix = TOKEN_PREFIX_JSON_REGEX.find(responseBody)?.groupValues?.getOrNull(1)
                placa = PLACA_JSON_REGEX.find(responseBody)?.groupValues?.getOrNull(1)
                issuedAt = ISSUED_AT_JSON_REGEX.find(responseBody)?.groupValues?.getOrNull(1)
            }

            val cleanToken = deviceToken?.trim()?.takeIf { it.isNotBlank() } ?: return null
            val resolvedPrefix = tokenPrefix?.trim()?.takeIf { it.isNotBlank() }
                ?: cleanToken.take(14)
            return EnrollmentTicketResult.Enrolled(
                placa = placa?.trim()?.uppercase() ?: fallbackPlaca.trim().uppercase(),
                deviceToken = cleanToken,
                tokenPrefix = resolvedPrefix,
                issuedAt = issuedAt
            )
        }

        fun defaultClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }
}
