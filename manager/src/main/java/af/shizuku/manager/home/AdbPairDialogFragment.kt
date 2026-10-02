package af.shizuku.manager.home

import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.adb.*
import af.shizuku.manager.databinding.AdbPairDialogBinding
import af.shizuku.manager.utils.SettingsHelper
import android.annotation.SuppressLint
import android.app.Application
import android.app.Dialog
import android.os.Build.VERSION_CODES
import android.os.Bundle
import android.view.LayoutInflater
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber
import java.net.ConnectException

@RequiresApi(VERSION_CODES.R)
class AdbPairDialogFragment : DialogFragment() {
    private lateinit var binding: AdbPairDialogBinding
    private lateinit var statePanel: PairingStatePanel

    private val viewModel: ViewModel by activityViewModels()

    // A port was found and then lost: Settings closed its dialog, so its code is gone.
    private var portLost = false
    private var finishing = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        binding = AdbPairDialogBinding.inflate(LayoutInflater.from(context))
        statePanel = PairingStatePanel.inflate(binding.stateContainer, inline = true)

        val builder =
            MaterialAlertDialogBuilder(context).apply {
                setTitle(R.string.dialog_adb_pairing_title)
                setView(binding.root)
                setNegativeButton(android.R.string.cancel, null)
                setPositiveButton(android.R.string.ok, null)
                setNeutralButton(R.string.development_settings, null)
            }
        // Fresh dialog session (not a config-change recreation): clear any terminal result left in
        // the activity-scoped ViewModel from a previous open, so the observer below doesn't get the
        // stale value redelivered and instantly dismiss (past success) or flash a stale failure.
        if (savedInstanceState == null) viewModel.reset()

        val dialog = builder.create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnShowListener { onDialogShow(dialog) }
        return dialog
    }

    private fun onDialogShow(dialog: AlertDialog) {
        val codeEditText = binding.pairingCode.editText
        val isNumerical = ShizukuSettings.isNumericalPairingKeyboardEnabled()
        if (isNumerical) {
            codeEditText?.inputType = android.text.InputType.TYPE_CLASS_NUMBER
            codeEditText?.keyListener =
                android.text.method.DigitsKeyListener
                    .getInstance("0123456789")
        } else {
            codeEditText?.inputType = android.text.InputType.TYPE_CLASS_TEXT
            codeEditText?.keyListener =
                android.text.method.TextKeyListener
                    .getInstance()
        }
        codeEditText?.doAfterTextChanged {
            binding.pairingCode.error = null
        }
        binding.port.editText?.doAfterTextChanged {
            binding.port.error = null
        }

        binding.pairingCode.error = null
        binding.pairingCode.isVisible = true
        binding.port.isVisible = true

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isVisible = true

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            SettingsHelper.launchOrHighlightWirelessDebugging(it.context)
        }

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val context = it.context
            val portEditText = binding.port.editText
            val port =
                try {
                    portEditText?.text.toString().toInt()
                } catch (_: Exception) {
                    -1
                }
            if (port > 65535 || port < 1) {
                binding.port.isVisible = true
                showFieldError(binding.port, context.getString(R.string.dialog_adb_invalid_port))
                return@setOnClickListener
            }

            val password = codeEditText?.text?.toString()?.trim() ?: ""
            if (password.length != 6 || !password.all { it.isDigit() }) {
                showFieldError(binding.pairingCode, context.getString(R.string.dialog_adb_invalid_code))
                return@setOnClickListener
            }

            viewModel.run(port, password)
        }

        viewModel.port.observe(this) { portValue ->
            val portEditText = binding.port.editText
            if (portValue <= 0) {
                if (viewModel.lastPort > 0) portLost = true
                if (portEditText?.text?.toString() == "-1" || portEditText?.text?.isEmpty() == true) {
                    portEditText?.setText("")
                }
            } else {
                portLost = false
                if (portEditText?.text?.toString() != portValue.toString()) portEditText?.setText(portValue.toString())
            }
            viewModel.lastPort = portValue
            render()
        }
    }

    override fun onStart() {
        super.onStart()

        viewModel.isPairing.observe(this) { isPairing ->
            binding.pairingCode.isEnabled = !isPairing
            binding.port.isEnabled = !isPairing
            getDialog()?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !isPairing
            render()
        }

        viewModel.result.observe(this) { state ->
            when (state) {
                is PairingState.Idle -> {
                    // Fresh session — nothing to show yet.
                }
                is PairingState.Success -> dismissAllowingStateLoss()
                is PairingState.Failure -> {
                    binding.progress.isVisible = false
                    binding.status.isVisible = true
                    binding.status.text = getString(R.string.adb_pairing_status_failed)
                    when (val error = state.error) {
                        is ConnectException -> {
                            binding.port.error = context.getString(R.string.cannot_connect_port)
                        }
                        is AdbInvalidPairingCodeException -> {
                            binding.pairingCode.error = context.getString(R.string.paring_code_is_wrong)
                        }
                        is AdbKeyException -> {
                            // The house flash centres itself, so upstream's setGravity call goes
                            // with it — it is a no-op for system text toasts on API 30+ anyway.
                            af.shizuku.manager.shiroikuma.ShiroikumaToast.show(
                                context,
                                context.getString(R.string.adb_error_key_store),
                                Toast.LENGTH_LONG,
                            )
                        }
                        else -> Unit
                    }
                }
            }
            is ConnectException -> showFieldError(binding.port, context.getString(R.string.cannot_connect_port))
            else -> Unit
        }
    }

    // Success keeps the old behaviour (close and start), after the check has had a moment on screen.
    private fun onPaired() {
        if (finishing) return
        finishing = true
        val delay = ShizukuSettings.scaledAnimationDuration(SUCCESS_HOLD_MS)
        binding.root.postDelayed({
            val act = activity
            dismissAllowingStateLoss()
            if (act is androidx.fragment.app.FragmentActivity) {
                StartWirelessAdbViewHolder.start(act, act.lifecycleScope)
            }
        }, delay)
    }

    private fun showFieldError(
        field: com.google.android.material.textfield.TextInputLayout,
        message: String,
    ) {
        field.error = message
        @Suppress("DEPRECATION")
        field.announceForAccessibility(getString(R.string.pairing_v2_code_error_a11y, message))
    }

    fun show(fragmentManager: FragmentManager) {
        if (fragmentManager.isStateSaved) return
        show(fragmentManager, javaClass.simpleName)
    }

    override fun getDialog(): AlertDialog? = super.getDialog() as AlertDialog?

    private companion object {
        const val SUCCESS_HOLD_MS = 700L
    }
}

