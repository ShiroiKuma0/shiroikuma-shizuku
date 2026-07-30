package af.shizuku.manager.app

import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.widget.FloatingNavBar
import android.animation.TimeInterpolator
import android.app.Activity
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import af.shizuku.manager.app.ThemeHelper
import af.shizuku.manager.R
import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs

/**
 * The app's snackbars. On a screen with the floating nav bar, the message sits just above the
 * bar, as wide as it and with its corners, and rides up and down with it when the bar autohides,
 * on the bar's own curve. MDC's anchorView is not used: it only re-measures on layout, so a bar
 * sliding away (a translation) left the message floating over nothing, and a manual margin on
 * top of the anchor lifted it twice.
 */
object SnackbarHelper {
    // Weak, like [bar]: an indefinite snackbar on a screen that was closed would otherwise keep
    // that whole activity in memory until something else dismissed it.
    private var snackbarRef: WeakReference<Snackbar>? = null
    private var snackbar: Snackbar?
        get() = snackbarRef?.get()
        set(value) {
            snackbarRef = value?.let { WeakReference(it) }
        }
    private var bar: WeakReference<View>? = null

    // Gap between the message and the top of the bar.
    private const val GAP_DP = 8

    fun show(
        context: Context,
        view: View,
        msg: String,
        duration: Int = Snackbar.LENGTH_SHORT,
        actionText: String? = null,
        action: (() -> Unit)? = null,
        onDismiss: ((event: Int) -> Unit)? = null,
    ) {
        dismiss() // Dismiss any existing snackbar
        val newSnackbar = Snackbar.make(view, msg, duration).setDuration(duration)
        if (action != null) {
            newSnackbar.setAction(actionText ?: context.getString(android.R.string.ok)) { action() }
        }
        newSnackbar.addCallback(
            object : Snackbar.Callback() {
                override fun onDismissed(
                    transientBottomBar: Snackbar?,
                    event: Int,
                ) {
                    if (snackbar === transientBottomBar) snackbar = null
                    onDismiss?.invoke(event)
                }
            },
        )
        // MDC's default snackbar is the M3 spec: inverse-surface container, inverse-primary
        // action, corners from the theme's shape scale. A surface-coloured custom pill used to
        // replace it and sank into cards on AMOLED.

        // Ensure snackbar text never clips or truncates with ellipses
        val textView =
            newSnackbar.view.findViewById<android.widget.TextView>(com.google.android.material.R.id.snackbar_text)
        textView?.isSingleLine = false
        textView?.maxLines = 5
        textView?.ellipsize = null

        val liveBar =
            view.rootView?.findViewById<View>(R.id.floating_nav_root)
                ?: (context as? Activity)?.findViewById<View>(R.id.floating_nav_root)
        if (liveBar != null && ShizukuSettings.isFloatingNavBarEnabled()) {
            bar = WeakReference(liveBar)
            // Fade and scale in place: the position (translationY) is ours, to follow the bar.
            newSnackbar.animationMode = BaseTransientBottomBar.ANIMATION_MODE_FADE
            styleForBar(newSnackbar, liveBar)
        }

        // Placed once laid out (show() attaches it later), and again if its size changes.
        newSnackbar.view.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (top != oldTop || bottom != oldBottom) place(newSnackbar)
        }
        ThemeHelper.applySnackbarTheme(context, newSnackbar)
        applyHouseBorder(context, newSnackbar)
        newSnackbar.show()
        snackbar = newSnackbar
    }

    /**
     * The house border, major tier — a snackbar is a prompt in its own right, not a list row.
     *
     * [ThemeHelper.applySnackbarTheme] fills it with `colorPrimaryContainer`, and in this theme every
     * container role is the same pure black as the page behind it. With nothing but that fill the bar
     * has no edge at all: a black slab on a black screen, which is the standing "every `surface*`
     * container MUST carry a visible border" trap. Mirrors `ShiroikumaDialogs.style` — same knobs,
     * same `coerceAtLeast(1)`, so a snackbar can never end up borderless.
     */
    private fun applyHouseBorder(context: Context, snackbar: Snackbar) {
        val p = ShiroikumaUiPrefs
        val density = context.resources.displayMetrics.density
        val border = p.getInt(context, p.KEY_BORDER_WIDTH).coerceAtLeast(1)
        // The tint list would recolour whatever drawable we install, undoing the border with it.
        snackbar.view.backgroundTintList = null
        snackbar.view.background = GradientDrawable().apply {
            setColor(p.getInt(context, p.KEY_COLOR_BACKGROUND))
            cornerRadius = p.getInt(context, p.KEY_CORNER_RADIUS) * density
            setStroke((border * density).toInt(), p.getInt(context, p.KEY_COLOR_BORDER))
        }
    }

    fun dismiss() {
        snackbar?.dismiss()
        snackbar = null
    }
}
