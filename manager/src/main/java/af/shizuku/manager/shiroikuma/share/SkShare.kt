package af.shizuku.manager.shiroikuma.share

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.ShiroikumaDialogs
import af.shizuku.manager.shiroikuma.ShiroikumaToast
import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Does
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import java.text.Collator

/**
 * The share dialog in place of the system's sheet, the form every 白い熊 app has (白い熊, 2026-12-31): every app that takes what
 * is shared as an outlined pill with its own icon, in two columns where the screen is wide. A pill is held and moved to its
 * place, and the order is kept for every later share; held and let go, it shows its menu. "Add…" is always last. Cancel and
 * the count float over the list. Nothing in this app opens a chooser of the system's any more: [show] takes the plain intent.
 *
 * Every pill has its editor ([SkShareEditor]). Ported from 白い熊 記事, sk/SkShare.java.
 */
class SkShare private constructor(private val activity: Activity, private val send: Intent, targets: List<SkSharePill>) {
    private class Row(val label: String, val icon: Icon, val does: Does, val opens: Boolean = false, val run: () -> Unit)

    private val targets = targets.toMutableList()
    private val edits = SkShareLinks.edits(activity)
    private val columns = if (activity.resources.configuration.screenWidthDp >= 600) 2 else 1
    private val adapter = Adapter()
    private val list = RecyclerView(activity)
    private lateinit var dialog: AlertDialog

    /** The frame of the dialog's panel, which is drawn behind what it holds */
    private val frame = dp(ShiroikumaUiPrefs.getInt(activity, ShiroikumaUiPrefs.KEY_BORDER_WIDTH).coerceAtLeast(1).toFloat())

    private fun dp(v: Float) = Pills.dp(activity, v)

    // ---- the panel

