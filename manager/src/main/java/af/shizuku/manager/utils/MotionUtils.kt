package af.shizuku.manager.utils

import af.shizuku.manager.R
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs

/**
 * The app's one source of M3 motion tokens: the theme's springs (Expressive, or Standard when
 * "Expressive animations" is off - see ThemeOverlay.Motion.Standard) and the M3 easing curves for
 * the few timed animations that remain.
 */
object MotionUtils {
    /** M3 emphasized decelerate - elements entering the screen. */
    val EMPHASIZED_DECELERATE = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

    /** M3 emphasized accelerate - elements leaving the screen. */
    val EMPHASIZED_ACCELERATE = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)

    /** M3 standard - small utility movement that stays on screen. */
    val STANDARD = PathInterpolator(0.2f, 0f, 0f, 1f)

    /** M3 standard accelerate - utility elements leaving. */
    val STANDARD_ACCELERATE = PathInterpolator(0.3f, 0f, 1f, 1f)

    /**
     * Resolves one of the theme's `motionSpring*` attrs, e.g. [MaterialR.attr.motionSpringFastSpatial].
     * Spatial springs may overshoot; use an Effects spring for alpha and colour. A context without
     * a Material3 theme gets a plain no-bounce spring instead of MDC's exception.
     */
    private val SPATIAL_SPRINGS =
        setOf(
            MaterialR.attr.motionSpringFastSpatial,
            MaterialR.attr.motionSpringDefaultSpatial,
            MaterialR.attr.motionSpringSlowSpatial,
        )

    /** The theme's spring for [attr] (which holds the design theme), tuned by the Feel setting. */
    fun spring(
        context: Context,
        @AttrRes attr: Int,
    ): SpringForce =
        try {
            DesignMotion.adjust(MaterialMotion.resolveThemeSpringForce(context, attr, 0), attr in SPATIAL_SPRINGS)
        } catch (e: IllegalArgumentException) {
            SpringForce()
                .setStiffness(SpringForce.STIFFNESS_MEDIUM)
                .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
        }

    private class RunningSpring(
        val animation: SpringAnimation,
    ) {
        var endAction: (() -> Unit)? = null
    }

    /**
     * Springs [property] of this view to [target] on the theme spring [attr] (a Spatial spring for
     * position/scale/rotation, an Effects spring for alpha). A spring already running on the same
     * property is retargeted, keeping its velocity, and its [endAction] is replaced. Follows the
     * app's animation scale: 0 (Expressive animations off, or system animations off) jumps to
     * [target]; other scales lengthen or shorten the spring the way they scale a duration.
     */
    fun View.springTo(
        property: FloatPropertyCompat<View>,
        target: Float,
        @AttrRes attr: Int,
        endAction: (() -> Unit)? = null,
    ) {
        @Suppress("UNCHECKED_CAST")
        val springs =
            (getTag(R.id.tag_motion_springs) as? HashMap<FloatPropertyCompat<View>, RunningSpring>)
                ?: HashMap<FloatPropertyCompat<View>, RunningSpring>().also { setTag(R.id.tag_motion_springs, it) }
        val scale =
            af.shizuku.manager.ShizukuSettings
                .getAnimationDurationScale()
        if (scale <= 0f) {
            springs[property]?.let {
                it.endAction = null
                it.animation.cancel()
            }
            property.setValue(this, target)
            endAction?.invoke()
            return
        }
        val running =
            springs.getOrPut(property) {
                val animation = SpringAnimation(this, property).setSpring(SpringForce())
                RunningSpring(animation).also { entry ->
                    animation.addEndListener { _, canceled, _, _ ->
                        val action = entry.endAction
                        entry.endAction = null
                        if (!canceled) action?.invoke()
                    }
                }
            }
        val force = spring(context, attr)
        running.animation.spring
            .setStiffness(force.stiffness / (scale * scale))
            .setDampingRatio(force.dampingRatio)
        running.endAction = endAction
        running.animation.animateToFinalPosition(target)
    }

    @Suppress("UNCHECKED_CAST")
    private fun View.springs(): HashMap<FloatPropertyCompat<View>, RunningSpring>? =
        getTag(R.id.tag_motion_springs) as? HashMap<FloatPropertyCompat<View>, RunningSpring>

    /** True while any [springTo] spring is still moving this view. */
    fun View.isSpringing(): Boolean = springs()?.values?.any { it.animation.isRunning } == true

    /** Stops a spring started by [springTo] on [property] without running its end action. */
    fun View.cancelSpring(property: FloatPropertyCompat<View>) {
        springs()?.get(property)?.let {
            it.endAction = null
            it.animation.cancel()
        }
    }

    /** Whether any [springTo] spring on this view is still moving. */
    fun View.hasRunningSprings(): Boolean = springs()?.values?.any { it.animation.isRunning } == true

    /** Stops every [springTo] spring on this view, e.g. before a recycled view is reused. */
    fun View.cancelAllSprings() {
        springs()?.values?.forEach {
            it.endAction = null
            it.animation.cancel()
        }
    }

    /**
     * Applies a spring-based scale down/up effect on touch.
     *
     * ⛔ **The press must never fire on ACTION_DOWN.** Every gesture on the home list starts with
     * a finger landing on a card, scrolls included — so feedback on DOWN means the list buzzes and
     * every card visibly shrinks each time you flick the screen, which reads as the card being
     * dragged (白い熊, 2026-09-05). ACTION_CANCEL from the RecyclerView's own interception arrives
     * far too late to undo either.
     *
     * So the press is *deferred* by one tap timeout and armed only if the finger stays put:
     *
     * - past the touch slop before it fires → this is a scroll; nothing ever happens;
     * - still down after the timeout → a real press: haptic + scale down, released on lift;
     * - lifted before the timeout → too quick to have rendered, so the haptic alone fires on
     *   release, otherwise a fast tap would give no feedback at all.
     */
    fun View.applySpringTouch(scale: Float = 0.97f) {
        // Single spring per axis; animateToFinalPosition() composes smoothly mid-animation
        // (no ViewPropertyAnimator discontinuity when the finger lifts before the press-in completes).
        val springX =
            SpringAnimation(this, SpringAnimation.SCALE_X).apply {
                spring =
                    SpringForce(1.0f).also {
                        it.stiffness = SpringForce.STIFFNESS_MEDIUM
                        it.dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
                    }
            }
        val springY =
            SpringAnimation(this, SpringAnimation.SCALE_Y).apply {
                spring =
                    SpringForce(1.0f).also {
                        it.stiffness = SpringForce.STIFFNESS_MEDIUM
                        it.dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
                    }
            }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        val tapTimeout = ViewConfiguration.getTapTimeout().toLong()

        var downX = 0f
        var downY = 0f
        var pressShown = false
        var abandoned = false

        fun release() {
            springX.animateToFinalPosition(1.0f)
            springY.animateToFinalPosition(1.0f)
        }

        val showPress =
            Runnable {
                pressShown = true
                HapticUtils.tap(this)
                springX.animateToFinalPosition(scale)
                springY.animateToFinalPosition(scale)
            }

        setOnTouchListener { v, event ->
            // Unlike every other animation/haptic call site in the app, this touch feedback
            // used to fire unconditionally on every card tap, ignoring the user's Expressive
            // Animations toggle.
            if (!af.shizuku.manager.ShizukuSettings
                    .isExpressiveAnimationsEnabled() ||
                v.getTag(R.id.tag_drag_lifted) == true
            ) {
                return@setOnTouchListener false
            }
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    pressShown = false
                    abandoned = false
                    v?.postDelayed(showPress, tapTimeout)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!abandoned &&
                        (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)
                    ) {
                        // The finger is travelling: this is a scroll, not a press.
                        abandoned = true
                        v?.removeCallbacks(showPress)
                        if (pressShown) release()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v?.removeCallbacks(showPress)
                    when {
                        pressShown -> release()
                        // Lifted inside the tap timeout: the press never rendered, so the haptic
                        // goes here instead of being lost.
                        !abandoned -> v?.let { HapticUtils.tap(it) }
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    v?.removeCallbacks(showPress)
                    if (pressShown) release()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> press(1.0f)
            }
            false
        }
    }
}
