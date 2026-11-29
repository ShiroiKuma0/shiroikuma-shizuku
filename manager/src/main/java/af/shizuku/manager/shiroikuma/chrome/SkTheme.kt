package af.shizuku.manager.shiroikuma.chrome

import af.shizuku.manager.R
import af.shizuku.manager.management.ApplicationManagementActivity
import af.shizuku.manager.shiroikuma.ShiroikumaViewTheme
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.RemoteViews
import androidx.appcompat.widget.Toolbar
import com.google.android.material.appbar.AppBarLayout
import java.util.WeakHashMap

/**
 * Fork: puts the black-yellow theme on a context.
 *
 *  - the stored role colours are laid over the role colour resources ([SkPalette]);
 *  - `ThemeOverlay.Shiroikuma` (sk_theme.xml) points every colour attribute at a role and names
 *    the fork's view inflater, which draws buttons, switches, marks and dialogs.
 *
 * Called once for the application (`ShizukuApplication.onCreate`) and for every activity theme
 * from `ThemeDelegateImpl.onApplyUserThemeResource`, where the overlay goes on LAST so that it
 * wins over dynamic colour, the accents, High contrast and the black-night overlays.
 *
 * An activity built from older colours recreates itself when it is next resumed. That is a
 * resume, never a slider frame: the live values still reach the screen that is being edited
 * through `ShiroikumaTheme` (Compose) and `ShiroikumaViewTheme` (views), without a recreate.
 */
object SkTheme {
    private val builtWith = WeakHashMap<Activity, Int>()

    @Volatile
    private var watching = false

    fun install(context: Context) {
        SkRoles.attach(context)
        SkPalette.apply(context)
        if (context is Application) {
            watch(context)
            return
        }
        context.theme.applyStyle(R.style.ThemeOverlay_Shiroikuma, true)
        track(context)
    }

    /**
     * The same for a theme that is still being built: asking [context] for its theme from inside
     * `onApplyThemeResource` would start building it again, so the overlay goes on [theme].
     */
    fun install(
        context: Context,
        theme: Resources.Theme,
    ) {
        SkRoles.attach(context)
        SkPalette.apply(context)
        theme.applyStyle(R.style.ThemeOverlay_Shiroikuma, true)
        track(context)
    }

    private fun track(context: Context) {
        if (context !is Activity) return
        synchronized(builtWith) { builtWith[context] = SkRoles.generation }
        context.application?.let { watch(it) }
    }

    private fun watch(application: Application) {
        if (watching) return
        watching = true
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                // Android 10 and later; the loader itself needs Android 11. Covers the activities
                // that do not take their theme from ThemeDelegateImpl: they keep their own theme,
                // but a role colour resource they reach still shows the stored colour.
                override fun onActivityPreCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) {
                    SkPalette.apply(activity)
                }

                override fun onActivityResumed(activity: Activity) {
                    val built = synchronized(builtWith) { builtWith[activity] }
                    if (built != null && built != SkRoles.generation) {
                        activity.recreate()
                        return
                    }
                    val decor = activity.window?.decorView ?: return
                    decor.post { styleBars(decor) }
                    if (activity is ApplicationManagementActivity) watchAppsList(decor)
                }

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) = Unit

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) {
                    synchronized(builtWith) { builtWith.remove(activity) }
                }
            },
        )
    }

    /** The activity showing a colour change itself: it already redrew, so it is up to date */
    fun markCurrent(activity: Activity) {
        synchronized(builtWith) { builtWith[activity] = SkRoles.generation }
    }

    // ---- upstream's view toolbars ---------------------------------------------------------------

    /**
     * Gives every view [Toolbar] under [root] the top-bar roles. Title and icons always; the
     * ground only once 白い熊 has set it, because upstream's app bars draw their own (lifted,
     * frosted) grounds, which already come out of the surface roles.
     */
    fun styleBars(root: View) {
        if (root is Toolbar) {
            val title = SkRoles[SkRole.TOOLBAR_TITLE]
            val icon = SkRoles[SkRole.TOOLBAR_ICON]
            root.setTitleTextColor(title)
            root.setSubtitleTextColor(SkRoles[SkRole.TEXT_SECONDARY])
            root.navigationIcon?.mutate()?.setTint(icon)
            root.overflowIcon?.mutate()?.setTint(icon)
            if (SkRoles.isSet(SkRole.TOOLBAR_GROUND)) {
                val ground = SkRoles[SkRole.TOOLBAR_GROUND]
                val bar = root.parent as? AppBarLayout
                if (bar != null) bar.setBackgroundColor(ground) else root.setBackgroundColor(ground)
            }
            return
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) styleBars(root.getChildAt(i))
        }
    }

    // ---- the apps list ---------------------------------------------------------------------------

    private val APPS_WATCHED = "shiroikuma_apps_watched".hashCode()

    /** Rows recycle, so the apps roles go on at every layout pass; the pass is idempotent */
    private fun watchAppsList(decor: View) {
        if (decor.getTag(APPS_WATCHED) == true) return
        decor.setTag(APPS_WATCHED, true)
        ShiroikumaViewTheme.applyAppsList(decor)
        decor.viewTreeObserver.addOnGlobalLayoutListener { ShiroikumaViewTheme.applyAppsList(decor) }
    }

    // ---- the home-screen widget ------------------------------------------------------------------

    /**
     * Colours the home-screen widget from its roles. The launcher inflates the widget's layout in
     * its own process, where neither our theme nor the colour loader exists, so every colour is
     * sent with the RemoteViews. Tinting a ground needs Android 12; below that the widget keeps
     * the grounds the launcher's own theme gives it.
     */
    fun styleWidget(
        context: Context,
        views: RemoteViews,
    ) {
        SkRoles.attach(context)
        val icon = SkRoles[SkRole.WIDGET_ICON]
        views.setTextColor(R.id.widget_title, SkRoles[SkRole.WIDGET_TITLE])
        views.setTextColor(R.id.widget_status, SkRoles[SkRole.WIDGET_TEXT])
        views.setInt(R.id.widget_icon, "setColorFilter", icon)
        views.setInt(R.id.widget_button, "setColorFilter", icon)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val iconGround = ColorStateList.valueOf(SkRoles[SkRole.WIDGET_ICON_GROUND])
            views.setColorStateList(R.id.widget_root, "setBackgroundTintList", ColorStateList.valueOf(SkRoles[SkRole.WIDGET_GROUND]))
            views.setColorStateList(R.id.widget_icon, "setBackgroundTintList", iconGround)
            views.setColorStateList(R.id.widget_button, "setBackgroundTintList", iconGround)
        }
    }
}
