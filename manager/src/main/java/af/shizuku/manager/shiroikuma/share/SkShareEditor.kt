package af.shizuku.manager.shiroikuma.share

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.ColorPicker
import af.shizuku.manager.shiroikuma.ShiroikumaDialogs
import af.shizuku.manager.shiroikuma.ShiroikumaFonts
import af.shizuku.manager.shiroikuma.ShiroikumaToast
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SectionIndex
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import af.shizuku.manager.shiroikuma.chrome.SkSwitch
import af.shizuku.manager.shiroikuma.files.SkOpenPicture
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import kotlin.concurrent.thread

/**
 * The editor of a pill of the share dialog, "Edit…" in its menu, in the form every 白い熊 app has (白い熊, 2026-12-31): the
 * preview, the destination of a direct target, name, icon, colour, and whether the frame and the text take the colour too.
 * It opens by itself, on a target that is not saved yet ([isNew]), when the app says that the destination is a protected one:
 * Cancel then keeps nothing of it. Nothing is written before Save; "Reset" puts the form back to the pill as it is by itself.
 *
 * Ported from 書類管理, skui/SkShareEditor.kt.
 */
internal class SkShareEditor(
    private val activity: Activity,
    private var pill: SkSharePill,
    private val isNew: Boolean,
    private val isProtected: Boolean,
    private val onSaved: () -> Unit,
) {
    private val oldKey = pill.key
    private val start = if (isNew) null else SkShareLinks.edits(activity)[pill.key]
    private var icon = start?.icon
    private var color = start?.color
    // the icon of some app or a picture (SkSharePicture), in the place of [icon]
    private var picture = start?.picture
    private var isAppIcon = start?.isAppIcon == true

    private val note = text(14f, SkRole.ICON_SHARE)
    private val preview = FrameLayout(activity)
    private val sendTo = FrameLayout(activity)
    private val name = EditText(activity)
    private val icons = SectionIndex.Flow(activity, dp(6f))
    private val otherIcons = SectionIndex.Flow(activity, dp(8f))
    private val colors = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
    private val frameSwitch = SkSwitch(activity).apply { isChecked = start?.colorsFrame == true }
    private val textSwitch = SkSwitch(activity).apply { isChecked = start?.colorsText == true }
    private val switchRows = listOf(switchRow(frameSwitch, R.string.sk_share_color_frame), switchRow(textSwitch, R.string.sk_share_color_text))
    private lateinit var reset: View
    private lateinit var dialog: AlertDialog

    private fun dp(v: Float) = Pills.dp(activity, v)

    private fun text(sp: Float, role: SkRole) = TextView(activity).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(SkRoles[role])
        typeface = ShiroikumaFonts.current(activity)
    }

    fun open() {
        val content = content({ dialog.dismiss() }) { save() }
        dialog = AlertDialog.Builder(activity, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(R.string.sk_share_editor_title)
            .setIcon(SkIcons.drawable(activity, Icon.EDIT, SkRoles[SkRole.DIALOG_TITLE], 24f))
            .setView(content)
            .show()
        ShiroikumaDialogs.style(dialog)
    }

    internal fun content(onCancel: () -> Unit, onSave: () -> Unit): View {
        note.setText(R.string.sk_share_protected)
        note.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        note.background = box(SkRoles[SkRole.ICON_SHARE], 1.25f)
        note.setCompoundDrawablesRelativeWithIntrinsicBounds(SkIcons.drawable(activity, Icon.LOCK, SkRoles[SkRole.ICON_SHARE], 18f), null, null, null)
        note.compoundDrawablePadding = dp(8f)
        note.isVisible = isProtected

        name.apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(SkRoles[SkRole.FIELD_TEXT]); setHintTextColor(SkRoles[SkRole.FIELD_HINT])
            typeface = ShiroikumaFonts.current(activity)
            fun frame(focused: Boolean) { background = box(SkRoles[SkRole.FIELD_FRAME], if (focused) 2f else 1.25f); setPadding(dp(12f), dp(9f), dp(12f), dp(9f)) }
            frame(false)
            setOnFocusChangeListener { _, focused -> frame(focused) }
            setText(pill.shownName(start))
            doAfterTextChanged { refresh() }
        }
        frameSwitch.setOnCheckedChangeListener { _, _ -> refresh() }
        textSwitch.setOnCheckedChangeListener { _, _ -> refresh() }

        val form = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(4f), dp(20f), dp(8f))
            // the field is not to open the keyboard by itself
            isFocusableInTouchMode = true
            addView(note, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(preview)
            if (pill.link != null) { addView(caption(R.string.sk_share_send_to)); addView(sendTo) }
            addView(caption(R.string.sk_share_name)); addView(name, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(caption(R.string.sk_share_icon)); addView(icons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(otherIcons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8f) })
            addView(caption(R.string.sk_share_color))
            addView(HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false; addView(colors) })
            switchRows.forEach { addView(it) }
        }
        fun foot(label: Int, main: Boolean = false, onClick: () -> Unit) =
            Pills.button(activity, activity.getString(label), main, onClick = onClick).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); maxLines = 1 }
        reset = foot(R.string.sk_share_editor_reset) { reset() }
        val foot = Foot(
            activity, reset, foot(android.R.string.cancel, onClick = onCancel), foot(if (isNew) R.string.sk_share_editor_add else R.string.sk_share_editor_save, main = true, onClick = onSave), dp(8f),
        ).apply { setPadding(dp(20f), dp(8f), dp(20f), dp(16f)) }
        rebuildSendTo(); rebuildIcons(); rebuildColors(); refresh()
        // what does not fit scrolls, the foot stays
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(ScrollView(activity).apply { addView(form) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(foot, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            // dressed from the roles here: the dialogs' own pass would take the colours of the pill away
            ShiroikumaDialogs.keep(this)
        }
    }

    // ---- the parts

    private fun box(frame: Int, wide: Float) = GradientDrawable().apply { cornerRadius = dp(14f).toFloat(); setColor(Color.TRANSPARENT); setStroke(maxOf(1, dp(wide)), frame) }

    private fun caption(label: Int) = text(13f, SkRole.NOTE).apply { setText(label); setPadding(0, dp(12f), 0, dp(4f)) }

    private fun switchRow(switch: SkSwitch, label: Int) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(4f), 0, dp(4f))
        addView(switch)
        addView(text(16f, SkRole.TEXT).apply { setText(label); setPaddingRelative(dp(12f), 0, 0, 0) })
        setOnClickListener { if (switch.isEnabled) switch.toggle() }
    }

    private fun rebuildSendTo() {
        val link = pill.link ?: return
        sendTo.removeAllViews()
        sendTo.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Pills.background(activity, SkRoles[SkRole.PILL_FRAME])
            setPaddingRelative(dp(12f), dp(7f), dp(14f), dp(7f))
            addView(
                ImageView(activity).apply { setImageDrawable(pill.app() ?: SkIcons.drawable(activity, Icon.SHARE, SkSharePill.glyphColor, 22f)) },
                LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { marginEnd = dp(8f) },
            )
            addView(text(15f, SkRole.PILL_TEXT).apply { text = link.name; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(text(18f, SkRole.PILL_TEXT).apply { text = "›" })
            setOnClickListener { chooseDestination(link) }
        })
    }

    private fun rebuildIcons() {
        icons.removeAllViews()
        for (key in listOf(null) + SkSharePill.GLYPHS.map { it.first }) {
            val chosen = picture == null && key == icon
            icons.addView(ImageView(activity).apply {
                setImageDrawable(if (key == null) pill.ownIcon(activity) else SkSharePill.glyph(activity, key, color))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
                background = GradientDrawable().apply { cornerRadius = dp(10f).toFloat(); setColor(Color.TRANSPARENT); setStroke(dp(if (chosen) 3f else 1f), SkRoles[if (chosen) SkRole.ACCENT else SkRole.LIST_DIVIDER]) }
                isSelected = chosen
                contentDescription = key ?: pill.name
                setOnClickListener { icon = key; picture = null; rebuildIcons(); rebuildColors(); refresh() }
            }, ViewGroup.LayoutParams(dp(44f), dp(44f)))
        }
        otherIcons.removeAllViews()
        otherIcons.addView(otherIconPill(R.string.sk_share_app_icon, Icon.GRID, isAppIcon) { SkAppPicker(activity) { take(SkSharePicture.ofIcon(it), true) }.open() })
        otherIcons.addView(otherIconPill(R.string.sk_share_picture, Icon.PICTURE, !isAppIcon) { choosePicture() })
    }

    /** The one in use wears what was chosen. */
    private fun otherIconPill(label: Int, sign: Icon, itsKind: Boolean, onClick: () -> Unit): View {
        val chosen = picture?.takeIf { itsKind }?.let { SkSharePicture.decode(activity, it) }
        val ink = SkRoles[SkRole.PILL_TEXT]
        return LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(12f), dp(7f), dp(14f), dp(7f))
            background = Pills.background(activity, SkRoles[if (chosen != null) SkRole.ACCENT else SkRole.PILL_FRAME], main = chosen != null)
            addView(ImageView(activity).apply { setImageDrawable(chosen ?: SkIcons.drawable(activity, sign, ink, 22f)) }, LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { marginEnd = dp(8f) })
            addView(text(15f, SkRole.PILL_TEXT).apply { setText(label); if (chosen != null) setTypeface(typeface, Typeface.BOLD) })
            addView(text(18f, SkRole.PILL_TEXT).apply { text = "›"; setPaddingRelative(dp(8f), 0, 0, 0) })
            isSelected = chosen != null
            setOnClickListener { onClick() }
        }
    }

    private fun take(chosen: String, ofApp: Boolean) { picture = chosen; isAppIcon = ofApp; icon = null; rebuildIcons(); rebuildColors(); refresh() }

    private fun choosePicture() {
        val host = activity as? ComponentActivity ?: return
        var launcher: ActivityResultLauncher<String>? = null
        launcher = host.activityResultRegistry.register("sk_share_picture_" + System.nanoTime(), SkOpenPicture(R.string.sk_share_for_picture)) { uri ->
            launcher?.unregister()
            if (uri != null) thread(name = "sk-share-picture") {
                val chosen = SkSharePicture.ofFile(activity.applicationContext, uri)
                activity.runOnUiThread { if (dialog.isShowing) { if (chosen != null) take(chosen, false) else say(R.string.sk_share_picture_unreadable) } }
            }
        }
        launcher.launch("image/*")
    }

    private fun disc(fill: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill); setStroke(maxOf(1, dp(1f)), SkRoles[SkRole.LIST_DIVIDER]) }

    // the chosen one has a ring around it with the ground between, so that yellow shows it too
    private fun swatch(fill: Drawable, chosen: Boolean): Drawable {
        if (!chosen) return fill
        val ring = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); setStroke(dp(3f), SkRoles[SkRole.ACCENT]) }
        return LayerDrawable(arrayOf(ring, InsetDrawable(fill, dp(5f))))
    }

    private fun rebuildColors() {
        colors.removeAllViews()
        val now = color
        // first the colours the icon has by itself
        val own = if (icon != null) disc(SkSharePill.glyphColor) else GradientDrawable(
            GradientDrawable.Orientation.TL_BR, intArrayOf(SkRoles[SkRole.ICON_BLOCK], SkRoles[SkRole.ICON_SHARE], SkRoles[SkRole.ICON_CONTACT], SkRoles[SkRole.ICON_MESSAGE]),
        ).apply { shape = GradientDrawable.OVAL; setStroke(maxOf(1, dp(1f)), SkRoles[SkRole.LIST_DIVIDER]) }
        colors.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Pills.background(activity, SkRoles[if (now == null) SkRole.ACCENT else SkRole.PILL_FRAME], main = now == null)
            setPaddingRelative(dp(4f), dp(4f), dp(12f), dp(4f))
            addView(View(activity).apply { background = own }, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginEnd = dp(6f) })
            addView(text(14f, SkRole.TEXT).apply { setText(R.string.sk_share_own_colors); if (now == null) setTypeface(typeface, Typeface.BOLD) })
            setOnClickListener { recolor(null) }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8f) })
        for (each in SkSharePill.COLORS) colors.addView(
            View(activity).apply { background = swatch(disc(each), now == each); setOnClickListener { recolor(each) } },
            LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginEnd = dp(6f) },
        )
        // last any other colour; it shows the one in use when that is none of the swatches
        val other = now?.takeIf { it !in SkSharePill.COLORS }
        colors.addView(text(16f, SkRole.TEXT).apply {
            text = "…"; gravity = Gravity.CENTER
            background = swatch(disc(other ?: Color.TRANSPARENT), other != null)
            setOnClickListener { ColorPicker.show(activity, activity.getString(R.string.sk_share_color), now ?: SkSharePill.glyphColor, live = false, previewOf = { pillView(edit(it)) }) { recolor(it) } }
        }, LinearLayout.LayoutParams(dp(34f), dp(34f)))
    }

    private fun recolor(to: Int?) { color = to; rebuildColors(); rebuildIcons(); refresh() }

    // ---- the state

    /** What differs from the pill as it is by itself; null for nothing */
    private fun edit(color: Int? = this.color): SkShareLinks.Edit? = SkShareLinks.Edit(
        name.text.toString().trim().takeIf { it.isNotEmpty() && it != pill.name }, icon, color, color != null && frameSwitch.isChecked, color != null && textSwitch.isChecked, picture, picture != null && isAppIcon,
    ).takeIf { it.isChanged }

    private fun refresh() {
        val edit = edit()
        name.hint = pill.name
        reset.isVisible = edit != null
        for ((row, switch) in switchRows.zip(listOf(frameSwitch, textSwitch))) { switch.isEnabled = color != null; row.alpha = if (color != null) 1f else 0.38f }
        preview.removeAllViews()
        preview.addView(pillView(edit), FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8f) })
    }

    /** The pill as it looks with [edit] */
    private fun pillView(edit: SkShareLinks.Edit?): View =
        LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Pills.background(activity, pill.frameColor(edit), main = true)
            setPadding(dp(12f), dp(7f), dp(14f), dp(7f))
            addView(ImageView(activity).apply { setImageDrawable(pill.icon(activity, edit)) }, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(10f) })
            addView(text(16f, SkRole.MENU_LABEL).apply {
                text = pill.shownName(edit); isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
                setTypeface(typeface, Typeface.BOLD); setTextColor(pill.textColor(edit))
            })
        }

    private fun reset() {
        icon = null; picture = null; color = null
        frameSwitch.isChecked = false; textSwitch.isChecked = false
        name.setText(pill.name); name.setSelection(name.length())
        rebuildIcons(); rebuildColors(); refresh()
    }

    private fun chooseDestination(link: SkShareLinks.Link) = SkShare.choose(activity, link.app, link.destination) { picked ->
        val to = picked.link
        if (to.key != oldKey && SkShareLinks.all(activity).any { it.key == to.key }) { say(R.string.sk_share_link_exists); return@choose }
        // a name of one's own stays, the name of the old destination does not
        val named = edit()?.name != null
        pill = pill.with(to)
        if (!named) name.setText(to.name)
        note.isVisible = picked.isProtected
        rebuildSendTo(); rebuildIcons(); refresh()
    }

    private fun say(text: Int) = ShiroikumaToast.show(activity, activity.getString(text))

    private fun save() {
        val link = pill.link
        if (link == null) SkShareLinks.setEdit(activity, pill.key, edit())
        else if (!SkShareLinks.save(activity, if (isNew) null else oldKey, link, edit())) { say(R.string.sk_share_link_exists); return }
        dialog.dismiss()
        onSaved()
    }

    /** Reset at the left, the others at the right; Reset on a line of its own where it is too narrow */
    @SuppressLint("ViewConstructor")
    private class Foot(context: Context, private val reset: View, private val cancel: View, private val save: View, private val gap: Int) : ViewGroup(context) {
        private var stacked = false

        init { addView(reset); addView(cancel); addView(save) }

        override fun onMeasure(wide: Int, tall: Int) {
            val width = MeasureSpec.getSize(wide); val inner = width - paddingLeft - paddingRight
            for (each in listOf(reset, cancel, save)) each.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            stacked = reset.isVisible && reset.measuredWidth + cancel.measuredWidth + save.measuredWidth + 2 * gap > inner
            setMeasuredDimension(width, paddingTop + (if (stacked) reset.measuredHeight + gap else 0) + maxOf(cancel.measuredHeight, save.measuredHeight) + paddingBottom)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
            fun place(v: View, x: Int, y: Int) { val left = if (rtl) width - x - v.measuredWidth else x; v.layout(left, y, left + v.measuredWidth, y + v.measuredHeight) }
            val y = paddingTop + if (stacked) reset.measuredHeight + gap else 0
            if (reset.isVisible) place(reset, paddingLeft, paddingTop)
            val at = width - paddingRight - save.measuredWidth
            place(save, at, y); place(cancel, at - gap - cancel.measuredWidth, y)
        }
    }
}
