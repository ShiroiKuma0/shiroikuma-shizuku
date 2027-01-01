package af.shizuku.manager.backup

import af.shizuku.core.ui.AppBarActivity
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.databinding.ActivityAppBackupBinding
import af.shizuku.manager.ktx.overrideAppCloseTransition
import af.shizuku.manager.shiroikuma.chrome.MenuPills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.filters.FilterGroups
import af.shizuku.manager.shiroikuma.filters.FilterHead
import af.shizuku.manager.shiroikuma.filters.FilterModel
import af.shizuku.manager.shiroikuma.filters.FilterStyle
import af.shizuku.manager.shiroikuma.filters.SisterApps
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class AppBackupActivity : AppBarActivity() {
    /** FORK: the exclusive states of an app; its condition (frozen or not) is a filter of its own */
    enum class BackupFilter { ALL, USER, SYSTEM }

    enum class BackupSortOrder { NAME, PACKAGE, FROZEN_FIRST }

    private val viewModel: BackupViewModel by viewModels()
    private lateinit var binding: ActivityAppBackupBinding
    private lateinit var adapter: BackupAdapter
    private lateinit var filterHead: FilterHead

    /** null: both; else only the frozen, or only the others */
    private var frozen: Boolean? = null
    private var sisterOnly = false
    private var shownApps: List<BackupViewModel.AppEntry> = emptyList()

    private var currentFilter = BackupFilter.ALL
    private var sortOrder = BackupSortOrder.NAME
    private var sortReversed = false
    private var searchQuery = ""
    private var rawApps: List<BackupViewModel.AppEntry> = emptyList()

    private var pendingRestoreEntry: BackupViewModel.AppEntry? = null
    private val restoreFilePicker =
        registerForActivityResult(af.shizuku.manager.shiroikuma.files.SkOpenFile(R.string.sk_files_for_app_restore, af.shizuku.manager.shiroikuma.files.SkFileKind.ANY) { af.shizuku.manager.shiroikuma.files.SkFileChoice.exportedTo() }) { uri: Uri? ->
            val entry = pendingRestoreEntry ?: return@registerForActivityResult
            pendingRestoreEntry = null
            if (uri != null) viewModel.restoreExternalData(entry, uri)
        }

    override fun finish() {
        super.finish()
        overrideAppCloseTransition()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityAppBackupBinding.inflate(layoutInflater, rootView, false)
        setContentView(binding.root)

        // FORK: no title line; the search field is the top of the screen
        rootView.findViewById<View>(R.id.toolbar)?.visibility = View.GONE

        adapter = BackupAdapter()
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
        binding.recyclerView.clipToPadding = false
        val navClearance =
            af.shizuku.manager.widget.FloatingNavBar
                .contentClearancePx(this)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
                )
            binding.recyclerView.setPadding(
                binding.recyclerView.paddingLeft,
                binding.recyclerView.paddingTop,
                binding.recyclerView.paddingRight,
                systemBars.bottom + navClearance,
            )
            insets
        }

        adapter.onBackupClick = { entry ->
            val safUri = getSafUri()
            if (safUri != null) {
                viewModel.backupAppData(entry, safTreeUri = safUri)
            } else {
                viewModel.backupAppData(entry, outputDir = outputDir())
            }
        }
        adapter.onRestoreClick = { entry ->
            pendingRestoreEntry = entry
            restoreFilePicker.launch(arrayOf("application/octet-stream", "*/*"))
        }
        adapter.onFreezeClick = { entry ->
            viewModel.toggleFreeze(entry)
        }

        setUpFilterHead()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    when (state) {
                        is BackupViewModel.UiState.Loading -> showLoading()
                        is BackupViewModel.UiState.Loaded -> {
                            showContent()
                            rawApps = state.apps
                            applyFilterAndSort()
                        }
                        is BackupViewModel.UiState.Error -> showError(state.msg)
                        is BackupViewModel.UiState.ServiceNotRunning ->
                            showError(
                                getString(R.string.home_status_service_not_running, getString(R.string.app_name)),
                            )
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.busyPackages.collect { busy ->
                    adapter.setBusy(busy)
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        is BackupViewModel.BackupEvent.BackupComplete ->
                            Snackbar
                                .make(
                                    rootView,
                                    getString(R.string.backup_app_complete, event.pkg, event.path),
                                    Snackbar.LENGTH_LONG,
                                ).show()
                        is BackupViewModel.BackupEvent.BatchComplete ->
                            Snackbar
                                .make(
                                    rootView,
                                    getString(R.string.backup_batch_complete, event.succeeded, event.failed, event.path),
                                    Snackbar.LENGTH_LONG,
                                ).show()
                        is BackupViewModel.BackupEvent.RestoreComplete ->
                            Snackbar
                                .make(
                                    rootView,
                                    getString(R.string.backup_restore_complete, event.pkg),
                                    Snackbar.LENGTH_LONG,
                                ).show()
                        is BackupViewModel.BackupEvent.FreezeChanged -> {
                            val msg = if (event.nowFrozen) R.string.backup_freeze_success else R.string.backup_unfreeze_success
                            Snackbar.make(rootView, msg, Snackbar.LENGTH_SHORT).show()
                        }
                        is BackupViewModel.BackupEvent.Failure ->
                            Snackbar.make(rootView, event.msg, Snackbar.LENGTH_LONG).show()
                    }
                }
            }
        }

        viewModel.loadApps(includeSystem = true)
    }

    /** FORK: backs up exactly the apps the list is showing */
    private fun backupShown() {
        val safUri = getSafUri()
        if (safUri != null) {
            viewModel.backupAll(shownApps, safTreeUri = safUri)
        } else {
            viewModel.backupAll(shownApps, outputDir = outputDir())
        }
    }

    /** FORK: without a right to the tree, the chosen directory itself where all files may be written, else the app's own */
    private fun outputDir(): java.io.File =
        if (af.shizuku.manager.shiroikuma.files.SkFiles.allowed) {
            af.shizuku.manager.shiroikuma.files.SkFileChoice.exportedTo()?.takeIf { it.isDirectory }
        } else {
            null
        } ?: getExternalFilesDir(null) ?: filesDir

    private fun getSafUri(): Uri? =
        ShizukuSettings.getExportDirUri()?.let { uriStr ->
            val uri = Uri.parse(uriStr)
            val hasWritePermission =
                contentResolver.persistedUriPermissions.any {
                    it.uri == uri && it.isWritePermission
                }
            if (hasWritePermission) uri else null
        }

    private fun showLoading() {
        binding.progressBar.visibility = View.VISIBLE
        binding.recyclerView.visibility = View.GONE
        binding.errorText.visibility = View.GONE
    }

    private fun showContent() {
        binding.progressBar.visibility = View.GONE
        binding.recyclerView.visibility = View.VISIBLE
        binding.errorText.visibility = View.GONE
    }

    // ----- FORK: the filter head -----

    private fun setUpFilterHead() {
        filterHead =
            FilterHead(
                this,
                "backup",
                object : FilterHead.Listener {
                    override fun onQuery(text: String) {
                        searchQuery = text.trim()
                        applyFilterAndSort()
                    }

                    override fun onStates(chosen: Set<String>) {
                        currentFilter = chosen.firstOrNull()?.let { BackupFilter.valueOf(it) } ?: BackupFilter.ALL
                        applyFilterAndSort()
                    }

                    override fun onSister(on: Boolean) {
                        sisterOnly = on
                        applyFilterAndSort()
                    }

                    override fun onChip(
                        group: String,
                        chip: String,
                        on: Boolean,
                    ) {
                        if (group == FilterGroups.SORT) {
                            val order = BackupSortOrder.valueOf(chip)
                            sortReversed = order == sortOrder && !sortReversed
                            sortOrder = order
                        } else {
                            frozen = if (on) chip == CHIP_FROZEN else null
                        }
                        applyFilterAndSort()
                    }

                    override fun onReset(group: String) {
                        sortOrder = BackupSortOrder.NAME
                        sortReversed = false
                        applyFilterAndSort()
                    }

                    override fun onClearAll() {
                        currentFilter = BackupFilter.ALL
                        sisterOnly = false
                        frozen = null
                        onReset(FilterGroups.SORT)
                    }
                },
            )
        filterHead.setHint(getString(R.string.app_management_search_hint))
        filterHead.setMenu(
            fill = { menu ->
                val item = menu.add(0, 1, 0, getString(R.string.sk_backup_all_shown, shownApps.size))
                MenuPills.mark(item, SkIcons.Icon.EXPORT, SkIcons.Does.SHARE)
                item.isEnabled = shownApps.isNotEmpty() && !viewModel.batchRunning.value
            },
            onItem = {
                backupShown()
                true
            },
        )
        binding.filterHead.addView(filterHead)
        filterHead.followScrolling(binding.recyclerView)
        showFilters()
        lifecycleScope.launch {
            SisterApps.load(this@AppBackupActivity)
            if (sisterOnly) applyFilterAndSort()
        }
    }

    private fun showFilters() {
        val system = rawApps.count { it.isSystem }
        val frozenApps = rawApps.count { it.isFrozen }
        val loaded = rawApps.isNotEmpty()
        filterHead.show(
            FilterModel(
                states =
                    if (!loaded) {
                        emptyList()
                    } else {
                        listOf(
                            FilterModel.State(
                                BackupFilter.USER.name,
                                getString(R.string.app_management_filter_user),
                                SkIcons.Icon.PERSON,
                                FilterStyle.green,
                                rawApps.size - system,
                            ),
                            FilterModel.State(
                                BackupFilter.SYSTEM.name,
                                getString(R.string.app_management_filter_system),
                                SkIcons.Icon.SYSTEM,
                                FilterStyle.blue,
                                system,
                            ),
                        )
                    },
                chosen = if (currentFilter == BackupFilter.ALL) emptySet() else setOf(currentFilter.name),
                sisterShown = true,
                sisterOn = sisterOnly,
                groups =
                    listOf(
                        FilterModel.Group(
                            GROUP_CONDITION,
                            getString(R.string.sk_filter_condition),
                            SkIcons.Icon.SNOWFLAKE,
                            FilterStyle.sky,
                            listOf(
                                FilterModel.Chip(
                                    CHIP_FROZEN,
                                    getString(R.string.backup_filter_frozen),
                                    SkIcons.Icon.SNOWFLAKE,
                                    FilterStyle.sky,
                                    on = frozen == true,
                                    count = if (loaded) frozenApps else -1,
                                    opposite = CHIP_UNFROZEN,
                                ),
                                FilterModel.Chip(
                                    CHIP_UNFROZEN,
                                    getString(R.string.sk_filter_unfrozen),
                                    SkIcons.Icon.PLAY,
                                    FilterStyle.sky,
                                    on = frozen == false,
                                    count = if (loaded) rawApps.size - frozenApps else -1,
                                    opposite = CHIP_FROZEN,
                                ),
                            ),
                        ),
                        FilterGroups.sort(
                            this,
                            listOf(
                                BackupSortOrder.NAME.name to getString(R.string.sort_order_name),
                                BackupSortOrder.PACKAGE.name to getString(R.string.sort_order_package),
                                BackupSortOrder.FROZEN_FIRST.name to getString(R.string.sk_filter_frozen_first),
                            ),
                            sortOrder.name,
                            BackupSortOrder.NAME.name,
                            sortReversed,
                        ),
                    ),
                found = if (loaded) shownApps.size else -1,
                total = rawApps.size,
                defaultPins =
                    listOf(
                        FilterModel.pin(GROUP_CONDITION, CHIP_FROZEN),
                        FilterModel.pin(GROUP_CONDITION, CHIP_UNFROZEN),
                    ),
            ),
        )
    }

    private fun applyFilterAndSort() {
        var list = rawApps
        if (searchQuery.isNotEmpty()) {
            val q = searchQuery.lowercase()
            list = list.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
        }
        list =
            when (currentFilter) {
                BackupFilter.ALL -> list
                BackupFilter.USER -> list.filter { !it.isSystem }
                BackupFilter.SYSTEM -> list.filter { it.isSystem }
            }
        frozen?.let { wanted -> list = list.filter { it.isFrozen == wanted } }
        if (sisterOnly) list = list.filter { SisterApps.isSister(it.packageName) }

        val comparator =
            when (sortOrder) {
                BackupSortOrder.NAME -> compareBy<BackupViewModel.AppEntry> { it.label.lowercase() }
                BackupSortOrder.PACKAGE -> compareBy { it.packageName.lowercase() }
                BackupSortOrder.FROZEN_FIRST -> compareBy({ !it.isFrozen }, { it.label.lowercase() })
            }

        list = if (sortReversed) list.sortedWith(comparator.reversed()) else list.sortedWith(comparator)
        shownApps = list
        adapter.submitList(list)
        showFilters()
        binding.errorText.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        if (list.isEmpty()) binding.errorText.text = getString(R.string.app_management_empty)
    }

    private fun showError(msg: String) {
        binding.progressBar.visibility = View.GONE
        binding.recyclerView.visibility = View.GONE
        binding.errorText.visibility = View.VISIBLE
        binding.errorText.text = msg
    }

    private companion object {
        const val GROUP_CONDITION = "condition"
        const val CHIP_FROZEN = "frozen"
        const val CHIP_UNFROZEN = "unfrozen"
    }
}
