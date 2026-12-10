package com.flotalamacarena.telemetry.presentation

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.flotalamacarena.telemetry.BuildConfig
import com.flotalamacarena.telemetry.R
import com.flotalamacarena.telemetry.application.usecases.EnrollWithTicketUseCase
import com.flotalamacarena.telemetry.application.usecases.GetDeviceConfigUseCase
import com.flotalamacarena.telemetry.application.usecases.SaveDeviceConfigUseCase
import com.flotalamacarena.telemetry.application.usecases.SendHeartbeatUseCase
import com.flotalamacarena.telemetry.application.usecases.UnenrollDeviceUseCase
import com.flotalamacarena.telemetry.application.usecases.ValidateAdminPinUseCase
import com.flotalamacarena.telemetry.databinding.ActivityMainBinding
import com.flotalamacarena.telemetry.databinding.DialogAdminConfigBinding
import com.flotalamacarena.telemetry.databinding.DialogForgotPasswordBinding
import com.flotalamacarena.telemetry.domain.models.DeviceConfig
import com.flotalamacarena.telemetry.domain.models.HeartbeatResult
import com.flotalamacarena.telemetry.infrastructure.config.AppBrandDefaults
import com.flotalamacarena.telemetry.infrastructure.device.AndroidDeviceHealthProvider
import com.flotalamacarena.telemetry.infrastructure.location.HybridLocationProvider
import com.flotalamacarena.telemetry.infrastructure.network.DeviceIpResolver
import com.flotalamacarena.telemetry.infrastructure.network.HttpTelemetryGateway
import com.flotalamacarena.telemetry.infrastructure.storage.SecureConfigRepository
import com.flotalamacarena.telemetry.infrastructure.work.TelemetryWorkScheduler
import com.google.android.material.snackbar.Snackbar
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pantalla principal del Agente Móvil, camuflada como la aplicación corporativa "Servicios FLM".
 * Oculta completamente los componentes de telemetría y geocercas a operarios no autorizados,
 * requiriendo autenticación administrativa de TI para desbloquear la gestión del dispositivo.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    // Inyección de dependencias limpia de infraestructura y casos de uso
    private val configRepo by lazy {
        SecureConfigRepository(
            context = this,
            defaultServerUrl = AppBrandDefaults.defaultServerUrl,
            prefsName = BuildConfig.PREFS_NAME,
            fallbackPrefsName = BuildConfig.FALLBACK_PREFS_NAME
        )
    }
    private val locationProvider by lazy { HybridLocationProvider(this) }
    private val telemetryGateway by lazy { HttpTelemetryGateway() }
    private val ipResolver by lazy { DeviceIpResolver() }
    private val deviceHealthProvider by lazy { AndroidDeviceHealthProvider(this) }
    private val workScheduler by lazy {
        TelemetryWorkScheduler(
            context = this,
            periodicWorkName = BuildConfig.WORK_NAME_PERIODIC,
            onetimeWorkName = BuildConfig.WORK_NAME_ONETIME
        )
    }

    private val getConfigUseCase by lazy { GetDeviceConfigUseCase(configRepo) }
    private val saveConfigUseCase by lazy { SaveDeviceConfigUseCase(configRepo) }
    private val enrollWithTicketUseCase by lazy { EnrollWithTicketUseCase(configRepo, telemetryGateway) }
    private val validatePinUseCase by lazy {
        ValidateAdminPinUseCase(
            configRepository = configRepo,
            telemetryGateway = telemetryGateway,
            defaultServerUrl = AppBrandDefaults.defaultServerUrl,
            defaultApiKey = BuildConfig.DEFAULT_API_KEY,
            defaultFallbackDeviceId = BuildConfig.DEFAULT_DEVICE_LABEL,
            salt = BuildConfig.ADMIN_SALT,
            expectedHash = BuildConfig.ADMIN_HASH
        )
    }
    private val sendHeartbeatUseCase by lazy {
        SendHeartbeatUseCase(configRepo, locationProvider, telemetryGateway, ipResolver, deviceHealthProvider)
    }
    private val unenrollDeviceUseCase by lazy {
        UnenrollDeviceUseCase(configRepo, sendHeartbeatUseCase, telemetryGateway)
    }

    // Launcher para permisos de ubicación en primer plano
    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fineGranted || coarseGranted) {
            checkBackgroundLocationPermission()
        }
    }

    // Launcher para permiso de fondo (ACCESS_BACKGROUND_LOCATION)
    private val backgroundLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            checkNotificationPermission()
        }
    }

    // Launcher para notificaciones (Android 13+)
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        checkBatteryOptimizationExemption()
    }

    private var onQrScannedCallback: ((String) -> Unit)? = null

    private val qrScanLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents?.trim()
        if (!contents.isNullOrBlank()) {
            onQrScannedCallback?.invoke(contents)
        }
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchQrScanner()
        } else {
            showSnackbar("Se requiere permiso de cámara para leer el código QR.", isError = true)
        }
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setCaptureActivity(QrScannerActivity::class.java)
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Apunte al código QR generado en el portal web")
            setBeepEnabled(true)
            setOrientationLocked(true)
        }
        qrScanLauncher.launch(options)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupListeners()
    }

    private var isPasswordVisible = false
    private var isLoggingIn = false

    private fun setupListeners() {
        // Botón Ingresar del formulario de login corporativo (Acceso 1)
        binding.btnLogin.setOnClickListener {
            handleLoginAttempt()
        }

        binding.etPassword.setOnEditorActionListener { _, actionId, event ->
            val isEnterKey = event?.keyCode == KeyEvent.KEYCODE_ENTER ||
                event?.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (isEnterKey && event?.action == KeyEvent.ACTION_UP) {
                return@setOnEditorActionListener true
            }
            val isSubmitAction = actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_GO ||
                (isEnterKey && event?.action == KeyEvent.ACTION_DOWN)
            if (isSubmitAction) {
                handleLoginAttempt()
                true
            } else {
                false
            }
        }

        // Toggle sutil para mostrar u ocultar contraseña
        binding.btnTogglePassword.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            val currentTypeface = binding.etPassword.typeface
            binding.etPassword.inputType = if (isPasswordVisible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            binding.etPassword.typeface = currentTypeface
            binding.etPassword.setSelection(binding.etPassword.text?.length ?: 0)
            binding.btnTogglePassword.setImageResource(
                if (isPasswordVisible) R.drawable.ic_visibility else R.drawable.ic_visibility_off
            )
        }

        // Enlace "¿Olvidó su contraseña?" abre diálogo creíble de recuperación
        binding.tvForgotPassword.setOnClickListener {
            showForgotPasswordDialog()
        }
    }

    private fun handleLoginAttempt() {
        if (isLoggingIn) return
        hideKeyboard()
        val username = binding.etUsername.text.toString().trim()
        val password = binding.etPassword.text.toString().trim()

        if (username.isBlank()) {
            binding.etUsername.error = "Ingrese su usuario institucional"
            return
        }

        if (password.isBlank()) {
            binding.etPassword.error = "Ingrese su contraseña"
            return
        }

        setLoading(true)

        lifecycleScope.launch {
            // Simulación sutil y realista de latencia de autenticación corporativa
            kotlinx.coroutines.delay(450)
            setLoading(false)

            when (val auth = validatePinUseCase.execute(password)) {
                is ValidateAdminPinUseCase.AuthResult.Success -> {
                    binding.etPassword.setText("")
                    binding.etUsername.setText("")
                    showAdminConfigDialog()
                }
                is ValidateAdminPinUseCase.AuthResult.LockedOut -> {
                    binding.etPassword.setText("")
                    val message = if (auth.isRemoteRateLimit) {
                        val minutes = ((auth.remainingSeconds + 59L) / 60L).coerceAtLeast(1L)
                        getString(R.string.login_error_remote_rate_limited, minutes, auth.remainingSeconds)
                    } else {
                        getString(R.string.login_error_locked_out, auth.remainingSeconds)
                    }
                    showSnackbar(message, isError = true)
                }
                is ValidateAdminPinUseCase.AuthResult.InvalidCredentials -> {
                    binding.etPassword.setText("")
                    showSnackbar(
                        getString(R.string.login_error_invalid_credentials),
                        isError = true
                    )
                }
            }
        }
    }

    private fun showForgotPasswordDialog() {
        val dialogBinding = DialogForgotPasswordBinding.inflate(LayoutInflater.from(this))
        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        dialogBinding.btnCancelRecovery.setOnClickListener {
            dialog.dismiss()
        }

        dialogBinding.btnSubmitRecovery.setOnClickListener {
            val userOrEmail = dialogBinding.etRecoveryUserOrEmail.text.toString().trim()
            if (userOrEmail.isBlank()) {
                dialogBinding.etRecoveryUserOrEmail.error = getString(R.string.error_empty_recovery_user)
                return@setOnClickListener
            }

            dialog.dismiss()
            hideKeyboard()
            showSnackbar(getString(R.string.recovery_request_sent), isError = false)
        }

        dialog.show()
    }

    private fun showAdminConfigDialog() {
        val currentConfig = getConfigUseCase.execute()
        val dialogBinding = DialogAdminConfigBinding.inflate(LayoutInflater.from(this))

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
            dialogBinding.tvAdminFeedback.setTextColor(ContextCompat.getColor(this, colorRes))
        }

        fun updateServerUrlToggleUi() {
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
                dialogBinding.cardDiagnosticEnrolled.visibility = View.VISIBLE
                dialogBinding.tvDiagStatus.text = "● ENROLADO (Activo)"
                dialogBinding.tvDiagStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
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
            } else {
                dialogBinding.cardUnenrolledBanner.visibility = View.VISIBLE
                dialogBinding.cardDiagnosticEnrolled.visibility = View.GONE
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

        updateAdminDialogState()

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.setOnDismissListener {
            onQrScannedCallback = null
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

        onQrScannedCallback = { scanned ->
            applyTicketPayload(
                rawInput = scanned,
                successFeedback = "QR leído correctamente. Pulse '${dialogBinding.btnRedeemTicket.text}' para continuar."
            )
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
            val hasCamera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            if (hasCamera) {
                launchQrScanner()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        dialogBinding.btnPasteTicket.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val pasted = clipboard?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(this)
                ?.toString()
                ?.trim()
                .orEmpty()

            if (pasted.isBlank()) {
                showInlineFeedback("El portapapeles está vacío.", isError = true)
                return@setOnClickListener
            }

            applyTicketPayload(pasted, "Código pegado desde el portapapeles.")
        }

        // Botón de Sincronización Manual dentro de la tarjeta de diagnóstico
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
                            showSnackbar("✅ Latido recibido por el servidor exitosamente.")
                        }
                        is HeartbeatResult.Skipped -> {
                            dialogBinding.tvDiagLastHeartbeat.text = "Omitido: ${result.reason}"
                            showSnackbar("ℹ️ ${result.reason}")
                        }
                        is HeartbeatResult.Error -> {
                            dialogBinding.tvDiagLastHeartbeat.text = "Error: ${result.reason}"
                            if (result.statusCode == 401) {
                                updateAdminDialogState()
                            }
                            showSnackbar("⚠️ ${result.reason}", isError = true)
                        }
                    }
                }
            }
        }

        // Botón Principal de Ticket: Vincular Dispositivo / Canjear Nuevo Ticket (ADR-010)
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
                            showSnackbar("✅ Dispositivo vinculado exitosamente.")
                            dialog.dismiss()
                            checkAllPermissions()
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
                            showSnackbar("⛔ ${result.message}", isError = true)
                        }
                        is EnrollWithTicketUseCase.Result.RateLimited -> {
                            val msg = "Bloqueo temporal del servidor. Espere ${result.retryAfterSeconds}s."
                            showInlineFeedback(msg, isError = true)
                            showSnackbar("🛑 $msg", isError = true)
                        }
                        is EnrollWithTicketUseCase.Result.NetworkError -> {
                            val msg = "Sin conexión: ${result.reason}"
                            showInlineFeedback(msg, isError = true)
                            showSnackbar("⚠️ ${result.reason}", isError = true)
                        }
                        is EnrollWithTicketUseCase.Result.StorageError -> {
                            showInlineFeedback(result.message, isError = true)
                            showSnackbar(result.message, isError = true)
                        }
                    }
                }
            }
        }

        // Guardar cambios de intervalo o URL manteniendo intacta la credencial activa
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
                    showSnackbar("✅ Configuración actualizada exitosamente.")
                    dialog.dismiss()
                    checkAllPermissions()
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
                    showSnackbar("Error al guardar la configuración cifrada: ${result.message}", isError = true)
                }
            }
        }

        // Desvincular dispositivo emitiendo latido de auditoría y sincronizando con el servidor
        dialogBinding.btnUnenroll.setOnClickListener {
            AlertDialog.Builder(this)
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
                                    showSnackbar("✅ Dispositivo desvinculado y notificado al servidor.")
                                    dialog.dismiss()
                                }
                                is UnenrollDeviceUseCase.Result.PartialBackendMissing -> {
                                    workScheduler.cancelAllTelemetry()
                                    val msg = if (unenrollResult.auditHeartbeatSent) {
                                        "ℹ️ Latido de desvinculación enviado. Equipo desvinculado localmente."
                                    } else {
                                        "ℹ️ Equipo desvinculado localmente."
                                    }
                                    showSnackbar(msg)
                                    dialog.dismiss()
                                }
                                is UnenrollDeviceUseCase.Result.LocalOnlyCleared -> {
                                    workScheduler.cancelAllTelemetry()
                                    showSnackbar("Dispositivo desvinculado localmente.")
                                    dialog.dismiss()
                                }
                                is UnenrollDeviceUseCase.Result.NetworkBlocked -> {
                                    showInlineFeedback(
                                        "Sin conexión para notificar al servidor: ${unenrollResult.reason}",
                                        isError = true
                                    )
                                    AlertDialog.Builder(this@MainActivity)
                                        .setTitle("Sin conexión con el servidor")
                                        .setMessage("No se pudo confirmar la revocación en el servidor (${unenrollResult.reason}). ¿Desea desvincular únicamente en este dispositivo?")
                                        .setPositiveButton("Desvincular solo aquí") { _, _ ->
                                            lifecycleScope.launch(Dispatchers.IO) {
                                                unenrollDeviceUseCase.execute(forceLocalOnly = true)
                                                withContext(Dispatchers.Main) {
                                                    workScheduler.cancelAllTelemetry()
                                                    showSnackbar("Dispositivo desvinculado localmente.")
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

    private fun setLoading(loading: Boolean) {
        isLoggingIn = loading
        binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnLogin.isClickable = !loading
        binding.btnLogin.alpha = if (loading) 0.7f else 1.0f
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.root.windowToken, 0)
    }

    private fun showSnackbar(message: String, isError: Boolean = false) {
        val snackbar = Snackbar.make(binding.rootLayout, message, Snackbar.LENGTH_LONG)
        if (isError) {
            snackbar.view.setBackgroundColor(ContextCompat.getColor(this, R.color.status_error))
        } else {
            snackbar.view.setBackgroundColor(ContextCompat.getColor(this, R.color.status_ok))
        }
        snackbar.show()
    }

    // ==========================================
    // GESTIÓN ESCALONADA DE PERMISOS
    // ==========================================

    private fun checkAllPermissions() {
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (!hasFine || !hasCoarse) {
            locationPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        } else {
            checkBackgroundLocationPermission()
        }
    }

    private fun checkBackgroundLocationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasBg = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (!hasBg) {
                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            } else {
                checkNotificationPermission()
            }
        } else {
            checkNotificationPermission()
        }
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!hasNotif) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                checkBatteryOptimizationExemption()
            }
        } else {
            checkBatteryOptimizationExemption()
        }
    }

    @SuppressLint("BatteryLife")
    private fun checkBatteryOptimizationExemption() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (powerManager != null && !powerManager.isIgnoringBatteryOptimizations(packageName)) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (e: Exception) {
                // Fallback silencioso si el fabricante bloquea el intent directo
            }
        }
    }
}
