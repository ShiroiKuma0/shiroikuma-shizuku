package af.shizuku.manager.shiroikuma.chrome

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.ShiroikumaViewTheme
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Does
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.preference.DialogPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.TwoStatePreference
import androidx.recyclerview.widget.RecyclerView

/**
 * Fork: the rows of the settings screens — upstream's, and any page of ours that asks.
 *
 *  - [decorate] gives every row an icon coloured by what the row does, told from its key and,
 *    failing that, from the kind of row it is. A row that brings an icon keeps it.
 *  - [styleRow] makes a row that opens or runs something an outlined pill hugging its label
 *    (with a › when it opens something), leaves a control row plain, puts the icon right before
 *    the label and sizes it by the label, strips the minimum heights and the 16 dp paddings, and
 *    gives an explained row its dim-gold left rule.
 *
 * Upstream's row layouts are not edited: everything is done on the bound row.
 */
object SkPreferences {
    private val byKeyword: List<Pair<Regex, Pair<Icon, Does>>> =
        listOf(
            Regex("reset|clear|delete|erase|forget|remove|purge|uninstall") to (Icon.DELETE to Does.DELETE),
            Regex("export|import|backup|restore|share|report|source_code|translation") to (Icon.EXPORT to Does.SHARE),
            Regex("adb|wadb|wireless|mdns|tcp|network|proxy|bridge|start|boot|update|reconnect|restart|watchdog|launch|install|companion") to
                (Icon.GLOBE to Does.CONNECT),
            Regex("script|command|shell|rish|terminal|log|activity") to (Icon.CODE to Does.MESSAGE),
            Regex("app_|apps|package|picker|allowed|profile|owner|user") to (Icon.LAYERS to Does.CONTACT),
            Regex("policy|restrict|lock|hide|hidden|stealth|firewall|secur|verify|keystore|disable|disallow|freeze|suspend|spoof|ghost|mock|hardening|limited|permission|token|key") to
                (Icon.PRIVACY to Does.BLOCK),
            Regex("language|locale") to (Icon.GLOBE to Does.CONTACT),
            Regex("theme|colou?r|accent|dark|night|amoled|contrast|blur|oneui|icon|shape|style|outline|_ui") to (Icon.PALETTE to Does.VIEW),
            Regex("gesture|swipe|long_press|haptic|one_handed|keyboard|nav|tab") to (Icon.POINTER to Does.VIEW),
            Regex("font|typography|text|name|label") to (Icon.TEXT to Does.MESSAGE),
            Regex("size|corner|round|header|edge|compact|layout|rearrange|card") to (Icon.SIZE to Does.VIEW),
            Regex("notif|toast|animation|motion|interval|delay|speed|intensity|live") to (Icon.GAUGE to Does.VIEW),
            Regex("about|licen|version|help|debug|developer|changelog|tour|diagnos|doctor|status|experimental") to (Icon.INFO to Does.VIEW),
            Regex("show|display|preview|home|glance") to (Icon.EYE to Does.VIEW),
        )

    // a click on one of these does its work where it stands (after a confirmation at most)
    private val inPlace = Regex("reset|clear|check_for_update|update_app_database|launch|install|restart|purge")

    fun decorate(group: PreferenceGroup) {
        for (i in 0 until group.preferenceCount) {
            val pref = group.getPreference(i)
            if (pref is PreferenceGroup) {
                decorate(pref)
                if (pref is PreferenceCategory) continue
            }
            if (pref.icon != null || (!pref.isSelectable && pref.key == null)) continue
            // a row drawn by a layout of its own has no label to carry an icon
            if (pref.title.isNullOrEmpty()) continue
            val (icon, does) = iconOf(pref)
            pref.icon = SkIcons.drawable(pref.context, icon, does, 22f)
        }
    }

    private fun iconOf(pref: Preference): Pair<Icon, Does> {
        val key = pref.key.orEmpty().lowercase()
        byKeyword.firstOrNull { it.first.containsMatchIn(key) }?.let { return it.second }
        return when (pref) {
            is TwoStatePreference -> Icon.TOGGLE to Does.VIEW
            is DialogPreference -> Icon.LIST to Does.VIEW
            else -> Icon.RIGHT to Does.VIEW
        }
    }

    /**
     * Whether a tap on [pref] opens or runs something, as opposed to working a control. Only a
     * plain row counts: a row class of upstream's with a widget or a content of its own (a
     * switch, a picker, a button group, a slider, a value that opens a picker) is a control.
     */
    private fun isAction(pref: Preference): Boolean {
        if (pref is PreferenceGroup || pref is TwoStatePreference || pref is DialogPreference) return false
        if (!pref.isSelectable) return false
        // a swatch or value row is a control: its widget on the right is the affordance
        if (flag(pref, EXTRA_CONTROL)) return false
        if (flag(pref, EXTRA_MAIN) || flag(pref, EXTRA_OPENS)) return true
        val plain = pref.javaClass == Preference::class.java || pref.javaClass.simpleName == "PlusNavPreference"
        if (!plain || pref.widgetLayoutResource != 0) return false
        return pref.fragment != null || pref.intent != null || pref.onPreferenceClickListener != null
    }

