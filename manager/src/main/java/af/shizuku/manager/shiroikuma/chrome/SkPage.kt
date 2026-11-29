package af.shizuku.manager.shiroikuma.chrome

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceViewHolder
import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.ShiroikumaFonts
import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs

/**
 * Fork: the arrangement of the 白い熊 雫 UI page — the order of its sections and which of them are
 * open. Two small comma-separated lists in the page's own preferences file
 * ([ShiroikumaUiPrefs.PREFS_NAME]), next to the fonts and sizes. Every section is folded by
 * default; a section a later build adds appears at its built place without disturbing a saved
 * order.
 *
 * The keys start with `sk_ui_`, which the role store leaves alone when it listens for colour
 * changes. The two lists travel in the export ZIP as the category `page`
 * (`ShiroikumaUiPrefs.Category.PAGE`).
 */
object SkPageState {
    const val ORDER_KEY = "sk_ui_section_order"
    const val OPEN_KEY = "sk_ui_sections_open"

    private fun list(
        context: Context,
        key: String,
    ): List<String> =
        ShiroikumaUiPrefs
            .prefs(context)
            .getString(key, null)
            ?.split(",")
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    /** The sections' keys in the order to show them: the stored order laid over [built] */
    fun order(
        context: Context,
        built: List<String>,
    ): List<String> = merge(list(context, ORDER_KEY), built)

    /** Stored keys still present, in their saved order; every other built key at its built place */
    fun merge(
        saved: List<String>,
        built: List<String>,
    ): List<String> {
        val kept = saved.filter { it in built }.distinct()
        if (kept.isEmpty()) return built
        val result = kept.toMutableList()
        built.forEachIndexed { i, k ->
            if (k !in result) {
                val before = built.take(i).lastOrNull { it in result }
                result.add(if (before == null) 0 else result.indexOf(before) + 1, k)
            }
        }
        return result
    }

    fun setOrder(
        context: Context,
        order: List<String>,
    ) {
        ShiroikumaUiPrefs.prefs(context).edit().putString(ORDER_KEY, order.joinToString(",")).apply()
    }

    fun resetOrder(context: Context) {
        ShiroikumaUiPrefs.prefs(context).edit().remove(ORDER_KEY).apply()
    }

    fun isOpen(
        context: Context,
        key: String,
    ): Boolean = key in list(context, OPEN_KEY)

    fun setOpen(
        context: Context,
        key: String,
        open: Boolean,
    ) {
        val set = list(context, OPEN_KEY).toMutableSet()
        if (open) set.add(key) else set.remove(key)
        ShiroikumaUiPrefs.prefs(context).edit().putString(OPEN_KEY, set.joinToString(",")).apply()
    }
}

/**
 * What kind of thing a section of the UI page is, which is the colour of its icon — on its
 * heading and on its chip alike. Seven meanings, never more:
 *
 *  - [BASE] yellow — what the app is, and its settings
 *  - [CONTROLS] green — what you operate
 *  - [WORDS] light blue — words, written and read
 *  - [FRAME] heavy blue — the frame and its boxes
 *  - [REACH] orange — the app reaches out: asks, offers, hands over
 *  - [WARNING] red — resets and wipes
 *  - [FLASH] rose — a brief flash; one section at most
 *
 * Each is a settable role of its own where the role table has one under [roleKey]; until then it
 * shows the icon role whose default is the same colour.
 */
enum class SkTone(
    val roleKey: String,
    private val standIn: SkIcons.Does,
) {
    BASE("sk_section_base", SkIcons.Does.VIEW),
    CONTROLS("sk_section_controls", SkIcons.Does.CONNECT),
    WORDS("sk_section_words", SkIcons.Does.CONTACT),
    FRAME("sk_section_frame", SkIcons.Does.MESSAGE),
    REACH("sk_section_reach", SkIcons.Does.SHARE),
    WARNING("sk_section_warning", SkIcons.Does.DELETE),
    FLASH("sk_section_flash", SkIcons.Does.BLOCK),
    ;

    val color: Int get() = SkInk.optional(roleKey) ?: SkIcons.color(standIn)
}

/**
 * Every colour the UI page, its panel and its pickers draw with, each named for what it colours.
 * The one place where the page meets the role table, so a role that is renamed or split is
 * followed here and nowhere else.
 */
object SkInk {
    /** The role stored under [key], if the role table has one */
    fun optional(key: String): Int? = SkRoles.byKey(key)?.let { SkRoles[it] }

    val ground: Int get() = SkRoles[SkRole.BACKGROUND]
    val accent: Int get() = SkRoles[SkRole.ACCENT]
    val label: Int get() = optional("sk_settings_title_color") ?: SkRoles[SkRole.TEXT]
    val heading: Int get() = optional("sk_settings_header_color") ?: SkRoles[SkRole.HEADING]

