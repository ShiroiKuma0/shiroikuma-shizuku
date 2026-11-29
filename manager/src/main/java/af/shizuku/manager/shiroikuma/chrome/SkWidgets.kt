package af.shizuku.manager.shiroikuma.chrome

import af.shizuku.manager.R
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.widget.CompoundButtonCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * Fork: the look of the stock widgets every View screen of the app is built from, applied by
 * [af.shizuku.manager.shiroikuma.ShiroikumaViewInflater] as each one is inflated — so
 * upstream's layouts and call sites stay untouched. Every colour is a role.
 */
object SkWidgets {
    /**
     * Every button is an outlined pill. A button upstream drew filled is the main action of its
     * block (3 dp, bold); a label that deletes is red; a button that already carries a colour
     * of its own (an error, a warning) lends it to frame and label. A button showing only an
     * icon stays a glyph, and a button that is one of a set of choices (a segment of a
     * connected group, the open half of a split button) stays a selection control.
     */
    fun button(
        button: Button,
        wasFilled: Boolean,
    ) {
        if (button.getTag(R.id.tag_sk_dialog_keep) != null) return
        if (button is ExtendedFloatingActionButton) {
            button.backgroundTintList = ColorStateList.valueOf(SkRoles[SkRole.FAB_GROUND])
            button.strokeColor = ColorStateList.valueOf(SkRoles[SkRole.FAB_FRAME])
            button.strokeWidth = Pills.dp(button.context, Pills.MAIN_DP)
            button.setTextColor(SkRoles[SkRole.FAB_ICON])
            button.iconTint = ColorStateList.valueOf(SkRoles[SkRole.FAB_ICON])
            button.rippleColor = ColorStateList.valueOf(SkRoles.ripple(SkRoles[SkRole.FAB_ICON]))
            button.elevation = 0f
            button.stateListAnimator = null
            return
        }
        if (button is MaterialButton && button.text.isNullOrEmpty() && button.icon != null) {
            // a glyph stays a glyph; one that was drawn as a filled disc gets a ring instead
            button.iconTint = stateful(SkRoles[SkRole.ICON])
            if (wasFilled || isSelection(button)) selection(button, glyph = true)
            return
        }
        if (button is MaterialButton && isSelection(button)) {
            selection(button, glyph = false)
            return
        }
        val context = button.context
        val current = enabledInk(button)
        val ink =
            when {
                isDeleteLabel(button) -> SkRoles[SkRole.DELETE]
                current == null || current in themeInks() -> SkRoles[SkRole.PILL_TEXT]
                else -> current
            }
        val frame = if (ink == SkRoles[SkRole.PILL_TEXT]) SkRoles[SkRole.PILL_FRAME] else ink
        val face = Typeface.create(button.typeface, Typeface.NORMAL)
        if (button is MaterialButton) {
            button.backgroundTintList = ColorStateList.valueOf(SkRoles[SkRole.PILL_GROUND])
            button.strokeColor = stateful(frame)
            button.strokeWidth = maxOf(1, Pills.dp(context, if (wasFilled) Pills.MAIN_DP else Pills.REGULAR_DP))
            button.cornerRadius = Pills.dp(context, 100f)
            button.rippleColor = ColorStateList.valueOf(SkRoles.ripple(ink))
            button.setTextColor(stateful(ink))
            button.iconTint = stateful(ink)
            button.setTypeface(face, if (wasFilled) Typeface.BOLD else Typeface.NORMAL)
            button.isAllCaps = false
            button.stateListAnimator = null
            button.elevation = 0f
        } else {
            val padding = intArrayOf(button.paddingLeft, button.paddingTop, button.paddingRight, button.paddingBottom)
            button.background = Pills.background(context, frame, wasFilled)
            button.setTextColor(stateful(ink))
            button.setTypeface(face, if (wasFilled) Typeface.BOLD else Typeface.NORMAL)
            button.isAllCaps = false
            button.stateListAnimator = null
            val side = maxOf(padding[0], Pills.dp(context, 14f))
            button.setPadding(side, padding[1], side, padding[3])
        }
    }

    /** Whether upstream's style drew [button] filled: that is how its main actions are marked */
    fun isFilled(button: Button): Boolean {
        (button.getTag(R.id.tag_sk_was_filled) as? Boolean)?.let { return it }
        val material = button as? MaterialButton ?: return false
        val fill = material.backgroundTintList?.defaultColor ?: return false
        val filled = Color.alpha(fill) > 0x80 && material.strokeWidth == 0
        button.setTag(R.id.tag_sk_was_filled, filled)
        return filled
    }

    /** One of a set of choices rather than an action: it may be checked, or sits in a toggle group */
    private fun isSelection(button: MaterialButton): Boolean = button.isCheckable || button.parent is MaterialButtonToggleGroup

