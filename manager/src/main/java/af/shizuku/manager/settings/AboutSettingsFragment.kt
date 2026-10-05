package af.shizuku.manager.settings

import af.shizuku.manager.BuildConfig
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.backup.BackupKeyUnavailableException
import af.shizuku.manager.backup.BackupRestoreManager
import af.shizuku.manager.backup.CryptoUtils
import af.shizuku.manager.home.ChangelogDialogFragment
import af.shizuku.manager.security.BiometricLock
import af.shizuku.manager.update.UpdateChecker
import af.shizuku.manager.update.UpdateDialogHelper
import af.shizuku.manager.update.UpdateManager
import af.shizuku.manager.shiroikuma.ShiroikumaChangelog
import af.shizuku.manager.shiroikuma.ShiroikumaToast
import af.shizuku.manager.shiroikuma.showHouse
import af.shizuku.manager.utils.CustomTabsHelper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.lifecycle.lifecycleScope
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.TwoStatePreference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import timber.log.Timber
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import javax.crypto.AEADBadTagException

class AboutSettingsFragment : BaseSettingsFragment() {
    companion object {
        private const val TAG = "AboutSettingsFragment"
        private const val KEY_CHECK_FOR_UPDATE = "check_for_update"
        private const val RELEASES_URL = "https://github.com/ShiroiKuma0/shiroikuma-shizuku/releases"
    }

    private val updateManager: UpdateManager by inject()
    private var versionClickCount = 0
    private var isCheckingForUpdate = false
    private var checkingDatabase = false

    private fun backupErrorMessage(
        prefix: String,
        e: Exception,
    ): String =
        when (e) {
            is KeyPermanentlyInvalidatedException ->
                "$prefix: your device's screen lock or biometrics changed since this backup's " +
                    "encryption key was created, which permanently invalidates it by design. " +
                    if (prefix == "Restore failed") {
                        "This backup can no longer be decrypted."
                    } else {
                        "Please try again to generate a new key."
                    }
            is BackupKeyUnavailableException -> "$prefix: ${e.message}"
            is AEADBadTagException ->
                "$prefix: this backup could not be decrypted. It was most likely created by a different " +
                    "installation of 白い熊 雫 — backups are encrypted per-install and can't be restored " +
                    "after reinstalling or clearing the app's data."
            else -> "$prefix: ${e.message ?: e.javaClass.simpleName}"
        }

