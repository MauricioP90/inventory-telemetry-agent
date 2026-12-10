package com.flotalamacarena.telemetry.application.validation

import java.net.URI
import java.util.Locale

/**
 * Validador centralizado de URLs del backend receptor.
 * En builds release (requireHttps = true) exige HTTPS y rechaza hosts locales o privados (anti-SSRF).
 * Capa Application: Kotlin/JVM puro sin dependencias de android.*.
 */
object ServerUrlValidator {

    sealed class ValidationResult {
        data class Valid(val normalizedUrl: String) : ValidationResult()
        data class Invalid(val message: String) : ValidationResult()
    }

    private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    fun validate(rawUrl: String, requireHttps: Boolean): ValidationResult {
        val cleanUrl = rawUrl.trim().removeSuffix("/")
        if (cleanUrl.isBlank()) {
            return ValidationResult.Invalid("La URL del servidor es obligatoria.")
        }

        if (requireHttps) {
            if (!cleanUrl.startsWith("https://", ignoreCase = true)) {
                return ValidationResult.Invalid("En producción la URL del servidor debe comenzar con https://")
            }
        } else if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            return ValidationResult.Invalid("La URL del servidor debe comenzar con http:// o https://")
        }

        val uri = try {
            URI(cleanUrl)
        } catch (_: Exception) {
            return ValidationResult.Invalid("La URL del servidor tiene un formato inválido.")
        }

        val host = uri.host?.trim()?.lowercase(Locale.ROOT)
        if (host.isNullOrBlank()) {
            return ValidationResult.Invalid("La URL del servidor debe incluir un dominio o host válido.")
        }

        if (requireHttps && isPrivateOrLocalHost(host)) {
            return ValidationResult.Invalid(
                "En producción no se permiten hosts locales ni direcciones IP privadas."
            )
        }

        return ValidationResult.Valid(cleanUrl)
    }

    internal fun isPrivateOrLocalHost(host: String): Boolean {
        val cleanHost = host.removePrefix("[").removeSuffix("]")
        if (cleanHost == "localhost" ||
            cleanHost == "::1" ||
            cleanHost == "0.0.0.0" ||
            cleanHost.endsWith(".local") ||
            cleanHost.endsWith(".localhost") ||
            cleanHost.endsWith(".internal")
        ) {
            return true
        }

        val ipv4Match = IPV4_REGEX.matchEntire(cleanHost) ?: return false
        val octets = ipv4Match.groupValues.drop(1).map { it.toIntOrNull() ?: return true }
        val (a, b) = octets[0] to octets[1]
        return when {
            a == 10 -> true
            a == 127 -> true
            a == 169 && b == 254 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            else -> false
        }
    }
}
