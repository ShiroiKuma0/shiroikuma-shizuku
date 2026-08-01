package af.shizuku.manager.utils

import af.shizuku.manager.BuildConfig
import af.shizuku.manager.ShizukuApplication
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.database.ActivityLogManager
import af.shizuku.telemetry.Telemetry
import af.shizuku.telemetry.TelemetryLevel
import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import timber.log.Timber
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import timber.log.Timber
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object ShizukuStateMachine {
    enum class State { STARTING, RUNNING, STOPPING, STOPPED, CRASHED }

    // Seeded from the last persisted settled state (see the persistence hook in transition()),
    // not a hardcoded STOPPED - a freshly cold-started process (e.g. WatchdogAlarmReceiver reviving
    // the app after an OEM freezer killed it, #417) otherwise has no way to tell "the server was
    // RUNNING when this process died" apart from "the user deliberately stopped it": both would
    // read as the in-memory default, and update() below would silently report STOPPED for an actual
    // crash, so the watchdog's CRASHED-triggered restart would never fire for exactly the case it
    // exists to handle.
    private var state = AtomicReference<State>(loadPersistedSettledState())
    private val listeners = CopyOnWriteArrayList<(State) -> Unit>()

    private fun loadPersistedSettledState(): State =
        try {
            when (ShizukuSettings.getLastSettledState()) {
                State.RUNNING.name -> State.RUNNING
                State.CRASHED.name -> State.CRASHED
                else -> State.STOPPED
            }
        } catch (_: Exception) {
            State.STOPPED
        }

    /**
     * `elapsedRealtime` at which the current transient state (STARTING/STOPPING) was entered, or 0.
     *
     * [update] is a passive observer — it must not clobber a start that is genuinely in flight, so
     * it preserves those two states. Preserving them *unconditionally* is what let a failed start
     * latch permanently: the home card renders STARTING as "Starting…" with the start button
     * disabled, so a start that died left the only control that could retry it switched off for the
     * rest of the process's life. Failure paths call [settle] and resolve at once; this deadline is
     * only the backstop for the ones that die without getting that far.
     *
     * Refreshed on transition only, never on a repeated `set` of the same state — `waitForBinder`
     * polls [update] every 250 ms, and refreshing there would push the deadline out forever.
     */
    private val transientSince = AtomicLong(0L)

    /** Generous: a wireless-adb start retries with backoff and then waits 20s for the binder. */
    private const val STARTING_TIMEOUT_MS = 90_000L
    private const val STOPPING_TIMEOUT_MS = 20_000L

    init {
        Shizuku.addBinderReceivedListenerSticky(
            Shizuku.OnBinderReceivedListener {
                Sentry.addBreadcrumb(Breadcrumb("Binder received - service is now RUNNING").apply {
                    category = "shizuku.service"
                })
                // Read BEFORE the transition: this is the one place that can tell "our start
                // produced a server" from "a server was already there". A NEW binder arriving while
                // a start of ours is in flight is that proof — a restart that failed over a live
                // older server produces no new binder at all, it just settles back onto the
                // survivor, which is precisely how the old intent-based recording stamped a stale
                // server as current. The sticky replay on app start is excluded by the same gate:
                // there the previous state is STOPPED, not STARTING.
                val ourStart = get() == State.STARTING
                set(State.RUNNING)
                if (ourStart) recordServerStarted()
            }
        )
        Shizuku.addBinderDeadListener(
            Shizuku.OnBinderDeadListener {
                Telemetry.addBreadcrumb(
                    message = "Binder dead - service connection lost",
                    category = "shizuku.service",
                    level = TelemetryLevel.WARNING,
                )
                setDead()
            },
        )
    }

    fun get(): State = state.get()

    private fun transition(transform: (State) -> State) {
        transitionAndGet(transform)
    }

    /** [transition], returning the state it produced. */
    private fun transitionAndGet(transform: (State) -> State): State {
        // Capture the value our own CAS produced: a separate state.get() after getAndUpdate can
        // observe a concurrent transition's later write, making oldState == newState and silently
        // skipping listener/broadcast side effects for a transition that did occur.
        var computed: State? = null
        val oldState = state.getAndUpdate { current -> transform(current).also { computed = it } }
        val newState = computed ?: error("getAndUpdate lambda must always execute synchronously")
        if(oldState != newState) {
            // Only on a real transition — see [transientSince].
            transientSince.set(
                if (newState == State.STARTING || newState == State.STOPPING)
                    SystemClock.elapsedRealtime() else 0L
            )

            listeners.forEach { it(newState) }
            Timber.tag("ShizukuStateMachine").d(newState.toString())
            logConnectionTransition(oldState, newState)


            if (newState == State.RUNNING || newState == State.STOPPED || newState == State.CRASHED) {
                try {
                    val context = ShizukuApplication.appContext
                    af.shizuku.manager.automation.AutomationEngine.dispatchEvent(
                        af.shizuku.manager.automation
                            .ShizukuStateEvent(newState == State.RUNNING),
                        context,
                    )
                } catch (e: Exception) {
                    Timber.tag("ShizukuStateMachine").w(e, "Failed to dispatch automation event")
                }

                if (newState == State.RUNNING) {
                    applyWatchdogDefault()
                    try {
                        val context = ShizukuApplication.appContext
                        af.shizuku.manager.service.WatchdogService
                            .dismissCrashNotification(context)
                        af.shizuku.manager.worker.AdbStartWorker
                            .dismissNotifications(context)
                        ShizukuIssues.clearStartProblems(context)
                        val nm = context.getSystemService(android.app.NotificationManager::class.java)
                        nm?.cancel(af.shizuku.manager.receiver.ShizukuReceiverStarter.NOTIFICATION_ID)
                        nm?.cancel(af.shizuku.manager.receiver.ShizukuReceiverStarter.FOREGROUND_NOTIFICATION_ID)
                        nm?.cancel(BackgroundNudge.NOTIFICATION_ID)
                        nm?.cancel(af.shizuku.manager.adb.AdbPairingService.NOTIFICATION_ID)
                    } catch (e: Exception) {
                        Timber.tag("ShizukuStateMachine").w(e, "Failed to cancel lingering notifications on RUNNING")
                    }
                    try {
                        val context = ShizukuApplication.appContext
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                try {
                                    if (ShizukuSettings.isDeviceHardeningEnabled()) {
                                        DeviceOptimizer.applyFixes(context)
                                    }
                                    SettingsHelper.autoGrantPrivileges(context)
                                    val trigger =
                                        if (oldState == State.CRASHED ||
                                            af.shizuku.manager.service.WatchdogService
                                                .isRunning()
                                        ) {
                                            "Watchdog / service start"
                                        } else {
                                            "service start"
                                        }
                                    af.shizuku.manager.database.ScriptSnippetManager
                                        .runAutoRunSnippets(trigger)
                                } catch (e: Exception) {
                                    Timber.tag("ShizukuStateMachine").e(e, "Failed to apply optimizations and privileges on RUNNING")
                                }
                                if (ShizukuSettings.isWatchdogExemptionPending() && exemptionCheckRunning.compareAndSet(false, true)) {
                                    try {
                                        if (!ShizukuSettings.getWatchdog()) {
                                            // The user turned the Watchdog off after the default; nothing to exempt.
                                            ShizukuSettings.clearWatchdogExemptionPending()
                                        } else {
                                            // The check runs on the main thread (not this IO dispatcher): the
                                            // Robolectric unit tests serve the system services it reads reliably
                                            // only from the main looper. It stays after the Device Hardening
                                            // pass above, which is what makes it observe the pass's effect.
                                            val settled =
                                                withContext(Dispatchers.Main) {
                                                    BatteryOptimizationGuard.ensureExemption(context)
                                                }
                                            if (settled) ShizukuSettings.clearWatchdogExemptionPending()
                                        }
                                    } catch (e: Exception) {
                                        Timber.tag("ShizukuStateMachine").e(e, "Failed to check the battery exemption for the new-install Watchdog")
                                    } finally {
                                        exemptionCheckRunning.set(false)
                                    }
                                }
                                if (ShizukuSettings.getWatchdog()) {
                                    try {
                                        // Vendor battery restrictions (Samsung, Xiaomi) are re-applied by the
                                        // vendor at any time, so unlike the one-shot exemption check above this
                                        // runs at every start while the Watchdog is on. The shell work stays on this
                                        // IO dispatcher; the system-service reads inside switch to Main.
                                        VendorBatteryRestrictions.check(context)
                                    } catch (e: Exception) {
                                        Timber.tag("ShizukuStateMachine").e(e, "Failed to check vendor battery restrictions")
                                    }
                                }
                                runCatching { UsbModeGuard.check(context) }
                                    .onFailure { Timber.tag("ShizukuStateMachine").w(it, "Failed to check the default USB mode") }
                            } catch (e: Exception) {
                                Timber.tag("ShizukuStateMachine").e(e, "Failed to run the post-RUNNING work")
                            } finally {
                                postRunningLatchForTesting?.countDown()
                            }
                        }
                    } catch (e: Exception) {
                        Timber.tag("ShizukuStateMachine").w(e, "Failed to apply optimizations and privileges on RUNNING")
                    }
                }

                if (newState == State.CRASHED && oldState == State.RUNNING) {
                    runCatching { ShizukuIssues.onServerLost(ShizukuApplication.appContext) }
                }

                if ((newState == State.STOPPED || newState == State.CRASHED) && (oldState == State.RUNNING || oldState == State.STARTING)) {
                    try {
                        val context = ShizukuApplication.appContext
                        af.shizuku.manager.doctor.ServiceDoctor
                            .triggerAdaptiveAutoHealAsync(context)
                    } catch (e: Exception) {
                        Timber.tag("ShizukuStateMachine").w(e, "Failed to trigger adaptive auto-heal")
                    }
                }

                val shouldAutoClose =
                    ShizukuSettings.isAutoCloseTcpPortEnabled() &&
                        (
                            newState == State.STOPPED ||
                                (newState == State.CRASHED && !ShizukuSettings.isWatchdogAutoRestartEnabled())
                        )
                if (shouldAutoClose) {
                    try {
                        val context = ShizukuApplication.appContext
                        if (context.checkSelfPermission(WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) {
                            // Close the ADB TCP listening port by disabling wireless debugging.
                            // This runs asynchronously so it doesn't block the state transition.
                            CoroutineScope(Dispatchers.IO).launch {
                                try {
                                    SettingsHelper.putGlobalSafely(context, "adb_wifi_enabled", 0)
                                    Timber.tag("ShizukuStateMachine").i("auto-closed TCP port (disabled wireless debugging)")
                                } catch (e: Exception) {
                                    Timber.tag("ShizukuStateMachine").w(e, "Failed to auto-close TCP port")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Timber.tag("ShizukuStateMachine").w(e, "Failed to initiate TCP auto-close on $newState")
                    }
                }

                // Persist so a future cold-started process (see loadPersistedSettledState() above)
                // can tell a crash from a deliberate stop instead of defaulting to "assume stopped".
                try {
                    ShizukuSettings.setLastSettledState(newState.name)
                } catch (e: Exception) {
                    Timber.tag("ShizukuStateMachine").w(e, "Failed to persist settled state")
                }
            }

            // Broadcast state change for widgets and other receivers
            try {
                val context = ShizukuApplication.appContext
                val intent =
                    android.content.Intent("af.shizuku.manager.action.STATE_CHANGED").apply {
                        setPackage(context.packageName)
                    }
                context.sendBroadcast(intent)
            } catch (_: UninitializedPropertyAccessException) {
                Timber.tag("ShizukuStateMachine").w("Skipping broadcast: appContext not initialized yet")
            }
        }
        return newState
    }

    fun set(newState: State) = transition { newState }

    fun setDead() =
        transition {
            when (it) {
                State.RUNNING -> State.CRASHED
                State.STOPPING -> {
                    try {
                        val context = ShizukuApplication.appContext
                        val permissionGranted = context.checkSelfPermission(WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
                        val shouldDisableUsbDebugging = permissionGranted && ShizukuSettings.getAutoDisableUsbDebugging()
                        if (shouldDisableUsbDebugging) {
                            SettingsHelper.putGlobalSafely(context, Settings.Global.ADB_ENABLED, 0)
                        }
                    } catch (_: UninitializedPropertyAccessException) {
                        Timber.tag("ShizukuStateMachine").w("Skipping USB debugging disable: appContext not initialized yet")
                    } catch (e: Exception) {
                        Timber.tag("ShizukuStateMachine").w(e, "Failed to disable USB debugging")
                    }
                    State.STOPPED
                }
                else -> it
            }
        }

    /**
     * Re-detect the server, preserving a transition that is still plausibly in flight.
     *
     * This is the *passive* refresh — the one to call from a resume, a poll or a widget rebuild,
     * where reporting STOPPED mid-start would flicker the UI. To decide the outcome of a start or
     * stop you just performed, call [settle] instead: this one deliberately answers STARTING while
     * a start is running, so using it to recover from a failure does nothing at all.
     */
    fun update(): State = evaluate(keepTransient = true)

    /**
     * Resolve a transition now — RUNNING if the binder answers, STOPPED if it does not — whatever
     * STARTING or STOPPING claims.
     *
     * Every path that has just found out a start or stop is over calls this, so the in-flight look
     * ends the moment the attempt does rather than at [transientSince]'s deadline.
     */
    fun settle(): State = evaluate(keepTransient = false)

    private fun evaluate(keepTransient: Boolean): State {
        val span = Sentry.getSpan()?.startChild("ipc.shizuku", "pingBinder")
        val isAlive =
            try {
                Shizuku.pingBinder()
            } catch (_: Exception) {
                false
            } finally {
                span?.finish()
            }

        val currentState = get()
        val state = when {
            isAlive -> State.RUNNING
            keepTransient && currentState == State.STARTING && isTransientFresh() -> State.STARTING
            keepTransient && currentState == State.STOPPING && isTransientFresh() -> State.STOPPING
            currentState == State.CRASHED -> State.CRASHED
            // Was RUNNING (or, thanks to loadPersistedSettledState(), a freshly cold-started
            // process that persisted RUNNING before it died) and the binder isn't answering: that's
            // a crash, not a stop. Previously fell into the `else -> STOPPED` branch below, which
            // WatchdogService's flow collector (only listens for CRASHED) silently ignores - the
            // watchdog's external re-arm (#417) never restarted anything because every unexpected
            // death got misreported as an intentional stop.
            currentState == State.RUNNING -> State.CRASHED
            else -> State.STOPPED
        }
        set(state)
        return state
    }

    /** Whether the in-flight state has been held short enough to still be believable. */
    private fun isTransientFresh(): Boolean {
        val since = transientSince.get()
        if (since == 0L) return false
        val timeout =
            if (get() == State.STOPPING) STOPPING_TIMEOUT_MS else STARTING_TIMEOUT_MS
        return SystemClock.elapsedRealtime() - since < timeout
    }

    fun isRunning(): Boolean {
        return get() == State.RUNNING
    }

    /**
     * Set when the running server refused a manager-only call with "is not manager": it belongs to
     * another Shizuku app or an older build, so every privileged call fails while the UI says
     * connected. Cleared when a new binder arrives. Raising it calls [onServerRejectsManager] on the
     * main thread, since it flips after RUNNING was already announced.
     */
    @Volatile
    var serverRejectsManager = false
        set(value) {
            val raised = value && !field
            field = value
            if (raised) android.os.Handler(android.os.Looper.getMainLooper()).post { onServerRejectsManager?.invoke() }
        }

    @Volatile
    var onServerRejectsManager: (() -> Unit)? = null

    /** What the current server said its build is; reset when a new server connects. */
    @Volatile
    private var serverBuild: ServerBuild = ServerBuild.Unknown

    /** Asks the running server for its build. Call it off the main thread, before the checks below. */
    fun refreshServerBuild() {
        val binder = Shizuku.getBinder() ?: return
        val answer = ServerBuild.query(binder)
        // A server that connected meanwhile must not get the previous one's answer.
        if (Shizuku.getBinder() === binder) serverBuild = answer
    }

    /**
     * True when the running server is older than the installed app: the app was updated but the
     * server (a separate long-lived process) still runs the old code, which can silently break
     * connections for other apps until it restarts. Goes by what the server reports, so it is false
     * until [refreshServerBuild] has run. Also true when the server rejects this app as its manager
     * ([serverRejectsManager]).
     */
    fun isServerVersionSkewed(): Boolean {
        if (!isRunning()) return false
        return serverRejectsManager || serverBuild.isOlderThan(BuildConfig.VERSION_CODE)
    }

    /** True when the server itself reported an older build, so it may be restarted without asking. */
    fun mayRestartServerUnasked(): Boolean = isRunning() && serverBuild.mayRestartUnasked(BuildConfig.VERSION_CODE)

    /**
     * Record that **this** app build produced the server that is now running.
     *
     * Called from the places that have *confirmed* a start, never from the `STARTING` transition.
     * Recording on intent was actively harmful: a restart that failed while an older server was
     * still alive settled straight back to RUNNING, and the stale server was then stamped with the
     * current build — masking exactly the skew this tracking exists to surface, permanently, for
     * that build.
     *
     * A missed call site degrades to 0, which reads as "unverified" and *prompts*. That is the
     * right way round: an unnecessary prompt costs a tap, a missed one costs silent breakage in
     * every app that connects through the server.
     */
    fun recordServerStarted() {
        try {
            ShizukuSettings.setServerStartedBuild(BuildConfig.VERSION_CODE)
        } catch (e: Exception) {
            Timber.tag("ShizukuStateMachine").w(e, "Failed to record server start build")
        }
    }

    /**
     * True when a server is running but we cannot prove which build started it.
     *
     * The build id is recorded only on a `STARTING` transition, so it reads 0 for a server that was
     * already running before this tracking existed, was started by a path that bypassed the state
     * machine, or outlived a clear-app-data. [isServerVersionSkewed] deliberately answers "not
     * skewed" for that case — but "we cannot prove it is current" is the wrong thing to call fine
     * when the failure it hides is silent: a stale server keeps serving old binder code and breaks
     * third-party clients with no symptom in this app at all.
     */
    fun isServerVersionUnverified(): Boolean =
        isRunning() && ShizukuSettings.getServerStartedBuild() == 0

    /** Either kind of doubt — known-stale, or unprovable. What the UI actually acts on. */
    fun needsServerRestart(): Boolean = isServerVersionSkewed() || isServerVersionUnverified()

    /**
     * Whether to *interrupt* for it. The condition itself stays visible on the status card for as
     * long as it holds; this only governs the dialog, so "Later" means later and not never — the
     * next app update asks again, because that is when it matters again.
     */
    fun shouldPromptServerRestart(): Boolean =
        needsServerRestart() && ShizukuSettings.getSkewPromptedVersion() != BuildConfig.VERSION_CODE

    fun isDead(): Boolean {
        return (get() == State.STOPPED || get() == State.CRASHED)
    }

    fun addListener(listener: (State) -> Unit) {
        listeners.add(listener)
        listener(state.get())
    }

    fun removeListener(listener: (State) -> Unit) {
        listeners.remove(listener)
    }

    fun asFlow(): Flow<State> =
        callbackFlow {
            val listener: (State) -> Unit = { trySend(it).isSuccess }
            addListener(listener)
            awaitClose { removeListener(listener) }
        }
}
