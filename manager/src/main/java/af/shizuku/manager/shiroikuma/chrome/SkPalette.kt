package af.shizuku.manager.shiroikuma.chrome

import af.shizuku.manager.R
import android.content.Context
import android.content.res.Resources
import android.content.res.loader.ResourcesLoader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.google.android.material.color.SkColorLoaderBridge
import java.util.WeakHashMap

/**
 * Fork: how a colour role reaches the XML this fork does not draw itself (the "mixed way",
 * decided for 白い熊 雫 by 白い熊 on 2026-11-23).
 *
 * The fork is rebased onto every upstream commit, so upstream's layouts and themes are not edited
 * for colour. `ThemeOverlay.Shiroikuma` (sk_theme.xml) points every colour attribute they read at
 * a role colour resource, `@color/sk_role_…`, and this object lays the stored colours over those
 * resources with a ResourcesLoader (Android 11 and later), together with the few colour names
 * upstream's layouts and code use directly. Below Android 11 the values in sk_roles.xml show:
 * each role's default.
 *
 * [apply] must run on a context before anything is inflated from it; SkTheme.install does that.
 *
 * A colour name that has a night-qualified copy in the APK (`status_ok`, `status_error`,
 * `status_starting`, the `widget_*` set of values-night/colors.xml) cannot be fed: the loader's
 * table carries the default configuration only, and the qualified copy is more specific. Those
 * are read from a role in code instead (StatusOutlineColors, SkTheme.styleWidget).
 */
object SkPalette {
    private const val TAG = "SkPalette"

    private class Applied(
        val loader: ResourcesLoader,
        val generation: Int,
    )

    private val applied = WeakHashMap<Resources, Applied>()

    @Synchronized
    fun apply(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        // Robolectric's asset manager cannot apply a style once a loader is attached; the role
        // resources then show their defaults, as they do below Android 11
        if (Build.FINGERPRINT == "robolectric") return
        applyTo(context)
        val application = context.applicationContext
        if (application != null && application !== context) applyTo(application)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun applyTo(context: Context) {
        val resources = context.resources ?: return
        val generation = SkRoles.generation
        val current = applied[resources]
        if (current != null && current.generation == generation) return
        try {
            val loader = SkColorLoaderBridge.create(context, resourceColors()) ?: return
            if (current != null) resources.removeLoaders(current.loader)
            resources.addLoaders(loader)
            applied[resources] = Applied(loader, generation)
        } catch (e: Throwable) {
            // Log.e, not Timber: release plants no tree, and EMUI keeps error lines only
            Log.e(TAG, "Could not lay the colour roles over the resources", e)
        }
    }

    private fun resourceColors(): Map<Int, Int> {
        val colors = HashMap<Int, Int>()
        for (role in SkRole.entries) colors[role.colorRes] = SkRoles[role]
        // literals upstream wrote into its own shapes, moved to a resource of ours
        for (literal in SK_LITERALS) colors[literal.colorRes] = SkRoles.alpha(SkRoles[literal.role], literal.alpha)
        // colour names upstream's layouts, themes and code use directly, with no qualified copy
        for ((res, role) in UPSTREAM_NAMES) colors[res] = SkRoles[role]
        return colors
    }

    private val UPSTREAM_NAMES =
        listOf(
            // color/floating_nav_surface.xml: the floating navigation bar's card ground
            R.color.floating_nav_surface to SkRole.NAVIGATION_BAR,
            // the accent of every notification (AdbPairingService)
            R.color.notification to SkRole.NOTIFICATION,
            // appColorPrimary of upstream's two base themes
            R.color.app_color_light to SkRole.ACCENT,
            R.color.app_color_dark to SkRole.ACCENT,
            // color/text_input_static_box_stroke_color.xml: the outline of a read-only text box
            R.color.text_input_static_box_stroke_color to SkRole.FIELD_FRAME,
        )
}
