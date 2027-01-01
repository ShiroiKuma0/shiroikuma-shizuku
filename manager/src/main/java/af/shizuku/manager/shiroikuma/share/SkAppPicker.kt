package af.shizuku.manager.shiroikuma.share

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.ShiroikumaDialogs
import af.shizuku.manager.shiroikuma.ShiroikumaFonts
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import af.shizuku.manager.shiroikuma.files.SkTags
import af.shizuku.manager.shiroikuma.filters.FilterHead
import af.shizuku.manager.shiroikuma.filters.FilterModel
import af.shizuku.manager.shiroikuma.filters.SisterApps
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.runBlocking
import java.text.Collator
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * The installed apps, for choosing the icon of one: by name, with the filter head of every list (name or app ID, found / all, 族).
 * The names are read in the background, and so is each icon, when its row comes into view.
 */
internal class SkAppPicker(private val activity: Activity, private val onPicked: (Drawable) -> Unit) : FilterHead.Listener {
    internal class App(val info: ApplicationInfo?, val name: String, val id: String, val sister: Boolean, var icon: Drawable? = null) {
        val words = SkTags.fold("$name\n$id")
    }

    private val icons = Executors.newSingleThreadExecutor()
    private var apps: List<App>? = null
    private var shown: List<App> = emptyList()
    private var query = ""
    private var sisterOnly = false
    private val head = FilterHead(activity, "share_icon", this).apply { setHint(activity.getString(R.string.sk_app_picker_hint)) }
    private val adapter = Adapter()
    private val list = RecyclerView(activity).apply {
        layoutManager = GridLayoutManager(activity, if (resources.configuration.screenWidthDp >= 600) 2 else 1)
        adapter = this@SkAppPicker.adapter
    }
    private var dialog: AlertDialog? = null

    private fun dp(v: Float) = Pills.dp(activity, v)

    fun open() {
        dialog = AlertDialog.Builder(activity, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(R.string.sk_app_picker_title)
            .setIcon(SkIcons.drawable(activity, SkIcons.Icon.GRID, SkRoles[SkRole.DIALOG_TITLE], 24f))
            .setView(content())
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener { icons.shutdownNow() }
            .show()
            .also {
                ShiroikumaDialogs.style(it)
                it.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
            }
        thread(name = "sk-app-picker") {
            runBlocking { SisterApps.load(activity) }
            val pm = activity.packageManager; val collator = Collator.getInstance()
            val read = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
                .map { App(it, it.loadLabel(pm).toString(), it.packageName, SisterApps.isSister(it.packageName)) }
                .sortedWith { a, b -> collator.compare(a.name, b.name) }
            activity.runOnUiThread { if (dialog?.isShowing == true) show(read) }
        }
    }

    internal fun content(): LinearLayout =
        // as high as the window lets it be: it does not jump while the list grows shorter
        object : LinearLayout(activity) {
            override fun onMeasure(wide: Int, tall: Int) =
                super.onMeasure(wide, if (MeasureSpec.getMode(tall) == MeasureSpec.AT_MOST) MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(tall), MeasureSpec.EXACTLY) else tall)
        }.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(4f), dp(16f), dp(4f))
            // the field is not to open the keyboard by itself
            isFocusableInTouchMode = true
            addView(head, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            ShiroikumaDialogs.keep(this)
            refresh()
        }

    internal fun show(read: List<App>) { apps = read; refresh() }

    override fun onQuery(text: String) { query = text; refresh() }

    override fun onSister(on: Boolean) { sisterOnly = on; refresh() }

    override fun onClearAll() { sisterOnly = false; refresh() }

    @SuppressLint("NotifyDataSetChanged")
    private fun refresh() {
        val words = SkTags.fold(query).split(' ', '\u3000').filter { it.isNotEmpty() }
        shown = apps.orEmpty().filter { app -> (!sisterOnly || app.sister) && words.all { it in app.words } }
        adapter.notifyDataSetChanged()
        list.scrollToPosition(0)
        head.show(FilterModel(sisterShown = true, sisterOn = sisterOnly, found = if (apps == null) -1 else shown.size, total = apps?.size ?: -1))
    }

    private class Holder(row: LinearLayout, val icon: ImageView, val name: TextView) : RecyclerView.ViewHolder(row) { @Volatile var app: App? = null }

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = shown.size

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): Holder {
            val icon = ImageView(activity)
            val name = TextView(activity).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(SkRoles[SkRole.MENU_LABEL]); typeface = ShiroikumaFonts.current(activity)
                isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            }
            return Holder(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(12f), dp(7f), dp(14f), dp(7f))
                background = Pills.background(activity, SkRoles[SkRole.MENU_ROW_FRAME])
                addView(icon, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(10f) })
                addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(3f), dp(3f), dp(3f), dp(3f)) }
            }, icon, name)
        }

        override fun onBindViewHolder(h: Holder, at: Int) {
            val app = shown[at]
            h.app = app
            h.name.text = app.name
            h.icon.setImageDrawable(app.icon)
            h.itemView.setOnClickListener {
                val icon = app.icon ?: app.info?.loadIcon(activity.packageManager) ?: return@setOnClickListener
                dialog?.dismiss()
                onPicked(icon)
            }
            if (app.icon == null && app.info != null && !icons.isShutdown) icons.execute {
                // scrolled past in the meantime: not worth reading now
                if (h.app !== app) return@execute
                val icon = app.info.loadIcon(activity.packageManager)
                activity.runOnUiThread { app.icon = icon; if (h.app === app) h.icon.setImageDrawable(icon) }
            }
        }
    }
}
