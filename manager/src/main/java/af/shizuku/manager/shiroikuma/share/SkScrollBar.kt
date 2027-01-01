package af.shizuku.manager.shiroikuma.share

import af.shizuku.manager.shiroikuma.ShiroikumaFonts
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The scroll bar of the share dialog: a grip on a thin line at the right, which is dragged — every other touch goes through to
 * the list — and, left of the button in the corner, how far one is: bare digits with the ground coming up softly around them.
 * No frame, for a framed one looks like a pill to be tapped (白い熊, 2026-12-31). Ported from 白い熊 記事, sk/SkScrollBar.java.
 */
@SuppressLint("ViewConstructor")
internal class SkScrollBar(context: Context, private val target: View, private val source: Source) : View(context) {
    interface Source {
        /** How far it is scrolled, 0 to 1; below 0 when everything fits. */
        fun part(): Float
        fun scrollTo(part: Float)
        /** The floating text; empty: none. */
        fun count(): String
        /** The button the count stands beside, its middle level with the button's top edge. */
        fun corner(): View
    }

    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 17f, resources.displayMetrics)
        typeface = Typeface.create(ShiroikumaFonts.current(context), Typeface.BOLD)
        textAlign = Paint.Align.RIGHT
    }
    private val box = RectF()
    private val here = IntArray(2)
    private val there = IntArray(2)
    private var top = 0f; private var tall = 0f; private var grip = 0f; private var gripTop = 0f
    private var isGrip = false; private var down = false; private var held = false
    private var heldAt = 0f; private var heldPart = 0f

    private fun gauge() {
        getLocationInWindow(here); target.getLocationInWindow(there)
        top = (there[1] - here[1]).toFloat()
        tall = minOf(target.height.toFloat(), height - top)
        grip = minOf(GRIP * d, tall / 3)
        val part = if (held) heldPart else source.part()
        isGrip = part >= 0 && tall > 0
        gripTop = top + part * (tall - grip)
    }

    override fun onDraw(canvas: Canvas) {
        gauge()
        if (tall <= 0) return
        if (isGrip) {
            val right = width.toFloat(); val middle = right - WIDE * d / 2; val wide = (if (held) WIDE_HELD else WIDE) * d
            paint.color = SkRoles[SkRole.SHARE_LINE]
            canvas.drawRect(middle - LINE * d / 2, top, middle + LINE * d / 2, top + tall, paint)
            paint.color = SkRoles[SkRole.SHARE_GRIP]
            box.set(right - wide, gripTop, right, gripTop + grip)
            canvas.drawRoundRect(box, wide / 2, wide / 2, paint)
        }
        drawCount(canvas)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            systemGestureExclusionRects = if (!isGrip) emptyList() else listOf(
                Rect(width - (TOUCH * d).roundToInt(), (gripTop - TOUCH_MORE * d).roundToInt(), width, (gripTop + grip + TOUCH_MORE * d).roundToInt()),
            )
        }
    }

    private fun drawCount(canvas: Canvas) {
        val text = source.count(); val corner = source.corner()
        if (text.isEmpty() || corner.width == 0) return
        corner.getLocationInWindow(there)
        val right = there[0] - here[0] - 12 * d; val middle = (there[1] - here[1]).toFloat()
        halo(canvas, right - letters.measureText(text), right, middle)
        letters.color = SkRoles[SkRole.SHARE_COUNT]
        canvas.drawText(text, right, middle - (letters.ascent() + letters.descent()) / 2, letters)
    }

    // The ground behind the digits, whole beneath them and gone 14 dp further out. Laid down in layers from the outside in,
    // because a blur is not drawn by every version of the system.
    private fun halo(canvas: Canvas, left: Float, right: Float, middle: Float) {
        val ground = SkRoles[SkRole.SHARE_COUNT_GROUND]
        val core = 3 * d; val spread = 11 * d; val half = 10 * d
        var covered = 0f
        for (i in 1..HALO_STEPS) {
            val t = i / HALO_STEPS.toFloat(); val cover = t * t * (3 - 2 * t) * 0.97f; val out = core + spread * (1 - t)
            paint.color = SkRoles.alpha(ground, (cover - covered) / (1 - covered))
            covered = cover
            box.set(left - out, middle - half - out, right + out, middle + half + out)
            canvas.drawRoundRect(box, half + out, half + out, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gauge()
                if (!isGrip || e.x < width - TOUCH * d || e.y < gripTop - TOUCH_MORE * d || e.y > gripTop + grip + TOUCH_MORE * d) return false
                down = true
                heldAt = e.y - gripTop // so that the grip does not jump
                parent?.requestDisallowInterceptTouchEvent(true)
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!down) return false
                gauge()
                if (!held) { heldPart = source.part(); held = true }
                val part = ((e.y - heldAt - top) / maxOf(1f, tall - grip)).coerceIn(0f, 1f)
                if (abs(part - heldPart) > 0f) { heldPart = part; source.scrollTo(part) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = down
                down = false
                // the last jump has been laid out by then, and what is left to the place is little
                if (held) post { source.scrollTo(heldPart); held = false; invalidate() }
                return was
            }
        }
        return down
    }

    private companion object {
        const val GRIP = 72f
        const val WIDE = 6f
        const val WIDE_HELD = 8f
        const val LINE = 1.25f
        const val TOUCH = 20f
        const val TOUCH_MORE = 10f
        const val HALO_STEPS = 12
    }
}
