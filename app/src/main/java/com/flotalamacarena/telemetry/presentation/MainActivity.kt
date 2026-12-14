package com.flotalamacarena.telemetry.presentation

import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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
import com.flotalamacarena.telemetry.databinding.DialogForgotPasswordBinding
import com.flotalamacarena.telemetry.infrastructure.config.AppBrandDefaults
import com.flotalamacarena.telemetry.infrastructure.device.AndroidDeviceHealthProvider
import com.flotalamacarena.telemetry.infrastructure.location.HybridLocationProvider
import com.flotalamacarena.telemetry.infrastructure.network.DeviceIpResolver
import com.flotalamacarena.telemetry.infrastructure.network.HttpTelemetryGateway
import com.flotalamacarena.telemetry.infrastructure.storage.SecureConfigRepository
import com.flotalamacarena.telemetry.infrastructure.work.TelemetryWorkScheduler
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pantalla principal del Agente Móvil, camuflada como aplicación corporativa.
 * Delega la gestión técnica al AdminConfigDialogController y permisos al PermissionFlowCoordinator.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val configRepo by lazy {
        SecureConfigRepository(
            context = this,
            defaultServerUrl = AppBrandDefaults.defaultServerUrl,
            prefsName = BuildConfig.PREFS_NAME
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

    private val permissionFlowCoordinator = PermissionFlowCoordinator(this) { msg, isError ->
        showSnackbar(msg, isError)
    }

    private val adminConfigController by lazy {
        AdminConfigDialogController(
            context = this,
            lifecycleScope = lifecycleScope,
            configRepo = configRepo,
            getConfigUseCase = getConfigUseCase,
            saveConfigUseCase = saveConfigUseCase,
            enrollWithTicketUseCase = enrollWithTicketUseCase,
            sendHeartbeatUseCase = sendHeartbeatUseCase,
            unenrollDeviceUseCase = unenrollDeviceUseCase,
            workScheduler = workScheduler,
            permissionFlow = permissionFlowCoordinator,
            onShowSnackbar = { msg, isError -> showSnackbar(msg, isError) }
        )
    }

    private var isPasswordVisible = false
    private var isLoggingIn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupListeners()
    }

    private fun setupListeners() {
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
            delay(450)
            setLoading(false)

            when (val auth = validatePinUseCase.execute(password)) {
                is ValidateAdminPinUseCase.AuthResult.Success -> {
                    binding.etPassword.setText("")
                    binding.etUsername.setText("")
                    adminConfigController.show(isReadOnlyOffline = auth.isReadOnlyOffline)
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
                        auth.customMessage ?: getString(R.string.login_error_invalid_credentials),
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
        val colorRes = if (isError) R.color.status_error else R.color.status_ok
        snackbar.view.setBackgroundColor(ContextCompat.getColor(this, colorRes))
        snackbar.show()
    }
}