    /** The dim gold of explanations and of the left rule */
    val note: Int get() = optional("sk_settings_summary_color") ?: SkRoles[SkRole.NOTE]
    val pillFrame: Int get() = SkRoles[SkRole.PILL_FRAME]
    val pillText: Int get() = SkRoles[SkRole.PILL_TEXT]
    val delete: Int get() = SkRoles[SkRole.DELETE]

    /** A warning that is read, not pressed: the unset backup directory */
    val warn: Int get() = optional("sk_error") ?: delete

    /** The 1 px darker-accent line between sections */
    val divider: Int get() = SkRoles[SkRole.MENU_DIVIDER]

    /** The quiet frame round a swatch, a preview or a box */
    val frame: Int get() = SkRoles[SkRole.OUTLINE_VARIANT]

    /** The loud frame round a panel */
    val panelFrame: Int get() = optional("sk_dialog_frame") ?: accent
    val slider: Int get() = optional("sk_settings_slider_color") ?: accent
    val mark: Int get() = optional("sk_mark_on") ?: accent
}

/**
 * The look every text of the UI page shares: the font, the sizes and the indent the page itself
 * sets. Read at bind time, so a row drawn after a change already shows it.
 */
object SkPageType {
    fun typeface(context: Context): Typeface = ShiroikumaFonts.current(context)

    fun labelSp(context: Context): Float = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_TEXT_SIZE).toFloat()

    fun headingSp(context: Context): Float = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_HEADING_SIZE).toFloat()

    fun noteSp(context: Context): Float = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_SUMMARY_SIZE).toFloat()

    fun spacing(context: Context): Float = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_TEXT_LETTER_SPACING) / 100f

    /**
     * The left edge of a level of the page, in px: a section heading is level 0, a sub-heading 1,
     * a row 2, a row under a sub-heading 3 — 36 → 54 → 72 → 90 dp at the default step.
     */
    fun indent(
        context: Context,
        level: Int,
    ): Int = Pills.dp(context, 36f + ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_INDENT_STEP) * level)

    fun label(
        view: TextView,
        bold: Boolean,
    ) {
        val context = view.context
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSp(context))
        view.setTypeface(typeface(context), if (bold) Typeface.BOLD else Typeface.NORMAL)
        view.letterSpacing = spacing(context)
    }

    fun note(view: TextView) {
        val context = view.context
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, noteSp(context))
        view.setTypeface(typeface(context), Typeface.NORMAL)
        view.setTextColor(SkInk.note)
    }
}

/**
 * The icon of a label: drawn before the text as a compound drawable, 1.25 × the label's text
 * size and never under 18 dp, its gap half its size, centred on the label's FIRST line — a label
 * that wraps keeps its icon beside the line it starts with.
 */
object SkLabelIcon {
    private const val PER_TEXT = 1.25f
    private const val FLOOR_DP = 18f

    /** The icon's edge in px for [label] as it is set up now; a chip has no floor */
    fun size(
        label: TextView,
        floor: Boolean = true,
    ): Int {
        val wanted = (label.textSize * PER_TEXT).toInt()
        return if (floor) maxOf(Pills.dp(label.context, FLOOR_DP), wanted) else wanted
    }

    fun gap(size: Int): Int = size / 2

    /** The width icon and gap take before the text: where a line beneath the label starts */
    fun gutter(
        label: TextView,
        floor: Boolean = true,
    ): Int = size(label, floor).let { it + gap(it) }

    fun drawable(
        label: TextView,
        icon: SkIcons.Icon,
        color: Int,
        floor: Boolean = true,
    ): Drawable {
        val size = size(label, floor)
        val density = label.resources.displayMetrics.density
        return FirstLine(label, SkIcons.drawable(label.context, icon, color, size / density), size)
    }

    /** Puts [icon] in [color] before [label], and [end] (a ›) after it */
    fun set(
        label: TextView,
        icon: SkIcons.Icon,
        color: Int,
        end: Drawable? = null,
        floor: Boolean = true,
    ) {
        label.setCompoundDrawablesRelative(drawable(label, icon, color, floor), null, end, null)
        label.compoundDrawablePadding = gap(size(label, floor))
    }

    /** The › of a pill that opens something, in the pill's own colour */
    fun arrow(
        label: TextView,
        color: Int,
    ): Drawable {
        val size = (label.textSize * 0.9f).toInt()
        val density = label.resources.displayMetrics.density
        return SkIcons.drawable(label.context, SkIcons.Icon.CHEVRON, color, size / density).apply { setBounds(0, 0, size, size) }
    }

