package af.shizuku.manager.shiroikuma

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkInk
import af.shizuku.manager.shiroikuma.chrome.SkLabelIcon
import af.shizuku.manager.shiroikuma.chrome.SkLeftRule
import af.shizuku.manager.shiroikuma.chrome.SkPageType
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import af.shizuku.manager.shiroikuma.chrome.SkSwatch

/**
 * The rows the 白い熊 雫 UI page is built from. Every one binds to a colourless `sk_page_*` layout
 * and is dressed in code from the colour roles, so the whole page shares one grammar:
 *
 *  - a row that opens or runs something is an **outlined pill hugging its label** — the main
 *    action of its section 3 dp and bold, every other 1.25 dp, a › inside when it opens something
 *    — with its explanation beneath in dim gold, aligned with the label's text;
 *  - a control row (switch, swatch, slider, a value that opens a picker) stays plain;
 *  - an explained row has a bold label, a dim-gold description and a 2 dp dim-gold left rule;
 *  - every row has an icon coloured by what the row does, drawn in the label as a compound
 *    drawable — never in an icon column of its own — 1.25 × the label's text size, 18 dp at least;
 *  - no minimum height, 2 dp above and below.
 *
 * Indent: a section heading at 36 dp, a sub-heading one step in, a row two steps, a row under a
 * sub-heading three (36 → 54 → 72 → 90 dp at the default step).
 */

/** How a row looks and what it does when it is an action */
class SkRowLook(
    val icon: SkIcons.Icon,
    val does: SkIcons.Does = SkIcons.Does.VIEW,
    /** 2 = directly under a section, 3 = under a sub-heading */
    val level: Int = 2,
    val pill: Pill = Pill.NONE,
    /** An action that opens a screen, a panel or a picker: it gets a › */
    val opens: Boolean = false,
    /** An action that deletes or resets: red frame, red label, red icon */
    val deletes: Boolean = false,
    /** What the pill runs. The pill alone is the touch target, not the explanation beneath it */
    val onAction: (() -> Unit)? = null,
) {
    enum class Pill { NONE, REGULAR, MAIN }
}

/** The one place a row of the page is dressed */
object SkRows {
    private const val RULE_GAP_DP = 10f
    private const val PILL_PAD_H_DP = 14f
    private const val PILL_PAD_V_DP = 7f

    fun bind(
        holder: PreferenceViewHolder,
        look: SkRowLook,
        warnSummary: Boolean = false,
    ) {
        val row = holder.itemView
        val context = row.context
        val title = holder.findViewById(android.R.id.title) as? TextView ?: return
        val summary = holder.findViewById(android.R.id.summary) as? TextView
        val box = holder.findViewById(R.id.sk_page_box)

        // only as tall as its content
        row.minimumHeight = 0
        val pad = Pills.dp(context, 2f)
        row.setPaddingRelative(
            SkPageType.indent(context, look.level) - Pills.dp(context, RULE_GAP_DP),
            pad,
            row.paddingEnd,
            pad,
        )

        val action = look.pill != SkRowLook.Pill.NONE
        val main = look.pill == SkRowLook.Pill.MAIN
        val explained = summary != null && summary.visibility == View.VISIBLE && !summary.text.isNullOrEmpty()

        SkPageType.label(title, bold = main || (!action && explained))
        val ink =
            when {
                look.deletes -> SkInk.delete
                action -> SkInk.pillText
                else -> SkInk.label
            }
        title.setTextColor(ink)
        title.gravity = Gravity.CENTER_VERTICAL
        // one coloured thing per row: the icon says what the row does; a red row is red throughout
        val iconColor = if (look.deletes) SkInk.delete else SkIcons.color(look.does)
        val padH = if (action) Pills.dp(context, PILL_PAD_H_DP) else 0
        val padV = if (action) Pills.dp(context, PILL_PAD_V_DP) else 0
        val gap = if (action) Pills.dp(context, 3f) else 0
        title.setPadding(padH, padV, padH, padV)
        (title.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            if (it.topMargin != gap || it.bottomMargin != gap) {
                it.topMargin = gap
                it.bottomMargin = gap
                title.layoutParams = it
            }
        }
        if (action) {
            title.background = Pills.background(context, if (look.deletes) SkInk.delete else SkInk.pillFrame, main)
            SkLabelIcon.set(title, look.icon, iconColor, end = if (look.opens) SkLabelIcon.arrow(title, ink) else null)
            title.isClickable = true
            title.isFocusable = true
            title.setOnClickListener { look.onAction?.invoke() }
            // the pill is the touch target and carries the ripple; the row around it is not pressed
            row.setOnClickListener(null)
            row.isClickable = false
            row.isFocusable = false
            row.background = null
        } else {
            title.background = null
            SkLabelIcon.set(title, look.icon, iconColor)
            title.setOnClickListener(null)
            title.isClickable = false
            title.isFocusable = false
            row.background =
                if (row.isClickable) {
                    RippleDrawable(ColorStateList.valueOf(SkRoles.ripple(SkInk.accent)), null, ColorDrawable(Color.WHITE))
                } else {
                    null
                }
        }

        // the explanation starts where the label's text does, not at the pill's edge
        summary?.let {
            SkPageType.note(it)
            if (warnSummary) it.setTextColor(SkInk.warn)
            it.setPaddingRelative(padH + SkLabelIcon.gutter(title), 0, 0, 0)
        }
        // the rule spans label (or pill) and explanation
        box?.background = if (explained) SkLeftRule(SkInk.note, Pills.dp(context, 2f)) else null
    }

