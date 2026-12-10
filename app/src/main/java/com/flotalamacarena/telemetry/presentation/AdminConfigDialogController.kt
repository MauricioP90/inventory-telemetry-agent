package com.flotalamacarena.telemetry.presentation

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleCoroutineScope
import com.flotalamacarena.telemetry.BuildConfig
import com.flotalamacarena.telemetry.R
import com.flotalamacarena.telemetry.application.usecases.EnrollWithTicketUseCase
import com.flotalamacarena.telemetry.application.usecases.GetDeviceConfigUseCase
import com.flotalamacarena.telemetry.application.usecases.SaveDeviceConfigUseCase
import com.flotalamacarena.telemetry.application.usecases.SendHeartbeatUseCase
import com.flotalamacarena.telemetry.application.usecases.UnenrollDeviceUseCase
import com.flotalamacarena.telemetry.databinding.DialogAdminConfigBinding
import com.flotalamacarena.telemetry.domain.models.DeviceConfig
import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.domain.ports.ConfigRepository
import com.flotalamacarena.telemetry.infrastructure.config.AppBrandDefaults
import com.flotalamacarena.telemetry.infrastructure.work.TelemetryWorkScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Controlador de presentación para el modal técnico "Gestión de Dispositivo".
 * Mantiene MainActivity enfocada únicamente en la pantalla de acceso corporativo.
 */