    private val createPlainBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = requireContext()
            try {
                val payload = BackupRestoreManager.createPlainBackupPayload(ctx)
                ctx.contentResolver.openOutputStream(uri)?.use { os ->
                    OutputStreamWriter(os, Charsets.UTF_8).use { it.write(payload) }
                }
                ShiroikumaToast.show(ctx, R.string.backup_plain_exported, Toast.LENGTH_LONG)
            } catch (e: Exception) {
                ShiroikumaToast.show(ctx, ctx.getString(R.string.backup_failed_generic, e.message), Toast.LENGTH_LONG)
            }
        }

    private val createBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = requireContext()
            val lock = BiometricLock(requireActivity())
            val useAuth = lock.canAuthenticate(ctx)

            if (!useAuth) {
                try {
                    val cipher = CryptoUtils.getCipherForEncryption(userAuthRequired = false)
                    val payload = BackupRestoreManager.createBackupPayload(ctx, cipher)
                    ctx.contentResolver.openOutputStream(uri)?.use { os ->
                        OutputStreamWriter(os, Charsets.UTF_8).use { it.write(payload) }
                    }
                    ShiroikumaToast.show(ctx, R.string.backup_exported_success, Toast.LENGTH_SHORT)
                } catch (e: Exception) {
                    ShiroikumaToast.show(ctx, backupErrorMessage("Backup failed", e), Toast.LENGTH_LONG)
                }
                return@registerForActivityResult
            }

            try {
                val cipher = CryptoUtils.getCipherForEncryption(userAuthRequired = true)
                lock.authenticate(onSuccess = { crypto ->
                    try {
                        val payload = BackupRestoreManager.createBackupPayload(ctx, crypto?.cipher ?: cipher)
                        ctx.contentResolver.openOutputStream(uri)?.use { os ->
                            OutputStreamWriter(os, Charsets.UTF_8).use { it.write(payload) }
                        }
                        ShiroikumaToast.show(ctx, R.string.backup_exported_success, Toast.LENGTH_SHORT)
                    } catch (e: Exception) {
                        ShiroikumaToast.show(ctx, backupErrorMessage("Backup failed", e), Toast.LENGTH_LONG)
                    }
                }, onError = { errCode ->
                    ShiroikumaToast.show(ctx, ctx.getString(R.string.backup_auth_failed, errCode), Toast.LENGTH_SHORT)
                }, crypto = BiometricPrompt.CryptoObject(cipher))
            } catch (e: Exception) {
                ShiroikumaToast.show(ctx, ctx.getString(R.string.backup_failed_generic, e.message), Toast.LENGTH_LONG)
            }
        }

    private val restoreBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = requireContext()
            val lock = BiometricLock(requireActivity())
            val useAuth = lock.canAuthenticate(ctx)

            try {
                val payload =
                    ctx.contentResolver.openInputStream(uri)?.use { `is` ->
                        InputStreamReader(`is`, Charsets.UTF_8).readText()
                    } ?: return@registerForActivityResult

                if (!BackupRestoreManager.isEncrypted(payload)) {
                    try {
                        BackupRestoreManager.restoreFromPlainPayload(ctx, payload)
                        onRestoreSuccess()
                    } catch (e: Exception) {
                        ShiroikumaToast.show(ctx, ctx.getString(R.string.restore_failed_generic, e.message), Toast.LENGTH_LONG)
                    }
                    return@registerForActivityResult
                }

                val iv = BackupRestoreManager.extractIv(payload)

                if (!useAuth) {
                    try {
                        val cipher = CryptoUtils.getCipherForDecryption(iv, userAuthRequired = false)
                        BackupRestoreManager.restoreFromPayload(ctx, payload, cipher)
                        onRestoreSuccess()
                    } catch (e: Exception) {
                        ShiroikumaToast.show(ctx, backupErrorMessage("Restore failed", e), Toast.LENGTH_LONG)
                    }
                    return@registerForActivityResult
                }

                val cipher = CryptoUtils.getCipherForDecryption(iv, userAuthRequired = true)
                lock.authenticate(onSuccess = { crypto ->
                    try {
                        BackupRestoreManager.restoreFromPayload(ctx, payload, crypto?.cipher ?: cipher)
                        onRestoreSuccess()
                    } catch (e: Exception) {
                        ShiroikumaToast.show(ctx, backupErrorMessage("Restore failed", e), Toast.LENGTH_LONG)
                    }
                }, onError = { errCode ->
                    ShiroikumaToast.show(ctx, ctx.getString(R.string.backup_auth_failed, errCode), Toast.LENGTH_SHORT)
                }, crypto = BiometricPrompt.CryptoObject(cipher))
            } catch (e: Exception) {
                ShiroikumaToast.show(ctx, ctx.getString(R.string.restore_failed_generic, e.message), Toast.LENGTH_LONG)
            }
        }

    override fun getTitle(): CharSequence? = getString(R.string.settings_about)

    override fun onCreateSettingsPreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        setPreferencesFromResource(R.xml.settings_about, rootKey)
        val context = requireContext()

        val navDevOptions = findPreference<Preference>("nav_developer_options")
        navDevOptions?.setAvailable(ShizukuSettings.isDevOptionsUnlocked())

        findPreference<Preference>("version")?.apply {
            setCustomSummary(BuildConfig.VERSION_NAME)
            setOnPreferenceClickListener {
                if (ShizukuSettings.isVectorEnabled()) {
                    ShiroikumaToast.show(context, R.string.settings_developer_options_revealed, Toast.LENGTH_SHORT)
                    return@setOnPreferenceClickListener true
                }

                versionClickCount++
                if (versionClickCount >= 7) {
                    ShizukuSettings.setDevOptionsUnlocked(true)
                    SettingsSearchEngine.reset()
                    navDevOptions?.let { setChildAvailable(it, true) }
                    ShiroikumaToast.show(context, R.string.settings_developer_options_revealed, Toast.LENGTH_SHORT)
                    versionClickCount = 0
                } else if (versionClickCount > 2) {
                    ShiroikumaToast.show(context, context.getString(R.string.settings_developer_options_click_more, 7 - versionClickCount), Toast.LENGTH_SHORT)
                }
                true
            }
        }

        setupUpdateCardPreference()

        // Fork: the bundled changelog, not upstream's GitHub release list — it is generated into
        // assets at build time (see ShiroikumaChangelog), covers every build including unpublished
        // ones, and costs no network request.
        findPreference<Preference>("changelog")?.setOnPreferenceClickListener {
            val activity = activity as? androidx.fragment.app.FragmentActivity ?: return@setOnPreferenceClickListener true
            activity.lifecycleScope.launch {
                val notes =
                    withContext(Dispatchers.IO) {
                        try {
                            ShiroikumaChangelog.full(activity)
                        } catch (e: Exception) {
                            Timber.w(e, "Failed to read bundled changelog")
                            null
                        }
                    }
                if (isAdded && !isDetached) {
                    ChangelogDialogFragment
                        .newInstance(notes, BuildConfig.VERSION_NAME)
                        .show(activity.supportFragmentManager, ChangelogDialogFragment.TAG)
                }
            }
            true
        }

        findPreference<Preference>("feature_tour")?.setOnPreferenceClickListener {
            val intent =
                Intent(requireContext(), af.shizuku.manager.onboarding.OnboardingActivity::class.java).apply {
                    putExtra(af.shizuku.manager.onboarding.OnboardingActivity.EXTRA_NEW_FEATURES_ONLY, true)
                }
            startActivity(intent)
            true
        }

        findPreference<Preference>("source_code")?.setOnPreferenceClickListener {
            CustomTabsHelper.launchUrlOrCopy(context, "https://github.com/ShiroiKuma0/shiroikuma-shizuku")
            true
        }

        findPreference<Preference>(ShizukuSettings.Keys.KEY_HELP)?.setOnPreferenceClickListener {
            CustomTabsHelper.launchUrlOrCopy(context, context.getString(R.string.help_url))
            true
        }

        findPreference<Preference>(ShizukuSettings.Keys.KEY_REPORT_BUG)?.setOnPreferenceClickListener {
            BugReportDialog().show(parentFragmentManager, "BugReportDialog")
            true
        }

        findPreference<Preference>("open_source_licenses")?.setOnPreferenceClickListener {
            CustomTabsHelper.launchUrlOrCopy(requireContext(), "https://github.com/ShiroiKuma0/shiroikuma-shizuku/blob/custom/OPEN_SOURCE_LICENSES.md")
            true
        }

        val backupSettingsPref = findPreference<Preference>("backup_settings")
        backupSettingsPref?.setOnPreferenceClickListener {
            val dateStr = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.backup_export_title)
                .setItems(
                    arrayOf(
                        getString(R.string.backup_type_encrypted),
                        getString(R.string.backup_type_plain),
                    ),
                ) { _, which ->
                    try {
                        when (which) {
                            0 -> createBackupLauncher.launch("shiroikuma-shizuku_settings_$dateStr.json")
                            1 -> createPlainBackupLauncher.launch("shiroikuma-shizuku_settings_plain_$dateStr.json")
                        }
                    } catch (_: android.content.ActivityNotFoundException) {
                        ShiroikumaToast.show(requireContext(), R.string.backup_no_file_manager_save, Toast.LENGTH_LONG)
                    }
                }.showHouse()
            true
        }

        val restoreSettingsPref = findPreference<Preference>("restore_settings")
        restoreSettingsPref?.setOnPreferenceClickListener {
            try {
                restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
            } catch (_: android.content.ActivityNotFoundException) {
                ShiroikumaToast.show(requireContext(), R.string.backup_no_file_manager_open, Toast.LENGTH_LONG)
            }
            true
        }

        applyBackupCategoryVisibility()
    }

    override fun onResume() {
        super.onResume()
        updateLastCheckSummary()
        applyBackupCategoryVisibility()
    }

    private fun applyBackupCategoryVisibility() {
        val hide = ShizukuSettings.isHideBackupSettingsEnabled()
        findPreference<af.shizuku.manager.settings.CollapsiblePreferenceCategory>("category_backup")
            ?.isVisible = !hide
    }

    private fun onRestoreSuccess() {
        if (!isAdded) return
        ShiroikumaToast.show(requireContext(), R.string.backup_restored_success, Toast.LENGTH_SHORT)
        Snackbar
            .make(
                requireView(),
                R.string.backup_restored_restart_hint,
                Snackbar.LENGTH_LONG,
            ).setAction(R.string.backup_restored_restart_now) {
                requireActivity().recreate()
            }.show()
    }

    private fun setupAutoUpdatePreference() {
        val pref = findPreference<TwoStatePreference>(KEY_AUTO_UPDATE) ?: return
        pref.isChecked = ShizukuSettings.isAutoUpdateEnabled()
        pref.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            ShizukuSettings.setAutoUpdateEnabled(enabled)
            pref.isChecked = enabled
            if (!enabled) {
                findPreference<TwoStatePreference>(KEY_AUTO_INSTALL)?.isChecked = false
                ShizukuSettings.setAutoInstallEnabled(false)
            }
            false
        }

        findPreference<ConnectedButtonGroupPreference>(KEY_UPDATE_CHANNEL)?.let { channelPref ->
            channelPref.setOnPreferenceChangeListener { _, newValue ->
                if (newValue != "dev") return@setOnPreferenceChangeListener true
                // Dev builds can be unstable: only switch once the user confirms.
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.update_channel_dev_warning_title)
                    .setMessage(R.string.update_channel_dev_warning_message)
                    .setPositiveButton(R.string.update_channel_dev) { _, _ ->
                        channelPref.value = "dev"
                    }.setNegativeButton(android.R.string.cancel, null)
                    .show()
                false
            }
        }

        // Off / Check / Install stands in for the auto-check and auto-install switches; those keys
        // stay the source of truth for the update checker and the background worker.
        val intervalPref = findPreference<Preference>(ShizukuSettings.Keys.KEY_UPDATE_CHECK_INTERVAL)
        findPreference<ConnectedButtonGroupPreference>("update_mode")?.apply {
            value =
                when {
                    !ShizukuSettings.isAutoUpdateEnabled() -> "off"
                    ShizukuSettings.isAutoInstallEnabled() -> "install"
                    else -> "check"
                }
            intervalPref?.isEnabled = value != "off"
            setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as String
                if (mode == "install" && !updateManager.canRequestPackageInstalls()) {
                    showPermissionRequiredDialog()
                    return@setOnPreferenceChangeListener false
                }
                ShizukuSettings.setAutoUpdateEnabled(mode != "off")
                ShizukuSettings.setAutoInstallEnabled(mode == "install")
                intervalPref?.isEnabled = mode != "off"
                af.shizuku.manager.worker.UpdateCheckWorker
                    .schedule(requireContext().applicationContext)
                true
            }
        }

        intervalPref?.setOnPreferenceChangeListener { _, _ ->
            view?.post {
                af.shizuku.manager.worker.UpdateCheckWorker
                    .schedule(requireContext().applicationContext)
            }
            true
        }

        findPreference<Preference>("update_app_database")?.let { pref ->
            updateDatabaseSummary(pref)
            pref.setOnPreferenceClickListener {
                if (checkingDatabase) return@setOnPreferenceClickListener true
                view?.let { HapticUtils.segmentTick(it) }
                checkingDatabase = true
                pref.summary = getString(R.string.settings_update_app_database_checking)
                lifecycleScope.launch {
                    val result =
                        af.shizuku.manager.worker.RemoteDbSyncWorker
                            .sync()
                    checkingDatabase = false
                    if (!isAdded) return@launch
                    updateDatabaseSummary(pref)
                    when (result) {
                        is af.shizuku.manager.worker.RemoteDbSyncWorker.Companion.SyncResult.Updated -> {
                            view?.let { HapticUtils.success(it) }
                            notifyUser(resources.getQuantityString(R.plurals.settings_update_app_database_updated, result.apps, result.apps))
                        }
                        af.shizuku.manager.worker.RemoteDbSyncWorker.Companion.SyncResult.UpToDate -> {
                            view?.let { HapticUtils.success(it) }
                            notifyUser(R.string.settings_update_app_database_up_to_date)
                        }
                        is af.shizuku.manager.worker.RemoteDbSyncWorker.Companion.SyncResult.Failed ->
                            notifyUser(R.string.settings_update_app_database_error, long = true)
                    }
                }
                true
            }
        }
    }

    private fun updateLastCheckSummary() {
        findPreference<Preference>("update_app_database")?.let { updateDatabaseSummary(it) }
        val pref = findPreference<Preference>(KEY_CHECK_FOR_UPDATE) ?: return
        val lastCheck = ShizukuSettings.getLastUpdateCheckTime()
        // Local time: formatting it as UTC and parsing it back could land on the wrong day.
        val date =
            java.text.DateFormat
                .getDateInstance(java.text.DateFormat.MEDIUM)
                .format(java.util.Date(lastCheck))
        val status =
            when {
                ShizukuSettings.wasLastUpdateCheckFailed() && lastCheck > 0 -> {
                    "$date · ${getString(R.string.update_last_check_failed)}"
                }
                ShizukuSettings.wasLastUpdateCheckFailed() ->
                    getString(R.string.update_last_check_failed)
                lastCheck > 0 -> {
                    "${getString(R.string.settings_last_check_title)}: $date"
                }
                else ->
                    getString(R.string.settings_check_for_update_summary)
            }
        pref.setCustomSummary(status)
    }

    private fun checkForUpdate() {
        isCheckingForUpdate = true
        findPreference<Preference>(KEY_CHECK_FOR_UPDATE)?.setCustomSummary(getString(R.string.update_checking))
        val channel = ShizukuSettings.getUpdateChannel()
        lifecycleScope.launch {
            try {
                when (val result = UpdateChecker.checkForUpdate(channel)) {
                    is UpdateChecker.CheckResult.UpdateAvailable -> {
                        if (isAdded) {
                            ShizukuSettings.setLastUpdateCheckTime(System.currentTimeMillis())
                            ShizukuSettings.setLastUpdateCheckFailed(false)
                            isCheckingForUpdate = false
                            updateLastCheckSummary()
                            showUpdateAvailableDialog(result.info)
                        }
                    }
                    is UpdateChecker.CheckResult.UpToDate -> {
                        if (isAdded) {
                            ShizukuSettings.setLastUpdateCheckTime(System.currentTimeMillis())
                            ShizukuSettings.setLastUpdateCheckFailed(false)
                            isCheckingForUpdate = false
                            updateLastCheckSummary()
                            showUpToDateDialog()
                        }
                    }
                    is UpdateChecker.CheckResult.NetworkError -> {
                        if (isAdded) {
                            ShizukuSettings.setLastUpdateCheckFailed(true)
                            isCheckingForUpdate = false
                            updateLastCheckSummary()
                            showErrorDialog()
                        }
                    }
                }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Unexpected error checking for update")
                if (isAdded) {
                    ShizukuSettings.setLastUpdateCheckFailed(true)
                    isCheckingForUpdate = false
                    updateLastCheckSummary()
                    showErrorDialog()
                }
            }
        }
    }

    private fun showUpdateAvailableDialog(info: UpdateChecker.UpdateInfo) {
        val context = context ?: return
        val devBadge = if (info.isPrerelease) " ⚠ Dev" else ""
        val builder =
            MaterialAlertDialogBuilder(context)
                .setTitle(getString(R.string.update_available_title) + devBadge)
                .setNegativeButton(R.string.update_later, null)
                .setNeutralButton(R.string.update_release_notes) { _, _ -> openReleasesPage() }

        if (info.requiresManualDownload) {
            builder
                .setMessage(getString(R.string.update_available_manual_message, info.versionName))
                .setPositiveButton(R.string.update_view_on_github) { _, _ -> openReleasesPage() }
        } else {
            builder
                .setMessage(getString(R.string.update_available_message, info.versionName))
                .setPositiveButton(R.string.update_download) { _, _ ->
                    val activity = activity as? androidx.fragment.app.FragmentActivity ?: return@setPositiveButton
                    UpdateDialogHelper.showDownloadProgressDialog(activity, updateManager, info)
                }
        }

        builder.show()
    }

    private fun showUpToDateDialog() {
        val context = context ?: return
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.update_up_to_date_title)
            .setMessage(getString(R.string.update_up_to_date_message, BuildConfig.VERSION_NAME))
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun showErrorDialog() {
        val context = context ?: return
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.update_error_title)
            .setMessage(R.string.update_error_message)
            .setPositiveButton(R.string.ok, null)
            .setNeutralButton(R.string.update_view_on_github) { _, _ -> openReleasesPage() }
            .show()
    }

    private fun showPermissionRequiredDialog() {
        val context = context ?: return
        try {
            val intent =
                Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                    .setData(Uri.parse("package:${context.packageName}"))
            startActivity(intent)
        } catch (_: Exception) {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.update_permission_required_title)
                .setMessage(R.string.update_permission_required_message)
                .setPositiveButton(R.string.ok, null)
                .show()
        }
    }

    private fun openReleasesPage() {
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: android.content.ActivityNotFoundException) {
            Timber.w(e, "No activity found to handle releases URL")
        }
    }
}
