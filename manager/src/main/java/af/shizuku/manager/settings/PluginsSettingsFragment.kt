package af.shizuku.manager.settings

import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.plugin.PlusFeatureRegistry
import af.shizuku.manager.scripting.PendingModule
import af.shizuku.manager.scripting.ScriptModule
import af.shizuku.manager.scripting.ScriptModules
import af.shizuku.manager.shiroikuma.ShiroikumaToast
import af.shizuku.manager.widget.FloatingNavBar
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modules & Plugins Hub.
 *
 * Accessible as a top-level Settings entry, a Floating Nav Bar tab, and/or a Home screen card
 * (users can choose any combination in the Visibility & Placement section).
 */
class PluginsSettingsFragment : BaseSettingsFragment() {
    private var scriptModules: List<ScriptModule> = emptyList()
    private var isCheckingModule = false

    private val pickModule =
        registerForActivityResult(af.shizuku.manager.shiroikuma.files.SkOpenFile(R.string.sk_files_for_module, af.shizuku.manager.shiroikuma.files.SkFileKind.ZIP)) { uri: Uri? ->
            if (uri != null) checkModule(uri)
        }

    override fun getTitle(): CharSequence? = getString(R.string.settings_plugins_title)

    override fun onCreateSettingsPreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        val ctx = requireContext()
        preferenceScreen = preferenceManager.createPreferenceScreen(ctx)
        rebuildScreen()
    }

    override fun onResume() {
        super.onResume()
        rebuildScreen()
        loadScriptModules()
    }

    private fun loadScriptModules() {
        val ctx = context?.applicationContext ?: return
        lifecycleScope.launch {
            scriptModules = ScriptModules.list(ctx)
            if (isAdded) rebuildScreen()
        }
    }

    private fun checkModule(uri: Uri) {
        val ctx = context ?: return
        if (isCheckingModule) return
        isCheckingModule = true
        rebuildScreen()
        lifecycleScope.launch {
            try {
                val pending = ScriptModules.prepare(ctx.applicationContext, uri)
                // Compares files for an update, so not on the main thread.
                withContext(Dispatchers.IO) { pending.changes }
                if (isAdded) reviewModule(pending)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAdded) showModuleError(e)
            } finally {
                isCheckingModule = false
                if (isAdded) rebuildScreen()
            }
        }
    }

    private fun reviewModule(pending: PendingModule) {
        val ctx = context ?: return
        val update = pending.replaces != null
        showDialog(
            MaterialAlertDialogBuilder(ctx)
                .setIcon(R.drawable.ic_warning_24)
                .setTitle(getString(if (update) R.string.script_module_update_title else R.string.script_module_review_title, pending.info.name))
                .setMessage(ScriptModuleDialogs.reviewMessage(ctx, pending))
                .setPositiveButton(if (update) R.string.script_module_update else R.string.script_module_install) { _, _ -> installModule(pending) }
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.script_module_see_scripts) { _, _ -> showModuleFiles(pending) },
        )
    }

    private fun showModuleFiles(pending: PendingModule) {
        val ctx = context ?: return
        val rows = ScriptModuleDialogs.fileRows(ctx, pending)
        showDialog(
            MaterialAlertDialogBuilder(ctx)
                .setTitle(pending.info.name)
                .setItems(rows.map { it.second }.toTypedArray()) { _, i ->
                    lifecycleScope.launch {
                        val text = withContext(Dispatchers.IO) { ScriptModuleDialogs.fileText(ctx, pending, rows[i].first) }
                        if (!isAdded) return@launch
                        showDialog(
                            ScriptModuleDialogs
                                .textDialog(ctx, rows[i].first, text)
                                .setOnCancelListener { showModuleFiles(pending) }
                                .setPositiveButton(R.string.nav_back) { _, _ -> showModuleFiles(pending) },
                        )
                    }
                }.setOnCancelListener { reviewModule(pending) }
                .setPositiveButton(R.string.nav_back) { _, _ -> reviewModule(pending) },
        )
    }

    private fun installModule(pending: PendingModule) {
        val ctx = context ?: return
        lifecycleScope.launch {
            try {
                ScriptModules.install(ctx.applicationContext, pending)
                ShiroikumaToast.show(ctx, getString(R.string.addon_installed, pending.info.name), Toast.LENGTH_SHORT)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAdded) showModuleError(e)
            }
            loadScriptModules()
        }
    }

    private fun showModuleError(e: Exception) {
        val ctx = context ?: return
        showDialog(
            MaterialAlertDialogBuilder(ctx)
                .setIcon(R.drawable.ic_warning_24)
                .setTitle(R.string.addon_error_title)
                .setMessage(ScriptModuleDialogs.refusal(ctx, e))
                .setPositiveButton(android.R.string.ok, null),
        )
    }

    private fun addScriptModules(screen: androidx.preference.PreferenceScreen) {
        val ctx = requireContext()
        val category =
            CollapsiblePreferenceCategory(ctx).apply {
                key = "category_script_modules"
                openByDefault()
                title = getString(R.string.script_modules_title)
                setIcon(R.drawable.ic_terminal_24)
            }
        screen.addPreference(category)
        scriptModules.forEach { module ->
            category.addPreference(
                Preference(ctx).apply {
                    key = "script_module_${module.info.id}"
                    title = module.info.name
                    val byline = ScriptModuleDialogs.byline(ctx, module.info)
                    summary = if (module.enabled) byline else getString(R.string.script_module_off, byline)
                    setIcon(R.drawable.ic_code_24)
                    fragment = ScriptModuleFragment::class.java.name
                    extras.putString(ScriptModuleFragment.ARG_ID, module.info.id)
                },
            )
        }
        category.addPreference(
            Preference(ctx).apply {
                key = "script_modules_add"
                title = getString(if (isCheckingModule) R.string.script_modules_checking else R.string.script_modules_add_title)
                summary = getString(R.string.script_modules_add_summary)
                setIcon(R.drawable.ic_add_24)
                isEnabled = !isCheckingModule
                setOnPreferenceClickListener {
                    // Any type: file managers disagree on what a .zip is, and the contents decide anyway.
                    runCatching { pickModule.launch(arrayOf("*/*")) }
                        .onFailure { ShiroikumaToast.show(ctx, R.string.addon_error_no_picker, Toast.LENGTH_LONG) }
                    true
                }
            },
        )
    }

    private fun rebuildScreen() = keepingScrollPosition { rebuildScreenContent() }

    private fun rebuildScreenContent() {
        val ctx = context ?: return
        val screen = preferenceScreen ?: return
        screen.removeAll()

        // FORK: upstream's first section, the downloadable add-ons, is not here.

        // 2. Script modules
        addScriptModules(screen)

        // 3. Built-in Plus Modules (PlusFeatureRegistry)
        val builtInModules = PlusFeatureRegistry.all().filter { it.isAvailable() }
        if (builtInModules.isNotEmpty()) {
            val builtInCat =
                CollapsiblePreferenceCategory(ctx).apply {
                    key = "category_plugins_builtin"
                    openByDefault()
                    title = getString(R.string.plugins_category_builtin)
                    setIcon(R.drawable.ic_code_24)
                }
            screen.addPreference(builtInCat)
            builtInModules.forEach { module ->
                builtInCat.addPreference(
                    Preference(ctx).apply {
                        key = "builtin_module_${module.id}"
                        setTitle(module.titleRes)
                        val about = getString(module.summaryRes)
                        summary =
                            when (module.isOn(ctx)) {
                                true -> getString(R.string.module_state_on, about)
                                false -> getString(R.string.module_state_off, about)
                                null -> about
                            }
                        setIcon(module.iconRes)
                        setOnPreferenceClickListener {
                            startActivity(module.launchIntent(ctx))
                            true
                        }
                    },
                )
            }
        }

        // 4. Visibility & Placement (Settings row, Nav Bar tab, Home screen card — independent)
        val placementCat =
            CollapsiblePreferenceCategory(ctx).apply {
                key = "category_plugins_placement"
                title = getString(R.string.plugins_category_placement)
                setIcon(R.drawable.ic_settings_suggest_24)
            }
        screen.addPreference(placementCat)

        placementCat.addPreference(
            GrayableIconSwitchPreference(ctx).apply {
                key = ShizukuSettings.Keys.KEY_SHOW_PLUGINS_IN_SETTINGS
                title = getString(R.string.plugins_placement_settings_title)
                summary = getString(R.string.plugins_placement_settings_summary)
                setIcon(R.drawable.ic_settings_outline_24)
                isPersistent = false
                isChecked = ShizukuSettings.isShowPluginsInSettings()
                setOnPreferenceChangeListener { _, newValue ->
                    ShizukuSettings.setShowPluginsInSettings(newValue == true)
                    true
                }
            },
        )

        placementCat.addPreference(
            GrayableIconSwitchPreference(ctx).apply {
                key = "plugins_placement_navbar"
                title = getString(R.string.plugins_placement_navbar_title)
                summary = getString(R.string.plugins_placement_navbar_summary)
                setIcon(R.drawable.ic_integration_instructions_24)
                isPersistent = false
                isChecked = FloatingNavBar.getActiveTabs().any { it.key == "plugins" }
                setOnPreferenceChangeListener { _, newValue ->
                    val wantOn = newValue == true
                    val currentKeys = FloatingNavBar.getActiveTabs().map { it.key }.toMutableList()
                    if (wantOn) {
                        if ("plugins" !in currentKeys) {
                            if (currentKeys.size >= 5) {
                                ShiroikumaToast.show(ctx, R.string.plugins_placement_navbar_full, Toast.LENGTH_LONG)
                                return@setOnPreferenceChangeListener false
                            }
                            // Insert before Settings when present, otherwise append
                            val settingsIdx = currentKeys.indexOf("settings")
                            if (settingsIdx >= 0) currentKeys.add(settingsIdx, "plugins") else currentKeys.add("plugins")
                            FloatingNavBar.setActiveTabOrder(currentKeys)
                        }
                    } else {
                        if (currentKeys.remove("plugins") && currentKeys.size >= 2) {
                            FloatingNavBar.setActiveTabOrder(currentKeys)
                        }
                    }
                    true
                }
            },
        )

        placementCat.addPreference(
            GrayableIconSwitchPreference(ctx).apply {
                key = ShizukuSettings.Keys.KEY_SHOW_PLUGINS_HOME_CARD
                title = getString(R.string.plugins_placement_home_title)
                summary = getString(R.string.plugins_placement_home_summary)
                setIcon(R.drawable.ic_nav_home_24)
                isPersistent = false
                isChecked = ShizukuSettings.isShowPluginsHomeCard()
                setOnPreferenceChangeListener { _, newValue ->
                    ShizukuSettings.setShowPluginsHomeCard(newValue == true)
                    true
                }
            },
        )
    }
}
