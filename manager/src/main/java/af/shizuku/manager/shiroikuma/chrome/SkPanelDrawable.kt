package af.shizuku.manager.shiroikuma.chrome

import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import androidx.annotation.Keep
import org.xmlpull.v1.XmlPullParser

/**
 * Fork: a panel — a rounded ground with a frame — drawn from colour roles, for the places where
 * the platform reads a shape from the theme before any of our code can paint it (the window
 * background of a dialog). `drawable/shiroikuma_dialog_bg.xml` names this class and carries no
 * colour; frame width and corner radius are the UI page's own sliders.
 *
 * Kept by name: the XML refers to it as a string, which the shrinker cannot see.
 */
@Keep
class SkPanelDrawable() : Drawable() {
    private var ground = SkRole.DIALOG_GROUND
    private var frame = SkRole.DIALOG_FRAME
    private var density = Resources.getSystem().displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var layerAlpha = 255

    constructor(ground: SkRole, frame: SkRole, density: Float) : this() {
        this.ground = ground
        this.frame = frame
        this.density = density
    }

    override fun inflate(
        r: Resources,
        parser: XmlPullParser,
        attrs: AttributeSet,
        theme: Resources.Theme?,
    ) {
        super.inflate(r, parser, attrs, theme)
        density = r.displayMetrics.density
    }

    private fun knob(
        key: String,
        fallback: Int,
    ): Int = SkRoles.context()?.let { runCatching { ShiroikumaUiPrefs.getInt(it, key) }.getOrNull() } ?: fallback

    private fun radius(): Float = knob(ShiroikumaUiPrefs.KEY_CORNER_RADIUS, 16) * density

    private fun strokeWidth(): Float = knob(ShiroikumaUiPrefs.KEY_BORDER_WIDTH, 2) * density

    override fun draw(canvas: Canvas) {
        val stroke = strokeWidth()
        val radius = radius()
        val half = stroke / 2f
        rect.set(bounds)
        rect.inset(half, half)
        paint.style = Paint.Style.FILL
        paint.color = SkRoles[ground]
        paint.alpha = paint.alpha * layerAlpha / 255
        canvas.drawRoundRect(rect, radius, radius, paint)
        if (stroke > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = stroke
            paint.color = SkRoles[frame]
            paint.alpha = paint.alpha * layerAlpha / 255
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, radius())
    }

    override fun setAlpha(alpha: Int) {
        layerAlpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
