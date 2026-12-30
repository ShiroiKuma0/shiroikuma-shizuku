package af.shizuku.manager.automation

import af.shizuku.core.ui.AppActivity
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.databinding.ActivityAppProfilesBinding
import af.shizuku.manager.ktx.overrideAppCloseTransition
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import af.shizuku.manager.shiroikuma.filters.FilterGroups
import af.shizuku.manager.shiroikuma.filters.FilterHead
import af.shizuku.manager.shiroikuma.filters.FilterModel
import af.shizuku.manager.shiroikuma.filters.FilterStyle
import af.shizuku.manager.shiroikuma.filters.SisterApps
import af.shizuku.manager.utils.HapticUtils
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Per-app Binder Firewall automation profiles.
 *
 * Each app can be set to one of three states:
 *  - DEFAULT: no override — the user's global Binder Firewall setting applies
 *  - BLOCK:   binder_firewall=true when this app is in the foreground (restricts Shizuku access)
 *  - ALLOW:   binder_firewall=false when this app is in the foreground (permits Shizuku access)
 *
 * Profiles are stored in the JSON format that [AppSpecificProfileRule] reads, e.g.
 *   {"com.pkg": {"binder_firewall": true}}
 * Apps with DEFAULT state have no entry in the JSON.
 */
class AppProfilesActivity : AppActivity() { // FORK: the themed base, so the screen follows the roles
    enum class ProfileState { DEFAULT, BLOCK, ALLOW }

    enum class ProfileSortOrder { CONFIGURED_FIRST, NAME, PACKAGE }

    data class AppEntry(
        val label: String,
        val packageName: String,
        val appInfo: android.content.pm.ApplicationInfo,
        var state: ProfileState,
    )

    private lateinit var binding: ActivityAppProfilesBinding
    private val profiles = mutableMapOf<String, ProfileState>()
    private var allApps: List<AppEntry> = emptyList()
    private var filteredApps: List<AppEntry> = emptyList()
    private var adapter: ProfileAdapter? = null
    private var searchQuery = ""
    private lateinit var filterHead: FilterHead

    /** null: every state */
    private var chosenState: ProfileState? = null

    /** Only the apps with a profile of their own: blocked or allowed */
    private var configuredOnly = false
    private var sisterOnly = false
    private var sortOrder = ProfileSortOrder.CONFIGURED_FIRST
    private var sortReversed = false

