package af.shizuku.manager.adb
import af.shizuku.manager.MainActivity
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.home.HomeActivity
import af.shizuku.manager.utils.AppToast
import af.shizuku.manager.utils.EnvironmentUtils
import af.shizuku.telemetry.Telemetry
import af.shizuku.telemetry.TelemetryLevel
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.net.ConnectException
import af.shizuku.manager.shiroikuma.ShiroikumaToast

/**
 * Optional pairing-code auto-fill: reads the six-digit code (and the port) from the system
 * "Pair device with pairing code" dialog and pairs with it, then starts the server.
 *
 * <p>Reading another app's screen before Shizuku runs is only possible through accessibility, so
 * this stays opt-in; the default flow is the heads-up notification from [AdbPairingService],
 * where the code is typed in. Only Settings windows are read (see accessibility_service_config),
 * and the service turns itself off after pairing or after a minute without Settings activity.
 */
class AdbPairingAccessibilityService : AccessibilityService() {
    companion object {
        private const val TAG = "AdbAccessibility"

        // Idle time (no Settings events) before the service turns itself off, and the hard cap.
        private const val IDLE_TIMEOUT_MS = 60_000L
        private const val MAX_LIFETIME_MS = 5 * 60_000L
        private const val MAX_NODES_PER_SCAN = 400

        private val ipPortRegex = Regex("""(?:\d{1,3}\.){3}\d{1,3}:(\d{2,5})""")

        // The code is shown on its own as six digits; some OEMs space it out ("123 456").
        private val codeRegex = Regex("""^\d{3}\s?\d{3}$""")

        /** True while a code read from the screen is being paired; the notification stays quiet. */
        @Volatile
        var isPairing: Boolean = false
            private set
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Node lookups are binder calls into the app that owns the window; a busy Settings process can
    // hold them for seconds (SHIZUKUPLUS-D4, getSource on HyperOS). Scans run here, one at a time,
    // off the main thread, and only the newest event is kept while one is running.
    private val scanDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val pendingEvents = Channel<AccessibilityEvent>(Channel.CONFLATED)

    @Volatile
    private var pairingStarted = false
    private var connectedAt = 0L

    @Volatile
    private var lastEventAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()


        val isTv = EnvironmentUtils.isTelevision()

        if (!(isTv || isSamsung) || !EnvironmentUtils.isTlsSupported()) {
            ShiroikumaToast.show(this, getString(R.string.toast_accessibility_tv_only), Toast.LENGTH_SHORT)
            disableSelf()
            return
        }

        if (isTv) {
            val intent =
                Intent(this, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP,
                    )
                    putExtra(HomeActivity.EXTRA_SHOW_PAIRING_DIALOG, true)
                }
            startActivity(intent)
        } else {
            ShiroikumaToast.show(this, R.string.accessibility_service_monitoring, Toast.LENGTH_SHORT)
        }
        // No "monitoring" toast: the service can be switched on from outside Shizuku+, and the
        // pairing notification already says it is waiting for a code.

        serviceScope.launch(scanDispatcher) {
            for (event in pendingEvents) {
                if (pairingStarted) break
                val root =
                    runCatching { event.source?.let { rootOf(it) } }.getOrNull()
                        ?: rootInActiveWindow
                        ?: continue
                scan(root)
            }
        }

        connectedAt = SystemClock.elapsedRealtime()
        lastEventAt = connectedAt
        // Turn off when the user stops using Settings for a minute (or after five minutes at most),
        // so the service never lingers in the background.
        serviceScope.launch(Dispatchers.Main) {
            delay(60_000)
            if (port == null || password == null) {
                Timber.tag("AdbAccessibility").w("Pairing discovery timed out")
                ShiroikumaToast.show(this@AdbPairingAccessibilityService, getString(R.string.toast_pairing_timeout), Toast.LENGTH_LONG)
                disableSelf()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || pairingStarted) return
        lastEventAt = SystemClock.elapsedRealtime()

        // Look at the whole window the event came from: the code and the IP:port are separate
        // views of the same dialog, and both must come from it. The platform recycles the event
        // after this returns, so the scan gets a copy.
        @Suppress("DEPRECATION")
        pendingEvents.trySend(AccessibilityEvent.obtain(event))
    }

        // Debug Samsung-specific dialog titles
        if (EnvironmentUtils.isSamsung() && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val className = event.className?.toString() ?: ""
            if (className.contains("AlertDialog") || className.contains("Dialog")) {
                Timber.tag("AdbAccessibility").d("Samsung Dialog detected: $text")
            }
        }

        val ipPortRegex = Regex("""(?:\d{1,3}\.){3}\d{1,3}:(\d{2,5})""")
        val passwordRegex = Regex("""\d{6}""")

        // Standard IP:Port check
        ipPortRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()?.let {
            port = it
        }

        // Samsung specific: sometimes the port is in a different view or has specific labels
        if (port == null && text.contains("Port", ignoreCase = true)) {
            val portMatch = Regex("""\d{5}""").find(text)
            portMatch?.value?.toIntOrNull()?.let {
                port = it
            }
            code != null && port != null
        }

