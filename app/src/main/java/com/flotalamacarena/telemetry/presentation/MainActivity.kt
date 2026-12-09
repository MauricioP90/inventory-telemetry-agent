package com.flotalamacarena.telemetry.presentation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupListeners()
    }

    private var isPasswordVisible = false

    private fun setupListeners() {
        // Botón Ingresar del formulario de login corporativo (Acceso 1)
        binding.btnLogin.setOnClickListener {
            handleLoginAttempt()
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
        dialogBinding.etApiKey.setText(
            currentConfig.apiKey.ifBlank { BuildConfig.DEFAULT_API_KEY }
        )
        dialogBinding.etInterval.setText(currentConfig.syncIntervalMinutes.toString())

        fun updateDiagnosticCard() {
            val latest = getConfigUseCase.execute()
            if (configRepo.isEnrolled()) {
                dialogBinding.tvDiagStatus.text = "ESTADO: ENROLADO (Activo)"
                dialogBinding.tvDiagStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            } else {
                dialogBinding.tvDiagStatus.text = "ESTADO: NO ENROLADO"
                dialogBinding.tvDiagStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
            }

            dialogBinding.tvDiagAuthMode.text = when {
                latest.usesIndividualToken -> "Credencial: Token Individual (${latest.tokenPrefix ?: "dtv1..."})"
                latest.apiKey.isNotBlank() -> "Credencial: API Key Manual"
                else -> "Credencial: Sin configurar"
            }

            val coords = configRepo.getLastKnownCoordinates()
            if (coords != null) {
                dialogBinding.tvDiagCoords.text = String.format(Locale.US, "Coordenadas: %.5f, %.5f", coords.first, coords.second)
            } else {
                dialogBinding.tvDiagCoords.text = "Coordenadas: Aún sin registrar"
            }
        }

        updateDiagnosticCard()

        // Botón de Sincronización Manual dentro del panel técnico
        dialogBinding.btnDiagSync.setOnClickListener {
            dialogBinding.tvDiagLastHeartbeat.text = "Enviando latido..."
            lifecycleScope.launch(Dispatchers.IO) {
                val result = sendHeartbeatUseCase.execute()
                withContext(Dispatchers.Main) {
                    when (result) {
                        is HeartbeatResult.Success -> {
                            val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
                            dialogBinding.tvDiagLastHeartbeat.text = "Último latido: ${sdf.format(Date())} (Exitoso)"
                            updateDiagnosticCard()
                            showSnackbar("✅ Latido recibido por el servidor exitosamente.")
                        }
                        is HeartbeatResult.Skipped -> {
                            dialogBinding.tvDiagLastHeartbeat.text = "Omitido: ${result.reason}"
                            showSnackbar("ℹ️ ${result.reason}")
                        }
                        is HeartbeatResult.Error -> {
                            dialogBinding.tvDiagLastHeartbeat.text = "Error: ${result.reason}"
                            showSnackbar("⚠️ ${result.reason}", isError = true)
                        }
                    }
                }
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .setPositiveButton("Guardar y Enrolar", null)
            .setNeutralButton("Desenrolar", null)
            .setNegativeButton("Cerrar", null)
            .create()

        // Botón Canjear Ticket de 1 solo uso por Token Individual (ADR-010)
        dialogBinding.btnRedeemTicket.setOnClickListener {
            val rawTicket = dialogBinding.etEnrollmentCode.text.toString().trim()
            val placaInput = dialogBinding.etPlaca.text.toString().trim()
            val serverUrlInput = dialogBinding.etServerUrl.text.toString().trim()
            val interval = dialogBinding.etInterval.text.toString().toIntOrNull()
                ?: DeviceConfig.DEFAULT_INTERVAL_MINUTES
            val fingerprint = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})".trim()

            dialogBinding.btnRedeemTicket.isEnabled = false
            dialogBinding.tvDiagLastHeartbeat.text = "Canjeando ticket de enrolamiento..."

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
                            dialogBinding.etApiKey.setText(result.config.apiKey)
                            dialogBinding.etEnrollmentCode.setText("")
                            workScheduler.schedulePeriodicTelemetry(result.config.syncIntervalMinutes)
                            updateDiagnosticCard()
                            showSnackbar("✅ Token individual emitido y equipo enrolado.")
                            dialog.dismiss()
                            checkAllPermissions()
                        }
                        is EnrollWithTicketUseCase.Result.ValidationError -> {
                            when (result.field) {
                                "enrollmentCode" -> dialogBinding.etEnrollmentCode.error = result.message
                                "placa" -> dialogBinding.etPlaca.error = result.message
                                "serverUrl" -> dialogBinding.etServerUrl.error = result.message
                            }
                            dialogBinding.tvDiagLastHeartbeat.text = result.message
                        }
                        is EnrollWithTicketUseCase.Result.ServerRejected -> {
                            dialogBinding.tvDiagLastHeartbeat.text = "Rechazado: ${result.message}"
                            showSnackbar("⛔ ${result.message}", isError = true)
                        }
                        is EnrollWithTicketUseCase.Result.RateLimited -> {
                            val msg = "Bloqueo temporal del servidor. Espere ${result.retryAfterSeconds}s."
                            dialogBinding.tvDiagLastHeartbeat.text = msg
                            showSnackbar("🛑 $msg", isError = true)
                        }
                        is EnrollWithTicketUseCase.Result.NetworkError -> {
                            dialogBinding.tvDiagLastHeartbeat.text = "Sin conexión: ${result.reason}"
                            showSnackbar("⚠️ ${result.reason}", isError = true)
                        }
                        is EnrollWithTicketUseCase.Result.StorageError -> {
                            showSnackbar(result.message, isError = true)
                        }
                    }
                }
            }
        }

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val placa = dialogBinding.etPlaca.text.toString().trim()
                val serverUrl = dialogBinding.etServerUrl.text.toString().trim()
                val apiKey = dialogBinding.etApiKey.text.toString().trim()
                val interval = dialogBinding.etInterval.text.toString().toIntOrNull() ?: DeviceConfig.DEFAULT_INTERVAL_MINUTES

                when (val result = saveConfigUseCase.execute(
                    placa = placa,
                    serverUrl = serverUrl,
                    apiKey = apiKey,
                    intervalMinutes = interval,
                    requireHttps = BuildConfig.REQUIRE_HTTPS
                )) {
                    is SaveDeviceConfigUseCase.Result.Success -> {
                        workScheduler.schedulePeriodicTelemetry(interval)
                        showSnackbar("✅ Dispositivo enrolado exitosamente.")
                        dialog.dismiss()
                        checkAllPermissions()
                    }
                    is SaveDeviceConfigUseCase.Result.ValidationError -> {
                        when (result.field) {
                            "placa" -> dialogBinding.etPlaca.error = result.message
                            "serverUrl" -> dialogBinding.etServerUrl.error = result.message
                            "apiKey" -> dialogBinding.etApiKey.error = result.message
                        }
                    }
                    is SaveDeviceConfigUseCase.Result.StorageError -> {
                        showSnackbar("Error al guardar la configuración cifrada: ${result.message}", isError = true)
                    }
                }
            }

            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Confirmar Desenrolamiento")
                    .setMessage("¿Desea eliminar las credenciales y desvincular este dispositivo?")
                    .setPositiveButton("Sí, Desenrolar") { _, _ ->
                        configRepo.clearConfig()
                        workScheduler.cancelAllTelemetry()
                        showSnackbar("Dispositivo desenrolado correctamente.")
                        dialog.dismiss()
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
        }

        dialog.show()
    }

    private fun setLoading(loading: Boolean) {
        binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnLogin.isEnabled = !loading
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
