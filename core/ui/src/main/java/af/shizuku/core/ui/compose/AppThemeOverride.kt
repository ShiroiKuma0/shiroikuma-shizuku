package af.shizuku.core.ui.compose

import android.content.Context
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * FORK: the hook that lets the 白い熊 雫 UI page drive every Compose screen.
 *
 * [AppTheme] normally derives its scheme from the hosting Activity's resolved theme attributes,
 * which are static resources — they cannot carry a colour the user just moved a slider to. This
 * holder lets the app module install a live provider instead, without `core:ui` having to depend on
 * `manager` (the dependency runs the other way).
 *
 * `ShizukuApplication.onCreate` installs it; when nothing is installed, [AppTheme] behaves exactly
 * as upstream's.
 */
object AppThemeOverride {

    /** Returns the live scheme for (context, darkTheme), or null to fall back to upstream's. */
    @Volatile
    @JvmStatic
    var colorSchemeProvider: ((Context, Boolean) -> ColorScheme?)? = null

    /** Returns the live typography, or null to keep Material's default. */
    @Volatile
    @JvmStatic
    var typographyProvider: ((Context) -> Typography?)? = null

    /**
     * Draws this module's own [Button] when set: the app module's outlined pill. Null keeps
     * Material's filled button, as upstream has it.
     */
    @Volatile
    @JvmStatic
    var buttonOverride: (
        @Composable (
            onClick: () -> Unit,
            modifier: Modifier,
            enabled: Boolean,
            interactionSource: MutableInteractionSource,
            contentPadding: PaddingValues,
            content: @Composable RowScope.() -> Unit,
        ) -> Unit
    )? = null

    /**
     * Bumped whenever a knob changes, so Compose recomposes instead of holding a `remember`ed
     * scheme from before the edit.
     */
    @Volatile
    @JvmStatic
    var revision: Int = 0
        private set

    @JvmStatic
    fun invalidate() {
        revision++
    }
}