        passwordRegex.find(text)?.value?.let {
            password = it
        }

        // Recursive search for children if text is empty on parent (Samsung UI optimization)
        if (port == null || password == null) {
            findPortAndPasswordInNode(source)
        }

        val currentPort = port
        val currentPassword = password
        if (currentPort != null && currentPassword != null) {
            val portValue = currentPort
            val passwordValue = currentPassword

    private fun pair(
        port: Int,
        code: String,
    ) {
        serviceScope.launch {
            var toastMsg = getString(R.string.notification_adb_pairing_failed_title)

            serviceScope.launch {
                val host = "127.0.0.1"

                val key = try {
                    AdbKey(PreferenceAdbKeyStore(ShizukuSettings.getPreferences()), "shizuku+")
                } catch (e: Throwable) {
                    Timber.tag("AdbAccessibility").e(e, "Failed to load AdbKey")
                    toastMsg = getString(R.string.adb_error_key_store)
                    return@launch
                }

                AdbPairingClient(host, portValue, passwordValue, key).runCatching {
                    start()
                }.onFailure {
                    Timber.tag("AdbAccessibility").e(it, "Pairing client failed")
                    when (it) {
                        is ConnectException -> toastMsg = getString(R.string.cannot_connect_port)
                        is AdbInvalidPairingCodeException -> toastMsg = getString(R.string.paring_code_is_wrong)
                        is AdbKeyException -> toastMsg = getString(R.string.adb_error_key_store)
                    }
                }.onSuccess {
                    if (it) {
                        toastMsg = "${getString(R.string.notification_adb_pairing_succeed_title)}. ${getString(R.string.notification_adb_pairing_succeed_text)}"

                AdbPairingClient("127.0.0.1", port, code, key)
                    .runCatching {
                        start()
                    }.onFailure {
                        Timber.tag(TAG).e(it, "Pairing client failed")
                        reason = AdbPairingService.reasonFor(it)
                        when (it) {
                            is ConnectException -> toastMsg = getString(R.string.cannot_connect_port)
                            is AdbInvalidPairingCodeException -> toastMsg = getString(R.string.paring_code_is_wrong)
                            is AdbKeyException -> toastMsg = getString(R.string.adb_error_key_store)
                            else -> Telemetry.captureException(it)
                        }
                    }.onSuccess { paired ->
                        if (paired) {
                            Telemetry.addBreadcrumb(
                                message = "Pairing client succeeded",
                                category = "adb.pairing",
                            )
                            toastMsg = getString(R.string.notification_adb_pairing_succeed_title)
                            // The notification flow has nothing left to do.
                            AdbPairingService.dismiss(this@AdbPairingAccessibilityService)
                            val queued = AdbPairingService.onPaired(this@AdbPairingAccessibilityService)
                            succeeded = true
                            AdbPairingService.setState(
                                if (queued) AdbPairingService.Phase.STARTING else AdbPairingService.Phase.PAIRED,
                            )
                            if (!queued) {
                                // An accessibility service may start activities from the
                                // background; Home starts the server from this extra. If the
                                // platform still blocks it, the pairing screen starts it on return.
                                val intent =
                                    Intent(this@AdbPairingAccessibilityService, MainActivity::class.java).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                        putExtra(HomeActivity.EXTRA_START_SERVICE_VIA_WADB, true)
                                    }
                                try {
                                    startActivity(intent)
                                } catch (e: Throwable) {
                                    Timber.tag(TAG).w(e, "Could not open Home after pairing")
                                }
                            }
                        } else {
                            Telemetry.addBreadcrumb(
                                message = "Pairing client returned false",
                                category = "adb.pairing",
                                level = TelemetryLevel.WARNING,
                            )
                        }
                        startActivity(intent)
                    } else {
                    }
                withContext(Dispatchers.Main) {
                    ShiroikumaToast.show(this@AdbPairingAccessibilityService, toastMsg, Toast.LENGTH_LONG)
                }
            }
        }
    }

    private fun rootOf(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var current = node
        var depth = 0
        while (depth < 50) {
            current = current.parent ?: break
            depth++
        }
        return current
    }

    /** Depth-first walk over node texts; stops as soon as [visit] returns true. */
    private fun walk(
        node: AccessibilityNodeInfo?,
        depth: Int,
        visit: (String) -> Boolean,
    ): Boolean {
        if (node == null || depth > 15) return false // bounded: some OEM trees are deep
        // Also bounded in breadth: large Settings trees made scans slow (SHIZUKUPLUS-C7, ANRs
        // while scans still ran on the main thread). The pairing dialog is small.
        if (--nodeBudget < 0) return false
        val text = node.text?.toString()
        if (!text.isNullOrEmpty() && visit(text)) return true
        for (i in 0 until node.childCount) {
            if (walk(node.getChild(i), depth + 1, visit)) return true
        }
        return false
    }

    private var nodeBudget = 0

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        isPairing = false
        serviceScope.cancel()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        isPairing = false
        serviceScope.cancel()
    }
}