    private fun opens(pref: Preference): Boolean {
        if (pref.fragment != null || pref.intent != null || flag(pref, EXTRA_OPENS)) return true
        if (pref.peekExtras()?.containsKey(EXTRA_OPENS) == true) return false
        return !inPlace.containsMatchIn(pref.key.orEmpty().lowercase())
    }

    // read without making a Bundle for every row that has none
    private fun flag(
        pref: Preference,
        key: String,
    ): Boolean = pref.peekExtras()?.getBoolean(key, false) == true

    /** Marks a plain row as a control (a colour swatch, a font value): never a pill */
    const val EXTRA_CONTROL = "sk_control"

    /** Marks an action row as opening something (a panel, a picker): it gets a › */
    const val EXTRA_OPENS = "sk_opens"

    /** Marks the main action of its section: 3 dp and bold */
    const val EXTRA_MAIN = "sk_main"

    /**
     * Anki's form: the row's preference is found through the list. A list whose adapter wraps
     * the library's (as this app's base settings fragment does) hands the preference over with
     * the row's tag, which that fragment sets on every bind.
     */
    @SuppressLint("RestrictedApi")
    fun styleRow(
        list: RecyclerView,
        row: View,
    ) {
        val tagged = row.getTag(R.id.tag_sk_row_preference) as? Preference
        val position = if (tagged == null) list.getChildAdapterPosition(row) else RecyclerView.NO_POSITION
        val pref = tagged ?: if (position >= 0) (list.adapter as? PreferenceGroupAdapter)?.getItem(position) else null
        styleRow(row, pref)
    }

    fun styleRow(
        row: View,
        pref: Preference?,
    ) {
        val title = row.findViewById<TextView>(android.R.id.title)
        val context = row.context

        // only as tall as its content
        if (row.minimumHeight != 0) row.minimumHeight = 0
        row.findViewById<View>(androidx.preference.R.id.icon_frame)?.let { frame ->
            val pad = Pills.dp(context, 2f)
            if (frame.minimumHeight != 0) frame.minimumHeight = 0
            if (frame.paddingTop != pad) frame.setPadding(frame.paddingLeft, pad, frame.paddingRight, pad)
            (title?.parent as? View)?.let { box ->
                if (box.paddingTop != pad) box.setPadding(box.paddingLeft, pad, box.paddingRight, pad)
            }
        }
        if (title == null || pref == null || pref is PreferenceCategory) return

        // The icon belongs to its label: it sits right before it — inside the pill of an action
        // row, as in a menu — never in a column of its own across the row (白い熊, 2026-11-22).
        // It is as tall as the label's line, never under 18 dp, and coloured by what the row does.
        row.findViewById<View>(androidx.preference.R.id.icon_frame)?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        (row.findViewById<View>(android.R.id.icon) as? ImageView)?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }

        val action = isAction(pref)
        val wanted = if (action) (if (flag(pref, EXTRA_MAIN)) 2 else 1) else 0
        val signature = "${pref.key}|${pref.title}|$wanted|${SkRoles.generation}|${title.textSize}|${System.identityHashCode(pref.icon)}|${pref.isEnabled}"
        if (title.getTag(R.id.tag_sk_dialog_styled) != signature) {
            title.setTag(R.id.tag_sk_dialog_styled, signature)
            val does = iconOf(pref).second
            val deletes = action && does == Does.DELETE
            val ink = if (deletes) SkRoles[SkRole.DELETE] else SkRoles[SkRole.PILL_TEXT]
            val size = iconSize(title)
            val icon = labelIcon(pref, if (deletes) ink else null, size)
            if (action) {
                val main = wanted == 2
                val frame = if (deletes) ink else SkRoles[SkRole.PILL_FRAME]
                title.background = Pills.background(context, if (pref.isEnabled) frame else SkRoles.disabled(frame), main)
                title.setPadding(Pills.dp(context, 14f), Pills.dp(context, 7f), Pills.dp(context, 14f), Pills.dp(context, 7f))
                title.setTypeface(Typeface.create(title.typeface, Typeface.NORMAL), if (main) Typeface.BOLD else Typeface.NORMAL)
                title.setTextColor(if (pref.isEnabled) ink else SkRoles.disabled(ink))
                // the page's own pass over the rows paints every label as plain text
                ShiroikumaViewTheme.markColorOwned(title)
                (title.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                    it.topMargin = Pills.dp(context, 3f)
                    it.bottomMargin = Pills.dp(context, 3f)
                    title.layoutParams = it
                }
                val arrow =
                    if (opens(pref)) {
                        SkIcons.drawable(context, Icon.CHEVRON, ink, 14f).apply { setBounds(0, 0, intrinsicWidth, intrinsicHeight) }
                    } else {
                        null
                    }
                title.setCompoundDrawablesRelative(icon, null, arrow, null)
                title.isSingleLine = false
            } else {
                title.background = null
                title.setPadding(0, 0, 0, 0)
                ShiroikumaViewTheme.clearColorOwned(title)
                title.setCompoundDrawablesRelative(icon, null, null, null)
                (title.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                    if (it.topMargin != 0 || it.bottomMargin != 0) {
                        it.topMargin = 0
                        it.bottomMargin = 0
                        title.layoutParams = it
                    }
                }
            }
            title.compoundDrawablePadding = Pills.dp(context, 9f)
            title.gravity = Gravity.CENTER_VERTICAL
            followLabelSize(title)
        }

