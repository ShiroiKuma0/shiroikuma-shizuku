package af.shizuku.manager.screenshots

import af.shizuku.manager.R
import af.shizuku.manager.database.ActivityEventType
import af.shizuku.manager.database.ActivityLogRecord
import af.shizuku.manager.shiroikuma.chrome.SkIcons.Icon
import af.shizuku.manager.shiroikuma.filters.ActivityLogFilters
import af.shizuku.manager.shiroikuma.filters.FilterGroups
import af.shizuku.manager.shiroikuma.filters.FilterHead
import af.shizuku.manager.shiroikuma.filters.FilterLookPrefs
import af.shizuku.manager.shiroikuma.filters.FilterModel
import af.shizuku.manager.shiroikuma.filters.FilterStyle
import af.shizuku.manager.shiroikuma.filters.PermissionFilters
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.LinearLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The filter head as each screen shows it, folded, open in both sizes, and with things on */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi", application = android.app.Application::class)
class FilterHeadScreenshotTest {
    private val context: Context
        get() = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.AppTheme).apply { theme.applyStyle(R.style.ThemeOverlay_Shiroikuma, true) }

    private fun apps(
        c: Context,
        chosen: Set<String>,
        sister: Boolean,
        grouped: Boolean,
        sort: String,
        reversed: Boolean,
    ) = FilterModel(
        states =
            listOf(
                FilterModel.State("g", c.getString(R.string.app_management_filter_granted), Icon.CHECK, FilterStyle.green, 3),
                FilterModel.State("d", c.getString(R.string.app_management_filter_denied), Icon.BLOCK, FilterStyle.red, 20),
                FilterModel.State("h", c.getString(R.string.app_management_filter_hidden), Icon.EYE_OFF, FilterStyle.blue, 1),
            ),
        chosen = chosen,
        allCount = 23,
        sisterShown = true,
        sisterOn = sister,
        groups =
            listOf(
                FilterModel.Group(
                    "show",
                    c.getString(R.string.sk_filter_show),
                    Icon.FUNNEL,
                    FilterStyle.sky,
                    listOf(FilterModel.Chip("group", c.getString(R.string.sk_filter_group_by_access), Icon.LAYERS, FilterStyle.sky, on = grouped)),
                ),
                FilterGroups.sort(
                    c,
                    listOf(
                        "a" to c.getString(R.string.app_management_sort_a_to_z),
                        "i" to c.getString(R.string.app_management_sort_last_installed),
                        "u" to c.getString(R.string.app_management_sort_last_updated),
                    ),
                    sort,
                    "a",
                    reversed,
                ),
            ),
        found = 23,
        total = 23,
        defaultPins = listOf(FilterModel.pin("show", "group")),
    )

    private fun head(
        c: Context,
        screen: String,
        model: FilterModel,
        open: Boolean = false,
        wide: Boolean = false,
    ): View {
        FilterLookPrefs.setOpen(c, screen, open)
        FilterLookPrefs.setWide(c, screen, wide)
        return FilterHead(c, screen, object : FilterHead.Listener {}).apply {
            setHint(c.getString(R.string.app_management_search_hint))
            setMenu({ }, { true })
            show(model)
        }
    }

    private fun shoot(name: String) {
        val c = context
        val root = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL
            // without a window nothing resolves the direction, and the icons of a text stay away
            layoutDirection = View.LAYOUT_DIRECTION_LTR }
        root.setBackgroundColor(Color.BLACK)
        val logs =
            ActivityEventType.entries.flatMapIndexed { i, type ->
                List(60 / (i + 1)) { ActivityLogRecord(appName = "App", packageName = "com.app", action = "x", eventType = type) }
            }
        fun log(connections: Boolean, types: Set<ActivityEventType>) =
            ActivityLogFilters.model(
                c, logs, types, connections, true, false,
                if (connections) "APP" else "DATE", if (connections) "MOST_ACTIVE" else "NEWEST", logs.size,
            )
        listOf(
            head(c, "s1", apps(c, emptySet(), false, false, "a", false)),
            head(c, "s2", apps(c, setOf("d"), true, true, "i", true)),
            head(c, "s3", apps(c, emptySet(), false, true, "a", false), open = true),
            head(c, "s4", log(false, emptySet()), open = true),
            head(c, "s5", log(true, setOf(ActivityEventType.CONNECTION, ActivityEventType.PERMISSION)), open = true, wide = true),
            head(c, "s6", FilterModel(found = 12, total = 412)),
            head(c, "s7", PermissionFilters.model(c, 14, 3, null, null, listOf("DEFAULT" to c.getString(R.string.permission_manager_sort_type), "NAME" to c.getString(R.string.permission_manager_sort_name), "STATUS" to c.getString(R.string.permission_manager_sort_status)), "DEFAULT", "DEFAULT", false, 22, 22), open = true),
        ).forEach { root.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 60 }) }
        val w = c.resources.displayMetrics.widthPixels
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        // drawn by hand: the capture helper wants a view in a window
        val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(picture))
        File("build/outputs/filter-head").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            picture.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun english() = shoot("filter_head_en")

    @Test
    @Config(qualifiers = "ja-w400dp-h900dp-xxhdpi")
    fun japanese() = shoot("filter_head_ja")
}