    override fun finish() {
        super.finish()
        overrideAppCloseTransition()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppProfilesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profiles.putAll(loadProfilesFromJson())

        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.clipToPadding = false
        val navClearance =
            af.shizuku.manager.widget.FloatingNavBar
                .contentClearancePx(this)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
                )
            binding.appBar.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            binding.recycler.setPadding(
                binding.recycler.paddingLeft,
                binding.recycler.paddingTop,
                binding.recycler.paddingRight,
                systemBars.bottom + navClearance,
            )
            insets
        }

        setUpFilterHead()

        lifecycleScope.launch {
            binding.progress.visibility = View.VISIBLE
            allApps = withContext(Dispatchers.IO) { loadApps() }
            SisterApps.load(this@AppProfilesActivity)
            binding.progress.visibility = View.GONE
            adapter = ProfileAdapter()
            binding.recycler.adapter = adapter
            applyFilterAndSort()
        }

    }

    // ----- FORK: the filter head -----

    private fun setUpFilterHead() {
        filterHead =
            FilterHead(
                this,
                "profiles",
                object : FilterHead.Listener {
                    override fun onQuery(text: String) {
                        searchQuery = text.trim()
                        applyFilterAndSort()
                    }

                    override fun onStates(chosen: Set<String>) {
                        chosenState = chosen.firstOrNull()?.let { ProfileState.valueOf(it) }
                        // “Default” and “Configured” together would show nothing
                        if (chosenState == ProfileState.DEFAULT) configuredOnly = false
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
                            val order = ProfileSortOrder.valueOf(chip)
                            sortReversed = order == sortOrder && !sortReversed
                            sortOrder = order
                        } else {
                            configuredOnly = on
                            if (on && chosenState == ProfileState.DEFAULT) chosenState = null
                        }
                        applyFilterAndSort()
                    }

                    override fun onReset(group: String) {
                        sortOrder = ProfileSortOrder.CONFIGURED_FIRST
                        sortReversed = false
                        applyFilterAndSort()
                    }

                    override fun onClearAll() {
                        chosenState = null
                        configuredOnly = false
                        sisterOnly = false
                        onReset(FilterGroups.SORT)
                    }
                },
            )
        filterHead.setHint(getString(R.string.app_management_search_hint))
        binding.filterHead.addView(filterHead)
        filterHead.followScrolling(binding.recycler)
        showFilters()
    }

    private fun showFilters() {
        fun state(
            state: ProfileState,
            label: Int,
            icon: SkIcons.Icon,
            color: Int,
        ) = FilterModel.State(state.name, getString(label), icon, color, allApps.count { it.state == state })
        filterHead.show(
            FilterModel(
                states =
                    if (allApps.isEmpty()) {
                        emptyList()
                    } else {
                        listOf(
                            state(ProfileState.DEFAULT, R.string.app_profile_state_default, SkIcons.Icon.SLIDERS, FilterStyle.sky),
                            state(ProfileState.BLOCK, R.string.app_profile_state_block, SkIcons.Icon.BLOCK, FilterStyle.red),
                            state(ProfileState.ALLOW, R.string.app_profile_state_allow, SkIcons.Icon.CHECK, FilterStyle.green),
                        )
                    },
                chosen = chosenState?.let { setOf(it.name) } ?: emptySet(),
                sisterShown = true,
                sisterOn = sisterOnly,
                groups =
                    listOf(
                        FilterModel.Group(
                            "show",
                            getString(R.string.sk_filter_show),
                            SkIcons.Icon.FUNNEL,
                            FilterStyle.orange,
                            listOf(
                                FilterModel.Chip(
                                    "configured",
                                    getString(R.string.app_profile_filter_configured),
                                    SkIcons.Icon.FUNNEL,
                                    FilterStyle.orange,
                                    on = configuredOnly,
                                    help = getString(R.string.sk_filter_block_help),
                                ),
                            ),
                        ),
                        FilterGroups.sort(
                            this,
                            listOf(
                                ProfileSortOrder.CONFIGURED_FIRST.name to getString(R.string.sk_filter_configured_first),
                                ProfileSortOrder.NAME.name to getString(R.string.app_profile_sort_name),
                                ProfileSortOrder.PACKAGE.name to getString(R.string.app_profile_sort_package),
                            ),
                            sortOrder.name,
                            ProfileSortOrder.CONFIGURED_FIRST.name,
                            sortReversed,
                        ),
                    ),
                found = if (allApps.isEmpty()) -1 else filteredApps.size,
                total = allApps.size,
                defaultPins = listOf(FilterModel.pin("show", "configured")),
            ),
        )
    }

    override fun onStop() {
        super.onStop()
        saveProfilesToJson()
        // Auto-start/stop AutomationService based on current rules.
        if (ShizukuSettings.hasAnyAutomationRulesConfigured()) {
            AutomationService.startIfNeeded(this)
        } else {
            AutomationService.stopIfRunning(this)
        }
    }

    private fun loadApps(): List<AppEntry> {
        val pm = packageManager
        val self = packageName
        return pm
            .getInstalledApplications(PackageManager.GET_META_DATA)
            .asSequence()
            .filter { it.packageName != self }
            .map { info ->
                val label = pm.getApplicationLabel(info).toString()
                val state = profiles[info.packageName] ?: ProfileState.DEFAULT
                AppEntry(label, info.packageName, info, state)
            }.sortedWith(
                compareBy(
                    { it.state == ProfileState.DEFAULT }, // configured apps float to top
                    { it.label.lowercase() },
                ),
            ).toList()
    }

    private fun applyFilterAndSort() {
        var list = allApps

        // 1. Filter by search query
        if (searchQuery.isNotEmpty()) {
            list =
                list.filter {
                    it.label.contains(searchQuery, ignoreCase = true) ||
                        it.packageName.contains(searchQuery, ignoreCase = true)
                }
        }

        // 2. Filter by state, by "configured" and by family
        chosenState?.let { wanted -> list = list.filter { it.state == wanted } }
        if (configuredOnly) list = list.filter { it.state != ProfileState.DEFAULT }
        if (sisterOnly) list = list.filter { SisterApps.isSister(it.packageName) }

        // 3. Sort
        val comparator =
            when (sortOrder) {
                ProfileSortOrder.CONFIGURED_FIRST ->
                    compareBy<AppEntry>(
                        { it.state == ProfileState.DEFAULT },
                        { it.label.lowercase() },
                    )
                ProfileSortOrder.NAME ->
                    compareBy { it.label.lowercase() }
                ProfileSortOrder.PACKAGE ->
                    compareBy { it.packageName.lowercase() }
            }

        list =
            if (sortReversed) {
                list.sortedWith(comparator.reversed())
            } else {
                list.sortedWith(comparator)
            }

        val old = filteredApps
        filteredApps = list
        showFilters()
        binding.emptyText.visibility = if (list.isEmpty() && allApps.isNotEmpty()) View.VISIBLE else View.GONE
        adapter?.let { a ->
            val diff =
                DiffUtil.calculateDiff(
                    object : DiffUtil.Callback() {
                        override fun getOldListSize() = old.size

                        override fun getNewListSize() = list.size

                        override fun areItemsTheSame(
                            op: Int,
                            np: Int,
                        ) = old[op].packageName == list[np].packageName

                        override fun areContentsTheSame(
                            op: Int,
                            np: Int,
                        ) = old[op].state == list[np].state && old[op].label == list[np].label
                    },
                )
            diff.dispatchUpdatesTo(a)
        }
    }

    private fun loadProfilesFromJson(): Map<String, ProfileState> {
        val result = mutableMapOf<String, ProfileState>()
        try {
            val json = JSONObject(ShizukuSettings.getAutomationAppProfilesJson())
            json.keys().forEach { pkg ->
                val obj = json.optJSONObject(pkg) ?: return@forEach
                val fw = obj.optBoolean("binder_firewall", false)
                result[pkg] = if (fw) ProfileState.BLOCK else ProfileState.ALLOW
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun saveProfilesToJson() {
        val json = JSONObject()
        profiles.forEach { (pkg, state) ->
            if (state != ProfileState.DEFAULT) {
                json.put(
                    pkg,
                    JSONObject().apply {
                        put("binder_firewall", state == ProfileState.BLOCK)
                    },
                )
            }
        }
        ShizukuSettings.setAutomationAppProfilesJson(json.toString())
    }

    /** FORK: a framed pill, never filled: red blocks, green allows */
    private fun chipColorForState(state: ProfileState): Int =
        when (state) {
            ProfileState.DEFAULT -> SkRoles[SkRole.PILL_FRAME]
            ProfileState.BLOCK -> FilterStyle.red
            ProfileState.ALLOW -> FilterStyle.green
        }

    inner class ProfileAdapter : RecyclerView.Adapter<ProfileAdapter.VH>() {
        inner class VH(
            view: View,
        ) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.icon)
            val name: TextView = view.findViewById(R.id.app_name)
            val pkg: TextView = view.findViewById(R.id.package_name)
            val chip: Chip = view.findViewById(R.id.profile_chip)
            var iconJob: Job? = null
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): VH {
            val view =
                LayoutInflater
                    .from(parent.context)
                    .inflate(R.layout.item_app_profile, parent, false)
            return VH(view)
        }

        override fun getItemCount() = filteredApps.size

        override fun onBindViewHolder(
            holder: VH,
            position: Int,
        ) {
            val app = filteredApps[position]
            holder.name.text = app.label
            holder.pkg.text = app.packageName

            holder.iconJob?.cancel()
            holder.icon.setImageDrawable(null)
            holder.iconJob =
                af.shizuku.manager.utils.AppIconCache.loadIconBitmapAsync(
                    holder.itemView.context,
                    app.appInfo,
                    app.appInfo.uid / 100000,
                    holder.icon,
                )

            bindChip(holder.chip, app)
        }

        override fun onViewRecycled(holder: VH) {
            super.onViewRecycled(holder)
            holder.iconJob?.cancel()
        }

        private fun bindChip(
            chip: Chip,
            app: AppEntry,
        ) {
            chip.text =
                when (app.state) {
                    ProfileState.DEFAULT -> chip.context.getString(R.string.app_profile_state_default)
                    ProfileState.BLOCK -> chip.context.getString(R.string.app_profile_state_block)
                    ProfileState.ALLOW -> chip.context.getString(R.string.app_profile_state_allow)
                }
            val fg = chipColorForState(app.state)
            chip.chipBackgroundColor = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            chip.chipStrokeColor = ColorStateList.valueOf(fg)
            chip.chipStrokeWidth = Pills.REGULAR_DP * chip.resources.displayMetrics.density
            chip.chipCornerRadius = 100f * chip.resources.displayMetrics.density
            chip.setTextColor(fg)
            val iconRes =
                when (app.state) {
                    ProfileState.DEFAULT -> R.drawable.ic_settings_suggest_24
                    ProfileState.BLOCK -> R.drawable.ic_close_24
                    ProfileState.ALLOW -> R.drawable.ic_server_ok_24
                }
            chip.setChipIconResource(iconRes)
            chip.chipIconTint = ColorStateList.valueOf(fg)
            chip.isChipIconVisible = true

            chip.setOnClickListener {
                val newState =
                    when (app.state) {
                        ProfileState.DEFAULT -> ProfileState.BLOCK
                        ProfileState.BLOCK -> ProfileState.ALLOW
                        ProfileState.ALLOW -> ProfileState.DEFAULT
                    }
                app.state = newState
                if (newState == ProfileState.DEFAULT) {
                    profiles.remove(app.packageName)
                } else {
                    profiles[app.packageName] = newState
                }
                bindChip(chip, app)
                HapticUtils.tick(chip)

                // Re-apply filter and sort
                applyFilterAndSort()
            }
        }
    }
}