        // an explained row: bold label, dim-gold description, a 2 dp dim-gold rule down its left
        val summary = row.findViewById<TextView>(android.R.id.summary)
        val explained = summary != null && summary.visibility == View.VISIBLE && !summary.text.isNullOrEmpty()
        (title.parent as? View)?.let { box ->
            val has = box.background is LeftRule
            if (explained && !has) {
                box.background = LeftRule(SkRoles[SkRole.SETTINGS_SUMMARY], Pills.dp(context, 2f))
                box.setPaddingRelative(Pills.dp(context, 10f), box.paddingTop, box.paddingEnd, box.paddingBottom)
                if (!action) title.setTypeface(Typeface.create(title.typeface, Typeface.NORMAL), Typeface.BOLD)
                summary?.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            } else if (!explained && has) {
                box.background = null
                box.setPaddingRelative(0, box.paddingTop, box.paddingEnd, box.paddingBottom)
                if (!action) title.setTypeface(Typeface.create(title.typeface, Typeface.NORMAL), Typeface.NORMAL)
            }
        }
    }

    /** As tall as the label's line (1.25 × its text size), never under 18 dp */
    private fun iconSize(title: TextView): Int = maxOf(Pills.dp(title.context, 18f), (title.textSize * 1.25f).toInt())

    /**
     * The label's size is settable and a later font pass may change it after the row was
     * bound, so the icon is measured against the label again whenever the label is laid out.
     */
    private fun followLabelSize(title: TextView) {
        if (title.getTag(R.id.tag_sk_widget_generation) != null) return
        title.setTag(R.id.tag_sk_widget_generation, true)
        title.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val label = v as TextView
            val drawables = label.compoundDrawablesRelative
            val icon = drawables[0] ?: return@addOnLayoutChangeListener
            val size = iconSize(label)
            if (icon.bounds.width() != size) {
                label.post {
                    icon.setBounds(0, 0, size, size)
                    label.setCompoundDrawablesRelative(icon, drawables[1], drawables[2], drawables[3])
                }
            }
        }
    }

    /**
     * The icon of [pref] as a drawable for the start of its label: [size] square, in [tint] if
     * given, else in the colour of what the row does. One of our own icons already has it. An
     * icon upstream's icon styles wrapped in a shape container is taken out of it: the glyph is
     * its top layer.
     */
    private fun labelIcon(
        pref: Preference,
        tint: Int?,
        size: Int,
    ): Drawable? {
        var source = pref.icon ?: return null
        (source as? LayerDrawable)?.let { layers ->
            if (layers.numberOfLayers > 1) layers.getDrawable(layers.numberOfLayers - 1)?.let { source = it }
        }
        val (glyph, does) = iconOf(pref)
        val drawable =
            if (SkIcons.isOurs(source)) {
                if (tint != null) SkIcons.drawable(pref.context, glyph, tint, 22f) else source
            } else {
                val copy = source.constantState?.newDrawable(pref.context.resources)?.mutate() ?: source.mutate()
                copy.setTint(tint ?: if (does == Does.VIEW) SkRoles[SkRole.SETTINGS_ICON] else SkIcons.color(does))
                copy
            }
        drawable.alpha = if (pref.isEnabled) 0xFF else 0x61
        drawable.setBounds(0, 0, size, size)
        return drawable
    }

    /** A thin bar down the left edge of an explained row */
    class LeftRule(
        color: Int,
        private val width: Int,
    ) : Drawable() {
        private val paint = Paint().apply { this.color = color }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val left = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) b.right - width else b.left
            canvas.drawRect(left.toFloat(), b.top.toFloat(), (left + width).toFloat(), b.bottom.toFloat(), paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