sealed class PairingState {
    object Idle : PairingState()

    object Success : PairingState()

    data class Failure(
        val error: Throwable,
    ) : PairingState()
}

@SuppressLint("NewApi")
class ViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val appContext = getApplication<Application>().applicationContext

    private val _result = MutableLiveData<PairingState>(PairingState.Idle)
    val result = _result as LiveData<PairingState>

    private val _port = MutableLiveData<Int>()
    val port = _port as LiveData<Int>

    // The last port the dialog saw, so it can tell "not found yet" from "found, then closed".
    var lastPort = -1

    private val _isPairing = MutableLiveData<Boolean>(false)
    val isPairing = _isPairing as LiveData<Boolean>

    private val adbMdns: AdbMdns =
        AdbMdns(appContext, AdbMdns.TLS_PAIRING) {
            _port.postValue(it)
        }

    init {
        adbMdns.start()
    }

    fun run(
        port: Int,
        password: String,
    ) {
        _isPairing.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val host = adbMdns.resolvedHost ?: "127.0.0.1"

            val key =
                try {
                    AdbKey(PreferenceAdbKeyStore(ShizukuSettings.getPreferences()), "shizuku+")
                } catch (e: Throwable) {
                    Timber.e(e, "failed to load or create AdbKey")
                    _isPairing.postValue(false)
                    _result.postValue(PairingState.Failure(AdbKeyException(e)))
                    return@launch
                }

            AdbPairingClient(host, port, password, key)
                .runCatching {
                    start()
                }.onFailure {
                    _isPairing.postValue(false)
                    _result.postValue(PairingState.Failure(it))
                    Timber.e(it, "adb pairing failed")
                }.onSuccess {
                    _isPairing.postValue(false)
                    if (it) {
                        _result.postValue(PairingState.Success)
                    } else {
                        _result.postValue(PairingState.Failure(Exception("Pairing failed")))
                    }
                }
        }
    }

    /** Clears terminal state so a reopened dialog starts fresh (see AdbPairDialogFragment). */
    fun reset() {
        lastPort = -1
        _result.value = PairingState.Idle
        _isPairing.value = false
    }

    override fun onCleared() {
        super.onCleared()
        adbMdns.stop()
    }
}