    /** The small pill at a row's right: a secondary action of that row */
    fun bindSideAction(
        holder: PreferenceViewHolder,
        label: CharSequence,
        deletes: Boolean,
        onClick: () -> Unit,
    ) {
        val button = holder.findViewById(R.id.sk_page_action) as? TextView ?: return
        button.text = label
        Pills.style(button, main = false, color = if (deletes) SkInk.delete else SkInk.pillFrame, small = true)
        button.setTypeface(SkPageType.typeface(button.context), Typeface.NORMAL)
        button.setOnClickListener { onClick() }
    }
}

/**
 * A row of the page: an action pill when its [look] says so, else a plain row whose tap (if it
 * has a click listener) works the value shown in its summary.
 */
open class SkRow(
    context: Context,
    val look: SkRowLook,
) : Preference(context) {
    /** The summary is a warning: drawn in the warning colour instead of dim gold */
    var warnSummary = false

    init {
        layoutResource = R.layout.sk_page_row
        isPersistent = false
        isIconSpaceReserved = false
        isSingleLineTitle = false
        // the pill of an action row takes the taps, not the row
        if (look.pill != SkRowLook.Pill.NONE) isSelectable = false
    }

    fun refresh() = notifyChanged()

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        SkRows.bind(holder, look, warnSummary)
    }
}

/** A sub-heading inside a section: bold, underlined as wide as its words, one step in */
class SkSubheading(
    context: Context,
    heading: CharSequence,
) : Preference(context) {
    init {
        layoutResource = R.layout.sk_page_subheading
        isPersistent = false
        isIconSpaceReserved = false
        isSelectable = false
        title = heading
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val row = holder.itemView
        row.minimumHeight = 0
        row.setPaddingRelative(SkPageType.indent(context, 1), row.paddingTop, row.paddingEnd, row.paddingBottom)
        (holder.findViewById(android.R.id.title) as? TextView)?.let {
            SkPageType.label(it, bold = true)
            it.setTextColor(SkInk.heading)
        }
        holder.findViewById(R.id.sk_page_sub_underline)?.setBackgroundColor(SkInk.heading)
    }
}