    private class FirstLine(
        private val label: TextView,
        private val inner: Drawable,
        private val size: Int,
    ) : Drawable() {
        init {
            inner.setBounds(0, 0, size, size)
            setBounds(0, 0, size, size)
        }

        override fun draw(canvas: Canvas) {
            // A compound drawable is centred on the whole text; move it to the first line's centre.
            val lines = label.layout
            val shift =
                if (lines != null && lines.lineCount > 1) {
                    (lines.getLineTop(0) + lines.getLineBottom(0)) / 2f - lines.height / 2f
                } else {
                    0f
                }
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top + shift)
            inner.draw(canvas)
            canvas.restore()
        }

        override fun getIntrinsicWidth() = size

        override fun getIntrinsicHeight() = size

        override fun setAlpha(alpha: Int) {
            inner.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            inner.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}

/** The thin dim-gold bar down the left edge of an explained row */
class SkLeftRule(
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

/**
 * A top-level section of the UI page. Its heading — the section's icon in the section's colour,
 * the bold title underlined as wide as its words, › while folded and ⌄ while open — folds and
 * unfolds its rows on a tap. The 1 px line above it stays, folded or open.
 */
class SkSectionCategory(
    context: Context,
    val sectionKey: String,
    val sectionIcon: SkIcons.Icon,
    val sectionTone: SkTone,
) : PreferenceCategory(context) {
    /** Set by the page: a tap on the heading */
    var onToggle: ((SkSectionCategory) -> Unit)? = null

    init {
        layoutResource = R.layout.sk_page_section
        key = PREFIX + sectionKey
        isPersistent = false
        isIconSpaceReserved = false
        // A PreferenceCategory reports itself as not enabled, and the library would disable the
        // heading's views for that — a disabled view takes no tap, so no section could be opened.
        shouldDisableView = false
    }

    fun refresh() = notifyChanged()

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val open = SkPageState.isOpen(context, sectionKey)
        val heading = SkInk.heading
        val bold = ShiroikumaUiPrefs.getBool(context, ShiroikumaUiPrefs.KEY_HEADING_BOLD)
        holder.findViewById(R.id.sk_page_section_divider)?.setBackgroundColor(SkInk.divider)
        (holder.findViewById(R.id.sk_page_section_row) as? ViewGroup)?.let {
            it.setPaddingRelative(SkPageType.indent(context, 0), it.paddingTop, it.paddingEnd, it.paddingBottom)
        }
        val title = holder.findViewById(android.R.id.title) as? TextView
        title?.apply {
            setTextColor(heading)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, SkPageType.headingSp(context))
            setTypeface(SkPageType.typeface(context), if (bold) Typeface.BOLD else Typeface.NORMAL)
            letterSpacing = SkPageType.spacing(context)
            // the same drawable and the same colour as the section's chip
            SkLabelIcon.set(this, sectionIcon, sectionTone.color)
        }
        holder.findViewById(R.id.sk_page_section_underline)?.let { line ->
            val thickness = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_HEADING_UNDERLINE)
            line.visibility = if (thickness > 0) View.VISIBLE else View.GONE
            line.setBackgroundColor(heading)
            (line.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.height = Pills.dp(context, thickness.toFloat())
                // the rule is as wide as the words: it starts where the text does, after the icon
                lp.marginStart = if (title != null) SkLabelIcon.gutter(title) else 0
                line.layoutParams = lp
            }
        }
        (holder.findViewById(R.id.sk_page_section_chevron) as? ImageView)?.apply {
            setImageDrawable(SkIcons.drawable(context, SkIcons.Icon.CHEVRON, heading, 20f))
            rotation = if (open) 90f else 0f
        }
        holder.itemView.isClickable = true
        holder.itemView.isFocusable = true
        holder.itemView.setOnClickListener { onToggle?.invoke(this) }
    }

    companion object {
        const val PREFIX = "sk_sec_"
    }
}

/** The chip index under the settings link: one chip per section, in the sections' order */
class SkIndexPreference(
    context: Context,
    private val items: () -> List<SectionIndex.Item>,
    private val listener: SectionIndex.Listener,
) : Preference(context) {
    init {
        layoutResource = R.layout.sk_page_index
        isPersistent = false
        isSelectable = false
        isIconSpaceReserved = false
        key = "sk_ui_index"
    }

    fun refresh() = notifyChanged()

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val frame = holder.itemView as? ViewGroup ?: return
        frame.setPaddingRelative(SkPageType.indent(context, 0), frame.paddingTop, frame.paddingEnd, frame.paddingBottom)
        frame.removeAllViews()
        frame.addView(SectionIndex.build(context, items(), listener))
    }
}

/** The swatch at the right of a colour row */
object SkSwatch {
    fun drawable(
        context: Context,
        color: Int,
    ): Drawable =
        GradientDrawable().apply {
            cornerRadius = Pills.dp(context, 6f).toFloat()
            setColor(color)
            setStroke(Pills.dp(context, 1.25f), SkInk.frame)
        }
}
