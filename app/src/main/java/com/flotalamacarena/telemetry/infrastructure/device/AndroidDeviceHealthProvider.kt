package com.flotalamacarena.telemetry.infrastructure.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.util.Log
import com.flotalamacarena.telemetry.domain.models.DeviceHealthSnapshot
import com.flotalamacarena.telemetry.domain.ports.DeviceHealthProvider

/**
 * Obtiene nivel de batería, estado de carga y tipo de red activa de forma segura
 * sin requerir permisos adicionales fuera de ACCESS_NETWORK_STATE.
 */
class AndroidDeviceHealthProvider(
    private val context: Context
) : DeviceHealthProvider {

    override fun captureHealthSnapshot(): DeviceHealthSnapshot {
        return DeviceHealthSnapshot(
            batteryLevel = readBatteryLevel(),
            isCharging = readChargingState(),
            networkType = readNetworkType()
        )
    }

    private fun readBatteryLevel(): Int? {
        return try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return null
            val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            level.takeIf { it in 0..100 }
        } catch (e: Exception) {
            Log.w(TAG, "No fue posible leer nivel de batería: ${e.message}")
            null
        }
    }

    private fun readChargingState(): Boolean? {
        return try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return null
            bm.isCharging
        } catch (e: Exception) {
            Log.w(TAG, "No fue posible leer estado de carga: ${e.message}")
            null
        }
    }

    private fun readNetworkType(): String? {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
            val activeNetwork = cm.activeNetwork ?: return null
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return null
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELULAR"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "OTRA"
            }
        } catch (e: Exception) {
            Log.w(TAG, "No fue posible resolver tipo de red: ${e.message}")
            null
        }
    }

    companion object {
        private const val TAG = "DeviceHealthProvider"
    }
}
