package af.shizuku.manager.shiroikuma.chrome

import android.content.ClipData
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.DragEvent
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/**
 * The jump index of the UI page: a wrapping grid of small outlined chips, one for every top-level
 * section. Each chip carries its section's icon in the section's colour before its label and is
 * exactly as wide as icon, label and padding — never a uniform width.
 *
 * A TAP opens that section and scrolls to it; a LONG PRESS lifts the chip into a drag, the chips
 * reorder live under the finger, and the sections below take the new order when it is dropped.
 */
object SectionIndex {
    data class Item(
        val key: String,
        val label: CharSequence,
        val icon: SkIcons.Icon,
        /** The colour of the section's icon — the same one its heading draws it in */
        val iconColor: Int,
    )

    interface Listener {
        fun onJump(key: String)

        fun onReordered(order: List<String>)
    }

    private const val TEXT_SP = 12f
    private const val DRAGGED_ALPHA = 0.3f

    fun build(
        context: Context,
        items: List<Item>,
        listener: Listener,
    ): View {
        val flow = Flow(context, Pills.dp(context, 6f))
        flow.setPadding(0, Pills.dp(context, 2f), 0, Pills.dp(context, 6f))
        for (item in items) flow.addView(chip(context, item, listener))

        val before = items.map { it.key }
        // The chip last moved past: it is not swapped again until the finger has been over the
        // dragged chip, or two chips of unequal width would swap back and forth under a still finger.
        var lastTarget: View? = null
        flow.setOnDragListener { _, event ->
            val dragged = event.localState as? View
            // a drag that did not start on one of these chips is not ours to answer
            if (dragged == null || dragged.parent !== flow) return@setOnDragListener false
            when (event.action) {
                DragEvent.ACTION_DRAG_LOCATION -> {
                    // The drag is driven by the shadow surface, so moving the chip in the tree
                    // does not cancel it.
                    val target = childAt(flow, event.x, event.y)
                    if (target === dragged) {
                        lastTarget = null
                    } else if (target != null && target !== lastTarget) {
                        val to = flow.indexOfChild(target)
                        try {
                            flow.removeView(dragged)
                            flow.addView(dragged, minOf(to, flow.childCount))
                            lastTarget = target
                        } catch (_: Exception) {
                            // the tree was mid-change; the next location event retries
                        }
                    }
                }
                DragEvent.ACTION_DRAG_ENDED -> {
                    dragged.alpha = 1f
                    lastTarget = null
                    val order = (0 until flow.childCount).map { flow.getChildAt(it).tag as String }
                    if (order != before) listener.onReordered(order)
                }
            }
            true
        }
        return flow
    }

    private fun chip(
        context: Context,
        item: Item,
        listener: Listener,
    ): TextView =
        TextView(context).apply {
            text = item.label
            tag = item.key
            setTextColor(SkInk.pillText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP)
            setTypeface(SkPageType.typeface(context), Typeface.NORMAL)
            isSingleLine = true
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Pills.dp(context, 10f), Pills.dp(context, 5f), Pills.dp(context, 12f), Pills.dp(context, 5f))
            background = Pills.background(context, SkInk.pillFrame, main = false)
            // the section's own icon in the section's colour, sized by the chip's label
            SkLabelIcon.set(this, item.icon, item.iconColor, floor = false)
            compoundDrawablePadding = Pills.dp(context, 5f)
            isClickable = true
            isFocusable = true
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnClickListener { listener.onJump(item.key) }
            setOnLongClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                val started = v.startDragAndDrop(ClipData.newPlainText("sk_section", item.key), View.DragShadowBuilder(v), v, 0)
                if (started) v.alpha = DRAGGED_ALPHA
                true
            }
        }

    /** The chip under the point, if any */
    private fun childAt(
        flow: Flow,
        x: Float,
        y: Float,
    ): View? {
        for (i in 0 until flow.childCount) {
            val ch = flow.getChildAt(i)
            if (x >= ch.left && x < ch.right && y >= ch.top && y < ch.bottom) return ch
        }
        return null
    }

    /** A minimal wrapping row layout: every child at its own measured width */
    class Flow(
        context: Context,
        private val gap: Int,
    ) : ViewGroup(context) {
        override fun onMeasure(
            widthSpec: Int,
            heightSpec: Int,
        ) {
            val width = MeasureSpec.getSize(widthSpec)
            val inner = width - paddingLeft - paddingRight
            var x = 0
            var y = paddingTop
            var rowH = 0
            for (i in 0 until childCount) {
                val ch = getChildAt(i)
                if (ch.visibility == GONE) continue
                measureChild(
                    ch,
                    MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                )
                if (x > 0 && x + ch.measuredWidth > inner) {
                    x = 0
                    y += rowH + gap
                    rowH = 0
                }
                x += ch.measuredWidth + gap
                rowH = maxOf(rowH, ch.measuredHeight)
            }
            setMeasuredDimension(width, y + rowH + paddingBottom)
        }

        override fun onLayout(
            changed: Boolean,
            l: Int,
            t: Int,
            r: Int,
            b: Int,
        ) {
            val inner = width - paddingLeft - paddingRight
            val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
            var x = 0
            var y = paddingTop
            var rowH = 0
            for (i in 0 until childCount) {
                val ch = getChildAt(i)
                if (ch.visibility == GONE) continue
                if (x > 0 && x + ch.measuredWidth > inner) {
                    x = 0
                    y += rowH + gap
                    rowH = 0
                }
                val left = if (rtl) width - paddingRight - x - ch.measuredWidth else paddingLeft + x
                ch.layout(left, y, left + ch.measuredWidth, y + ch.measuredHeight)
                x += ch.measuredWidth + gap
                rowH = maxOf(rowH, ch.measuredHeight)
            }
        }
    }
}
