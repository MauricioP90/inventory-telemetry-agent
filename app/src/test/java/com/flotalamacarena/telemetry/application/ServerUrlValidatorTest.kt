package com.flotalamacarena.telemetry.application

import com.flotalamacarena.telemetry.application.validation.ServerUrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlValidatorTest {

    @Test
    fun `en produccion debe aceptar dominio HTTPS publico y normalizar barra final`() {
        val res = ServerUrlValidator.validate("https://inventario.flotalamacarena.com/", requireHttps = true)
        assertTrue(res is ServerUrlValidator.ValidationResult.Valid)
        assertEquals(
            "https://inventario.flotalamacarena.com",
            (res as ServerUrlValidator.ValidationResult.Valid).normalizedUrl
        )
    }

    @Test
    fun `en produccion debe rechazar HTTP y hosts locales o privados anti-SSRF`() {
        val blockedUrls = listOf(
            "http://inventario.flotalamacarena.com",
            "https://localhost:3000",
            "https://127.0.0.1:3000",
            "https://10.0.2.2:3000",
            "https://192.168.1.25:3000",
            "https://172.16.0.10",
            "https://servidor.local"
        )

        blockedUrls.forEach { url ->
            val res = ServerUrlValidator.validate(url, requireHttps = true)
            assertTrue("Debe rechazar en release: $url", res is ServerUrlValidator.ValidationResult.Invalid)
        }
    }

    @Test
    fun `en debug debe permitir localhost e IP LAN HTTP para pruebas controladas`() {
        val resLocal = ServerUrlValidator.validate("http://localhost:3000/", requireHttps = false)
        assertTrue(resLocal is ServerUrlValidator.ValidationResult.Valid)

        val resLan = ServerUrlValidator.validate("http://192.168.1.50:3000", requireHttps = false)
        assertTrue(resLan is ServerUrlValidator.ValidationResult.Valid)
    }
}
