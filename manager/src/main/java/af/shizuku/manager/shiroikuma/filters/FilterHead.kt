package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.ShiroikumaDialogs
import af.shizuku.manager.shiroikuma.ShiroikumaUiFragment
import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import af.shizuku.manager.shiroikuma.ShiroikumaViewTheme
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SectionIndex
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import af.shizuku.manager.shiroikuma.chrome.SkPageType
import af.shizuku.manager.shiroikuma.chrome.SkPopupMenu
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.DragEvent
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The house look of every list that is narrowed (the black-yellow skill, “Filters”), as one view a
 * screen puts above its list. From the top:
 *
 *  1. the **search field**, always visible, with the count “187 / 412” and the ⋮ inside it; its ✕
 *     empties the text and nothing else;
 *  2. the **share bar** ([ShareBarView]), where the items fall into exclusive states;
 *  3. the **filter row**: 族 at the left where the screen lists apps, then only what is on, as
 *     tokens (the pinned filters while nothing is on), “✕ All” while two or more are on, and the
 *     fold button with the number of things that are on;
 *  4. the **fold-under**, in place under the row: one line per group, in two sizes. It stays open
 *     until it is folded, scrolls away with the list and comes back when the list is scrolled up.
 *
 * Chips are dragged — within their group to reorder, up into the row to pin, back down to unpin —
 * and group lines by their heading. Held and let go, each says what it does. Filtering is live.
 *
 * The screen owns the state: it answers [Listener] and hands over a fresh [FilterModel] by [show].
 */