class AdminConfigDialogController(
    private val context: Context,
    private val lifecycleScope: LifecycleCoroutineScope,
    private val configRepo: ConfigRepository,
    private val getConfigUseCase: GetDeviceConfigUseCase,
    private val saveConfigUseCase: SaveDeviceConfigUseCase,
    private val enrollWithTicketUseCase: EnrollWithTicketUseCase,
    private val sendHeartbeatUseCase: SendHeartbeatUseCase,
    private val unenrollDeviceUseCase: UnenrollDeviceUseCase,
    private val workScheduler: TelemetryWorkScheduler,
    private val permissionFlow: PermissionFlowCoordinator,
    private val onShowSnackbar: (String, Boolean) -> Unit
) {

    fun show(isReadOnlyOffline: Boolean = false) {
        val currentConfig = getConfigUseCase.execute()
        val dialogBinding = DialogAdminConfigBinding.inflate(LayoutInflater.from(context))

        dialogBinding.etPlaca.setText(currentConfig.placa)
        dialogBinding.etServerUrl.setText(
            currentConfig.serverUrl.ifBlank { AppBrandDefaults.defaultServerUrl }
        )
        dialogBinding.etInterval.setText(currentConfig.syncIntervalMinutes.toString())

        var isAdvancedExpanded = false
        var isRenewExpanded = false

        fun showInlineFeedback(message: String, isError: Boolean = false) {
            dialogBinding.tvAdminFeedback.visibility = View.VISIBLE
            dialogBinding.tvAdminFeedback.text = message
            val colorRes = if (isError) R.color.status_error else R.color.admin_text_secondary
            dialogBinding.tvAdminFeedback.setTextColor(ContextCompat.getColor(context, colorRes))
        }

        fun updateServerUrlToggleUi() {
            if (isReadOnlyOffline && configRepo.isEnrolled()) {
                dialogBinding.btnToggleAdvanced.visibility = View.GONE
                dialogBinding.tilServerUrl.visibility = View.GONE
                return
            }
            dialogBinding.btnToggleAdvanced.visibility = View.VISIBLE
            dialogBinding.tilServerUrl.visibility = if (isAdvancedExpanded) View.VISIBLE else View.GONE
            dialogBinding.btnToggleAdvanced.text = if (isAdvancedExpanded) {
                "▾ Opciones avanzadas (URL del servidor)"
            } else {
                "▸ Opciones avanzadas (URL del servidor)"
            }
        }

        fun updateAdminDialogState() {
            val latest = getConfigUseCase.execute()
            val enrolled = configRepo.isEnrolled()

            if (enrolled) {
                dialogBinding.cardUnenrolledBanner.visibility = View.GONE
                dialogBinding.cardReadOnlyOfflineBanner.visibility = if (isReadOnlyOffline) View.VISIBLE else View.GONE
                dialogBinding.cardDiagnosticEnrolled.visibility = View.VISIBLE
                dialogBinding.tvDiagStatus.text = "● ENROLADO (Activo)"
                dialogBinding.tvDiagStatus.setTextColor(ContextCompat.getColor(context, R.color.status_ok))
                dialogBinding.tvDiagPlaca.text = latest.placa.ifBlank { "SIN PLACA" }
                dialogBinding.tvDiagAuthMode.text = when {
                    latest.usesIndividualToken -> "Credencial: Token activo"
                    latest.apiKey.isNotBlank() -> "Credencial: Clave configurada"
                    else -> "Credencial: Sin configurar"
                }

                val coords = configRepo.getLastKnownCoordinates()
                dialogBinding.tvDiagCoords.text = if (coords != null) {
                    String.format(Locale.US, "Coordenadas: %.5f, %.5f", coords.first, coords.second)
                } else {
                    "Coordenadas: Aún sin registrar"
                }

                if (isReadOnlyOffline) {
                    dialogBinding.tilInterval.isEnabled = false
                    dialogBinding.etInterval.isEnabled = false
                    dialogBinding.layoutEnrollmentSection.visibility = View.GONE
                    dialogBinding.btnRedeemTicket.visibility = View.GONE
                    dialogBinding.btnSaveConfig.visibility = View.GONE
                    dialogBinding.btnToggleRenewTicket.visibility = View.GONE
                    dialogBinding.dividerEnrolledFooter.visibility = View.GONE
                    dialogBinding.btnUnenroll.visibility = View.GONE
                } else {
                    dialogBinding.tilInterval.isEnabled = true
                    dialogBinding.etInterval.isEnabled = true
                    dialogBinding.layoutEnrollmentSection.visibility = if (isRenewExpanded) View.VISIBLE else View.GONE
                    dialogBinding.btnRedeemTicket.visibility = if (isRenewExpanded) View.VISIBLE else View.GONE
                    dialogBinding.btnRedeemTicket.text = "Canjear Nuevo Ticket"
                    dialogBinding.btnSaveConfig.visibility = if (isRenewExpanded) View.GONE else View.VISIBLE
                    dialogBinding.btnToggleRenewTicket.visibility = View.VISIBLE
                    dialogBinding.btnToggleRenewTicket.text = if (isRenewExpanded) {
                        "Cancelar renovación de ticket"
                    } else {
                        "Renovar vínculo con nuevo Ticket"
                    }
                    dialogBinding.dividerEnrolledFooter.visibility = View.VISIBLE
                    dialogBinding.btnUnenroll.visibility = View.VISIBLE
                }
            } else {
                dialogBinding.cardUnenrolledBanner.visibility = View.VISIBLE
                dialogBinding.cardReadOnlyOfflineBanner.visibility = View.GONE
                dialogBinding.cardDiagnosticEnrolled.visibility = View.GONE
                dialogBinding.tilInterval.isEnabled = true
                dialogBinding.etInterval.isEnabled = true
                dialogBinding.layoutEnrollmentSection.visibility = View.VISIBLE
                dialogBinding.btnRedeemTicket.visibility = View.VISIBLE
                dialogBinding.btnRedeemTicket.text = "Vincular Dispositivo"
                dialogBinding.btnSaveConfig.visibility = View.GONE
                dialogBinding.btnToggleRenewTicket.visibility = View.GONE
                dialogBinding.dividerEnrolledFooter.visibility = View.GONE
                dialogBinding.btnUnenroll.visibility = View.GONE
            }
            updateServerUrlToggleUi()
        }

        fun applyTicketPayload(rawInput: String, successFeedback: String) {
            val parsed = EnrollWithTicketUseCase.parseTicketOrQr(rawInput)
            val cleanCode = parsed.enrollmentCode.trim()
            if (cleanCode.isBlank()) {
                dialogBinding.etEnrollmentCode.error = "No se encontró un código ENR válido."
                showInlineFeedback("El contenido no contiene un código ENR válido.", isError = true)
                return
            }

            dialogBinding.etEnrollmentCode.setText(cleanCode)
            dialogBinding.etEnrollmentCode.error = null
            parsed.placa?.takeIf { it.isNotBlank() }?.let { qrPlaca ->
                dialogBinding.etPlaca.setText(qrPlaca.trim().uppercase(Locale.ROOT))
                dialogBinding.etPlaca.error = null
            }
            parsed.serverUrl?.takeIf { it.isNotBlank() }?.let { qrUrl ->
                dialogBinding.etServerUrl.setText(qrUrl.trim())
                dialogBinding.etServerUrl.error = null
            }
            showInlineFeedback(successFeedback)
        }

        updateAdminDialogState()

        val dialog = AlertDialog.Builder(context)
            .setView(dialogBinding.root)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.setOnDismissListener {
            permissionFlow.clearPendingQrCallback()
        }

        dialogBinding.btnCloseAdminDialog.setOnClickListener {
            dialog.dismiss()
        }

        dialogBinding.btnToggleAdvanced.setOnClickListener {
            isAdvancedExpanded = !isAdvancedExpanded
            updateServerUrlToggleUi()
        }

        dialogBinding.btnToggleRenewTicket.setOnClickListener {
            isRenewExpanded = !isRenewExpanded
            dialogBinding.tvAdminFeedback.visibility = View.GONE
            updateAdminDialogState()
        }

        dialogBinding.btnScanQr.setOnClickListener {
            permissionFlow.requestQrScan { scanned ->
                applyTicketPayload(
                    rawInput = scanned,
                    successFeedback = "QR leído correctamente. Pulse '${dialogBinding.btnRedeemTicket.text}' para continuar."
                )
            }
        }

        dialogBinding.btnPasteTicket.setOnClickListener {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val pasted = clipboard?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
                ?.trim()
                .orEmpty()

            if (pasted.isBlank()) {
                showInlineFeedback("El portapapeles está vacío.", isError = true)
                return@setOnClickListener
            }

            applyTicketPayload(pasted, "Código pegado desde el portapapeles.")
        }

        dialogBinding.btnDiagSync.setOnClickListener {
            dialogBinding.tvDiagLastHeartbeat.text = "Enviando latido..."
            lifecycleScope.launch(Dispatchers.IO) {
                val result = sendHeartbeatUseCase.execute()
                withContext(Dispatchers.Main) {
                    when (result) {
                        is HeartbeatResult.Success -> {
                            val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
                            dialogBinding.tvDiagLastHeartbeat.text = "Último latido: ${sdf.format(Date())} (Exitoso)"
                            updateAdminDialogState()
                            onShowSnackbar("✅ Latido recibido por el servidor exitosamente.", false)
                        }
                        is HeartbeatResult.Skipped -> {
                            dialogBinding.tvDiagLastHeartbeat.text = "Omitido: ${result.reason}"
                            onShowSnackbar("ℹ️ ${result.reason}", false)
                        }
                        is HeartbeatResult.Error -> {
                            dialogBinding.tvDiagLastHeartbeat.text = "Error: ${result.reason}"
                            if (result.statusCode == 401) {
                                updateAdminDialogState()
                            }
                            onShowSnackbar("⚠️ ${result.reason}", true)
                        }
                    }
                }
            }
        }

        dialogBinding.btnRedeemTicket.setOnClickListener {
            val rawTicket = dialogBinding.etEnrollmentCode.text.toString().trim()
            val placaInput = dialogBinding.etPlaca.text.toString().trim()
            val serverUrlInput = dialogBinding.etServerUrl.text.toString().trim()
            val interval = dialogBinding.etInterval.text.toString().toIntOrNull()
                ?: DeviceConfig.DEFAULT_INTERVAL_MINUTES
            val fingerprint = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})".trim()

            dialogBinding.etEnrollmentCode.error = null
            dialogBinding.etPlaca.error = null
            dialogBinding.etServerUrl.error = null
            dialogBinding.btnRedeemTicket.isEnabled = false
            showInlineFeedback("Validando ticket con el servidor...")

            lifecycleScope.launch(Dispatchers.IO) {
                val result = enrollWithTicketUseCase.execute(
                    rawTicketOrQr = rawTicket,
                    placaInput = placaInput,
                    serverUrlInput = serverUrlInput,
                    intervalMinutes = interval,
                    deviceFingerprint = fingerprint,
                    requireHttps = BuildConfig.REQUIRE_HTTPS
                )
                withContext(Dispatchers.Main) {
                    dialogBinding.btnRedeemTicket.isEnabled = true
                    when (result) {
                        is EnrollWithTicketUseCase.Result.Success -> {
                            dialogBinding.etPlaca.setText(result.config.placa)
                            dialogBinding.etServerUrl.setText(result.config.serverUrl)
                            dialogBinding.etEnrollmentCode.setText("")
                            isRenewExpanded = false
                            workScheduler.schedulePeriodicTelemetry(result.config.syncIntervalMinutes)
                            updateAdminDialogState()
                            onShowSnackbar("✅ Dispositivo vinculado exitosamente.", false)
                            dialog.dismiss()
                            permissionFlow.startLocationAndBatteryPermissionFlow()
                        }
                        is EnrollWithTicketUseCase.Result.ValidationError -> {
                            when (result.field) {
                                "enrollmentCode" -> dialogBinding.etEnrollmentCode.error = result.message
                                "placa" -> dialogBinding.etPlaca.error = result.message
                                "serverUrl" -> {
                                    isAdvancedExpanded = true
                                    updateServerUrlToggleUi()
                                    dialogBinding.etServerUrl.error = result.message
                                }
                            }
                            showInlineFeedback(result.message, isError = true)
                        }
                        is EnrollWithTicketUseCase.Result.ServerRejected -> {
                            showInlineFeedback(result.message, isError = true)
                            onShowSnackbar("⛔ ${result.message}", true)
                        }
                        is EnrollWithTicketUseCase.Result.RateLimited -> {
                            val msg = "Bloqueo temporal del servidor. Espere ${result.retryAfterSeconds}s."
                            showInlineFeedback(msg, isError = true)
                            onShowSnackbar("🛑 $msg", true)
                        }
                        is EnrollWithTicketUseCase.Result.NetworkError -> {
                            val msg = "Sin conexión: ${result.reason}"
                            showInlineFeedback(msg, isError = true)
                            onShowSnackbar("⚠️ ${result.reason}", true)
                        }
                        is EnrollWithTicketUseCase.Result.StorageError -> {
                            showInlineFeedback(result.message, isError = true)
                            onShowSnackbar(result.message, true)
                        }
                    }
                }
            }
        }

        dialogBinding.btnSaveConfig.setOnClickListener {
            val latest = getConfigUseCase.execute()
            val serverUrl = dialogBinding.etServerUrl.text.toString().trim()
            val interval = dialogBinding.etInterval.text.toString().toIntOrNull()
                ?: DeviceConfig.DEFAULT_INTERVAL_MINUTES

            dialogBinding.etServerUrl.error = null
            when (val result = saveConfigUseCase.execute(
                placa = latest.placa,
                serverUrl = serverUrl,
                apiKey = latest.apiKey,
                intervalMinutes = interval,
                requireHttps = BuildConfig.REQUIRE_HTTPS,
                tokenPrefix = latest.tokenPrefix
            )) {
                is SaveDeviceConfigUseCase.Result.Success -> {
                    workScheduler.schedulePeriodicTelemetry(interval)
                    onShowSnackbar("✅ Configuración actualizada exitosamente.", false)
                    dialog.dismiss()
                    permissionFlow.startLocationAndBatteryPermissionFlow()
                }
                is SaveDeviceConfigUseCase.Result.ValidationError -> {
                    if (result.field == "serverUrl") {
                        isAdvancedExpanded = true
                        updateServerUrlToggleUi()
                        dialogBinding.etServerUrl.error = result.message
                    }
                    showInlineFeedback(result.message, isError = true)
                }
                is SaveDeviceConfigUseCase.Result.StorageError -> {
                    showInlineFeedback(result.message, isError = true)
                    onShowSnackbar("Error al guardar la configuración cifrada: ${result.message}", true)
                }
            }
        }

        dialogBinding.btnUnenroll.setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle("Confirmar Desvinculación")
                .setMessage("Se notificará la desvinculación al servidor central y se eliminarán las credenciales de este dispositivo.")
                .setPositiveButton("Sí, Desvincular") { _, _ ->
                    dialogBinding.btnUnenroll.isEnabled = false
                    showInlineFeedback("Emitiendo notificación y desvinculando...")

                    lifecycleScope.launch(Dispatchers.IO) {
                        val unenrollResult = unenrollDeviceUseCase.execute(forceLocalOnly = false)
                        withContext(Dispatchers.Main) {
                            dialogBinding.btnUnenroll.isEnabled = true
                            when (unenrollResult) {
                                is UnenrollDeviceUseCase.Result.SyncedSuccess -> {
                                    workScheduler.cancelAllTelemetry()
                                    onShowSnackbar("✅ Dispositivo desvinculado y notificado al servidor.", false)
                                    dialog.dismiss()
                                }
                                is UnenrollDeviceUseCase.Result.PartialBackendMissing -> {
                                    workScheduler.cancelAllTelemetry()
                                    val msg = if (unenrollResult.auditHeartbeatSent) {
                                        "ℹ️ Latido de desvinculación enviado. Equipo desvinculado localmente."
                                    } else {
                                        "ℹ️ Equipo desvinculado localmente."
                                    }
                                    onShowSnackbar(msg, false)
                                    dialog.dismiss()
                                }
                                is UnenrollDeviceUseCase.Result.LocalOnlyCleared -> {
                                    workScheduler.cancelAllTelemetry()
                                    onShowSnackbar("Dispositivo desvinculado localmente.", false)
                                    dialog.dismiss()
                                }
                                is UnenrollDeviceUseCase.Result.NetworkBlocked -> {
                                    showInlineFeedback(
                                        "Sin conexión para notificar al servidor: ${unenrollResult.reason}",
                                        isError = true
                                    )
                                    AlertDialog.Builder(context)
                                        .setTitle("Sin conexión con el servidor")
                                        .setMessage("No se pudo confirmar la revocación en el servidor (${unenrollResult.reason}). ¿Desea desvincular únicamente en este dispositivo?")
                                        .setPositiveButton("Desvincular solo aquí") { _, _ ->
                                            lifecycleScope.launch(Dispatchers.IO) {
                                                unenrollDeviceUseCase.execute(forceLocalOnly = true)
                                                withContext(Dispatchers.Main) {
                                                    workScheduler.cancelAllTelemetry()
                                                    onShowSnackbar("Dispositivo desvinculado localmente.", false)
                                                    dialog.dismiss()
                                                }
                                            }
                                        }
                                        .setNegativeButton("Cancelar", null)
                                        .show()
                                }
                            }
                        }
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        dialog.show()
    }
}
