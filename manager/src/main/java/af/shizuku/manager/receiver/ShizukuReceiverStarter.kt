package af.shizuku.manager.receiver

import af.shizuku.common.util.UserHandleCompat
import af.shizuku.manager.AppConstants
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuApplication
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.ShizukuSettings.LaunchMethod
import af.shizuku.manager.adb.AdbAuthWait
import af.shizuku.manager.adb.StartNotificationState
import af.shizuku.manager.adb.StartNotificationState.AskAgain
import af.shizuku.manager.adb.StartNotificationState.Display
import af.shizuku.manager.adb.StartNotificationState.PendingReason
import af.shizuku.manager.home.StartMethod
import af.shizuku.manager.home.StartPlanner
import af.shizuku.manager.starter.Starter
import af.shizuku.manager.utils.SettingsPage
import af.shizuku.manager.utils.ShizukuStateMachine
import af.shizuku.manager.worker.AdbStartWorker
import af.shizuku.telemetry.Telemetry
import af.shizuku.telemetry.TelemetryLevel
import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.topjohnwu.superuser.Shell
import af.shizuku.manager.R
import af.shizuku.manager.AppConstants
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.ShizukuSettings.LaunchMethod
import af.shizuku.manager.starter.Starter
import af.shizuku.manager.utils.EnvironmentUtils
import af.shizuku.manager.utils.SettingsPage
import af.shizuku.manager.utils.ShizukuStateMachine
import af.shizuku.common.util.UserHandleCompat
import af.shizuku.manager.worker.AdbStartWorker
import rikka.shizuku.Shizuku
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object ShizukuReceiverStarter {
    private const val TAG = "AdbStartNotification"
    const val NOTIFICATION_ID = 1447

    // The start worker's foreground notification. WorkManager posts it and removes it again on its
    // own schedule, asynchronously, so it must never be NOTIFICATION_ID: nothing could order those
    // writes against the ownership scheme's, and a late one would replace or remove its content.
    const val FOREGROUND_NOTIFICATION_ID = 1451

    // A missing permission is a fact about the install, not about the start work NOTIFICATION_ID
    // is rendered from, so it has an id of its own that no render replaces or removes.
    private const val PERMISSION_NOTIFICATION_ID = 1452
    private const val START_NOTICE_NOTIFICATION_ID = 1453
    private const val CHANNEL_ID = "AdbStartWorker"

    /** On the swipe of a "not answered" notice, which then stays dismissed. */
    internal const val EXTRA_SWIPED_NOTICE = "af.shizuku.manager.extra.SWIPED_NOTICE"
    internal const val EXTRA_NOTICE_STAMP = "af.shizuku.manager.extra.NOTICE_STAMP"

    private const val WORK_TIMEOUT_S = 10L
    private const val RECEIVER_DEADLINE_MS = 8_000L

    fun start(
        context: Context,
        forceStart: Boolean = false,
    ) {
        if (!forceStart &&
            (
                UserHandleCompat.myUserId() > 0 ||
                    ShizukuStateMachine.isRunning() ||
                    ShizukuStateMachine.get() == ShizukuStateMachine.State.STARTING
            )
        ) {
            return
        }

        // A pinned method (Settings > Starting Shizuku+) wins over the recorded mode; Automatic
        // keeps using the recorded one.
        val pinned = StartPlanner.preferenceOf(ShizukuSettings.getPreferredStartMethod())
        val rootMode = if (pinned != null) pinned == StartMethod.ROOT else ShizukuSettings.getLastLaunchMode() == LaunchMethod.ROOT

        // A connection is already holding adbd's "Allow USB debugging?" dialog open; any new
        // connection would queue another dialog (and enqueue() would cancel the waiting worker).
        if (!rootMode && AdbAuthWait.isWaiting()) {
            Timber.tag(AppConstants.TAG).i("Start skipped: waiting for the adbd authorisation dialog to be answered")
            return
        }

        // One dialog per boot or explicit start: once a dialog has gone unanswered, background
        // triggers (QUICKBOOT_POWERON, the Tasker/Locale plugin) and the
        // watchdog must not be able to raise a fresh dialog every 300 s. Explicit paths pass
        // forceStart or clear the marker first (boot, token-authenticated broadcast,
        // the notification's "Attempt now").
        if (!forceStart && !rootMode && AdbAuthWait.isUnanswered()) {
            Timber.tag(AppConstants.TAG).i("Start skipped: adbd authorisation dialog went unanswered; waiting for an explicit start")
            refreshNotification(context)
            return
        }

        if (pinned != null) {
            startPinned(context, pinned, forceStart)
        } else if (ShizukuSettings.getLastLaunchMode() == LaunchMethod.ROOT) {
            // Off the caller's thread: Watchdog, the boot receiver and the automation receivers
            // call this on main, and building the root shell (an su prompt, a slow Magisk or
            // KernelSU) then ran the starter synchronously there. One thread also keeps two
            // root starts from running at once.
            val app = context.applicationContext
            rootStarts.execute { rootStart(app, forceStart) }
        } else if (ShizukuSettings.getLastLaunchMode() == LaunchMethod.ADB) {
            if (af.shizuku.manager.utils.SettingsHelper
                    .canToggleAdb(context)
            ) {
                AdbStartWorker.enqueue(context, explicit = forceStart)
            } else {
                // Fallback: if TCP mode or force-start WADB is enabled, or an ADB TCP/saved port is active,
                // AdbStartWorker can connect without WRITE_SECURE_SETTINGS and auto-regrant it.
                if (ShizukuSettings.getTcpMode() ||
                    ShizukuSettings.isForceStartWadbEnabled() ||
                    ShizukuSettings.getLastPort() > 0 ||
                    af.shizuku.manager.utils.EnvironmentUtils
                        .getAdbTcpPort() > 0
                ) {
                    AdbStartWorker.enqueue(context, explicit = forceStart)
                } else {
                    showPermissionErrorNotification(context)
                }
            }
        } else {
            // Nothing was recorded yet. Someone who set up wireless debugging gets that again;
            // root is only the pick when there is no usable ADB path.
            val app = context.applicationContext
            val adbUsable =
                ShizukuSettings.getTcpMode() ||
                    af.shizuku.manager.utils.EnvironmentUtils
                        .getAdbTcpPort() > 0 ||
                    af.shizuku.manager.utils.SettingsHelper
                        .hasWriteSecureSettings(context)
            val adbSetUp = ShizukuSettings.getLastPort() > 0 || ShizukuSettings.getTcpMode()
            val rooted =
                af.shizuku.manager.utils.EnvironmentUtils
                    .isRooted()
            if (adbSetUp && adbUsable) {
                Timber.tag(AppConstants.TAG).i("Unknown launch mode, ADB was set up: starting over ADB")
                AdbStartWorker.enqueue(context, explicit = forceStart)
            } else if (rooted) {
                Timber.tag(AppConstants.TAG).i("Unknown launch mode, falling back to Root start")
                rootStarts.execute { rootStart(app, forceStart) }
            } else if (adbUsable) {
                Timber.tag(AppConstants.TAG).i("Unknown launch mode, falling back to ADB start")
                AdbStartWorker.enqueue(context, explicit = forceStart)
            } else {
                Timber.tag(AppConstants.TAG).w("Background start not supported")
            }
        }
    }

    /** Background availability of each method; Computer needs a person, so it is never in here. */
    private fun backgroundMethods(context: Context): Set<StartMethod> {
        val set = mutableSetOf<StartMethod>()
        if (af.shizuku.manager.utils.EnvironmentUtils
                .isRooted() ||
            ShizukuSettings.getLastLaunchMode() == LaunchMethod.ROOT
        ) {
            set += StartMethod.ROOT
        }
        if (af.shizuku.manager.utils.SettingsHelper
                .canToggleAdb(context) ||
            ShizukuSettings.getTcpMode() ||
            ShizukuSettings.isForceStartWadbEnabled() ||
            ShizukuSettings.getLastPort() > 0 ||
            af.shizuku.manager.utils.EnvironmentUtils
                .getAdbTcpPort() > 0
        ) {
            set += StartMethod.WIRELESS_ADB
        }
        return set
    }

    /** Starts with the method the user pinned. An unavailable one is reported, never swapped for another. */
    private fun startPinned(
        context: Context,
        pinned: StartMethod,
        forceStart: Boolean,
    ) {
        val app = context.applicationContext
        val plan = StartPlanner.plan(pinned, null, false, backgroundMethods(context))
        when (plan.method) {
            StartMethod.ROOT -> rootStarts.execute { rootStart(app, forceStart) }
            StartMethod.WIRELESS_ADB -> AdbStartWorker.enqueue(context, explicit = forceStart)
            else -> {
                Timber.tag(AppConstants.TAG).w("Preferred start method %s is not available; not starting", pinned)
                val name =
                    af.shizuku.manager.home.StartAdaptiveViewHolder
                        .nameOf(app, pinned)
                showStartNotice(
                    app,
                    R.string.start_notice_unavailable_title,
                    if (pinned == StartMethod.COMPUTER) {
                        app.getString(R.string.start_notice_computer_text)
                    } else {
                        app.getString(R.string.start_notice_unavailable_text, name)
                    },
                )
            }
        }
    }

    private fun showStartNotice(
        context: Context,
        titleRes: Int,
        text: String,
    ) {
        if (!ShizukuSettings.isNotificationSystemEnabled()) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(context)
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_icon)
                .setContentTitle(context.getString(titleRes))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setSilent(true)
                .setAutoCancel(true)
                .build()
        nm.notify(START_NOTICE_NOTIFICATION_ID, notification)
    }

    /** Symmetric with [start]: stops a running service. Shared by the manual STOP broadcast
     *  receiver and the Tasker/Locale plugin's fire receiver. */
    fun stop() {
        if (!ShizukuStateMachine.isRunning()) return
        // A deliberate stop (manual broadcast or automation): Watchdog and reconnect leave it.
        af.shizuku.manager.utils.UserStopFlag
            .mark()
        ShizukuStateMachine.set(ShizukuStateMachine.State.STOPPING)
        runCatching { Shizuku.exit() }
            .onFailure { Timber.tag(AppConstants.TAG).w(it, "Shizuku.exit failed") }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.wadb_notification_title),
                    NotificationManager.IMPORTANCE_LOW,
                )
            nm.createNotificationChannel(channel)
        }
    }

    private fun cancelPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, NotifCancelReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * For [FOREGROUND_NOTIFICATION_ID] only. The prompt and notice stay in [NOTIFICATION_ID]; this
     * one just keeps the worker alive while it waits for an unlock, so it has no restore or
     * "Attempt now" of its own.
     */
    fun buildForegroundNotification(context: Context): Notification {
        ensureChannel(context)
        return NotificationCompat
            .Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_icon)
            .setContentTitle(context.getString(R.string.wadb_notification_title))
            .setOngoing(true)
            .setSilent(true)
            .addAction(R.drawable.ic_notification_close_24, context.getString(android.R.string.cancel), cancelPendingIntent(context))
            .build()
    }

    private fun buildNotification(
        context: Context,
        msg: String? = null,
        notice: Boolean = false,
        noticeStamp: Long = 0L,
        attemptLabel: Int = R.string.wadb_notification_attempt_now,
    ): Notification {
        ensureChannel(context)
        val cancelPendingIntent = cancelPendingIntent(context)

        // An activity, not a broadcast, so that tapping it collapses the shade and the dialog this
        // start raises is not hidden behind it. Cancel raises nothing and stays a broadcast; the
        // content tap already opens an activity.
        val attemptNowIntent =
            Intent(context, NotifAttemptActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        val attemptNowPendingIntent =
            PendingIntent.getActivity(
                context,
                0,
                attemptNowIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        // A request code of its own, so a notice's swipe can never carry another rendering's extra.
        // A notice's swipe names the marker it was shown for (in the data URI, so each marker has
        // an intent of its own that a later notice cannot rewrite), and dismisses only that one.
        val restoreIntent = Intent(context, NotifRestoreReceiver::class.java).putExtra(EXTRA_SWIPED_NOTICE, notice)
        if (notice) {
            restoreIntent.setData(android.net.Uri.parse("shizuku-start-notice:$noticeStamp")).putExtra(EXTRA_NOTICE_STAMP, noticeStamp)
        }
        val restorePendingIntent =
            PendingIntent.getBroadcast(
                context,
                if (notice) 1 else 0,
                restoreIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val wifiIntent = SettingsPage.InternetPanel.buildIntent(context)
        val wifiPendingIntent =
            PendingIntent.getActivity(
                context,
                0,
                wifiIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val nb = NotificationCompat.Builder(context, CHANNEL_ID)

        // BigTextStyle so a long message is readable in full when expanded.
        if (msg != null) nb.setContentText(msg).setStyle(NotificationCompat.BigTextStyle().bigText(msg))

        return nb
            .setSmallIcon(R.drawable.ic_notification_icon)
            .setContentTitle(context.getString(R.string.wadb_notification_title))
            .setOngoing(true)
            .setSilent(true)
            // Re-posted as its text changes (the prompt's "Ask again" times): never alert again.
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_notification_server_restart, context.getString(attemptLabel), attemptNowPendingIntent)
            .addAction(R.drawable.ic_notification_close_24, context.getString(android.R.string.cancel), cancelPendingIntent)
            .setDeleteIntent(restorePendingIntent)
            .setContentIntent(wifiPendingIntent)
            .build()
    }

    // NOTIFICATION_ID is rendered from state and never written by events: WorkManager's WorkInfo
    // for the unique start work (what is queued or running, and the running worker's progress),
    // AdbAuthWait's held prompt, and its durable unanswered marker. Every render and every enqueue
    // decision runs on this one thread, which is the lock that orders them; it blocks on WorkManager
    // futures, which the main thread must never do.
    private val serial =
        Executors.newSingleThreadExecutor { r -> Thread(r, "adb-start-notification").apply { isDaemon = true } }
    private val rootStarts =
        Executors.newSingleThreadExecutor { r -> Thread(r, "root-start").apply { isDaemon = true } }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val observing = AtomicBoolean(false)

    // One plain refresh waiting on [serial] stands for any number of requests: each render reads
    // current state, so queueing more would only make a broadcast wait behind redundant reads.
    private val refreshQueued = AtomicBoolean(false)
    private val awaitingUnlock = AtomicBoolean(false)
    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    // WorkManager's database is credential-encrypted. Touching WorkManager before the first
    // unlock initialises it against storage it cannot open, and it never repeats the start-up
    // cleanup it skipped, so an interrupted request would look RUNNING for the life of the process.
    private fun unlocked(app: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
        val um = app.getSystemService(android.os.UserManager::class.java)
        if (um == null || um.isUserUnlocked) return true
        if (awaitingUnlock.compareAndSet(false, true)) {
            runCatching {
                val receiver =
                    object : android.content.BroadcastReceiver() {
                        override fun onReceive(
                            context: Context,
                            intent: android.content.Intent,
                        ) {
                            runCatching { app.unregisterReceiver(this) }
                            awaitingUnlock.set(false)
                            refreshNotification(app)
                        }
                    }
                androidx.core.content.ContextCompat.registerReceiver(
                    app,
                    receiver,
                    android.content.IntentFilter(android.content.Intent.ACTION_USER_UNLOCKED),
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            }.onFailure { awaitingUnlock.set(false) }
        }
        return false
    }

    private fun rootStart(context: Context) {
        if (!Shell.getShell().isRoot) {
            //NotificationHelper.notify(context, AppConstants.NOTIFICATION_ID_STATUS, AppConstants.NOTIFICATION_CHANNEL_STATUS, R.string.notification_service_start_no_root)
            Shell.getCachedShell()?.close()
            return
        }

        try {
            ShizukuStateMachine.set(ShizukuStateMachine.State.STARTING)
            val result = Shell.cmd(Starter.internalCommand).exec()
            if (!result.isSuccess) {
                // libsu doesn't throw on a non-zero exit. Without this check the state machine is
                // left in STARTING, which update() preserves indefinitely while the binder is dead —
                // so the watchdog (which only reacts to CRASHED) never retries and the UI shows a
                // perpetual "Starting…".
                Timber.tag(AppConstants.TAG).e("Root starter exited with code ${result.code}")
                recoverFromFailedStart()
                tryFallbackToAdbFromRoot(context, forceStart)
            }
        } catch (e: Exception) {
            Timber.tag(AppConstants.TAG).e(e, "Failed to start Shizuku with root")
            recoverFromFailedStart()
            tryFallbackToAdbFromRoot(context, forceStart)
        }
    }

    private fun tryFallbackToAdbFromRoot(
        context: Context,
        forceStart: Boolean,
    ) {
        if (ShizukuStateMachine.isRunning()) return
        if (!ShizukuSettings.isRootToAdbFallbackEnabled()) return
        val canTryAdb =
            af.shizuku.manager.utils.SettingsHelper
                .canToggleAdb(context) ||
                ShizukuSettings.getTcpMode() ||
                af.shizuku.manager.utils.EnvironmentUtils
                    .getAdbTcpPort() > 0
        if (canTryAdb && (forceStart || !AdbAuthWait.isUnanswered()) && !AdbAuthWait.isWaiting()) {
            Timber.tag(AppConstants.TAG).i("Root start failed; falling back to Wireless ADB")
            runCatching {
                af.shizuku.manager.database.ActivityLogManager.log(
                    "Shizuku",
                    context.packageName,
                    "Connection: Root start failed; falling back to Wireless ADB",
                )
            }
            showStartNotice(
                context.applicationContext,
                R.string.start_notice_fallback_title,
                context.getString(R.string.start_notice_fallback_text, context.getString(R.string.start_method_root), context.getString(R.string.start_method_wadb)),
            )
            AdbStartWorker.enqueue(context, explicit = forceStart)
        }
    }

    /** Clears a stuck STARTING state after a failed start attempt, then re-detects: if a previous
     *  server instance is actually still alive, settle() flips the state back to RUNNING. */
    private fun recoverFromFailedStart() {
        ShizukuStateMachine.settle()
    }

    private fun showPermissionErrorNotification(context: Context) {
        if (!af.shizuku.manager.ShizukuSettings
                .isNotificationSystemEnabled()
        ) {
            return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(context)

        val webpageIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ShiroiKuma0/shiroikuma-shizuku/wiki#shizuku-isnt-starting-on-boot-for-me"))
        val pendingWebpageIntent = PendingIntent.getActivity(
            context, 0, webpageIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val msg = context.getString(R.string.wadb_permission_error_notification_content)

        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_icon)
                .setContentTitle(context.getString(R.string.wadb_permission_error_notification_title))
                .setContentText(msg)
                .setSilent(true)
                .setContentIntent(pendingWebpageIntent)
                .setStyle(NotificationCompat.BigTextStyle().bigText(msg))
                .build()

        nm.notify(PERMISSION_NOTIFICATION_ID, notification)
    }
}
