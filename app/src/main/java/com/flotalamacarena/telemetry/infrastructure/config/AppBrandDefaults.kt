package com.flotalamacarena.telemetry.infrastructure.config

import com.flotalamacarena.telemetry.BuildConfig

/**
 * Resuelve la configuración predeterminada según el flavor de marca y el buildType activo.
 */
object AppBrandDefaults {
    val defaultServerUrl: String
        get() = if (BuildConfig.REQUIRE_HTTPS) {
            BuildConfig.PROD_SERVER_URL
        } else {
            "http://localhost:3000"
        }
}
