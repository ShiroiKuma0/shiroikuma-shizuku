package af.shizuku.manager

import af.shizuku.manager.home.ChangelogDialogFragment
import af.shizuku.manager.home.HomeActivity
import af.shizuku.manager.shiroikuma.ShiroikumaChangelog
import af.shizuku.manager.shiroikuma.showHouse
import af.shizuku.manager.utils.ShizukuStateMachine
import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class MainActivity : HomeActivity() {
    // FORK: the access to all files is asked for at every start by hand
    private val fileAccess = af.shizuku.manager.shiroikuma.files.SkFileAccess(this)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) fileAccess.look()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        try {
            Timber.d("Calling super.onCreate")
            super.onCreate(savedInstanceState)

            // Check for previous crashes and offer to report. Crash reporting is entirely
            // manual in this fork — nothing is sent anywhere — so this is gated only on the
            // developer switch, which keeps it out of the general-purpose UI.
            if (af.shizuku.manager.utils.CrashHandler
                    .getLastCrashReport(this) != null
            ) {
                if (ShizukuSettings.isVectorEnabled()) {
                    showCrashReportDialog()
                }
            }

            // Auto-restore settings if a force-update or migration backup exists before checking onboarding
            markRestoreCheckedForExistingInstall()

            val currentCode =
                try {
                    packageManager.getPackageInfo(packageName, 0).versionCode
                } catch (_: Exception) {
                    BuildConfig.VERSION_CODE
                }
            val lastSeenOnboardingVersion = ShizukuSettings.getLastSeenOnboardingVersion()

            Timber.d("Checking onboarding status: lastSeen=$lastSeenOnboardingVersion, current=$currentCode")
            // Onboarding is for new installs only. People updating get What's New below instead:
            // sending them through onboarding's "new features" pages on every update finished this
            // activity before the changelog could show, and marked that version's changelog seen.
            // The feature tour stays reachable from What's New and About.
            val isExistingUser =
                ShizukuSettings.isOnboardingSeen() ||
                    ShizukuSettings.isReturningUser() ||
                    ShizukuSettings.getLastSeenChangelogVersion() != -1 ||
                    ShizukuSettings.getLastLaunchMode() != ShizukuSettings.LaunchMethod.UNKNOWN ||
                    ShizukuStateMachine.isRunning()
            if (!isExistingUser) {
                startActivity(Intent(this, af.shizuku.manager.onboarding.OnboardingActivity::class.java))
                finish()
                return
            }
            if (!ShizukuSettings.isOnboardingSeen()) ShizukuSettings.setOnboardingSeen()
            if (lastSeenOnboardingVersion < currentCode) ShizukuSettings.setLastSeenOnboardingVersion(currentCode)

            // Show what's new after an update, off its own last-seen key.
            checkAndShowChangelog { fileAccess.started(restored = savedInstanceState != null) }

            Timber.d("MainActivity onCreate complete")
        } catch (e: Exception) {
            Timber.e(e, "Crash in MainActivity.onCreate")
            throw e
        }
    }

    override fun onStart() {
        try {
            super.onStart()
            // Update state machine on app start
            ShizukuStateMachine.update()
            // Self-heal the AICore+ accessibility service if an OEM power manager disabled it
            // while the app was backgrounded but the user still has the feature on (#320).
            af.shizuku.manager.automation.AICoreAccessibilityHealer
                .reenableIfNeeded(this)
        } catch (e: Exception) {
            Timber.e(e, "Error in onStart")
            throw e
        }
    }

    // Restoring a backup is the user's choice, made on the onboarding welcome page. An install
    // past onboarding already has its own settings: mark it so its reinstall copy is kept current.
    private fun markRestoreCheckedForExistingInstall() {
        if (ShizukuSettings.isOnboardingSeen() &&
            !af.shizuku.manager.utils.SettingsBackupManager
                .isRestoreChecked()
        ) {
            af.shizuku.manager.utils.SettingsBackupManager
                .markRestoreChecked()
            af.shizuku.manager.update.UpdateInstaller
                .deleteAllBackupCopies(this)
        }
    }

    /**
     * Shows "What's New" once per version bump, from the changelog bundled in the APK.
     *
     * FORK: this used to fetch GitHub release notes for a tag built as `"v" + <version part>` —
     * upstream's tag convention. Our tags carry no `v` and are the full fork versionName, so the
     * request 404'd every time and the dialog fell back to "couldn't load the release notes" on
     * every single update. Fixing the tag alone would not have helped: 白い熊 installs every build
     * and only some are published, so an unpublished build has no release to fetch. The changelog
     * is now generated into `assets/changelog.md` at build time (see [ShiroikumaChangelog]), which
     * also means the dialog costs no network request at all.
     */
    private fun checkAndShowChangelog(then: () -> Unit) {
        val currentCode =
            try {
                packageManager.getPackageInfo(packageName, 0).versionCode
            } catch (_: Exception) {
                0
            }
        val lastSeenCode = ShizukuSettings.getLastSeenChangelogVersion()
        if (currentCode <= lastSeenCode) return then()

        lifecycleScope.launch {
            val notes =
                withContext(Dispatchers.IO) {
                    try {
                        ShiroikumaChangelog.sectionFor(this@MainActivity, BuildConfig.VERSION_NAME)
                    } catch (e: Exception) {
                        Timber.tag("MainActivity").w(e, "Failed to read bundled changelog")
                        null
                    }
                }

            // Mark seen either way — a build whose asset somehow has no section for it shouldn't
            // re-prompt on every cold start; the dialog's fallback message covers that case once.
            ShizukuSettings.setLastSeenChangelogVersion(currentCode)

            if (isFinishing || isDestroyed || supportFragmentManager.isStateSaved) return@launch
            try {
                ChangelogDialogFragment
                    .newInstance(notes, BuildConfig.VERSION_NAME)
                    .show(supportFragmentManager, ChangelogDialogFragment.TAG)
            } catch (e: Exception) {
                Timber.e(e, "Failed to show changelog dialog")
            }
            then()
        }
    }

    private fun showCrashReportDialog() {
        // The crash file on disk is the only record; this dialog lets it be shared as a
        // human-readable report. It is optional — if the themed context is unavailable
        // (e.g. theme mismatch on old ROM) we silently clear the crash file and move on.
        try {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.manual_report_title)
                .setMessage(R.string.crash_detected_dialog_message)
                .setPositiveButton(R.string.manual_report_button_github) { _, _ ->
                    lifecycleScope.launch {
                        af.shizuku.manager.utils.CrashReporter
                            .shareAsFile(this@MainActivity)
                        af.shizuku.manager.utils.CrashHandler
                            .clearLastCrash(this@MainActivity)
                    }
                }.setNegativeButton(R.string.crash_detected_dialog_ignore) { _, _ ->
                    af.shizuku.manager.utils.CrashHandler
                        .clearLastCrash(this)
                }.showHouse()
        } catch (e: Exception) {
            Timber.e(e, "showCrashReportDialog failed — clearing crash file silently")
            af.shizuku.manager.utils.CrashHandler
                .clearLastCrash(this)
        }
    }
}