/** A switch row: plain, with the outlined switch at its right */
class SkSwitchRow(
    context: Context,
    private val look: SkRowLook,
) : SwitchPreferenceCompat(context) {
    init {
        layoutResource = R.layout.sk_page_row
        widgetLayoutResource = R.layout.sk_page_widget_switch
        isPersistent = false
        isIconSpaceReserved = false
        isSingleLineTitle = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        SkRows.bind(holder, look)
    }
}

/**
 * A colour row: label, the hex value beneath, and a framed swatch at the right showing the colour
 * at a glance. A tap opens the four-slider RGBA picker.
 */
open class SkSwatchRow(
    context: Context,
    look: SkRowLook,
) : SkRow(context, look) {
    var color: Int = 0
        set(value) {
            field = value
            notifyChanged()
        }

    init {
        widgetLayoutResource = R.layout.sk_page_widget_swatch
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.findViewById(R.id.sk_page_swatch)?.background = SkSwatch.drawable(context, color)
    }

    companion object {
        fun hex(color: Int): String = String.format("#%08X", color)
    }
}

/**
 * One colour role: its label, its value beneath — marked when it is still the default — and its
 * swatch. The page gives it a tap that opens the picker, whose “Default” puts the role back.
 */
class SkRoleRow(
    context: Context,
    val role: SkRole,
    level: Int = 2,
) : SkSwatchRow(context, SkRowLook(SkIcons.Icon.PALETTE, SkIcons.Does.VIEW, level)) {
    init {
        key = "sk_ui_role_" + role.key
        title = context.getString(role.labelRes)
        show()
    }

    private fun show() {
        val value = SkRoles[role]
        summary =
            if (SkRoles.isSet(role)) {
                hex(value)
            } else {
                context.getString(R.string.sk_page_role_default_value, hex(value))
            }
        color = value
    }
}

/**
 * The automation-token row: a tap on the row copies the full token, and a small red **Regenerate**
 * pill sits at its right. Regenerating invalidates every pasted copy, so it asks first.
 */
class SkTokenRow(
    context: Context,
    look: SkRowLook,
    private val onRegenerate: () -> Unit,
) : SkRow(context, look) {
    init {
        widgetLayoutResource = R.layout.sk_page_widget_action
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        SkRows.bindSideAction(holder, context.getString(R.string.sk_page_token_regenerate), deletes = true) {
            ShiroikumaDialogs.choice(
                context,
                context.getString(R.string.sk_page_token_regenerate_title),
                context.getString(R.string.sk_page_token_regenerate_message),
                positive = context.getString(R.string.sk_page_token_regenerate),
                negative = context.getString(android.R.string.cancel),
                onPositive = { onRegenerate() },
                onNegative = {},
            )
        }
    }
}

/**
 * A slider row. Sizes, weights, roundness and thickness are all sliders — and every border /
 * thickness / roundness slider reaches **0**, so "off" is always directly reachable.
 */
class SkSliderRow(
    context: Context,
    private val look: SkRowLook,
) : SeekBarPreference(context) {
    var unit: String = ""

    /** How many steps make one unit: the value is shown divided by this */
    var parts: Int = 1

    private var valueLabel: TextView? = null

    init {
        layoutResource = R.layout.sk_page_slider
        isPersistent = false
        isIconSpaceReserved = false
        // the library writes the bare number there while the slider moves; this row writes its own
        showSeekBarValue = false
        isSingleLineTitle = false
        // a tap on the row does nothing; the slider is the control
        isSelectable = false
    }

    private fun shown(v: Int): String = (if (parts > 1) (v / parts.toFloat()).toString() else v.toString()) + unit

    override fun callChangeListener(newValue: Any?): Boolean {
        (newValue as? Int)?.let { valueLabel?.text = shown(it) }
        return super.callChangeListener(newValue)
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        SkRows.bind(holder, look)
        val title = holder.findViewById(android.R.id.title) as? TextView
        // the slider starts where the label's text does
        holder.findViewById(R.id.sk_page_slider_line)?.let {
            it.setPaddingRelative(if (title != null) SkLabelIcon.gutter(title) else 0, 0, 0, 0)
        }
        val ink = SkInk.slider
        (holder.findViewById(R.id.seekbar) as? SeekBar)?.apply {
            progressTintList = ColorStateList.valueOf(ink)
            thumbTintList = ColorStateList.valueOf(ink)
            progressBackgroundTintList = ColorStateList.valueOf(SkInk.frame)
        }
        (holder.findViewById(R.id.seekbar_value) as? TextView)?.apply {
            valueLabel = this
            visibility = View.VISIBLE
            text = shown(value)
            setTextColor(SkInk.label)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, SkPageType.noteSp(context) + 2f)
            typeface = SkPageType.typeface(context)
        }
    }
}

