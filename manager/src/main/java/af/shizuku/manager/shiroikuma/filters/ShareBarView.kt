package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import af.shizuku.manager.shiroikuma.chrome.Pills
import af.shizuku.manager.shiroikuma.chrome.SkIcons
import af.shizuku.manager.shiroikuma.chrome.SkPageType
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView

/**
 * The share bar under the search field: one rounded segment per state, as wide as its share and in
 * its state's colour. A tap chooses the state, a second tap goes back to “All”; the chosen segment
 * is thicker and glows, the others dim. A held segment says in a small bubble what it is.
 */
@SuppressLint("ViewConstructor")
internal class ShareBarView(
    context: Context,
    private val onTap: (String) -> Unit,
) : View(context) {
    private var states: List<FilterModel.State> = emptyList()
    private var chosen: Set<String> = emptySet()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()
    private var bubble: PopupWindow? = null

    private val gestures =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true

                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    at(e.x)?.let {
                        playSoundEffect(android.view.SoundEffectConstants.CLICK)
                        onTap(it.id)
                    }
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    val state = at(e.x) ?: return
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    showBubble(state, e.x)
                }
            },
        )

    init {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) setLayerType(LAYER_TYPE_SOFTWARE, null)
        isClickable = true
    }

    fun set(
        states: List<FilterModel.State>,
        chosen: Set<String>,
    ) {
        this.states = states.filter { it.count > 0 }
        this.chosen = chosen
        contentDescription = states.joinToString(", ") { "${it.label} ${it.count}" }
        requestLayout()
        invalidate()
    }

    private fun px(key: String) = FilterStyle.px(context, key)

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        // tall enough for the chosen segment with its glow, and for a finger
        val drawn =
            maxOf(px(ShiroikumaUiPrefs.KEY_FILTER_BAR_HEIGHT), px(ShiroikumaUiPrefs.KEY_FILTER_BAR_CHOSEN)) +
                2 * px(ShiroikumaUiPrefs.KEY_FILTER_GLOW)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), maxOf(drawn.toInt(), Pills.dp(context, 20f)))
    }

    private fun segments(): List<Pair<FilterModel.State, ClosedFloatingPointRange<Float>>> {
        val gap = Pills.dp(context, 3f).toFloat()
        val side = px(ShiroikumaUiPrefs.KEY_FILTER_GLOW)
        val room = width - 2 * side - gap * (states.size - 1)
        if (states.isEmpty() || room <= 0) return emptyList()
        val widths = widths(states.map { it.count }, room, px(ShiroikumaUiPrefs.KEY_FILTER_BAR_MIN))
        var x = side
        return states.mapIndexed { i, s ->
            val from = x
            x += widths[i] + gap
            s to from..(from + widths[i])
        }
    }

    private fun at(x: Float): FilterModel.State? =
        segments().minByOrNull { (_, r) -> if (x in r) 0f else minOf(kotlin.math.abs(x - r.start), kotlin.math.abs(x - r.endInclusive)) }?.first

    override fun onDraw(canvas: Canvas) {
        val thin = px(ShiroikumaUiPrefs.KEY_FILTER_BAR_HEIGHT)
        val thick = px(ShiroikumaUiPrefs.KEY_FILTER_BAR_CHOSEN)
        val glow = px(ShiroikumaUiPrefs.KEY_FILTER_GLOW)
        val dim = FilterStyle.fraction(context, ShiroikumaUiPrefs.KEY_FILTER_BAR_DIM)
        val mid = height / 2f
        for ((state, range) in segments()) {
            val on = state.id in chosen
            val h = if (on) thick else thin
            paint.color = if (chosen.isEmpty() || on) state.color else SkRoles.alpha(state.color, dim)
            if (on && glow > 0) paint.setShadowLayer(glow, 0f, 0f, FilterStyle.glow(context, state.color)) else paint.clearShadowLayer()
            rect.set(range.start, mid - h / 2, range.endInclusive, mid + h / 2)
            canvas.drawRoundRect(rect, h / 2, h / 2, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            // the bubble stays a moment after the finger has gone
            bubble?.let { shown -> postDelayed({ runCatching { shown.dismiss() } }, BUBBLE_MS) }
            bubble = null
        }
        return gestures.onTouchEvent(event) || super.onTouchEvent(event)
    }

    private fun showBubble(
        state: FilterModel.State,
        x: Float,
    ) {
        val label =
            TextView(context).apply {
                text = context.getString(af.shizuku.manager.R.string.sk_filter_bubble, state.label, state.count)
                setTextColor(state.color)
                typeface = SkPageType.typeface(context)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, px(ShiroikumaUiPrefs.KEY_FILTER_CHIP_TEXT))
                gravity = Gravity.CENTER_VERTICAL
                val size = textSize * 1.15f / resources.displayMetrics.density
                setCompoundDrawablesRelativeWithIntrinsicBounds(
                    SkIcons.drawable(context, state.icon, state.color, size),
                    null,
                    null,
                    null,
                )
                compoundDrawablePadding = Pills.dp(context, 5f)
                setPadding(Pills.dp(context, 12f), Pills.dp(context, 6f), Pills.dp(context, 12f), Pills.dp(context, 6f))
                background =
                    GlowFrame(state.color, px(ShiroikumaUiPrefs.KEY_FILTER_FRAME_OFF), -1f, fillInk = SkRoles[SkRole.FILTER_PANEL_GROUND])
            }
        label.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        bubble =
            PopupWindow(label, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, false).apply {
                isOutsideTouchable = true
                val left = (x - label.measuredWidth / 2f).toInt().coerceIn(0, maxOf(0, width() - label.measuredWidth))
                runCatching { showAsDropDown(this@ShareBarView, left, -this@ShareBarView.height - label.measuredHeight) }
            }
    }

    private fun width() = this.width

    override fun onDetachedFromWindow() {
        runCatching { bubble?.dismiss() }
        bubble = null
        super.onDetachedFromWindow()
    }

    companion object {
        private const val BUBBLE_MS = 900L

        /**
         * [room] shared out by [counts], none narrower than [least] — so that a state of four items
         * can still be hit; what the small ones take is given up by the others, by their share.
         */
        fun widths(
            counts: List<Int>,
            room: Float,
            least: Float,
        ): List<Float> {
            if (counts.isEmpty()) return emptyList()
            val min = minOf(least, room / counts.size)
            val fixed = BooleanArray(counts.size)
            while (true) {
                val left = room - min * fixed.count { it }
                val sum = counts.indices.filter { !fixed[it] }.sumOf { counts[it].toLong() }.coerceAtLeast(1)
                val small = counts.indices.filter { !fixed[it] && left * counts[it] / sum < min }
                if (small.isEmpty()) return counts.indices.map { if (fixed[it]) min else left * counts[it] / sum }
                small.forEach { fixed[it] = true }
                if (fixed.all { it }) return counts.map { room / counts.size }
            }
        }
    }
}
