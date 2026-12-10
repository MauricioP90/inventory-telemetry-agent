package com.flotalamacarena.telemetry.infrastructure.storage

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.flotalamacarena.telemetry.domain.models.DeviceConfig
import com.flotalamacarena.telemetry.domain.ports.ConfigRepository

/**
 * Implementación de ConfigRepository cifrada en hardware mediante Android Keystore (AES-256).
 * Política Fail-Closed: nunca degrada a almacenamiento en texto plano si Keystore no está disponible.
 */
class SecureConfigRepository(
    private val context: Context,
    private val defaultServerUrl: String = DeviceConfig.DEFAULT_SERVER_URL,
    private val prefsName: String = ENCRYPTED_PREFS_NAME
) : ConfigRepository {

    private val prefs: SharedPreferences? by lazy {
        initPreferences()
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        return EncryptedSharedPreferences.create(
            context,
            prefsName,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun initPreferences(): SharedPreferences? {
        return try {
            createEncryptedPrefs()
        } catch (e: Exception) {
            Log.w(TAG, "Error abriendo EncryptedSharedPreferences (${e.javaClass.simpleName}). Regenerando almacén cifrado...")
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    context.deleteSharedPreferences(prefsName)
                }
                createEncryptedPrefs()
            } catch (fatal: Exception) {
                Log.e(TAG, "Almacenamiento cifrado inaccesible (Fail-Closed): ${fatal.javaClass.simpleName}")
                null
            }
        }
    }

    override fun getConfig(): DeviceConfig {
        val store = prefs ?: return DeviceConfig(serverUrl = defaultServerUrl)
        val placa = store.getString(KEY_PLACA, "") ?: ""
        val serverUrl = store.getString(KEY_SERVER_URL, defaultServerUrl) ?: defaultServerUrl
        val apiKey = store.getString(KEY_API_KEY, "") ?: ""
        val interval = store.getInt(KEY_INTERVAL, DeviceConfig.DEFAULT_INTERVAL_MINUTES)
        val isEnrolled = store.getBoolean(KEY_IS_ENROLLED, false)
        val tokenPrefix = store.getString(KEY_TOKEN_PREFIX, null)

        return DeviceConfig(
            placa = placa,
            serverUrl = serverUrl,
            apiKey = apiKey,
            syncIntervalMinutes = interval,
            isEnrolled = isEnrolled && placa.isNotBlank() && apiKey.isNotBlank(),
            tokenPrefix = tokenPrefix
        )
    }

    override fun saveConfig(config: DeviceConfig): Boolean {
        val store = prefs ?: return false
        return try {
            val editor = store.edit()
                .putString(KEY_PLACA, config.placa)
                .putString(KEY_SERVER_URL, config.serverUrl)
                .putString(KEY_API_KEY, config.apiKey)
                .putInt(KEY_INTERVAL, config.syncIntervalMinutes)
                .putBoolean(KEY_IS_ENROLLED, config.isEnrolled)
            val resolvedPrefix = config.tokenPrefix ?: config.apiKey
                .takeIf { it.startsWith(DeviceConfig.DEVICE_TOKEN_PREFIX) }
                ?.take(14)
            if (resolvedPrefix != null) {
                editor.putString(KEY_TOKEN_PREFIX, resolvedPrefix)
            } else {
                editor.remove(KEY_TOKEN_PREFIX)
            }
            editor.apply()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error al guardar configuración cifrada: ${e.javaClass.simpleName}")
            false
        }
    }

    override fun isEnrolled(): Boolean {
        val store = prefs ?: return false
        val enrolled = store.getBoolean(KEY_IS_ENROLLED, false)
        val placa = store.getString(KEY_PLACA, "") ?: ""
        val apiKey = store.getString(KEY_API_KEY, "") ?: ""
        return enrolled && placa.isNotBlank() && apiKey.isNotBlank()
    }

    override fun clearConfig(): Boolean {
        val store = prefs ?: return false
        return try {
            store.edit().clear().apply()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error al limpiar configuración cifrada: ${e.javaClass.simpleName}")
            false
        }
    }

    override fun saveLastKnownLocation(lat: Double, lng: Double, timestamp: Long) {
        val store = prefs ?: return
        store.edit()
            .putString(KEY_LAST_LAT, lat.toString())
            .putString(KEY_LAST_LNG, lng.toString())
            .putLong(KEY_LAST_TIME, timestamp)
            .apply()
    }

    override fun getLastKnownCoordinates(): Pair<Double, Double>? {
        val store = prefs ?: return null
        val latStr = store.getString(KEY_LAST_LAT, null)
        val lngStr = store.getString(KEY_LAST_LNG, null)
        if (latStr != null && lngStr != null) {
            val lat = latStr.toDoubleOrNull()
            val lng = lngStr.toDoubleOrNull()
            if (lat != null && lng != null) {
                return Pair(lat, lng)
            }
        }
        return null
    }

    companion object {
        private const val TAG = "SecureConfigRepo"
        private const val ENCRYPTED_PREFS_NAME = "macarena_telemetry_secure_prefs"

        private const val KEY_PLACA = "pref_device_placa"
        private const val KEY_SERVER_URL = "pref_server_url"
        private const val KEY_API_KEY = "pref_api_key"
        private const val KEY_INTERVAL = "pref_sync_interval"
        private const val KEY_IS_ENROLLED = "pref_is_enrolled"
        private const val KEY_TOKEN_PREFIX = "pref_token_prefix"
        private const val KEY_LAST_LAT = "pref_last_latitude"
        private const val KEY_LAST_LNG = "pref_last_longitude"
        private const val KEY_LAST_TIME = "pref_last_timestamp"
    }
}
