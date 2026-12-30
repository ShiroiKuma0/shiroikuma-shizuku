package af.shizuku.manager.shiroikuma.filters

import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.TypedValue

/** The measures of the filter head, read from the UI page's section “Filters” */
internal object FilterStyle {
    /** A dp measure in px; one stored in parts of a dp is divided first */
    fun px(
        context: Context,
        key: String,
    ): Float {
        val knob = ShiroikumaUiPrefs.INT_DEFAULTS.getValue(key)
        val value = ShiroikumaUiPrefs.getInt(context, key).coerceIn(knob.min, knob.max) / knob.parts.toFloat()
        val unit = if (knob.unit == "sp") TypedValue.COMPLEX_UNIT_SP else TypedValue.COMPLEX_UNIT_DIP
        return TypedValue.applyDimension(unit, value, context.resources.displayMetrics)
    }

    fun fraction(
        context: Context,
        key: String,
    ): Float = ShiroikumaUiPrefs.getInt(context, key).coerceIn(0, 100) / 100f

    /** The glow around something of colour [ink] */
    fun glow(
        context: Context,
        ink: Int,
    ): Int = SkRoles.alpha(ink, fraction(context, ShiroikumaUiPrefs.KEY_FILTER_GLOW_STRENGTH))

    // the colours by meaning, for the screens that build a model
    val base get() = SkRoles[SkRole.FILTER_BASE]
    val green get() = SkRoles[SkRole.FILTER_GREEN]
    val sky get() = SkRoles[SkRole.FILTER_SKY]
    val blue get() = SkRoles[SkRole.FILTER_BLUE]
    val orange get() = SkRoles[SkRole.FILTER_ORANGE]
    val red get() = SkRoles[SkRole.FILTER_RED]
    val rose get() = SkRoles[SkRole.FILTER_ROSE]
}

/**
 * A rounded frame that may glow. [pad] is the room kept free around it for the glow, so that
 * lighting a chip never moves its neighbours.
 */
internal class GlowFrame(
    ink: Int,
    private val width: Float,
    /** Below zero: fully round */
    private val radius: Float,
    private val pad: Float = 0f,
    glow: Float = 0f,
    glowInk: Int = 0,
    fillInk: Int? = null,
    dashed: Boolean = false,
) : Drawable() {
    private val line =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = width
            color = ink
            if (glow > 0f) setShadowLayer(glow, 0f, 0f, glowInk)
            if (dashed) pathEffect = DashPathEffect(floatArrayOf(width * 4 + 6, width * 3 + 4), 0f)
        }
    private val fill =
        fillInk?.let {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = it
            }
        }
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val inset = pad + width / 2f
        rect.set(bounds)
        rect.inset(inset, inset)
        if (rect.width() <= 0 || rect.height() <= 0) return
        val r = if (radius < 0) rect.height() / 2f else radius
        fill?.let { canvas.drawRoundRect(rect, r, r, it) }
        if (width > 0) canvas.drawRoundRect(rect, r, r, line)
    }

    override fun setAlpha(alpha: Int) {
        line.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        line.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