/**
 * A live preview row. Draws a sample card — heading, body text, dim summary, a bordered box and a
 * pill — with the **current** values, so every change is visible immediately without leaving the
 * page. Every group of knobs on the page carries one.
 */
class SkPreviewRow(
    context: Context,
    private val level: Int = 2,
) : Preference(context) {
    init {
        layoutResource = R.layout.sk_page_preview
        isPersistent = false
        isIconSpaceReserved = false
        isSelectable = false
    }

    /** `notifyChanged()` is protected on Preference; the page pokes its previews from outside. */
    fun refresh() = notifyChanged()

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val container = holder.itemView as? LinearLayout ?: return
        container.minimumHeight = 0
        container.setPaddingRelative(
            SkPageType.indent(context, level),
            container.paddingTop,
            container.paddingEnd,
            container.paddingBottom,
        )
        container.removeAllViews()
        container.addView(buildPreview(context))
    }

    companion object {
        /** The sample card. */
        fun buildPreview(context: Context): View {
            val p = ShiroikumaUiPrefs

            fun dp(v: Int) = Pills.dp(context, v.toFloat())

            fun dpf(v: Int) = v * context.resources.displayMetrics.density

            val bg = SkInk.ground
            val text = SkInk.label
            val dim = SkInk.note
            val heading = SkInk.heading
            val border = SkInk.panelFrame
            val minor = SkInk.frame

            val typeface = ShiroikumaFonts.current(context)
            val headingBold = p.getBool(context, p.KEY_HEADING_BOLD)
            val textSize = p.getInt(context, p.KEY_TEXT_SIZE).toFloat()
            val headingSize = p.getInt(context, p.KEY_HEADING_SIZE).toFloat()
            val summarySize = p.getInt(context, p.KEY_SUMMARY_SIZE).toFloat()
            val letterSpacing = p.getInt(context, p.KEY_TEXT_LETTER_SPACING) / 100f
            val rowPad = p.getInt(context, p.KEY_ROW_PADDING)

            val box =
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background =
                        GradientDrawable().apply {
                            setColor(bg)
                            setStroke(dp(p.getInt(context, p.KEY_CARD_BORDER)), border)
                            cornerRadius = dpf(p.getInt(context, p.KEY_CARD_RADIUS))
                        }
                }

            // Heading + its word-width underline, exactly as the page draws them.
            val headingWrap =
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams =
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        )
                }
            headingWrap.addView(
                TextView(context).apply {
                    setText(R.string.sk_page_preview_heading)
                    setTextColor(heading)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, headingSize)
                    setTypeface(typeface, if (headingBold) Typeface.BOLD else Typeface.NORMAL)
                    this.letterSpacing = letterSpacing
                },
            )
            val underline = p.getInt(context, p.KEY_HEADING_UNDERLINE)
            if (underline > 0) {
                headingWrap.addView(
                    View(context).apply {
                        layoutParams =
                            LinearLayout
                                .LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(underline))
                                .apply { topMargin = dp(2) }
                        setBackgroundColor(heading)
                    },
                )
            }
            box.addView(headingWrap)

            box.addView(
                TextView(context).apply {
                    setText(R.string.sk_page_preview_body)
                    setTextColor(text)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
                    this.typeface = typeface
                    this.letterSpacing = letterSpacing
                    setPadding(0, dp(rowPad + 4), 0, dp(rowPad))
                },
            )
            box.addView(
                TextView(context).apply {
                    setText(R.string.sk_page_preview_summary)
                    setTextColor(dim)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, summarySize)
                    this.typeface = typeface
                    setPadding(0, 0, 0, dp(rowPad))
                },
            )

            val dividerH = p.getInt(context, p.KEY_DIVIDER_HEIGHT)
            if (dividerH > 0) {
                box.addView(
                    View(context).apply {
                        layoutParams =
                            LinearLayout
                                .LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(dividerH))
                                .apply {
                                    topMargin = dp(2)
                                    bottomMargin = dp(8)
                                }
                        setBackgroundColor(SkInk.divider)
                    },
                )
            }

            // A bordered inner box, a minor box and a pill, so border width, radius and the pill
            // knobs all show.
            box.addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        TextView(context).apply {
                            setText(R.string.sk_page_preview_box)
                            setTextColor(text)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, summarySize)
                            this.typeface = typeface
                            setPadding(dp(14), dp(6), dp(14), dp(6))
                            background =
                                GradientDrawable().apply {
                                    setColor(bg)
                                    setStroke(dp(p.getInt(context, p.KEY_BORDER_WIDTH)), border)
                                    cornerRadius = dpf(p.getInt(context, p.KEY_CORNER_RADIUS))
                                }
                        },
                    )
                    addView(
                        TextView(context).apply {
                            setText(R.string.sk_page_preview_minor)
                            setTextColor(dim)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, summarySize)
                            this.typeface = typeface
                            setPadding(dp(14), dp(6), dp(14), dp(6))
                            background =
                                GradientDrawable().apply {
                                    setColor(bg)
                                    setStroke(dp(p.getInt(context, p.KEY_CARD_BORDER)), minor)
                                    cornerRadius = dpf(p.getInt(context, p.KEY_CARD_RADIUS))
                                }
                            layoutParams =
                                LinearLayout
                                    .LayoutParams(
                                        LinearLayout.LayoutParams.WRAP_CONTENT,
                                        LinearLayout.LayoutParams.WRAP_CONTENT,
                                    ).apply { marginStart = dp(8) }
                        },
                    )
                    addView(
                        TextView(context).apply {
                            setText(R.string.sk_page_preview_pill)
                            setTextColor(SkInk.pillText)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, summarySize)
                            this.typeface = typeface
                            gravity = Gravity.CENTER
                            setPadding(dp(18), dp(6), dp(18), dp(6))
                            // the knobs' own pill, not the fixed one: this is what the two sliders set
                            background =
                                GradientDrawable().apply {
                                    setColor(Color.TRANSPARENT)
                                    setStroke(dp(p.getInt(context, p.KEY_PILL_BORDER)), SkInk.pillFrame)
                                    cornerRadius = dpf(p.getInt(context, p.KEY_PILL_RADIUS))
                                }
                            layoutParams =
                                LinearLayout
                                    .LayoutParams(
                                        LinearLayout.LayoutParams.WRAP_CONTENT,
                                        LinearLayout.LayoutParams.WRAP_CONTENT,
                                    ).apply { marginStart = dp(10) }
                        },
                    )
                },
            )

            return box
        }
    }
}

/** The working sample of the filter head, above its measures on the page */
class SkFilterPreviewRow(
    context: Context,
) : Preference(context) {
    private val sample =
        af.shizuku.manager.shiroikuma.filters
            .FilterSample(context)

    init {
        layoutResource = R.layout.sk_page_preview
        isPersistent = false
        isIconSpaceReserved = false
        isSelectable = false
    }

    fun refresh() = notifyChanged()

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val container = holder.itemView as? LinearLayout ?: return
        container.minimumHeight = 0
        container.setPaddingRelative(SkPageType.indent(context, 1), container.paddingTop, container.paddingEnd, container.paddingBottom)
        container.removeAllViews()
        container.addView(sample.build(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
}
