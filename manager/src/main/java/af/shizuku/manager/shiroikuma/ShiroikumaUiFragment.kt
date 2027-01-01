package af.shizuku.manager.shiroikuma

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import af.shizuku.manager.shiroikuma.files.SkFileKind
import af.shizuku.manager.shiroikuma.files.SkOpenFile
import af.shizuku.manager.shiroikuma.files.SkFiles
import af.shizuku.manager.shiroikuma.files.SkTagStore
import androidx.annotation.StringRes
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import af.shizuku.manager.R
import af.shizuku.manager.settings.BaseSettingsFragment
import af.shizuku.manager.settings.SettingsActivity
import af.shizuku.manager.shiroikuma.automation.AutomationAuth
import af.shizuku.manager.shiroikuma.chrome.SectionIndex
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Does
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import af.shizuku.manager.shiroikuma.chrome.SkIndexPreference
import af.shizuku.manager.shiroikuma.chrome.SkInk
import af.shizuku.manager.shiroikuma.chrome.SkPageState
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import af.shizuku.manager.shiroikuma.chrome.SkSection
import af.shizuku.manager.shiroikuma.chrome.SkSectionCategory
import af.shizuku.manager.shiroikuma.chrome.SkTone

/**
 * **白い熊 雫 UI** — the house customization page: a folding accordion with a draggable chip index.
 *
 * From the top:
 *  1. a thick pill with a › that opens the app's own Settings;
 *  2. the chip index — one small outlined chip for every top-level section, each with its
 *     section's icon in the section's colour, as wide as its content. A tap unfolds the section
 *     and scrolls to it; a long-press drags the chip, the chips reorder live under the finger and
 *     the sections reorder to match on drop;
 *  3. the sections. Each heading carries the same icon in the same colour as its chip, and › while
 *     folded, ⌄ while open. **Every section is folded by default**; fold state and order are
 *     remembered ([SkPageState]). A folded section's rows are not built until it is first opened.
 *
 * Section colours say what kind of thing a section is ([SkTone], seven meanings), and the built
 * order keeps two neighbours from sharing one.
 *
 * Row grammar ([SkRows]): action rows are outlined pills hugging their label, control rows stay
 * plain, explained rows have the bold label, the dim-gold description and the left rule, every row
 * has an icon coloured by what it does. Every group of knobs carries a **live preview**; colour
 * pickers are **RGBA**; every size is a slider, and border / thickness / roundness sliders reach
 * **0**.
 *
 * Reached from Settings → 白い熊 雫 UI, and by **long-pressing the settings cog** on the home screen.
 */
class ShiroikumaUiFragment : BaseSettingsFragment() {
    private val importFont =
        registerForActivityResult(SkOpenFile(R.string.sk_files_kind_font, SkFileKind.FONT)) { uri ->
            if (uri != null) {
                val name = ShiroikumaFonts.importFont(requireContext(), uri)
                if (name != null) {
                    ShiroikumaUiPrefs.setString(requireContext(), ShiroikumaUiPrefs.KEY_FONT_FAMILY, name)
                    rebuild()
                } else {
                    ShiroikumaDialogs.ok(
                        requireContext(),
                        getString(R.string.sk_page_font_import_title),
                        getString(R.string.sk_page_font_import_failed),
                    )
                }
            }
        }

    private val chooseTagList =
        registerForActivityResult(SkOpenFile(R.string.sk_files_for_tags, SkFileKind.ORG) { SkTagStore.path.takeIf { it.isNotEmpty() }?.let { java.io.File(it).parentFile } }) { uri ->
            uri?.path?.takeIf { uri.scheme == "file" }?.let {
                SkTagStore.store(requireContext(), it)
                rebuildSoon()
            }
        }

    /** The sections in their built (default) order */
    private val sections = mutableListOf<SkSectionCategory>()
    private val fills = HashMap<String, (SkSectionCategory) -> Unit>()

    /** The sections whose rows exist: a folded section's rows are built when it is first opened */
    private val filled = mutableSetOf<String>()
    private var linkPref: SkRow? = null
    private var indexPref: SkIndexPreference? = null

    override fun getTitle(): CharSequence = getString(R.string.sk_page_title)