    /**
     * A selection control: an outlined segment whose fill marks the chosen one — the one fill
     * the theme knows, a see-through tint of the frame colour.
     */
    private fun selection(
        button: MaterialButton,
        glyph: Boolean,
    ) {
        val frame = SkRoles[SkRole.PILL_FRAME]
        val ink = SkRoles[if (glyph) SkRole.ICON else SkRole.PILL_TEXT]
        button.backgroundTintList =
            ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(SkRoles.alpha(frame, 0.22f), SkRoles[SkRole.PILL_GROUND]),
            )
        button.strokeColor = stateful(frame)
        button.strokeWidth = maxOf(1, Pills.dp(button.context, Pills.REGULAR_DP))
        button.rippleColor = ColorStateList.valueOf(SkRoles.ripple(frame))
        button.setTextColor(stateful(ink))
        button.iconTint = stateful(ink)
        button.isAllCaps = false
        button.elevation = 0f
        button.stateListAnimator = null
    }

    /** The label colour [button] shows while enabled, or null when it has none of its own */
    private fun enabledInk(button: Button): Int? {
        val colors = button.textColors ?: return null
        val color = colors.getColorForState(intArrayOf(android.R.attr.state_enabled), colors.defaultColor)
        // a see-through ink is a derived state colour, not a colour with a meaning
        return if (Color.alpha(color) < 0xF0) null else color
    }

    private fun isDeleteLabel(button: Button): Boolean = isDeleteLabel(button.context, button.text)

    /** Whether [label] is one of the app's labels that delete, remove or wipe something */
    fun isDeleteLabel(
        context: Context,
        label: CharSequence?,
    ): Boolean {
        val text = label?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return false
        return DELETE_LABELS.any { runCatching { context.getString(it) }.getOrNull().equals(text, ignoreCase = true) }
    }

    private val DELETE_LABELS =
        intArrayOf(
            R.string.scripting_delete,
            R.string.action_clear_all,
            R.string.dhizuku_clear_owner_confirm,
            R.string.settings_activity_log_clear,
            R.string.companion_action_uninstall,
            R.string.compat_hub_uninstall_btn,
            R.string.boot_setup_do_clear_action,
        )

    // text colours a button takes from the theme, as opposed to one given to it for its meaning
    private fun themeInks(): Set<Int> =
        setOf(
            SkRoles[SkRole.ACCENT],
            SkRoles[SkRole.ON_ACCENT],
            SkRoles[SkRole.TEXT],
            SkRoles[SkRole.TEXT_SECONDARY],
            SkRoles[SkRole.BACKGROUND],
            SkRoles[SkRole.PILL_TEXT],
            SkRoles[SkRole.LIST_SELECTED_TEXT],
            SkRoles[SkRole.NOTE],
            Color.WHITE,
            Color.BLACK,
        )

    /** A round floating button: an outlined ring with its icon, the ground showing through */
    fun fab(fab: FloatingActionButton) {
        fab.backgroundTintList = ColorStateList.valueOf(SkRoles[SkRole.FAB_GROUND])
        fab.imageTintList = ColorStateList.valueOf(SkRoles[SkRole.FAB_ICON])
        fab.rippleColor = SkRoles.ripple(SkRoles[SkRole.FAB_ICON])
        fab.compatElevation = 0f
        fab.foreground =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(Pills.dp(fab.context, Pills.MAIN_DP), SkRoles[SkRole.FAB_FRAME])
            }
    }

    /**
     * The outlined switch: a 2 dp fully round outline with the ground showing through and a
     * solid dot inside it, right when on and left when off. Never filled; the two states differ
     * in colour only. The widget keeps its class, since view bindings and upstream's code name
     * it. Safe to call on every bind: it does nothing while the colours it drew from stand.
     */
    fun switch(v: SwitchCompat) {
        val generation = SkRoles.generation
        if (v.getTag(R.id.tag_sk_widget_generation) == generation && v.trackDrawable is OutlinedTrack) return
        v.setTag(R.id.tag_sk_widget_generation, generation)
        val d = v.resources.displayMetrics.density
        val colors =
            ColorStateList(
                arrayOf(
                    intArrayOf(-android.R.attr.state_enabled, android.R.attr.state_checked),
                    intArrayOf(-android.R.attr.state_enabled),
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf(),
                ),
                intArrayOf(
                    SkRoles.disabled(SkRoles[SkRole.SWITCH_ON]),
                    SkRoles.disabled(SkRoles[SkRole.SWITCH_OFF]),
                    SkRoles[SkRole.SWITCH_ON],
                    SkRoles[SkRole.SWITCH_OFF],
                ),
            )
        val h = (28 * d).toInt()
        val track =
            OutlinedTrack().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = h / 2f
                setColor(Color.TRANSPARENT)
                setStroke((2 * d).toInt().coerceAtLeast(1), Color.WHITE)
                setSize((52 * d).toInt(), h)
            }
        val dotSize = (h * 0.46f).toInt()
        val inset = (h - dotSize) / 2
        val dot =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setSize(dotSize, dotSize)
            }
        if (v is MaterialSwitch) {
            v.thumbIconDrawable = null
            v.trackDecorationDrawable = null
        }
        // A LayerDrawable with layer insets, never an InsetDrawable: SwitchCompat takes an
        // InsetDrawable's insets for the thumb's optical insets and shrinks the track by them
        // (seen in 白い熊 考直, 2026-11-22).
        val boxW = (26 * d).toInt()
        val insetH = ((boxW - dotSize) / 2).coerceAtLeast(0)
        v.thumbDrawable = LayerDrawable(arrayOf(dot)).apply { setLayerInset(0, insetH, inset, insetH, inset) }
        v.trackDrawable = track
        v.thumbTintList = colors
        v.trackTintList = colors
        v.switchMinWidth = (52 * d).toInt()
        v.showText = false
        v.splitTrack = false
        v.minHeight = 0
        v.minimumHeight = 0
    }

    /** The track [switch] installs, by which it knows its own work */
    private class OutlinedTrack : GradientDrawable()

    /** A check box or a radio button: a selection mark, tinted from its two roles */
    fun mark(v: CompoundButton) {
        if (v is SwitchCompat) return
        CompoundButtonCompat.setButtonTintList(
            v,
            ColorStateList(
                arrayOf(
                    intArrayOf(-android.R.attr.state_enabled),
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf(),
                ),
                intArrayOf(SkRoles.disabled(SkRoles[SkRole.MARK_OFF]), SkRoles[SkRole.MARK_ON], SkRoles[SkRole.MARK_OFF]),
            ),
        )
    }

    /**
     * The message bar at the bottom of a screen, given its text view: ground, text and frame
     * are roles, and a black bar on a black screen needs that frame.
     */
    fun snackbar(text: View) {
        val bar = text.parent?.parent as? View ?: return
        // the app's own helper already gave it its look, and a corner of its choosing
        if (bar.getTag(R.id.tag_sk_dialog_styled) != null) return
        snackbarBar(bar, cornerPx = null)
    }

    /**
     * The same for the bar itself. [cornerPx] keeps a corner the caller settled (the message
     * that rides on the floating nav bar takes the bar's); null is the theme's 12 dp.
     */
    fun snackbarBar(
        bar: View,
        cornerPx: Float?,
    ) {
        val context = bar.context
        bar.setTag(R.id.tag_sk_dialog_styled, true)
        bar.backgroundTintList = null
        bar.background =
            GradientDrawable().apply {
                setColor(SkRoles[SkRole.SNACK_GROUND])
                cornerRadius = cornerPx ?: Pills.dp(context, 12f).toFloat()
                setStroke(maxOf(1, Pills.dp(context, Pills.REGULAR_DP)), SkRoles[SkRole.SNACK_FRAME])
            }
        bar.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.setTextColor(SkRoles[SkRole.SNACK_TEXT])
        // the action is a button like any other: a small regular pill
        bar.findViewById<Button>(com.google.android.material.R.id.snackbar_action)?.let { action ->
            action.setTag(R.id.tag_sk_dialog_keep, null)
            button(action, wasFilled = false)
        }
    }

    /**
     * A bottom sheet: its panel gets the sheet ground and frame, round at the top, and the icons
     * of its rows take the colour of what each row does (told from the row's or the icon's id).
     * Material sets its own background at the first layout, so this is applied after it.
     */
    fun sheet(panel: View) {
        panel.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            sheetPanel(v)
            tintSheetIcons(v)
        }
    }

    /** Gives [panel] the sheet ground and frame now (a sheet that is already laid out) */
    fun sheetPanel(panel: View) {
        val current = panel.background as? SheetPanel
        if (current == null || current.generation != SkRoles.generation) {
            panel.background = SheetPanel(panel.context)
            panel.backgroundTintList = null
        }
    }

    private class SheetPanel(
        context: Context,
    ) : GradientDrawable() {
        val generation = SkRoles.generation

        init {
            val r = Pills.dp(context, 20f).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(SkRoles[SkRole.SHEET_GROUND])
            // a sheet is a panel in its own right: the major frame
            setStroke(maxOf(1, Pills.dp(context, Pills.REGULAR_DP)), SkRoles[SkRole.SHEET_FRAME])
        }
    }

    private fun tintSheetIcons(view: View) {
        if (view.getTag(R.id.tag_sk_dialog_keep) != null) return
        if (view is ImageView) {
            if (view.getTag(R.id.tag_sk_dialog_styled) == null && view.drawable != null && view.id != View.NO_ID) {
                view.setTag(R.id.tag_sk_dialog_styled, true)
                // only an icon whose id (or whose row's id) says what it does: an app's own
                // icon or a picture in a sheet is not a glyph and keeps its colours
                val what = MenuPills.named(view.context, view.id) ?: MenuPills.named(view.context, (view.parent as? View)?.id ?: 0)
                if (what != null) {
                    val color = if (what.destructive) SkRoles[SkRole.DELETE] else SkIcons.color(what.does)
                    view.imageTintList = ColorStateList.valueOf(color)
                }
            }
            return
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) tintSheetIcons(view.getChildAt(i))
    }

    fun stateful(color: Int): ColorStateList =
        ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(SkRoles.disabled(color), color),
        )

    /** Runs [block] once [view] is in its window: a button's label and id are only final then */
    fun whenAttached(
        view: View,
        block: () -> Unit,
    ) {
        if (view.isAttachedToWindow) {
            block()
            return
        }
        view.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    block()
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            },
        )
    }
}
