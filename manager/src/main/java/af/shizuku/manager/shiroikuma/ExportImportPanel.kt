package af.shizuku.manager.shiroikuma

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkInk
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import java.io.File

/**
 * The Export / import panel — the first, separated section at the top of the 白い熊 雫 UI page.
 *
 * Visual format = the Kōjiki export/import sheet: the whole panel in **one bordered rounded box** —
 * centred bold title, dim intro, a bordered tappable directory box (small label over the bold value,
 * **warn-red when unset**), the last-backup line, a thin divider, Select all + the category
 * checkboxes, a divider, then the **ArcaneChat button bar**: Cancel alone on the left, Import and
 * Export grouped on the right, all as fully round pills.
 *
 * Shown as a dialog over the UI page. The dialog-chain behaviour is specified:
 * - **Successful export** → OK closes the info dialog, this panel, *and* the UI settings page.
 * - **Successful import** → "Later" closes the whole chain the same way; "Restart now" restarts.
 * - **Failures** ("Export failed…", "No categories selected.") leave the panel open.
 */
class ExportImportPanel(
    private val activity: Activity,
    /** Called when the whole chain should close — the panel and the UI settings page behind it. */
    private val onCloseAll: () -> Unit,
    /** Called when the backup directory was set: the page's own row shows it */
    private val onDirectoryChanged: () -> Unit = {},
) {
    private val context: Context = activity
    private val selected: MutableSet<ShiroikumaUiPrefs.Category> =
        ShiroikumaBackup.categories().toMutableSet()

    private var dialog: AlertDialog? = null
    private lateinit var root: LinearLayout

    // every colour of the panel is a role of the section "Dialogs", or the page's own ink
    private val accent get() = SkRoles[SkRole.DIALOG_TEXT]
    private val title get() = SkRoles[SkRole.DIALOG_TITLE]
    private val frame get() = SkRoles[SkRole.DIALOG_FRAME]
    private val dim get() = SkInk.note
    private val warn get() = SkInk.warn
    private val bg get() = SkRoles[SkRole.DIALOG_GROUND]
    private val mark get() = SkRoles[SkRole.DIALOG_MARK]

    private fun str(id: Int, vararg args: Any): String = context.getString(id, *args)

    fun show() {
        val scroll = ScrollView(context).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            clipToPadding = false
        }
        root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(14))
            clipToPadding = false
            clipChildren = false
        }
        scroll.addView(root)

        dialog = AlertDialog.Builder(context, R.style.Theme_Shiroikuma_Dialog)
            .setView(scroll)
            .create()
        dialog?.show()
        dialog?.let { ShiroikumaDialogs.style(it) }
        rebuild()
    }

    private fun dismissPanel() {
        dialog?.dismiss()
        dialog = null
    }

    // ---- the page ---------------------------------------------------------------------------

    private fun rebuild() {
        root.removeAllViews()

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(20))
            clipToPadding = false
            clipChildren = false
            background = GradientDrawable().apply {
                setColor(bg)
                setStroke(dp(ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_CARD_BORDER)), frame)
                cornerRadius = dp(ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_CORNER_RADIUS)).toFloat()
            }
        }
        root.addView(
            box,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        box.addView(heading(str(R.string.sk_exim_title)))
        box.addView(caption(str(R.string.sk_exim_intro)).apply { setPadding(0, 0, 0, dp(10)) })

        if (!hasAllFilesAccess()) {
            box.addView(caption(str(R.string.sk_exim_access_needed), color = warn))
            box.addView(pillButton(str(R.string.sk_exim_grant), icon = SkIcons.Icon.PRIVACY, does = SkIcons.Does.CONNECT) { requestAllFilesAccess() })
            box.addView(spacer(6))
        }

        box.addView(dirRow())
        box.addView(statusLine())

        box.addView(divider())
        box.addView(selectAllRow())
        ShiroikumaBackup.categories().forEach { box.addView(categoryRow(it)) }

        box.addView(divider(topGap = 8))
        box.addView(actionRow())
    }

    /** The directory box: bordered, clearly tappable — small label over the bold value, red when unset. */
    private fun dirRow(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true
        isFocusable = true
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply {
            setColor(bg)
            setStroke(Pills.dp(context, Pills.REGULAR_DP), SkRoles[SkRole.FIELD_FRAME])
            cornerRadius = dp(10).toFloat()
        }
        setOnClickListener { editDir() }
        addView(TextView(context).apply {
            text = str(R.string.sk_exim_dir_label)
            setTextColor(dim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        })
        val set = ShiroikumaUiPrefs.getString(context, ShiroikumaUiPrefs.KEY_EXPORT_DIR).takeIf { it.isNotBlank() }
        addView(TextView(context).apply {
            text = set ?: str(R.string.sk_exim_dir_unset)
            setTextColor(if (set == null) warn else accent)
            setTypeface(typeface, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        })
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6); bottomMargin = dp(6) }
    }

    private fun statusLine(): View {
        val (text, isWarn) = lastBackupStatus()
        return TextView(context).apply {
            this.text = text
            setTextColor(if (isWarn) warn else dim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(2), 0, 0, dp(8))
        }
    }

    /** Queried on opening the page: the newest export in the configured directory. */
    private fun lastBackupStatus(): Pair<String, Boolean> {
        val dir = ShiroikumaBackup.exportDir(context)
            ?: return str(R.string.sk_exim_no_dir) to true
        val newest = ShiroikumaBackup.listBackups(dir).firstOrNull()
            ?: return str(R.string.sk_exim_no_backup) to true
        val ts = DateFormat.getDateFormat(context).format(newest.lastModified()) + " " +
            DateFormat.getTimeFormat(context).format(newest.lastModified())
        return str(R.string.sk_exim_last_backup, ts) to false
    }

    private fun selectAllRow(): View = checkbox(str(R.string.sk_exim_select_all), bold = true).apply {
        isChecked = selected.size == ShiroikumaBackup.categories().size
        setOnClickListener {
            if (isChecked) selected.addAll(ShiroikumaBackup.categories()) else selected.clear()
            rebuild()
        }
    }

    private fun categoryRow(category: ShiroikumaUiPrefs.Category): View =
        checkbox(str(category.labelRes)).apply {
            isChecked = category in selected
            setOnCheckedChangeListener { _, checked ->
                if (checked) selected.add(category) else selected.remove(category)
            }
        }

    /** The ArcaneChat button bar: Cancel alone left, Import + Export grouped right, all round pills. */
    private fun actionRow(): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        clipChildren = false
        clipToPadding = false
        setPadding(0, dp(14), 0, 0)
        addView(pillButton(str(R.string.sk_exim_cancel)) { dismissPanel() })
        addView(View(context).also { it.layoutParams = LinearLayout.LayoutParams(0, 0, 1f) })
        addView(pillButton(str(R.string.sk_exim_import), icon = SkIcons.Icon.IMPORT, does = SkIcons.Does.SHARE) { onImport() }.also {
            (it.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)
        })
        // the one thing the panel is for: its main pill
        addView(pillButton(str(R.string.sk_exim_export), main = true, icon = SkIcons.Icon.EXPORT, does = SkIcons.Does.SHARE) { onExport() })
    }

    // ---- export -----------------------------------------------------------------------------

    private fun onExport() {
        if (!ensureReady()) return
        if (selected.isEmpty()) {
            // Failure: the panel stays open.
            ShiroikumaDialogs.ok(context, str(R.string.sk_exim_export), str(R.string.sk_exim_none_selected))
            return
        }
        val dir = ShiroikumaBackup.exportDir(context)!!
        val name = ShiroikumaBackup.exportFileName()
        val parts = selected.toSet()

        val result = runCatching {
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, name)
            file.outputStream().use {
                ShiroikumaBackup.export(context, parts, it, ShiroikumaBackup.appVersion(context))
            }
            file
        }

        result.onSuccess { file ->
            val size = humanSize(file.length())
            // Success → OK closes the info dialog, this panel AND the UI settings page.
            ShiroikumaDialogs.ok(
                context,
                str(R.string.sk_exim_export_done),
                str(R.string.sk_exim_export_done_message, file.name, size, parts.size, file.parent ?: "")
            ) {
                dismissPanel()
                onCloseAll()
            }
        }.onFailure {
            // Failure: the panel stays open.
            ShiroikumaDialogs.ok(context, str(R.string.sk_exim_export), str(R.string.sk_exim_export_failed, it.message ?: str(R.string.sk_exim_unknown_error)))
        }
    }

    // ---- import -----------------------------------------------------------------------------

    private fun onImport() {
        if (!ensureReady()) return
        if (selected.isEmpty()) {
            ShiroikumaDialogs.ok(context, str(R.string.sk_exim_import), str(R.string.sk_exim_none_selected))
            return
        }
        val backups = ShiroikumaBackup.listBackups(ShiroikumaBackup.exportDir(context))
        if (backups.isEmpty()) {
            ShiroikumaDialogs.ok(context, str(R.string.sk_exim_import), str(R.string.sk_exim_no_backups))
            return
        }
        val names = backups.map { it.name }.toTypedArray()
        AlertDialog.Builder(context, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(R.string.sk_exim_pick_backup)
            .setItems(names) { _, which -> runImport(backups[which]) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { ShiroikumaDialogs.style(it) }
    }

    private fun runImport(file: File) {
        val parts = selected.toSet()
        val result = runCatching {
            file.inputStream().use { ShiroikumaBackup.import(context, parts, it) }
        }
        result.onSuccess { res ->
            val body = buildString {
                res.lines.forEach { appendLine(it) }
                if (res.errors.isNotEmpty()) {
                    appendLine()
                    appendLine("⚠ " + res.errors.joinToString(", "))
                }
                appendLine()
                append(str(R.string.sk_exim_restart_note))
            }.trim()

            if (res.ok) {
                // Success → both buttons close the whole chain; "Restart now" also restarts.
                ShiroikumaDialogs.choice(
                    context,
                    str(R.string.sk_exim_import_done),
                    body,
                    positive = str(R.string.sk_exim_restart_now),
                    negative = str(R.string.sk_exim_later),
                    onPositive = {
                        dismissPanel()
                        onCloseAll()
                        restartApp()
                    },
                    onNegative = {
                        dismissPanel()
                        onCloseAll()
                    }
                )
            } else {
                // Partial failure: leave the panel open.
                ShiroikumaDialogs.ok(context, str(R.string.sk_exim_import), body)
            }
        }.onFailure {
            ShiroikumaDialogs.ok(context, str(R.string.sk_exim_import), str(R.string.sk_exim_import_failed, it.message ?: str(R.string.sk_exim_unknown_error)))
        }
    }

    private fun restartApp() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK) }
        if (intent != null) {
            context.startActivity(intent)
            Runtime.getRuntime().exit(0)
        }
    }

    // ---- directory -----------------------------------------------------------------------------

    private fun ensureReady(): Boolean {
        if (!hasAllFilesAccess()) {
            requestAllFilesAccess(); return false
        }
        if (ShiroikumaBackup.exportDir(context) == null) {
            editDir(); return false
        }
        return true
    }

    private fun editDir() {
        val current = ShiroikumaUiPrefs.getString(context, ShiroikumaUiPrefs.KEY_EXPORT_DIR)
        val input = EditText(context).apply {
            setText(current)
            hint = "/storage/emulated/0/…"
            setSingleLine()
            setTextColor(SkRoles[SkRole.FIELD_TEXT])
            setHintTextColor(SkRoles[SkRole.FIELD_HINT])
        }
        val box = FrameLayout(context).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(input) }
        AlertDialog.Builder(context, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(R.string.sk_exim_dir_label)
            .setMessage(R.string.sk_exim_dir_message)
            .setView(box)
            .setPositiveButton(R.string.sk_exim_save) { _, _ -> saveDir(input.text.toString()) }
            .setNeutralButton(R.string.sk_exim_browse) { _, _ ->
                val start = current.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isDirectory }
                    ?: Environment.getExternalStorageDirectory()
                browseForDirectory(start) { picked -> saveDir(picked.absolutePath) }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { ShiroikumaDialogs.style(it) }
    }

    private fun saveDir(path: String) {
        ShiroikumaUiPrefs.setString(context, ShiroikumaUiPrefs.KEY_EXPORT_DIR, path.trim())
        rebuild()
        onDirectoryChanged()
    }

    private fun browseForDirectory(dir: File, onPick: (File) -> Unit) {
        if (!hasAllFilesAccess()) {
            requestAllFilesAccess(); return
        }
        val subDirs = dir.listFiles { f -> f.isDirectory }?.sortedBy { it.name.lowercase() } ?: emptyList()
        val labels = mutableListOf<String>()
        val targets = mutableListOf<File?>()
        labels.add("✓ " + str(R.string.sk_exim_use_this_dir)); targets.add(null)
        dir.parentFile?.let { labels.add(".. (${it.name.ifBlank { "/" }})"); targets.add(it) }
        subDirs.forEach { labels.add("📁 ${it.name}"); targets.add(it) }
        AlertDialog.Builder(context, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(dir.absolutePath)
            .setItems(labels.toTypedArray()) { _, which ->
                val t = targets[which]
                if (t == null) onPick(dir) else browseForDirectory(t, onPick)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { ShiroikumaDialogs.style(it) }
    }

    private fun hasAllFilesAccess(): Boolean = Environment.isExternalStorageManager()

    private fun requestAllFilesAccess() {
        val pkg = "package:" + context.packageName
        try {
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse(pkg))
            )
        } catch (_: Exception) {
            runCatching {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    // ---- view builders ----------------------------------------------------------------------

    private fun heading(text: String) = TextView(context).apply {
        this.text = text
        setTextColor(title)
        setTypeface(ShiroikumaFonts.current(context), Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        gravity = Gravity.CENTER
        setPadding(0, dp(2), 0, dp(6))
    }

    private fun caption(text: String, topGap: Int = 0, color: Int = dim) = TextView(context).apply {
        this.text = text
        setTextColor(color)
        typeface = ShiroikumaFonts.current(context)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topGap) }
    }

    private fun checkbox(labelText: String, bold: Boolean = false): CheckBox = CheckBox(context).apply {
        text = labelText
        setTextColor(accent)
        setTypeface(ShiroikumaFonts.current(context), if (bold) Typeface.BOLD else Typeface.NORMAL)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        // a selection mark: which categories are chosen
        buttonTintList = ColorStateList.valueOf(mark)
        setPadding(dp(8), dp(7), 0, dp(7))
    }

    private fun divider(topGap: Int = 0): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            .apply { topMargin = dp(topGap) }
        setBackgroundColor(SkInk.divider)
    }

    private fun spacer(height: Int) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(height))
    }

    /** A pill of the panel: unfilled, 1.25 dp, or 3 dp and bold for the panel's main action */
    private fun pillButton(
        text: String,
        main: Boolean = false,
        icon: SkIcons.Icon? = null,
        does: SkIcons.Does = SkIcons.Does.VIEW,
        onClick: () -> Unit,
    ): Button =
        Pills.button(context, text, main = main, color = SkRoles[SkRole.DIALOG_BUTTON_FRAME], icon = icon, does = does, onClick = onClick).apply {
            setTypeface(ShiroikumaFonts.current(context), if (main) Typeface.BOLD else Typeface.NORMAL)
            // the panel dresses its own buttons; the dialog pass must not make every one a dialog button
            ShiroikumaDialogs.keep(this)
            layoutParams =
                LinearLayout
                    .LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply {
                        topMargin = dp(8)
                        gravity = Gravity.CENTER
                    }
        }

    private fun humanSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> String.format("%.1f kB", bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
}