    override fun onCreateSettingsPreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        SkRoles.attach(requireContext())
        preferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
        buildPage(preferenceScreen)
    }

    override fun onCreateRecyclerView(
        inflater: LayoutInflater,
        parent: ViewGroup,
        savedInstanceState: Bundle?,
    ): RecyclerView {
        val list = super.onCreateRecyclerView(inflater, parent, savedInstanceState)
        // The other settings screens draw every row as a bordered card segment with a gap above
        // it. This page's rows are plain and only as tall as their content, so the card
        // decoration does not belong here.
        for (i in list.itemDecorationCount - 1 downTo 0) list.removeItemDecorationAt(i)
        return list
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        paintGround()
        // The page's own separators are drawn by the section headings, not by the list.
        setDivider(null)
        setDividerHeight(0)
        // This page dresses its own rows from the roles; the generic View applier must not walk
        // it, or it would flatten the heading, pill and dim-gold colours back to body text.
        ShiroikumaViewTheme.markSkipped(view)
    }

    private fun paintGround() {
        view?.setBackgroundColor(SkInk.ground)
        listView?.setBackgroundColor(SkInk.ground)
    }

    // ---------------------------------------------------------------------------------------
    // The page
    // ---------------------------------------------------------------------------------------

    private class SectionSpec(
        val key: String,
        val title: CharSequence,
        val icon: Icon,
        val tone: SkTone,
        val fill: (SkSectionCategory) -> Unit,
    )

    private fun buildPage(screen: PreferenceScreen) {
        val ctx = requireContext()
        sections.clear()
        fills.clear()
        filled.clear()

        // the link to the app's own settings: the first, thick pill of the page
        val link =
            SkRow(
                ctx,
                SkRowLook(Icon.SLIDERS, Does.VIEW, level = 0, pill = SkRowLook.Pill.MAIN, opens = true) {
                    // over this page, so Back returns here
                    startActivity(Intent(ctx, SettingsActivity::class.java))
                },
            ).apply {
                key = "sk_ui_app_settings"
                setTitle(R.string.sk_page_app_settings)
                setSummary(R.string.sk_page_app_settings_summary)
                order = 0
            }
        linkPref = link
        screen.addPreference(link)

        val index =
            SkIndexPreference(
                ctx,
                {
                    orderedSections().map {
                        SectionIndex.Item(it.sectionKey, it.title ?: "", it.sectionIcon, it.sectionTone.color)
                    }
                },
                object : SectionIndex.Listener {
                    override fun onJump(key: String) {
                        sections.firstOrNull { it.sectionKey == key }?.let { jumpToSection(it) }
                    }

                    override fun onReordered(order: List<String>) {
                        // posted: the drag is still being dispatched to the chips this rebuild replaces
                        view?.post {
                            val c = context ?: return@post
                            SkPageState.setOrder(c, order)
                            applySectionOrder()
                        }
                    }
                },
            ).apply { order = 1 }
        indexPref = index
        screen.addPreference(index)

        for (spec in defaultOrder(sectionSpecs())) {
            val cat =
                SkSectionCategory(ctx, spec.key, spec.icon, spec.tone).apply {
                    title = spec.title
                    onToggle = { setSectionOpen(it, !SkPageState.isOpen(ctx, it.sectionKey)) }
                }
            sections += cat
            fills[spec.key] = spec.fill
            // attached first: a row can only be added to a group that is part of the hierarchy
            screen.addPreference(cat)
            if (SkPageState.isOpen(ctx, spec.key)) fillSection(cat)
        }
        applySectionOrder()
    }

    /**
     * Every top-level section, in built order: the page's own knob sections, then one section for
     * every [SkSection] of the role table that is not one of them, then Maintenance. A role
     * section whose key equals one of the page's own ([KEY_EXIMPORT], [KEY_FOUNDATION],
     * [KEY_TEXT], [KEY_SHAPE], [KEY_SPACING], [KEY_LISTS], [KEY_MAINTENANCE]) has its colour rows
     * inside that section instead of a section of its own.
     */
    private fun sectionSpecs(): List<SectionSpec> {
        val own =
            listOf(
                // "App language" is the first section of the default order, and so the first chip
                SectionSpec(KEY_LANGUAGE, getString(R.string.sk_page_sec_language), Icon.GLOBE, SkTone.WORDS, ::fillLanguage),
                SectionSpec(KEY_EXIMPORT, getString(R.string.sk_page_sec_eximport), Icon.EXPORT, SkTone.REACH, ::fillEximport),
                SectionSpec(KEY_FOUNDATION, getString(R.string.sk_page_sec_foundation), Icon.PALETTE, SkTone.BASE, ::fillFoundation),
                SectionSpec(KEY_TEXT, getString(R.string.sk_page_sec_text), Icon.TEXT, SkTone.WORDS, ::fillText),
                SectionSpec(KEY_SHAPE, getString(R.string.sk_page_sec_shape), Icon.KEYCAP, SkTone.FRAME, ::fillShape),
                SectionSpec(KEY_SPACING, getString(R.string.sk_page_sec_spacing), Icon.SIZE, SkTone.BASE, ::fillSpacing),
                SectionSpec(KEY_LISTS, getString(R.string.sk_page_sec_lists), Icon.LAYERS, SkTone.FRAME, ::fillLists),
            )
        val ownKeys = own.map { it.key } + KEY_MAINTENANCE
        val roleSections =
            SkSection.entries.filter { it.key !in ownKeys }.map { section ->
                val (icon, tone) = ROLE_SECTION_LOOK[section.key] ?: (Icon.PALETTE to SkTone.BASE)
                SectionSpec(section.key, getString(section.labelRes), icon, tone) { cat ->
                    when (section.key) {
                        "page" -> fillPage(cat)
                        "filters" -> fillFilters(cat)
                        "files" -> fillFiles(cat)
                        else -> addRoleRows(cat, level = 2)
                    }
                }
            }
        val maintenance =
            SectionSpec(
                KEY_MAINTENANCE,
                getString(R.string.sk_page_sec_maintenance),
                Icon.RESET,
                SkTone.WARNING,
                ::fillMaintenance,
            )
        return own + roleSections + maintenance
    }

    /**
     * The default order: the built order, except that a section which would stand next to one of
     * its own colour lets the next section of another colour go first. A stored order that was
     * dragged is never touched — this only arranges the order a fresh install starts with.
     */
    private fun defaultOrder(built: List<SectionSpec>): List<SectionSpec> {
        val pool = built.toMutableList()
        val result = ArrayList<SectionSpec>(built.size)
        // Maintenance closes the page whatever its colour
        val last = pool.firstOrNull { it.key == KEY_MAINTENANCE }?.also { pool.remove(it) }
        while (pool.isNotEmpty()) {
            val last = result.lastOrNull()?.tone
            val next = pool.firstOrNull { it.tone != last } ?: pool.first()
            pool.remove(next)
            result += next
        }
        if (last != null) result += last
        return result
    }

    private fun fillSection(cat: SkSectionCategory) {
        if (!filled.add(cat.sectionKey)) return
        fills[cat.sectionKey]?.invoke(cat)
    }

    private fun orderedSections(): List<SkSectionCategory> {
        val ctx = context ?: return sections
        // A section this build adds takes its built place in a stored order; "App language" is
        // built first, so it comes first there too — nothing dragged it anywhere yet.
        val order = SkPageState.order(ctx, sections.map { it.sectionKey })
        return order.mapNotNull { k -> sections.firstOrNull { it.sectionKey == k } }
    }

    /** The settings link and the index stay on top; the sections follow in their stored order */
    private fun applySectionOrder() {
        linkPref?.order = 0
        indexPref?.order = 1
        orderedSections().forEachIndexed { i, cat -> cat.order = 10 + i }
        indexPref?.refresh()
    }

    private fun applyFold(cat: SkSectionCategory) {
        val open = SkPageState.isOpen(requireContext(), cat.sectionKey)
        for (i in 0 until cat.preferenceCount) cat.getPreference(i).isVisible = open
    }

    private fun setSectionOpen(
        cat: SkSectionCategory,
        open: Boolean,
    ) {
        val ctx = context ?: return
        SkPageState.setOpen(ctx, cat.sectionKey, open)
        if (open) fillSection(cat)
        applyFold(cat)
        cat.refresh()
    }

    /** A tap on a chip: unfold the section and bring its heading to the top of the page */
    private fun jumpToSection(cat: SkSectionCategory) {
        setSectionOpen(cat, true)
        // posted, so that the list has taken the rows this just made visible
        listView?.post {
            val list = listView ?: return@post
            val position = listPositionOf(cat)
            if (position >= 0) (list.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(position, 0)
        }
    }

    /**
     * Where [cat]'s heading stands in the list. Counted from the tree, because the list's adapter
     * is the base class's wrapper and cannot be asked: the link, the index, then every section in
     * its order with its visible rows.
     */
    private fun listPositionOf(cat: SkSectionCategory): Int {
        var position = 0
        if (linkPref?.isVisible == true) position++
        if (indexPref?.isVisible == true) position++
        for (section in orderedSections()) {
            if (section === cat) return position
            position++
            for (i in 0 until section.preferenceCount) if (section.getPreference(i).isVisible) position++
        }
        return -1
    }

    /**
     * Re-render after a change: the rows of every open section are built again from the stored
     * values, the headings, the link and the chips are redrawn, and the Compose half of the app
     * is told — a knob that only moves its own preview is a bug.
     */
    private fun rebuild() {
        val ctx = context ?: return
        ShiroikumaTheme.refresh()
        for (cat in sections) {
            if (cat.sectionKey in filled) {
                cat.removeAll()
                filled.remove(cat.sectionKey)
                if (SkPageState.isOpen(ctx, cat.sectionKey)) fillSection(cat)
            }
            cat.refresh()
        }
        linkPref?.refresh()
        indexPref?.refresh()
        paintGround()
    }

    /** [rebuild] from inside a row's own listener: after it has returned, never under its feet */
    /** The access to all files as its row shows it: it is given on a page of the system */
    private var shownAccess: Boolean? = null

    override fun onResume() {
        super.onResume()
        if (shownAccess != null && shownAccess != SkFiles.allowed) rebuildSoon()
    }

    private fun rebuildSoon() {
        val v = view
        if (v != null) v.post { rebuild() } else rebuild()
    }

    /** A colour role changed: every screen reads the roles when it is built, so build this one again */
    private fun recolour() {
        ShiroikumaTheme.refresh()
        activity?.recreate()
    }

    // ---------------------------------------------------------------------------------------
    // The sections
    // ---------------------------------------------------------------------------------------

    private fun fillLanguage(cat: SkSectionCategory) {
        val ctx = requireContext()
        cat.addPreference(
            SkRow(
                ctx,
                SkRowLook(Icon.GLOBE, Does.CONTACT, pill = SkRowLook.Pill.MAIN, opens = true) {
                    // applying a language recreates the activity, which builds this page again
                    SkLanguage.showPicker(requireActivity()) { rebuildSoon() }
                },
            ).apply {
                key = "sk_ui_language"
                title = getString(R.string.sk_lang_row, SkLanguage.currentLabel(ctx))
                setSummary(R.string.sk_lang_row_summary)
            },
        )
    }

    private fun fillEximport(cat: SkSectionCategory) {
        val ctx = requireContext()
        val p = ShiroikumaUiPrefs

        // the section's one panel: its main action
        val dir = p.getString(ctx, p.KEY_EXPORT_DIR)
        cat.addPreference(
            SkRow(
                ctx,
                SkRowLook(Icon.EXPORT, Does.SHARE, pill = SkRowLook.Pill.MAIN, opens = true) {
                    ExportImportPanel(
                        requireActivity(),
                        onCloseAll = {
                            // Close the UI settings page behind the panel.
                            activity?.onBackPressedDispatcher?.onBackPressed()
                        },
                        onDirectoryChanged = { rebuildSoon() },
                    ).show()
                },
            ).apply {
                setTitle(R.string.sk_page_eximport_open)
                // Red until a backup directory is chosen — the same signal the panel itself
                // shows, so the warning is visible without opening it.
                if (dir.isBlank()) {
                    setSummary(R.string.sk_page_eximport_dir_unset)
                    warnSummary = true
                } else {
                    summary = dir
                }
            },
        )

        // The automation controls belong INSIDE this Export/Import section, directly below the
        // panel's row — this is a backup feature, so it lives where backup lives, and every
        // sister app looks the same. Not a section of its own.
        //
        // Three rows, in contract-v2 order: the master switch, the token question, and the token
        // itself — which is shown ONLY when the question is answered yes. A 48-character secret
        // sitting under an off switch invites 白い熊 to paste it somewhere it will do nothing.
        cat.addPreference(
            SkSwitchRow(ctx, SkRowLook(Icon.GLOBE, Does.CONNECT)).apply {
                setTitle(R.string.sk_page_automation_export)
                setSummary(R.string.sk_page_automation_export_summary)
                isChecked = AutomationAuth.enabled(ctx)
                setOnPreferenceChangeListener { _, newValue ->
                    AutomationAuth.setEnabled(ctx, newValue as Boolean)
                    true
                }
            },
        )
        cat.addPreference(
            SkSwitchRow(ctx, SkRowLook(Icon.PRIVACY, Does.BLOCK)).apply {
                setTitle(R.string.sk_page_automation_use_token)
                setSummary(R.string.sk_page_automation_use_token_summary)
                isChecked = AutomationAuth.requireToken(ctx)
                setOnPreferenceChangeListener { _, newValue ->
                    AutomationAuth.setRequireToken(ctx, newValue as Boolean)
                    // Redraw so the token row appears or disappears with the answer.
                    rebuildSoon()
                    true
                }
            },
        )
        if (AutomationAuth.requireToken(ctx)) {
            cat.addPreference(
                SkTokenRow(ctx, SkRowLook(Icon.COPY, Does.SHARE)) {
                    AutomationAuth.regenerate(ctx)
                    rebuildSoon()
                }.apply {
                    setTitle(R.string.sk_page_token)
                    summary = getString(R.string.sk_page_token_summary, AutomationAuth.abbreviated(ctx))
                    setOnPreferenceClickListener {
                        ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                            ClipData.newPlainText("token", AutomationAuth.token(ctx)),
                        )
                        ShiroikumaToast.show(ctx, getString(R.string.sk_page_token_copied), Toast.LENGTH_SHORT)
                        true
                    }
                },
            )
        }
        addRoleRows(cat, level = 3, heading = R.string.sk_page_sub_colours)
    }

    private fun fillFoundation(cat: SkSectionCategory) {
        addRoleRows(cat, level = 2)

        // The colours this page has always had. One that the role table stores under the same
        // key is shown once, as its role row above; the others keep their row here.
        var any = false
        for ((heading, entries) in LEGACY_COLOURS) {
            val shown = entries.filter { SkRoles.byKey(it.first) == null }
            if (shown.isEmpty()) continue
            any = true
            sub(cat, heading)
            for ((key, label) in shown) legacyColour(cat, label, key)
        }
        if (any) {
            preview(cat, level = 3)
            resetRow(cat, R.string.sk_page_reset_colours, ShiroikumaUiPrefs.Category.COLOURS)
        }
    }

    private fun fillText(cat: SkSectionCategory) {
        val ctx = requireContext()
        val p = ShiroikumaUiPrefs
        cat.addPreference(
            SkRow(ctx, SkRowLook(Icon.TEXT, Does.VIEW)).apply {
                setTitle(R.string.sk_page_font_family)
                summary = ShiroikumaFonts.displayName(ctx, p.getString(ctx, p.KEY_FONT_FAMILY))
                setOnPreferenceClickListener {
                    FontPicker.show(
                        ctx,
                        current = p.getString(ctx, p.KEY_FONT_FAMILY),
                        onPick = {
                            p.setString(ctx, p.KEY_FONT_FAMILY, it)
                            rebuildSoon()
                        },
                        onImport = { importFont.launch(arrayOf("font/*", "application/octet-stream", "*/*")) },
                        onDelete = {
                            ShiroikumaFonts.deleteFont(ctx, it)
                            rebuildSoon()
                        },
                    )
                    true
                }
            },
        )
        slider(cat, R.string.sk_page_font_weight, p.KEY_FONT_WEIGHT, Icon.GAUGE)
        slider(cat, R.string.sk_page_text_size, p.KEY_TEXT_SIZE, Icon.SIZE)
        slider(cat, R.string.sk_page_heading_size, p.KEY_HEADING_SIZE, Icon.SIZE)
        slider(cat, R.string.sk_page_summary_size, p.KEY_SUMMARY_SIZE, Icon.SIZE)
        slider(cat, R.string.sk_page_letter_spacing, p.KEY_TEXT_LETTER_SPACING, Icon.MOVE)
        toggle(cat, R.string.sk_page_heading_bold, p.KEY_HEADING_BOLD, Icon.TOGGLE)
        preview(cat)
        resetRow(cat, R.string.sk_page_reset_typography, ShiroikumaUiPrefs.Category.TYPOGRAPHY)
        addRoleRows(cat, level = 3, heading = R.string.sk_page_sub_colours)
    }

    private fun fillShape(cat: SkSectionCategory) {
        val p = ShiroikumaUiPrefs
        sub(cat, R.string.sk_page_sub_boxes)
        slider(cat, R.string.sk_page_corner_radius, p.KEY_CORNER_RADIUS, Icon.KEYCAP, level = 3)
        slider(cat, R.string.sk_page_border_width, p.KEY_BORDER_WIDTH, Icon.LAYERS, level = 3)
        sub(cat, R.string.sk_page_sub_lines)
        slider(cat, R.string.sk_page_divider_height, p.KEY_DIVIDER_HEIGHT, Icon.LIST, level = 3)
        slider(cat, R.string.sk_page_heading_underline, p.KEY_HEADING_UNDERLINE, Icon.TEXT, level = 3)
        sub(cat, R.string.sk_page_sub_pills)
        slider(cat, R.string.sk_page_pill_radius, p.KEY_PILL_RADIUS, Icon.KEYCAP, level = 3)
        slider(cat, R.string.sk_page_pill_border, p.KEY_PILL_BORDER, Icon.LAYERS, level = 3)
        preview(cat, level = 3)
        resetRow(cat, R.string.sk_page_reset_shape, ShiroikumaUiPrefs.Category.SHAPE)
        addRoleRows(cat, level = 3, heading = R.string.sk_page_sub_colours)
    }

    private fun fillSpacing(cat: SkSectionCategory) {
        val p = ShiroikumaUiPrefs
        slider(cat, R.string.sk_page_row_padding, p.KEY_ROW_PADDING, Icon.SIZE)
        slider(cat, R.string.sk_page_group_gap, p.KEY_GROUP_GAP, Icon.MOVE)
        slider(cat, R.string.sk_page_indent_step, p.KEY_INDENT_STEP, Icon.RIGHT)
        slider(cat, R.string.sk_page_icon_size, p.KEY_ICON_SIZE, Icon.STAR)
        preview(cat)
        resetRow(cat, R.string.sk_page_reset_spacing, ShiroikumaUiPrefs.Category.SPACING)
        addRoleRows(cat, level = 3, heading = R.string.sk_page_sub_colours)
    }

    private fun fillLists(cat: SkSectionCategory) {
        val p = ShiroikumaUiPrefs
        slider(cat, R.string.sk_page_card_border, p.KEY_CARD_BORDER, Icon.LAYERS)
        slider(cat, R.string.sk_page_card_radius, p.KEY_CARD_RADIUS, Icon.KEYCAP)
        toggle(cat, R.string.sk_page_list_icon_tint, p.KEY_LIST_ICON_TINT, Icon.PALETTE)
        preview(cat)
        resetRow(cat, R.string.sk_page_reset_lists, ShiroikumaUiPrefs.Category.LISTS)
        addRoleRows(cat, level = 3, heading = R.string.sk_page_sub_colours)
    }

    /** The filter head above every list that is narrowed: a working sample, its measures, its colours */
    private fun fillFilters(cat: SkSectionCategory) {
        val p = ShiroikumaUiPrefs
        cat.addPreference(SkFilterPreviewRow(requireContext()))
        sub(cat, R.string.sk_page_filter_sub_field)
        slider(cat, R.string.sk_page_filter_field_height, p.KEY_FILTER_FIELD_HEIGHT, Icon.SIZE, level = 3)
        slider(cat, R.string.sk_page_filter_field_frame, p.KEY_FILTER_FIELD_FRAME, Icon.LAYERS, level = 3)
        sub(cat, R.string.sk_page_filter_sub_bar)
        slider(cat, R.string.sk_page_filter_bar_height, p.KEY_FILTER_BAR_HEIGHT, Icon.SIZE, level = 3)
        slider(cat, R.string.sk_page_filter_bar_chosen, p.KEY_FILTER_BAR_CHOSEN, Icon.SIZE, level = 3)
        slider(cat, R.string.sk_page_filter_bar_dim, p.KEY_FILTER_BAR_DIM, Icon.PALETTE, level = 3)
        slider(cat, R.string.sk_page_filter_bar_min, p.KEY_FILTER_BAR_MIN, Icon.MOVE, level = 3)
        sub(cat, R.string.sk_page_filter_sub_chips)
        slider(cat, R.string.sk_page_filter_frame_off, p.KEY_FILTER_FRAME_OFF, Icon.LAYERS, level = 3)
        slider(cat, R.string.sk_page_filter_frame_on, p.KEY_FILTER_FRAME_ON, Icon.LAYERS, level = 3)
        slider(cat, R.string.sk_page_filter_glow, p.KEY_FILTER_GLOW, Icon.SPARK, level = 3)
        slider(cat, R.string.sk_page_filter_glow_strength, p.KEY_FILTER_GLOW_STRENGTH, Icon.SPARK, level = 3)
        slider(cat, R.string.sk_page_filter_chip_height, p.KEY_FILTER_CHIP_HEIGHT, Icon.SIZE, level = 3)
        slider(cat, R.string.sk_page_filter_chip_text, p.KEY_FILTER_CHIP_TEXT, Icon.TEXT, level = 3)
        slider(cat, R.string.sk_page_filter_round, p.KEY_FILTER_ROUND, Icon.SIZE, level = 3)
        slider(cat, R.string.sk_page_filter_badge, p.KEY_FILTER_BADGE, Icon.SIZE, level = 3)
        sub(cat, R.string.sk_page_filter_sub_panel)
        slider(cat, R.string.sk_page_filter_panel_frame, p.KEY_FILTER_PANEL_FRAME, Icon.LAYERS, level = 3)
        slider(cat, R.string.sk_page_filter_panel_radius, p.KEY_FILTER_PANEL_RADIUS, Icon.KEYCAP, level = 3)
        resetRow(cat, R.string.sk_page_reset_filters, ShiroikumaUiPrefs.Category.FILTERS)
        addRoleRows(cat, level = 3, heading = R.string.sk_page_sub_colours)
    }

    /** The file dialog: the tag list its search reads, then the colours */
    private fun fillFiles(cat: SkSectionCategory) {
        val ctx = requireContext()
        SkTagStore.load(ctx)
        shownAccess = SkFiles.allowed
        if (SkFiles.askable) {
            cat.addPreference(
                SkRow(
                    ctx,
                    SkRowLook(Icon.DIRECTORY, if (SkFiles.allowed) Does.CONNECT else Does.BLOCK, pill = SkRowLook.Pill.REGULAR, opens = true) { SkFiles.openSettings(ctx) },
                ).apply {
                    key = "sk_ui_files_access"
                    setTitle(R.string.sk_files_access)
                    setSummary(if (SkFiles.allowed) R.string.sk_files_access_is else R.string.sk_files_access_is_not)
                },
            )
        }
        val set = SkTagStore.path
        cat.addPreference(
            SkRow(
                ctx,
                SkRowLook(Icon.TAG, Does.CONTACT, pill = SkRowLook.Pill.REGULAR, opens = true) { chooseTagList.launch(arrayOf("*/*")) },
            ).apply {
                key = "sk_ui_tag_list"
                setTitle(R.string.sk_tag_list)
                summary = getString(R.string.sk_tag_list_note) + "\n" + set.ifEmpty { getString(R.string.sk_tag_list_none) }
            },
        )
        if (set.isNotEmpty()) {
            cat.addPreference(
                SkRow(
                    ctx,
                    SkRowLook(Icon.CLOSE, Does.BLOCK, pill = SkRowLook.Pill.REGULAR) {
                        SkTagStore.store(ctx, "")
                        rebuildSoon()
                    },
                ).apply {
                    key = "sk_ui_tag_list_clear"
                    setTitle(R.string.sk_tag_list_clear)
                },
            )
        }
        addRoleRows(cat, level = 3, heading = R.string.sk_page_sub_colours)
    }

    private fun fillMaintenance(cat: SkSectionCategory) {
        val ctx = requireContext()
        cat.addPreference(
            SkRow(
                ctx,
                SkRowLook(Icon.RESET, Does.CONNECT, pill = SkRowLook.Pill.REGULAR) {
                    af.shizuku.manager.shiroikuma.filters.FilterLookPrefs.resetOrder(ctx)
                    ShiroikumaToast.show(ctx, getString(R.string.sk_page_reset_filter_order_done), Toast.LENGTH_SHORT)
                },
            ).apply {
                key = "sk_ui_reset_filter_order"
                setTitle(R.string.sk_page_reset_filter_order)
                setSummary(R.string.sk_page_reset_filter_order_summary)
            },
        )
        cat.addPreference(
            SkRow(
                ctx,
                SkRowLook(Icon.RESET, Does.CONNECT, pill = SkRowLook.Pill.REGULAR) {
                    SkPageState.resetOrder(ctx)
                    applySectionOrder()
                },
            ).apply {
                key = "sk_ui_reset_order"
                setTitle(R.string.sk_page_reset_order)
                setSummary(R.string.sk_page_reset_order_summary)
            },
        )
        cat.addPreference(
            SkRow(
                ctx,
                SkRowLook(Icon.PALETTE, Does.DELETE, pill = SkRowLook.Pill.REGULAR, deletes = true) {
                    confirmReset(R.string.sk_page_reset_all_colours, R.string.sk_page_reset_all_colours_confirm) {
                        SkRoles.resetAll()
                        ShiroikumaUiPrefs.resetCategory(ctx, ShiroikumaUiPrefs.Category.COLOURS)
                        recolour()
                    }
                },
            ).apply {
                key = "sk_ui_reset_colours"
                setTitle(R.string.sk_page_reset_all_colours)
                setSummary(R.string.sk_page_reset_all_colours_summary)
            },
        )
        cat.addPreference(
            SkRow(
                ctx,
                SkRowLook(Icon.RESET, Does.DELETE, pill = SkRowLook.Pill.REGULAR, deletes = true) {
                    confirmReset(R.string.sk_page_restore_defaults, R.string.sk_page_restore_defaults_confirm) {
                        ShiroikumaUiPrefs.Category.entries.forEach { ShiroikumaUiPrefs.resetCategory(ctx, it) }
                        SkRoles.resetAll()
                        recolour()
                    }
                },
            ).apply {
                key = "sk_ui_restore_defaults"
                setTitle(R.string.sk_page_restore_defaults)
                setSummary(R.string.sk_page_restore_defaults_summary)
            },
        )
        addRoleRows(cat, level = 3, heading = R.string.sk_page_sub_colours)
    }

    /**
     * A reset that wipes what was set by hand asks first. Cancel stands in the positive slot and
     * the reset is the red choice in the quiet one, as the house's destructive dialogs do.
     */
    private fun confirmReset(
        @StringRes title: Int,
        @StringRes message: Int,
        onReset: () -> Unit,
    ) {
        val ctx = requireContext()
        var handled = false
        val dialog =
            androidx.appcompat.app.AlertDialog
                .Builder(ctx, R.style.Theme_Shiroikuma_Dialog)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(android.R.string.cancel, null)
                .setNegativeButton(R.string.sk_page_reset_confirm) { _, _ ->
                    if (!handled) {
                        handled = true
                        onReset()
                    }
                }.show()
        ShiroikumaDialogs.style(dialog)
        ShiroikumaDialogs.markDestructive(dialog, android.content.DialogInterface.BUTTON_NEGATIVE)
    }

    // ---------------------------------------------------------------------------------------
    // Row builders
    // ---------------------------------------------------------------------------------------

    /**
     * The colour rows of [cat]: one per role the role table files under this section's key, each
     * with its icon, label and swatch. A tap opens the RGBA picker, whose “Default” puts that one
     * role back. Under [heading] when the section has other rows of its own.
     */
    private fun addRoleRows(
        cat: SkSectionCategory,
        level: Int,
        @StringRes heading: Int = 0,
    ) {
        val ctx = requireContext()
        val roles = SkRole.entries.filter { it.section.key == cat.sectionKey }
        if (roles.isEmpty()) return
        if (heading != 0) sub(cat, heading)
        for (role in roles) cat.addPreference(roleRow(ctx, role, level))
    }

    private fun roleRow(
        ctx: Context,
        role: SkRole,
        level: Int,
    ): SkRoleRow =
        SkRoleRow(ctx, role, level).apply {
            setOnPreferenceClickListener {
                ColorPicker.show(
                    ctx,
                    getString(role.labelRes),
                    SkRoles[role],
                    live = false,
                    onDefault = {
                        SkRoles.set(role, null)
                        recolour()
                    },
                ) { picked ->
                    SkRoles.set(role, picked)
                    recolour()
                }
                true
            }
        }

    /** "This page": its own colours, then the seven section-icon colours under their own heading */
    private fun fillPage(cat: SkSectionCategory) {
        val ctx = requireContext()
        val (tones, others) = SkRole.entries.filter { it.section.key == cat.sectionKey }.partition { it.key.startsWith("sk_section_") }
        for (role in others) cat.addPreference(roleRow(ctx, role, level = 2))
        if (tones.isNotEmpty()) {
            sub(cat, R.string.sk_page_sub_section_icons)
            for (role in tones) cat.addPreference(roleRow(ctx, role, level = 3))
        }
    }

    private fun sub(
        cat: SkSectionCategory,
        @StringRes heading: Int,
    ) {
        cat.addPreference(SkSubheading(requireContext(), getString(heading)))
    }

    private fun legacyColour(
        cat: SkSectionCategory,
        @StringRes label: Int,
        key: String,
    ) {
        val ctx = requireContext()
        cat.addPreference(
            SkSwatchRow(ctx, SkRowLook(Icon.PALETTE, Does.VIEW, level = 3)).apply {
                setTitle(label)
                color = ShiroikumaUiPrefs.getInt(ctx, key)
                summary = SkSwatchRow.hex(color)
                setOnPreferenceClickListener {
                    ColorPicker.show(
                        ctx,
                        getString(label),
                        ShiroikumaUiPrefs.getInt(ctx, key),
                        onDefault = {
                            ShiroikumaUiPrefs.reset(ctx, key)
                            rebuildSoon()
                        },
                    ) { picked ->
                        // live, on every move of a slider: the row, the previews and the app
                        ShiroikumaUiPrefs.setInt(ctx, key, picked)
                        summary = SkSwatchRow.hex(picked)
                        color = picked
                        ShiroikumaTheme.refresh()
                        notifyPreviewsChanged()
                    }
                    true
                }
            },
        )
    }

    private fun slider(
        cat: SkSectionCategory,
        @StringRes label: Int,
        key: String,
        icon: Icon,
        level: Int = 2,
    ) {
        val ctx = requireContext()
        val knob = ShiroikumaUiPrefs.INT_DEFAULTS[key] ?: return
        cat.addPreference(
            SkSliderRow(ctx, SkRowLook(icon, Does.VIEW, level)).apply {
                setTitle(label)
                unit = knob.unit
                parts = knob.parts
                min = knob.min
                max = knob.max
                value = ShiroikumaUiPrefs.getInt(ctx, key)
                updatesContinuously = true
                setOnPreferenceChangeListener { _, newValue ->
                    ShiroikumaUiPrefs.setInt(ctx, key, newValue as Int)
                    // Refresh the previews without rebuilding the whole tree mid-drag.
                    ShiroikumaTheme.refresh()
                    notifyPreviewsChanged()
                    true
                }
            },
        )
    }

    private fun toggle(
        cat: SkSectionCategory,
        @StringRes label: Int,
        key: String,
        icon: Icon,
        level: Int = 2,
    ) {
        val ctx = requireContext()
        cat.addPreference(
            SkSwitchRow(ctx, SkRowLook(icon, Does.VIEW, level)).apply {
                setTitle(label)
                isChecked = ShiroikumaUiPrefs.getBool(ctx, key)
                setOnPreferenceChangeListener { _, newValue ->
                    ShiroikumaUiPrefs.setBool(ctx, key, newValue as Boolean)
                    rebuildSoon()
                    true
                }
            },
        )
    }

    private fun preview(
        cat: SkSectionCategory,
        level: Int = 2,
    ) {
        cat.addPreference(SkPreviewRow(requireContext(), level))
    }

    private fun resetRow(
        cat: SkSectionCategory,
        @StringRes label: Int,
        category: ShiroikumaUiPrefs.Category,
    ) {
        val ctx = requireContext()
        cat.addPreference(
            SkRow(
                ctx,
                SkRowLook(Icon.RESET, Does.CONNECT, pill = SkRowLook.Pill.REGULAR) {
                    ShiroikumaUiPrefs.resetCategory(ctx, category)
                    rebuildSoon()
                },
            ).apply {
                setTitle(label)
                setSummary(R.string.sk_page_reset_summary)
            },
        )
    }

    /** Ask every preview row to redraw (cheap — they rebuild their own sample card). */
    private fun notifyPreviewsChanged() {
        for (cat in sections) {
            for (i in 0 until cat.preferenceCount) {
                (cat.getPreference(i) as? SkPreviewRow)?.refresh()
                (cat.getPreference(i) as? SkFilterPreviewRow)?.refresh()
            }
        }
    }

    companion object {
        /** Open this page directly (used by the home screen's settings-cog long-press). */
        fun intent(context: Context): Intent =
            Intent(context, SettingsActivity::class.java)
                .putExtra(EXTRA_OPEN_SHIROIKUMA_UI, true)

        const val EXTRA_OPEN_SHIROIKUMA_UI = "open_shiroikuma_ui"

        // The keys of the page's own sections. A section of the role table with the same key
        // puts its colour rows inside that section.
        const val KEY_LANGUAGE = "language"
        const val KEY_EXIMPORT = "eximport"
        const val KEY_FOUNDATION = "foundation"
        const val KEY_TEXT = "text"
        const val KEY_SHAPE = "shape"
        const val KEY_SPACING = "spacing"
        const val KEY_LISTS = "lists"
        const val KEY_MAINTENANCE = "maintenance"

        /**
         * The icon of a role section and what kind of thing it is, by its key in the role table.
         * A key that is not listed gets the palette in the base colour. Rose is on Toasts alone.
         */
        private val ROLE_SECTION_LOOK: Map<String, Pair<Icon, SkTone>> =
            mapOf(
                "buttons" to (Icon.POINTER to SkTone.CONTROLS),
                "switches" to (Icon.TOGGLE to SkTone.CONTROLS),
                "marks" to (Icon.CHECK to SkTone.CONTROLS),
                "sliders" to (Icon.SLIDERS to SkTone.CONTROLS),
                "filters" to (Icon.FUNNEL to SkTone.CONTROLS),
                "dialogs" to (Icon.COPY to SkTone.REACH),
                "files" to (Icon.DIRECTORY to SkTone.FRAME),
                "share" to (Icon.SHARE to SkTone.REACH),
                "menus" to (Icon.LIST to SkTone.REACH),
                "sheets" to (Icon.INFO to SkTone.REACH),
                "widgets" to (Icon.DEVICE to SkTone.REACH),
                "notifications" to (Icon.INFO to SkTone.REACH),
                "fields" to (Icon.EDIT to SkTone.WORDS),
                "terminal" to (Icon.CODE to SkTone.WORDS),
                "logs" to (Icon.HISTORY to SkTone.WORDS),
                "bars" to (Icon.DEVICE to SkTone.FRAME),
                "drawer" to (Icon.LEFT to SkTone.FRAME),
                "navigation" to (Icon.BRANCH to SkTone.FRAME),
                "cards" to (Icon.LAYERS to SkTone.FRAME),
                "home" to (Icon.STAR to SkTone.BASE),
                "status" to (Icon.GAUGE to SkTone.FRAME),
                "hub" to (Icon.LAYERS to SkTone.FRAME),
                "widget" to (Icon.DEVICE to SkTone.REACH),
                "scheme" to (Icon.PALETTE to SkTone.BASE),
                "settings" to (Icon.SLIDERS to SkTone.BASE),
                "page" to (Icon.BOOK to SkTone.BASE),
                "icons" to (Icon.EYE to SkTone.BASE),
                "apps" to (Icon.KEYBOARD to SkTone.BASE),
                "diagnostics" to (Icon.GAUGE to SkTone.WARNING),
                "warnings" to (Icon.BLOCK to SkTone.WARNING),
                "toasts" to (Icon.SPARK to SkTone.FLASH),
            )

        /**
         * The eleven colours and the card fill this page had before the role table, under their
         * old sub-headings. Each is shown here only while no role is stored under its key.
         */
        private val LEGACY_COLOURS: List<Pair<Int, List<Pair<String, Int>>>> =
            listOf(
                R.string.sk_page_sub_surfaces to
                    listOf(
                        ShiroikumaUiPrefs.KEY_COLOR_BACKGROUND to R.string.sk_page_colour_background,
                        ShiroikumaUiPrefs.KEY_CARD_FILL to R.string.sk_page_colour_card_fill,
                    ),
                R.string.sk_page_sub_text to
                    listOf(
                        ShiroikumaUiPrefs.KEY_COLOR_TEXT to R.string.sk_page_colour_text,
                        ShiroikumaUiPrefs.KEY_COLOR_TEXT_DIM to R.string.sk_page_colour_text_dim,
                        ShiroikumaUiPrefs.KEY_COLOR_HEADING to R.string.sk_page_colour_heading,
                        ShiroikumaUiPrefs.KEY_COLOR_WARN to R.string.sk_page_colour_warn,
                    ),
                R.string.sk_page_sub_accents to
                    listOf(
                        ShiroikumaUiPrefs.KEY_COLOR_ACCENT to R.string.sk_page_colour_accent,
                        ShiroikumaUiPrefs.KEY_COLOR_BORDER to R.string.sk_page_colour_border,
                        ShiroikumaUiPrefs.KEY_COLOR_BORDER_MINOR to R.string.sk_page_colour_border_minor,
                        ShiroikumaUiPrefs.KEY_COLOR_DIVIDER to R.string.sk_page_colour_divider,
                        ShiroikumaUiPrefs.KEY_COLOR_ICON to R.string.sk_page_colour_icon,
                    ),
            )
    }
}