@SuppressLint("ViewConstructor")
class FilterHead(
    context: Context,
    /** What this screen's order, pins and fold state are stored under */
    private val screen: String,
    private val listener: Listener,
) : LinearLayout(context) {
    interface Listener {
        /** The search text, a moment after the last key */
        fun onQuery(text: String) {}

        /** The chosen states; empty is “All” */
        fun onStates(chosen: Set<String>) {}

        fun onSister(on: Boolean) {}

        /**
         * [chip] of [group] is to be switched [on] or off. In a group in which exactly one is on it
         * is the one tapped, and may be the one that is on already (a sort order: turn it round).
         */
        fun onChip(
            group: String,
            chip: String,
            on: Boolean,
        ) {}

        /** A group in which exactly one is on goes back to its default */
        fun onReset(group: String) {}

        /** Every filter off, every group back to its default. The search text is not a filter */
        fun onClearAll() {}
    }

    private var model = FilterModel()
    private var open = FilterLookPrefs.isOpen(context, screen)
    private var wide = FilterLookPrefs.isWide(context, screen)

    /** The open fold-under is out of sight because the list was scrolled down */
    private var away = false
    private var scrollToChosen = open
    private val scrollers = HashMap<String, HorizontalScrollView>()
    private val chipBoxes = HashMap<String, ViewGroup>()

    private val searchRow = row()
    private val magnifier = ImageView(context)
    val field = EditText(context)
    private val clearText = round(Icon.CLOSE, 28)
    private val count = TextView(context)
    private val more = round(Icon.MORE, 34)
    private val bar = ShareBarView(context) { listener.onStates(model.afterBarTap(it)) }
    private val row = row()
    private val sister = TextView(context)
    private val tokenScroll = HorizontalScrollView(context)
    private val tokens = row()
    private val clearAll = TextView(context)
    private val fold = FrameLayout(context)
    private val chevron = ImageView(context)
    private val badge = TextView(context)
    private val panel = LinearLayout(context)
    private val lines = LinearLayout(context)
    private val rule = View(context)
    private val foot = row()
    private val sizePill = TextView(context)
    private val help = TextView(context)
    private val clearPill = TextView(context)

    private val tellQuery = Runnable { listener.onQuery(field.text.toString()) }

    init {
        SkRoles.attach(context)
        // this view dresses itself from the roles; the generic appliers would flatten it
        ShiroikumaViewTheme.markSkipped(this)
        ShiroikumaDialogs.keep(this)
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) setLayerType(LAYER_TYPE_SOFTWARE, null)
        setPadding(dp(10f), dp(4f), dp(10f), dp(2f))
        buildSearch()
        addView(bar, LayoutParams(MATCH, WRAP).apply { topMargin = dp(2f) })
        buildRow()
        buildPanel()
        setOnDragListener { _, e -> onDrag(e) }
        render()
    }

    // ------------------------------------------------------------------- set-up by the screen

    /** Told when the fold-under is unfolded or folded */
    var onFolded: ((Boolean) -> Unit)? = null

    /** For a screen that has a search field of its own (the file dialog) */
    fun withoutSearch() {
        searchRow.visibility = View.GONE
    }

    fun setHint(hint: CharSequence) {
        field.hint = hint
    }

    /** The text of the field, set by the screen (a restored search) */
    fun setQuery(text: String) {
        if (field.text.toString() == text) return
        field.setText(text)
        field.setSelection(text.length)
        removeCallbacks(tellQuery)
    }

    /** The screen's other actions, behind the ⋮ in the field. [fill] builds the menu at every opening */
    fun setMenu(
        fill: (Menu) -> Unit,
        onItem: (Int) -> Boolean,
    ) {
        more.visibility = View.VISIBLE
        more.setOnClickListener { v ->
            hideKeyboard()
            SkPopupMenu(context, v, Gravity.END).apply {
                fill(menu)
                setOnMenuItemClickListener { onItem(it.itemId) }
                if (menu.size() > 0) show()
            }
        }
    }

    fun show(model: FilterModel) {
        this.model = model
        // rebuilding the chips would tear the carried one out of the hand; the drop renders again
        if (drag == null) render()
    }

    /** The list under the head was scrolled by [dy] px (down is positive); [atTop] is where it now stands */
    fun onListScrolled(
        dy: Int,
        atTop: Boolean,
    ) {
        if (dy > 0) {
            scrolled = maxOf(0, scrolled) + dy
            if (scrolled > dp(24f)) setAway(true)
        } else if (dy < 0) {
            scrolled = minOf(0, scrolled) + dy
            if (scrolled < -dp(12f) || atTop) setAway(false)
        }
    }

    private var scrolled = 0

    fun followScrolling(list: RecyclerView) {
        list.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(
                    rv: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) = onListScrolled(dy, !rv.canScrollVertically(-1))
            },
        )
    }

    private fun setAway(value: Boolean) {
        if (away == value) return
        away = value
        showPanel()
    }

    private fun showPanel() {
        val visible = open && !away && hasPanel()
        panel.visibility = if (visible) View.VISIBLE else View.GONE
    }

    /** A screen that only searches has neither row nor fold-under */
    private fun hasFilters() = model.states.isNotEmpty() || model.groups.isNotEmpty() || model.sisterShown

    /** 族 alone has its button in the row: a panel under it would be empty */
    private fun hasPanel() = model.states.isNotEmpty() || model.groups.isNotEmpty()

    private fun setOpen(value: Boolean) {
        open = value
        away = false
        scrolled = 0
        FilterLookPrefs.setOpen(context, screen, value)
        if (value) scrollToChosen = true
        render()
        onFolded?.invoke(value)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        // a colour, a measure or an order changed on the UI page shows when the screen comes back
        if (visibility == View.VISIBLE && drag == null) render()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tellQuery)
        super.onDetachedFromWindow()
    }

    private fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
        field.clearFocus()
    }

    // ------------------------------------------------------------------- building

    private fun dp(v: Float) = Pills.dp(context, v)

    private fun px(key: String) = FilterStyle.px(context, key)

    private fun row() =
        LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
        }

    private fun round(
        icon: Icon,
        size: Int,
    ) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        tag = icon
        layoutParams = LayoutParams(dp(size.toFloat()), dp(size.toFloat()))
        val ripple = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
            setBackgroundResource(ripple.resourceId)
        }
    }

    private fun buildSearch() {
        searchRow.setPadding(dp(12f), 0, dp(6f), 0)
        // a tap beside the text belongs to the field too
        searchRow.setOnClickListener {
            field.requestFocus()
            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(field, 0)
        }
        magnifier.scaleType = ImageView.ScaleType.CENTER
        searchRow.addView(magnifier, LayoutParams(dp(22f), dp(22f)))
        field.apply {
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(dp(8f), 0, dp(4f), 0)
            minHeight = 0
            minimumHeight = 0
            // a chip carried over the field is not text dropped into it
            setOnDragListener { _, _ -> true }
            setOnEditorActionListener { _, _, _ ->
                hideKeyboard()
                true
            }
            addTextChangedListener(
                object : TextWatcher {
                    override fun beforeTextChanged(
                        s: CharSequence?,
                        start: Int,
                        count: Int,
                        after: Int,
                    ) = Unit

                    override fun onTextChanged(
                        s: CharSequence?,
                        start: Int,
                        before: Int,
                        count: Int,
                    ) = Unit

                    override fun afterTextChanged(s: Editable?) {
                        clearText.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                        this@FilterHead.removeCallbacks(tellQuery)
                        this@FilterHead.postDelayed(tellQuery, QUERY_DELAY_MS)
                    }
                },
            )
        }
        searchRow.addView(field, LayoutParams(0, MATCH, 1f))
        clearText.visibility = View.GONE
        clearText.contentDescription = context.getString(R.string.sk_filter_clear_text)
        clearText.setOnClickListener { field.setText("") }
        searchRow.addView(clearText)
        count.isSingleLine = true
        count.setPadding(dp(4f), 0, dp(6f), 0)
        searchRow.addView(count, LayoutParams(WRAP, WRAP))
        more.visibility = View.GONE
        more.contentDescription = context.getString(R.string.sk_filter_more)
        searchRow.addView(more)
        addView(searchRow, LayoutParams(MATCH, WRAP))
    }

    /**
     * A sideways list ends at its own edges, softly. The rows do not clip their children (the glow
     * and the badge reach out of them), so the scrolled chips have to be cut off here:
     * at the left and the right only, above and below there stays room for the glow.
     */
    private fun keepInside(scroller: HorizontalScrollView) {
        scroller.isHorizontalScrollBarEnabled = false
        scroller.isHorizontalFadingEdgeEnabled = true
        scroller.setFadingEdgeLength(dp(18f))
        scroller.clipChildren = false
        scroller.addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
            v.clipBounds = Rect(0, -dp(12f), right - left, bottom - top + dp(12f))
        }
    }

    private fun buildRow() {
        sister.apply {
            text = SISTER
            gravity = Gravity.CENTER
            includeFontPadding = false
            contentDescription = context.getString(R.string.sk_filter_sister)
            setOnClickListener { listener.onSister(!model.sisterOn) }
            setOnLongClickListener {
                explain(context.getString(R.string.sk_filter_sister), context.getString(R.string.sk_filter_sister_help), drags = false)
                true
            }
        }
        row.addView(sister)
        keepInside(tokenScroll)
        tokenScroll.addView(tokens, ViewGroup.LayoutParams(WRAP, WRAP))
        row.addView(tokenScroll, LayoutParams(0, WRAP, 1f))
        clearAll.setOnClickListener { listener.onClearAll() }
        row.addView(clearAll, LayoutParams(WRAP, WRAP).apply { marginStart = dp(4f) })
        chevron.scaleType = ImageView.ScaleType.CENTER
        fold.addView(chevron)
        badge.gravity = Gravity.CENTER
        badge.includeFontPadding = false
        badge.maxLines = 1
        fold.addView(badge)
        fold.setOnClickListener { setOpen(!open) }
        fold.setOnLongClickListener {
            explain(context.getString(R.string.sk_filter_fold), context.getString(R.string.sk_filter_fold_help), drags = false)
            true
        }
        row.addView(fold)
        addView(row, LayoutParams(MATCH, WRAP))
    }

    private fun buildPanel() {
        panel.orientation = VERTICAL
        lines.orientation = VERTICAL
        panel.addView(lines, LayoutParams(MATCH, WRAP))
        panel.addView(rule, LayoutParams(MATCH, maxOf(1, dp(0.75f))).apply { topMargin = dp(3f) })
        sizePill.setOnClickListener {
            wide = !wide
            FilterLookPrefs.setWide(context, screen, wide)
            scrollToChosen = !wide
            render()
        }
        foot.addView(sizePill, LayoutParams(WRAP, WRAP))
        help.setText(R.string.sk_filter_help_line)
        help.maxLines = 2
        help.ellipsize = TextUtils.TruncateAt.END
        help.setPadding(dp(8f), 0, dp(8f), 0)
        foot.addView(help, LayoutParams(0, WRAP, 1f))
        clearPill.setOnClickListener { listener.onClearAll() }
        foot.addView(clearPill, LayoutParams(WRAP, WRAP))
        panel.addView(foot, LayoutParams(MATCH, WRAP).apply { topMargin = dp(5f) })
        addView(
            panel,
            LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(2f)
                bottomMargin = dp(4f)
            },
        )
    }

    // ------------------------------------------------------------------- drawing

    private fun iconDp(textPx: Float) = textPx * 1.25f / resources.displayMetrics.density

    private fun type(
        view: TextView,
        px: Float,
        bold: Boolean = false,
    ) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
        view.setTypeface(SkPageType.typeface(context), if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun setIcon(
        view: TextView,
        icon: Icon?,
        ink: Int,
    ) {
        if (icon == null) return
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(
            SkIcons.drawable(context, icon, ink, iconDp(view.textSize)),
            null,
            null,
            null,
        )
        view.compoundDrawablePadding = dp(5f)
    }

    /** A chip's frame: thin when off; thick, in its colour and glowing when on */
    private fun frame(
        ink: Int,
        on: Boolean,
    ): GlowFrame {
        val glow = px(ShiroikumaUiPrefs.KEY_FILTER_GLOW)
        val thick = px(ShiroikumaUiPrefs.KEY_FILTER_FRAME_ON)
        val width = if (on) thick else px(ShiroikumaUiPrefs.KEY_FILTER_FRAME_OFF)
        return GlowFrame(
            ink,
            width,
            -1f,
            pad = glow + maxOf(0f, thick - width) / 2f,
            glow = if (on) glow else 0f,
            glowInk = FilterStyle.glow(context, ink),
        )
    }

    private fun render() {
        val textPx = px(ShiroikumaUiPrefs.KEY_FILTER_CHIP_TEXT)
        renderSearch(textPx)
        val filters = hasFilters()
        bar.visibility = if (model.states.isEmpty()) View.GONE else View.VISIBLE
        bar.set(model.states, model.chosen)
        row.visibility = if (filters) View.VISIBLE else View.GONE
        if (filters) renderRow(textPx)
        showPanel()
        if (open && filters) renderPanel(textPx)
    }

    private fun renderSearch(textPx: Float) {
        val ink = SkRoles[SkRole.FILTER_FIELD_TEXT]
        searchRow.layoutParams = searchRow.layoutParams.apply { height = px(ShiroikumaUiPrefs.KEY_FILTER_FIELD_HEIGHT).roundToInt() }
        searchRow.background = GlowFrame(SkRoles[SkRole.FILTER_FIELD_FRAME], px(ShiroikumaUiPrefs.KEY_FILTER_FIELD_FRAME), -1f)
        magnifier.setImageDrawable(SkIcons.drawable(context, Icon.SEARCH, ink, 20f))
        clearText.setImageDrawable(SkIcons.drawable(context, Icon.CLOSE, ink, 16f))
        more.setImageDrawable(SkIcons.drawable(context, Icon.MORE, ink, 20f))
        field.setTextColor(ink)
        field.setHintTextColor(SkRoles[SkRole.FILTER_FIELD_HINT])
        type(field, textPx * 1.15f)
        type(count, textPx * 1.05f)
        if (model.found < 0) {
            count.visibility = View.GONE
            return
        }
        count.visibility = View.VISIBLE
        count.text =
            SpannableStringBuilder().apply {
                part(model.found.toString(), SkRoles[SkRole.FILTER_COUNT_FOUND], bold = true)
                if (model.total >= 0) part(" / ${model.total}", SkRoles[SkRole.FILTER_COUNT_TOTAL], bold = false)
            }
    }

    private fun SpannableStringBuilder.part(
        text: String,
        ink: Int,
        bold: Boolean,
    ) {
        val from = length
        append(text)
        setSpan(ForegroundColorSpan(ink), from, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (bold) setSpan(StyleSpan(Typeface.BOLD), from, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun renderRow(textPx: Float) {
        val base = SkRoles[SkRole.FILTER_BASE]
        val glow = px(ShiroikumaUiPrefs.KEY_FILTER_GLOW)
        val round = (px(ShiroikumaUiPrefs.KEY_FILTER_ROUND) + 2 * glow).roundToInt()
        val on = model.onCount()

        sister.visibility = if (model.sisterShown) View.VISIBLE else View.GONE
        sister.layoutParams = LayoutParams(round, round)
        sister.setTextColor(base)
        type(sister, textPx * 1.15f, model.sisterOn)
        sister.background = frame(base, model.sisterOn)
        sister.isSelected = model.sisterOn

        renderTokens()

        clearAll.visibility = if (on >= 2) View.VISIBLE else View.GONE
        smallPill(clearAll, context.getString(R.string.sk_filter_all), Icon.CLOSE)
        clearAll.contentDescription = context.getString(R.string.sk_filter_clear_all)

        fold.layoutParams = LayoutParams(round, round)
        fold.visibility = if (hasPanel()) View.VISIBLE else View.GONE
        fold.contentDescription = context.getString(if (open) R.string.sk_filter_fold_close else R.string.sk_filter_fold_open)
        chevron.layoutParams = FrameLayout.LayoutParams(round, round)
        chevron.setImageDrawable(chevronIcon(open, 20f))
        chevron.background = frame(base, open)

        val size = px(ShiroikumaUiPrefs.KEY_FILTER_BADGE)
        badge.visibility = if (on > 0) View.VISIBLE else View.GONE
        badge.text = on.toString()
        badge.minWidth = size.roundToInt()
        badge.layoutParams = FrameLayout.LayoutParams(WRAP, size.roundToInt(), Gravity.TOP or Gravity.END)
        badge.setPadding(dp(3f), 0, dp(3f), 0)
        type(badge, size * 0.66f, bold = true)
        badge.setTextColor(SkRoles[SkRole.FILTER_BADGE_TEXT])
        badge.background =
            GradientDrawable().apply {
                cornerRadius = size / 2f
                setColor(SkRoles[SkRole.FILTER_BADGE_GROUND])
            }
    }

    /** The house chevron turned to point down, or up */
    private fun chevronIcon(
        up: Boolean,
        size: Float,
    ): Drawable =
        object : DrawableWrapper(SkIcons.drawable(context, Icon.CHEVRON, SkRoles[SkRole.FILTER_BASE], size)) {
            override fun draw(canvas: Canvas) {
                canvas.save()
                canvas.rotate(if (up) -90f else 90f, bounds.exactCenterX(), bounds.exactCenterY())
                super.draw(canvas)
                canvas.restore()
            }
        }

    private fun smallPill(
        view: TextView,
        label: CharSequence,
        icon: Icon?,
    ) {
        view.text = label
        type(view, px(ShiroikumaUiPrefs.KEY_FILTER_CHIP_TEXT) * 0.95f)
        view.isSingleLine = true
        view.setTextColor(SkRoles[SkRole.FILTER_BASE])
        view.gravity = Gravity.CENTER_VERTICAL
        view.setPadding(dp(10f), dp(5f), dp(12f), dp(5f))
        view.background = GlowFrame(SkRoles[SkRole.FILTER_BASE], px(ShiroikumaUiPrefs.KEY_FILTER_FRAME_OFF), -1f)
        setIcon(view, icon, SkRoles[SkRole.FILTER_BASE])
        view.compoundDrawablePadding = dp(3f)
    }

    /**
     * A chip: icon, label, and its count where it has one. The padding leaves the glow its room, so
     * lighting a chip never moves its neighbours.
     */
    private fun chip(
        label: CharSequence,
        icon: Icon?,
        ink: Int,
        number: Int,
        on: Boolean,
    ): TextView =
        TextView(context).apply {
            text =
                SpannableStringBuilder(label).apply {
                    if (number >= 0) {
                        part("  │ ", ink, bold = false)
                        part(number.toString(), ink, bold = true)
                    }
                }
            isSingleLine = true
            setTextColor(ink)
            type(this, px(ShiroikumaUiPrefs.KEY_FILTER_CHIP_TEXT), on)
            gravity = Gravity.CENTER_VERTICAL
            setIcon(this, icon, ink)
            val glow = px(ShiroikumaUiPrefs.KEY_FILTER_GLOW)
            val pad = (glow + px(ShiroikumaUiPrefs.KEY_FILTER_FRAME_ON)).roundToInt()
            setPadding(pad + dp(7f), 0, pad + dp(9f), 0)
            background = frame(ink, on)
            height = (px(ShiroikumaUiPrefs.KEY_FILTER_CHIP_HEIGHT) + 2 * glow).roundToInt()
            isSelected = on
        }

    /** One thing that is on, in the row: icon, bold label, and the ✕ that switches it off */
    private fun token(
        label: CharSequence,
        icon: Icon?,
        ink: Int,
        onRemove: () -> Unit,
        onHeld: () -> Unit,
        onTap: () -> Unit,
    ): View =
        row().apply {
            val glow = px(ShiroikumaUiPrefs.KEY_FILTER_GLOW)
            val pad = (glow + px(ShiroikumaUiPrefs.KEY_FILTER_FRAME_ON)).roundToInt()
            val high = (px(ShiroikumaUiPrefs.KEY_FILTER_CHIP_HEIGHT) + 2 * glow).roundToInt()
            setPadding(pad + dp(7f), 0, pad, 0)
            background = frame(ink, true)
            addView(
                TextView(context).apply {
                    text = label
                    isSingleLine = true
                    setTextColor(ink)
                    type(this, px(ShiroikumaUiPrefs.KEY_FILTER_CHIP_TEXT), bold = true)
                    setIcon(this, icon, ink)
                },
            )
            addView(
                ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER
                    setImageDrawable(SkIcons.drawable(context, Icon.CLOSE, ink, 14f))
                    contentDescription = context.getString(R.string.sk_filter_off, label)
                    setOnClickListener { onRemove() }
                },
                LayoutParams(dp(28f), high),
            )
            isClickable = true
            setOnClickListener { onTap() }
            setOnLongClickListener {
                onHeld()
                true
            }
            layoutParams = LayoutParams(WRAP, high)
        }

    private fun pins(): List<String> = FilterLookPrefs.pins(context, screen) ?: model.defaultPins

    private fun renderTokens() {
        tokens.removeAllViews()
        for (state in orderedStates()) {
            if (state.id !in model.chosen) continue
            tokens.addView(
                token(
                    state.label,
                    state.icon,
                    state.color,
                    onRemove = { listener.onStates(model.chosen - state.id) },
                    onHeld = { explainState(state) },
                    onTap = { setOpen(true) },
                ),
            )
        }
        for (group in orderedGroups()) {
            for (chip in orderedChips(group)) {
                if (chip !in group.lit()) continue
                tokens.addView(
                    token(
                        chip.tokenLabel,
                        chip.icon ?: group.icon,
                        chip.color,
                        onRemove = {
                            if (group.kind == FilterModel.Group.Kind.SWITCHES) {
                                listener.onChip(group.id, chip.id, false)
                            } else {
                                listener.onReset(group.id)
                            }
                        },
                        onHeld = { explainChip(group, chip) },
                        onTap = { if (chip.opposite != null) tapChip(group, chip) else setOpen(true) },
                    ),
                )
            }
        }
        if (tokens.childCount > 0) return
        // nothing is on: the pinned filters as thin chips; a tap switches one on
        for (pin in pins()) {
            val (gid, cid) = FilterModel.unpin(pin) ?: continue
            val view =
                if (gid == FilterModel.GROUP_STATE) {
                    val state = model.state(cid) ?: continue
                    chip(state.label, state.icon, state.color, -1, false).apply {
                        setOnClickListener { listener.onStates(setOf(state.id)) }
                    }
                } else {
                    val group = model.group(gid) ?: continue
                    val chip = group.chip(cid) ?: continue
                    chip(chip.tokenLabel, chip.icon ?: group.icon, chip.color, -1, chip.on).apply {
                        setOnClickListener { tapChip(group, chip) }
                    }
                }
            view.setTag(R.id.tag_sk_filter_id, pin)
            view.setOnLongClickListener { startDrag(it, Drag(Drag.PIN, gid, cid, it)) }
            tokens.addView(view)
        }
    }

    private fun tapChip(
        group: FilterModel.Group,
        chip: FilterModel.Chip,
    ) {
        when {
            group.kind != FilterModel.Group.Kind.SWITCHES -> listener.onChip(group.id, chip.id, true)
            // an opposite pair flips on a tap; only the ✕ and “All” switch it off
            chip.on && chip.opposite != null -> listener.onChip(group.id, chip.opposite, true)
            else -> listener.onChip(group.id, chip.id, !chip.on)
        }
    }

    private fun orderedStates(): List<FilterModel.State> =
        FilterModel
            .ordered(model.states.map { it.id }, FilterLookPrefs.chipOrder(context, screen, FilterModel.GROUP_STATE))
            .mapNotNull { model.state(it) }

    /** The groups as they were dragged; “Sort by” is always the last */
    private fun orderedGroups(): List<FilterModel.Group> {
        val (sorts, others) = model.groups.partition { it.kind == FilterModel.Group.Kind.SORT }
        return FilterModel.ordered(others.map { it.id }, FilterLookPrefs.groupOrder(context, screen)).mapNotNull { model.group(it) } + sorts
    }

    private fun orderedChips(group: FilterModel.Group): List<FilterModel.Chip> =
        FilterModel
            .ordered(group.chips.map { it.id }, FilterLookPrefs.chipOrder(context, screen, group.id))
            .mapNotNull { group.chip(it) }

    private fun renderPanel(textPx: Float) {
        paintPanel(dropMark = false)
        panel.setPadding(dp(8f), dp(5f), dp(8f), dp(8f))
        rule.setBackgroundColor(SkRoles[SkRole.LIST_DIVIDER])
        smallPill(sizePill, context.getString(if (wide) R.string.sk_filter_less else R.string.sk_filter_all), null)
        sizePill.setCompoundDrawablesRelativeWithIntrinsicBounds(chevronIcon(wide, iconDp(textPx)), null, null, null)
        sizePill.contentDescription = context.getString(if (wide) R.string.sk_filter_less_help else R.string.sk_filter_all_help_size)
        help.setTextColor(SkRoles[SkRole.FILTER_HELP])
        type(help, textPx * 0.85f)
        smallPill(clearPill, context.getString(R.string.sk_filter_clear), Icon.CLOSE)

        val scrolls = scrollers.mapValues { it.value.scrollX }
        lines.removeAllViews()
        scrollers.clear()
        chipBoxes.clear()
        val base = SkRoles[SkRole.FILTER_BASE]
        if (model.states.isNotEmpty()) {
            val chips = ArrayList<View>()
            chips +=
                chip(context.getString(R.string.sk_filter_all), Icon.GRID, base, model.statesTotal(), model.chosen.isEmpty()).apply {
                    setOnClickListener { listener.onStates(emptySet()) }
                    setOnLongClickListener {
                        explain(context.getString(R.string.sk_filter_all), context.getString(R.string.sk_filter_all_states_help), drags = false)
                        true
                    }
                }
            for (state in orderedStates()) {
                chips +=
                    chip(state.label, state.icon, state.color, state.count, state.id in model.chosen).apply {
                        setOnClickListener { listener.onStates(model.afterChipTap(state.id)) }
                        setTag(R.id.tag_sk_filter_id, state.id)
                        setOnLongClickListener { startDrag(it, Drag(Drag.CHIP, FilterModel.GROUP_STATE, state.id, it)) }
                    }
            }
            addLine(
                FilterModel.GROUP_STATE,
                model.statesLabel ?: context.getString(R.string.sk_filter_state),
                Icon.GRID,
                base,
                chips,
                movable = false,
                scrolls,
            )
        }
        for (group in orderedGroups()) {
            val chips =
                orderedChips(group).map { chip ->
                    chip(chip.label, chip.icon, chip.color, chip.count, chip.on).apply {
                        setOnClickListener { tapChip(group, chip) }
                        setTag(R.id.tag_sk_filter_id, chip.id)
                        setOnLongClickListener { startDrag(it, Drag(Drag.CHIP, group.id, chip.id, it)) }
                    }
                }
            addLine(group.id, group.label, group.icon, group.color, chips, group.kind != FilterModel.Group.Kind.SORT, scrolls)
        }
        if (scrollToChosen) {
            scrollToChosen = false
            post { scrollLinesToChosen() }
        }
    }

    private fun scrollLinesToChosen() {
        for ((id, box) in chipBoxes) {
            val scroller = scrollers[id] ?: continue
            val chosen = (0 until box.childCount).map { box.getChildAt(it) }.firstOrNull { it.isSelected } ?: continue
            scroller.smoothScrollTo(maxOf(0, chosen.left - dp(24f)), 0)
        }
    }

    private fun addLine(
        id: String,
        label: String,
        icon: Icon,
        ink: Int,
        chips: List<View>,
        movable: Boolean,
        scrolls: Map<String, Int>,
    ) {
        val heading =
            TextView(context).apply {
                text = label
                setTextColor(ink)
                type(this, px(ShiroikumaUiPrefs.KEY_FILTER_CHIP_TEXT), bold = true)
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 2
                setIcon(this, icon, ink)
                minHeight = dp(34f)
                setPadding(0, 0, dp(6f), 0)
            }
        val line = row().apply { setTag(R.id.tag_sk_filter_id, id) }
        heading.setOnLongClickListener {
            if (movable) {
                startDrag(it, Drag(Drag.LINE, id, "", line))
            } else {
                explain(label, context.getString(R.string.sk_filter_group_fixed_help, label), drags = false)
                true
            }
        }
        val box: ViewGroup
        if (wide) {
            line.orientation = VERTICAL
            line.gravity = Gravity.START
            line.addView(heading, LayoutParams(WRAP, WRAP))
            box = SectionIndex.Flow(context, 0)
            chips.forEach { box.addView(it, ViewGroup.LayoutParams(WRAP, WRAP)) }
            line.addView(box, LayoutParams(MATCH, WRAP))
        } else {
            line.addView(heading, LayoutParams(dp(HEADING_DP), WRAP))
            box = row()
            chips.forEach { box.addView(it, LayoutParams(WRAP, WRAP)) }
            val scroller =
                HorizontalScrollView(context).apply {
                    keepInside(this)
                    addView(box, ViewGroup.LayoutParams(WRAP, WRAP))
                }
            line.addView(scroller, LayoutParams(0, WRAP, 1f))
            scrollers[id] = scroller
            scrolls[id]?.takeIf { it > 0 }?.let { x -> scroller.post { scroller.scrollTo(x, 0) } }
        }
        chipBoxes[id] = box
        lines.addView(line, LayoutParams(MATCH, WRAP))
    }

    private fun paintPanel(dropMark: Boolean) {
        val ink = SkRoles[if (dropMark) SkRole.FILTER_DROP else SkRole.FILTER_PANEL_FRAME]
        val width = px(if (dropMark) ShiroikumaUiPrefs.KEY_FILTER_FRAME_ON else ShiroikumaUiPrefs.KEY_FILTER_PANEL_FRAME)
        panel.background =
            GlowFrame(
                ink,
                width,
                px(ShiroikumaUiPrefs.KEY_FILTER_PANEL_RADIUS),
                fillInk = SkRoles[SkRole.FILTER_PANEL_GROUND],
                dashed = dropMark,
            )
    }

    private fun paintRow(dropMark: Boolean) {
        row.background =
            if (dropMark) {
                GlowFrame(SkRoles[SkRole.FILTER_DROP], px(ShiroikumaUiPrefs.KEY_FILTER_FRAME_OFF), -1f, dashed = true)
            } else {
                null
            }
    }

    // ------------------------------------------------------------------- held: what it does

    private fun explainState(state: FilterModel.State) =
        explain(state.label, context.getString(R.string.sk_filter_state_help, state.label), drags = true)

    private fun explainChip(
        group: FilterModel.Group,
        chip: FilterModel.Chip,
    ) {
        val what =
            chip.help ?: when (group.kind) {
                FilterModel.Group.Kind.SWITCHES -> context.getString(R.string.sk_filter_chip_help, chip.label)
                FilterModel.Group.Kind.CHOICE -> context.getString(R.string.sk_filter_choice_help, group.label, chip.label)
                FilterModel.Group.Kind.SORT -> context.getString(R.string.sk_filter_sort_help, chip.label)
            }
        explain(chip.tokenLabel, what, drags = true)
    }

    private fun explain(
        title: CharSequence,
        what: CharSequence,
        drags: Boolean,
    ) {
        val message = if (drags) "$what\n\n${context.getString(R.string.sk_filter_drag_help)}" else what
        androidx.appcompat.app.AlertDialog
            .Builder(context, R.style.Theme_Shiroikuma_Dialog)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.sk_page_title) { _, _ -> context.startActivity(ShiroikumaUiFragment.intent(context)) }
            .show()
            .also { ShiroikumaDialogs.style(it) }
    }

    // ------------------------------------------------------------------- dragging

    private class Drag(
        val kind: Int,
        val group: String,
        val chip: String,
        val view: View,
    ) {
        var startX = Float.NaN
        var startY = Float.NaN
        var moved = false
        var overRow = false
        var overPanel = false

        companion object {
            const val CHIP = 0
            const val PIN = 1
            const val LINE = 2
        }
    }

    private var drag: Drag? = null

    private fun startDrag(
        handle: View,
        d: Drag,
    ): Boolean {
        handle.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        drag = d
        if (!handle.startDragAndDrop(ClipData.newPlainText("sk_filter", ""), DragShadowBuilder(handle), d, 0)) {
            drag = null
            letGo(d)
        }
        return true
    }

    private fun rectOf(view: View): Rect {
        val r = Rect()
        view.getDrawingRect(r)
        runCatching { offsetDescendantRectToMyCoords(view, r) }
        return r
    }

    private fun onDrag(e: DragEvent): Boolean {
        val d = drag
        if (d == null || e.localState !== d) return false
        when (e.action) {
            DragEvent.ACTION_DRAG_LOCATION -> {
                if (d.startX.isNaN()) {
                    d.startX = e.x
                    d.startY = e.y
                }
                val slop = ViewConfiguration.get(context).scaledTouchSlop * 2
                if (!d.moved && hypot(e.x - d.startX, e.y - d.startY) > slop) {
                    d.moved = true
                    d.view.alpha = 0.35f
                }
                if (d.moved) track(d, e.x, e.y)
            }
            DragEvent.ACTION_DROP -> if (d.moved) commit(d)
            DragEvent.ACTION_DRAG_ENDED -> {
                d.view.alpha = 1f
                drag = null
                paintRow(dropMark = false)
                if (!d.moved) letGo(d)
                // after the event has gone through the views this replaces
                post { render() }
            }
        }
        return true
    }

    /** Held and let go without being carried: say what it does */
    private fun letGo(d: Drag) {
        if (d.kind == Drag.LINE) {
            val group = model.group(d.group) ?: return
            explain(group.label, context.getString(R.string.sk_filter_group_help, group.label), drags = false)
            return
        }
        if (d.group == FilterModel.GROUP_STATE) {
            model.state(d.chip)?.let { explainState(it) }
            return
        }
        val group = model.group(d.group) ?: return
        group.chip(d.chip)?.let { explainChip(group, it) }
    }

    private fun track(
        d: Drag,
        x: Float,
        y: Float,
    ) {
        val rowRect = rectOf(row)
        val overRow = rowRect.contains(x.toInt(), y.toInt())
        when (d.kind) {
            Drag.CHIP -> {
                if (d.overRow != overRow) {
                    d.overRow = overRow
                    paintRow(dropMark = overRow)
                }
                val box = chipBoxes[d.group] ?: return
                val r = rectOf(box)
                if (!overRow && y >= r.top - dp(6f) && y <= r.bottom + dp(6f)) {
                    moveWithin(box, d.view, x, y, wrapped = wide)
                    autoScroll(scrollers[d.group], x)
                }
            }
            Drag.PIN -> {
                val out = !overRow && y > rowRect.bottom
                if (d.overPanel != out) {
                    d.overPanel = out
                    if (panel.visibility == View.VISIBLE) paintPanel(dropMark = out)
                }
                if (overRow) {
                    moveWithin(tokens, d.view, x, y, wrapped = false)
                    autoScroll(tokenScroll, x)
                }
            }
            Drag.LINE -> {
                for (i in 0 until lines.childCount) {
                    val line = lines.getChildAt(i)
                    if (line === d.view || isFixedLine(line)) continue
                    val r = rectOf(line)
                    if (y >= r.top && y <= r.bottom) {
                        lines.removeView(d.view)
                        lines.addView(d.view, i)
                        break
                    }
                }
            }
        }
    }

    private fun idOf(view: View): String? = view.getTag(R.id.tag_sk_filter_id) as? String

    private fun isFixedLine(line: View): Boolean {
        val id = idOf(line) ?: return true
        return id == FilterModel.GROUP_STATE || model.group(id)?.kind == FilterModel.Group.Kind.SORT
    }

    /** The carried chip goes to the place under the finger; the others make room */
    private fun moveWithin(
        box: ViewGroup,
        carried: View,
        x: Float,
        y: Float,
        wrapped: Boolean,
    ) {
        if (carried.parent !== box) return
        for (i in 0 until box.childCount) {
            val other = box.getChildAt(i)
            // “All” has no id and keeps its place
            if (other === carried || idOf(other) == null) continue
            val r = rectOf(other)
            val from = box.indexOfChild(carried)
            // past the middle of the neighbour, or chips of unequal width would swap back and forth
            val past = if (from < i) x > r.exactCenterX() else x < r.exactCenterX()
            val hit = if (wrapped) r.contains(x.toInt(), y.toInt()) else x >= r.left && x <= r.right
            if (hit && past) {
                val lp = carried.layoutParams
                box.removeView(carried)
                box.addView(carried, i, lp)
                return
            }
        }
    }

    private fun autoScroll(
        scroller: HorizontalScrollView?,
        x: Float,
    ) {
        val r = rectOf(scroller ?: return)
        val edge = dp(28f)
        if (x < r.left + edge) scroller.scrollBy(-dp(8f), 0) else if (x > r.right - edge) scroller.scrollBy(dp(8f), 0)
    }

    private fun idsIn(box: ViewGroup): List<String> = (0 until box.childCount).mapNotNull { idOf(box.getChildAt(it)) }

    private fun commit(d: Drag) {
        when (d.kind) {
            Drag.CHIP ->
                if (d.overRow) {
                    val pin = FilterModel.pin(d.group, d.chip)
                    if (pin !in pins()) FilterLookPrefs.setPins(context, screen, pins() + pin)
                } else {
                    chipBoxes[d.group]?.let { FilterLookPrefs.setChipOrder(context, screen, d.group, idsIn(it)) }
                }
            Drag.PIN -> {
                val pin = FilterModel.pin(d.group, d.chip)
                if (d.overPanel) {
                    FilterLookPrefs.setPins(context, screen, pins() - pin)
                } else {
                    val order = idsIn(tokens)
                    // a pin whose filter this screen does not have now keeps its place at the end
                    FilterLookPrefs.setPins(context, screen, order + pins().filter { it !in order })
                }
            }
            Drag.LINE -> {
                val order =
                    (0 until lines.childCount).map { lines.getChildAt(it) }.filterNot { isFixedLine(it) }.mapNotNull { idOf(it) }
                FilterLookPrefs.setGroupOrder(context, screen, order)
            }
        }
    }

    companion object {
        /** Not translated: the family's own sign */
        private const val SISTER = "族"
        private const val QUERY_DELAY_MS = 250L
        private const val HEADING_DP = 96f
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