    @SuppressLint("ClickableViewAccessibility")
    internal fun content(onCancel: () -> Unit): View {
        list.layoutManager = GridLayoutManager(activity, columns)
        list.adapter = adapter
        // below the last line there is room for the button that floats over the list
        list.setPadding(dp(13f) - frame, dp(4f), dp(13f) - frame, dp(46f))
        list.clipToPadding = false
        ItemTouchHelper(Drag()).attachToRecyclerView(list)

        val cancel = Pills.button(activity, activity.getString(android.R.string.cancel), color = SkRoles[SkRole.DIALOG_BUTTON_FRAME], onClick = onCancel)
        cancel.setTextColor(SkRoles[SkRole.DIALOG_BUTTON_TEXT])
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        cancel.minHeight = dp(36f)
        val ground = GradientDrawable().apply { setColor(SkRoles[SkRole.DIALOG_GROUND]); cornerRadius = dp(100f).toFloat() }
        cancel.background = LayerDrawable(arrayOf(ground, cancel.background))

        val fade = Fade()
        val bar = SkScrollBar(activity, list, object : SkScrollBar.Source {
            override fun part(): Float { val above = beyond(true); val room = above + beyond(false); return if (room <= 0) -1f else above / room }
            override fun scrollTo(part: Float) { val above = beyond(true); list.scrollBy(0, Math.round(part * (above + beyond(false)) - above)) }
            // "Add…" is not counted
            override fun count(): String {
                val last = (list.layoutManager as GridLayoutManager).findLastVisibleItemPosition()
                return if (last < 0 || part() < 0) "" else "${minOf(last + 1, targets.size)}/${targets.size}"
            }
            override fun corner(): View = cancel
        })
        val pane = Pane()
        pane.setPadding(frame, 0, frame, frame)
        pane.addView(list, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        pane.addView(fade, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        pane.addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { rightMargin = dp(3f); bottomMargin = dp(4f) })
        pane.addView(cancel, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.RIGHT).apply {
            rightMargin = dp(16f) - frame; bottomMargin = dp(8f) - frame
        })
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) { bar.invalidate(); fade.invalidate() }
        })
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> bar.invalidate(); fade.invalidate() }
        // it is dressed from the roles here; the dialogs' own pass would take the ground from under Cancel
        ShiroikumaDialogs.keep(pane)
        return pane
    }

    private fun open() {
        dialog = AlertDialog.Builder(activity, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(R.string.sk_share_title)
            .setIcon(SkIcons.drawable(activity, Icon.SHARE, SkRoles[SkRole.DIALOG_TITLE], 24f))
            .setView(content { dialog.dismiss() })
            .show()
        ShiroikumaDialogs.style(dialog)
        fit()
    }

    /** As tall as the list; what lies over it takes its size from it. */
    private inner class Pane : FrameLayout(activity) {
        override fun onMeasure(wide: Int, tall: Int) {
            var height = MeasureSpec.getSize(tall)
            if (MeasureSpec.getMode(tall) != MeasureSpec.EXACTLY) {
                measureChildWithMargins(list, wide, 0, tall, 0)
                height = list.measuredHeight + paddingTop + paddingBottom
            }
            super.onMeasure(wide, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
    }

    /** The list comes out of the ground and goes back into it, wherever more of it follows. */
    private inner class Fade : View(activity) {
        private val paint = Paint()

        override fun onDraw(canvas: Canvas) {
            val ground = SkRoles[SkRole.DIALOG_GROUND]; val clear = SkRoles.alpha(ground, 0f)
            val above = beyond(true); val below = beyond(false); val top = dp(48f).toFloat(); val bottom = dp(80f).toFloat()
            if (above > 0) band(canvas, 0f, top, SkRoles.alpha(ground, minOf(1f, above / top)), clear)
            if (below > 0) band(canvas, height - bottom, height.toFloat(), clear, SkRoles.alpha(ground, minOf(1f, below / bottom)))
        }

        private fun band(canvas: Canvas, from: Float, to: Float, first: Int, last: Int) {
            paint.shader = LinearGradient(0f, from, 0f, to, first, last, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, from, width.toFloat(), to, paint)
        }
    }

    /** Pixels of the list above what is shown of it, or below. */
    private fun beyond(above: Boolean): Float {
        val first = list.getChildAt(0) ?: return 0f
        val at = list.getChildAdapterPosition(first)
        if (at < 0) return 0f
        val line = first.height + 2f * dp(3f)
        val gone = at / columns * line - (first.top - dp(3f) - list.paddingTop)
        if (above) return if (list.canScrollVertically(-1)) maxOf(0f, gone) else 0f
        val all = (adapter.itemCount + columns - 1) / columns * line + list.paddingTop + list.paddingBottom
        return if (list.canScrollVertically(1)) maxOf(0f, all - list.height - gone) else 0f
    }

    // The window is centred on the whole screen, the status bar included: one as tall as the screen lets it be would have its
    // top frame beneath that bar. So the panel stays clear of the higher bar at both ends, and the list scrolls inside. The
    // window is larger than the panel by the inset of ShiroikumaDialogs.panel on every side.
    private fun fit() {
        val window = dialog.window ?: return
        val screen = activity.window.decorView
        val insets = ViewCompat.getRootWindowInsets(screen)?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()) ?: return
        if (screen.height == 0) return
        val inset = dp(16f)
        val width = minOf(screen.width, dp(if (columns == 2) 620f else 420f) + 2 * inset)
        val most = minOf(screen.height, screen.height - 2 * (maxOf(insets.top, insets.bottom) + dp(8f)) + 2 * inset)
        val panel = window.decorView
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(most, View.MeasureSpec.AT_MOST))
        window.setLayout(width, panel.measuredHeight)
    }

    // ---- sending

    private fun sendTo(t: SkSharePill) {
        dialog.dismiss()
        if (t.link != null) { deliver(t.link); return }
        // a task of its own for the other app, as the system's sheet gives it
        val intent = Intent(send).setComponent(t.component).addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        if (intent.hasExtra(Intent.EXTRA_STREAM)) intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        start(intent)
    }

    private fun start(intent: Intent) {
        runCatching { activity.startActivity(intent) }.onFailure { say(R.string.sk_share_cannot_open) }
    }

    private fun say(text: Int) = ShiroikumaToast.show(activity, activity.getString(text))

    /** A direct target takes files: text becomes one. */
    private fun deliver(link: SkShareLinks.Link) {
        val files = ArrayList<Uri>()
        if (send.action == Intent.ACTION_SEND_MULTIPLE) IntentCompat.getParcelableArrayListExtra(send, Intent.EXTRA_STREAM, Uri::class.java)?.let { files += it }
        else IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)?.let { files += it }
        var type = send.type ?: "*/*"
        if (files.isEmpty()) {
            SkShareLinks.sendingText(activity, link, send)?.let { start(it); return }
            type = "text/plain"
            files += runCatching { SkShareLinks.textFile(activity, send.getStringExtra(Intent.EXTRA_SUBJECT), send.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()) }
                .getOrElse { say(R.string.sk_share_no_file); return }
        }
        val intent = SkShareLinks.sending(activity, link, files, type) ?: run { say(R.string.sk_share_app_gone); return }
        // the transfer may outlive the window it began in, and with it the right to read
        files.forEach { runCatching { activity.grantUriPermission(link.app, it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        start(intent)
    }

    // ---- the menus

    private fun menu(title: String, rows: List<Row>) {
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16f), dp(8f), dp(16f), dp(16f)) }
        lateinit var menu: AlertDialog
        rows.forEachIndexed { i, row ->
            val red = row.does == Does.DELETE; val ink = SkRoles[if (red) SkRole.DELETE else SkRole.MENU_LABEL]
            val pill = Pills.iconPill(activity, row.label, row.icon, SkIcons.color(row.does), color = ink, opens = row.opens, fullWidth = true) { menu.dismiss(); row.run() }
            pill.background = Pills.background(activity, SkRoles[if (red) SkRole.DELETE else SkRole.MENU_ROW_FRAME])
            box.addView(pill, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (i > 0) topMargin = dp(6f) })
        }
        val scroll = ScrollView(activity).apply { addView(box) }
        ShiroikumaDialogs.keep(scroll)
        menu = AlertDialog.Builder(activity, R.style.Theme_Shiroikuma_Dialog).setTitle(title).setView(scroll).show()
        ShiroikumaDialogs.style(menu)
    }

    private fun again() { dialog.dismiss(); show(activity, send) }

    /** The menu of "Add…": the apps that offer places of their own, and the hidden apps. */
    private fun add() {
        val rows = SkShareLinks.offering(activity).map { (app, label) -> Row(activity.getString(R.string.sk_share_target_in, label), Icon.ADD_ROUND, Does.SHARE, opens = true) { pick(app) } }.toMutableList()
        val hidden = SkShareLinks.hidden(activity)
        if (hidden.isNotEmpty()) rows += Row(activity.getString(R.string.sk_share_hidden, hidden.size), Icon.EYE, Does.VIEW, opens = true) { showHidden(hidden) }
        if (rows.isEmpty()) say(R.string.sk_share_nothing_to_add) else menu(activity.getString(R.string.sk_share_add_title), rows)
    }

    private fun showHidden(hidden: List<String>) {
        val pm = activity.packageManager
        menu(activity.getString(R.string.sk_share_hidden_title), hidden.map { key ->
            // no longer installed: its address stands for the name
            val label = edits[key]?.name ?: runCatching { pm.getActivityInfo(ComponentName.unflattenFromString(key)!!, 0).loadLabel(pm).toString() }.getOrDefault(key)
            Row(label, Icon.EYE, Does.VIEW) { SkShareLinks.setHidden(activity, key, false); again() }
        })
    }

    private fun pick(app: String) = choose(activity, app, null) { picked ->
        val pill = SkSharePill(picked.link.key, picked.link.name, runCatching { activity.packageManager.getApplicationIcon(app) }.getOrNull(), null, picked.link)
        when {
            SkShareLinks.all(activity).any { it.key == picked.link.key } -> say(R.string.sk_share_link_exists)
            // nothing of a protected contact is kept before it was looked at
            picked.isProtected -> SkShareEditor(activity, pill, isNew = true, isProtected = true) { again() }.open()
            // a new one stands first
            else -> { SkShareLinks.save(activity, null, picked.link, null); again() }
        }
    }

    private fun menuOf(t: SkSharePill) {
        val at = targets.indexOf(t); val end = targets.size - 1
        val rows = arrayListOf(Row(activity.getString(R.string.sk_share_edit), Icon.EDIT, Does.MESSAGE, opens = true) { SkShareEditor(activity, t, isNew = false, isProtected = false) { again() }.open() })
        if (at > 0) rows += Row(activity.getString(R.string.sk_share_to_top), Icon.UP, Does.VIEW) { moveAndKeep(at, 0) }
        if (at < end) rows += Row(activity.getString(R.string.sk_share_to_bottom), Icon.DOWN, Does.VIEW) { moveAndKeep(at, end) }
        if (SkShareLinks.order(activity).isNotEmpty()) rows += Row(activity.getString(R.string.sk_share_reset_order), Icon.RESET, Does.CONNECT) { SkShareLinks.resetOrder(activity); again() }
        if (t.link != null) {
            rows += Row(activity.getString(R.string.sk_share_remove), Icon.DELETE, Does.DELETE) { SkShareLinks.remove(activity, t.link); again() }
        } else {
            rows += Row(activity.getString(R.string.sk_share_hide), Icon.EYE_OFF, Does.BLOCK) { SkShareLinks.setHidden(activity, t.key, true); again() }
        }
        menu(t.shownName(edits[t.key]), rows)
    }

    // ---- the pills

    private fun move(from: Int, to: Int) { targets.add(to, targets.removeAt(from)); adapter.notifyItemMoved(from, to) }

    private fun moveAndKeep(from: Int, to: Int) { move(from, to); list.scrollToPosition(to); keepOrder() }

    private fun keepOrder() = SkShareLinks.setOrder(activity, SkShareLinks.merge(SkShareLinks.order(activity), targets.map { it.key }))

    private fun ground(t: SkSharePill?, held: Boolean) = Pills.background(activity, t?.frameColor(edits[t.key]) ?: SkRoles[SkRole.MENU_ROW_FRAME], main = held)

    private class Holder(row: View, val icon: ImageView, val label: TextView) : RecyclerView.ViewHolder(row)

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = targets.size + 1 // the last one is "Add…"

        override fun getItemViewType(position: Int) = if (position < targets.size) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): Holder {
            val icon = ImageView(activity)
            val label = TextView(activity).apply {
                setTextColor(SkRoles[SkRole.MENU_LABEL]); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            }
            val row = LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), dp(7f), dp(14f), dp(7f))
                background = ground(null, false)
                layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(3f), dp(3f), dp(3f), dp(3f)) }
                addView(icon, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(10f) })
                addView(label, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            if (type == 1) {
                icon.setImageDrawable(SkIcons.drawable(activity, Icon.ADD_ROUND, Does.SHARE, 28f))
                label.setText(R.string.sk_share_add)
                row.addView(TextView(activity).apply { text = "›"; setTextColor(SkRoles[SkRole.MENU_LABEL]); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f) })
                row.setOnClickListener { add() }
            }
            return Holder(row, icon, label)
        }

        override fun onBindViewHolder(h: Holder, position: Int) {
            val t = targets.getOrNull(position) ?: return
            val edit = edits[t.key]
            h.icon.setImageDrawable(t.icon(activity, edit))
            h.label.text = t.shownName(edit)
            h.label.setTextColor(t.textColor(edit))
            h.itemView.background = ground(t, false)
            h.itemView.setOnClickListener { sendTo(t) }
        }
    }

    private inner class Drag : ItemTouchHelper.Callback() {
        private var moved = false
        private var held: SkSharePill? = null

        override fun getMovementFlags(rv: RecyclerView, h: RecyclerView.ViewHolder) =
            if (h.itemViewType == 1) 0 else makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN or (if (columns > 1) ItemTouchHelper.START or ItemTouchHelper.END else 0), 0)

        override fun onMove(rv: RecyclerView, h: RecyclerView.ViewHolder, over: RecyclerView.ViewHolder): Boolean {
            val from = h.bindingAdapterPosition; val to = over.bindingAdapterPosition
            if (from < 0 || to !in targets.indices) return false
            move(from, to)
            moved = true
            return true
        }

        override fun onSwiped(h: RecyclerView.ViewHolder, direction: Int) = Unit

        override fun onSelectedChanged(h: RecyclerView.ViewHolder?, state: Int) {
            super.onSelectedChanged(h, state)
            if (state != ItemTouchHelper.ACTION_STATE_DRAG || h == null) return
            held = targets.getOrNull(h.bindingAdapterPosition) ?: return
            moved = false
            h.itemView.background = ground(held, true)
        }

        override fun clearView(rv: RecyclerView, h: RecyclerView.ViewHolder) {
            super.clearView(rv, h)
            val was = held ?: return
            h.itemView.background = ground(was, false)
            held = null
            if (!dialog.isShowing) return
            if (moved) keepOrder() else menuOf(was)
        }
    }

    companion object {
        /** Opens the dialog for [send], an ACTION_SEND or ACTION_SEND_MULTIPLE that is not wrapped into a chooser. */
        @JvmStatic
        fun show(context: Context, send: Intent) {
            val activity = activityOf(context)
            if (activity == null) {
                context.startActivity(Intent.createChooser(send, context.getString(R.string.sk_share_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            SkRoles.attach(activity)
            // names and icons of some thirty apps are read from their packages: not on the drawing thread
            Thread {
                val found = targets(activity, send)
                activity.runOnUiThread { if (!activity.isFinishing && !activity.isDestroyed) SkShare(activity, send, found).open() }
            }.start()
        }

        /** For a picture of the dialog without a phone */
        internal fun preview(activity: Activity, targets: List<SkSharePill>) = SkShare(activity, Intent(Intent.ACTION_SEND), targets).content { }

        /** Lets one of the destinations of [app] be chosen; [current] is the present one. */
        internal fun choose(activity: Activity, app: String, current: String?, onPicked: (SkShareLinks.Picked) -> Unit) {
            val host = activity as? ComponentActivity ?: return
            var launcher: ActivityResultLauncher<Intent>? = null
            launcher = host.activityResultRegistry.register("sk_share_pick_" + System.nanoTime(), ActivityResultContracts.StartActivityForResult()) { result ->
                launcher?.unregister()
                if (result.resultCode == Activity.RESULT_OK) SkShareLinks.picked(activity, app, result.data)?.let(onPicked)
            }
            runCatching { launcher.launch(SkShareLinks.picking(app, current)) }
                .onFailure { launcher.unregister(); ShiroikumaToast.show(activity, activity.getString(R.string.sk_share_app_gone)) }
        }

        private fun activityOf(context: Context): Activity? =
            generateSequence(context) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity }

        private fun targets(c: Context, send: Intent): List<SkSharePill> {
            val pm = c.packageManager
            val hidden = SkShareLinks.hidden(c)
            val apps = pm.queryIntentActivities(send, PackageManager.MATCH_DEFAULT_ONLY)
                .filter { it.activityInfo.exported && it.activityInfo.packageName != c.packageName }
                .map { it to ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
                .filter { it.second.flattenToString() !in hidden }
                .map { (info, at) -> SkSharePill(at.flattenToString(), info.loadLabel(pm).toString(), info.loadIcon(pm), component = at) }
                .sortedWith(compareBy(Collator.getInstance()) { it.name })
            // an app that is gone leaves its pill, so that it can be removed
            val links = SkShareLinks.all(c).map { SkSharePill(it.key, it.name, runCatching { pm.getApplicationIcon(it.app) }.getOrNull(), link = it) }
            // one without a place, a new one, keeps to the alphabet behind those that have one
            val places = SkShareLinks.order(c).withIndex().associate { it.value to it.index }
            return (links + apps).sortedBy { places[it.key] ?: Int.MAX_VALUE }
        }
    }
}
