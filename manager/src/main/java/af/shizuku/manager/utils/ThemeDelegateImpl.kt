package af.shizuku.manager.utils

import af.shizuku.core.ui.ThemeDelegate
import af.shizuku.manager.R
import af.shizuku.manager.ShizukuSettings
import af.shizuku.manager.app.ThemeHelper
import android.app.UiModeManager
import android.content.Context
import android.content.res.Resources.Theme
import android.os.Build
import rikka.core.res.isNight

class ThemeDelegateImpl : ThemeDelegate {
    override fun getThemeKey(context: Context): String {
        val customAccent = ShizukuSettings.getPreferences().getString("custom_accent", "DEFAULT")
        return ThemeHelper.getTheme(context) + ThemeHelper.isUsingSystemColor() + customAccent +
            ShizukuSettings.isRoundedEdgesEnabled() +
            ShizukuSettings.isExpressiveShapesEnabled() + ShizukuSettings.getShapeStyle() +
            ShizukuSettings.getIconStyle() + ShizukuSettings.getIconColorMode() +
            ShizukuSettings.isOneUiThemeEnabled() + ShizukuSettings.isOneHandedModeEnabled() +
            ShizukuSettings.isBoldTypographyEnabled() + ShizukuSettings.isExpandedHeadersEnabled() +
            ShizukuSettings.getCornerRoundingOverride() + ShizukuSettings.isAmoledPlusEnabled() +
            ShizukuSettings.isHighContrastEnabled() + ShizukuSettings.isExpressiveAnimationsEnabled() +
            ShizukuSettings.isExperimentalColorSchemesEnabled() + contrastLevel(context)
    }

    override fun isUsingSystemColor(): Boolean = ThemeHelper.isUsingSystemColor()

    override fun onApplyUserThemeResource(
        context: Context,
        theme: Theme,
        isDecorView: Boolean,
    ) {
        if (ThemeHelper.isUsingSystemColor()) {
            if (context.resources.configuration.isNight()) {
                theme.applyStyle(R.style.ThemeOverlay_DynamicColors_Dark, true)
            } else {
                theme.applyStyle(R.style.ThemeOverlay_DynamicColors_Light, true)
            }
        } else {
            val accent = ShizukuSettings.getPreferences().getString("custom_accent", "DEFAULT")
            val dark = context.resources.configuration.isNight()
            if (ShizukuSettings.isExperimentalColorSchemesEnabled()) {
                applyGeneratedAccent(context, theme, accent, dark)
            } else {
                applyClassicAccent(context, theme, accent, dark)
            }
        }

        // Rounded edges off: no shape style here - ThemeOverlay.Shape.Sharp is applied last,
        // after One UI and the corner rounding override, since both set corner tokens too.
        val roundedEdges = ShizukuSettings.isRoundedEdgesEnabled()
        if (roundedEdges && !ShizukuSettings.isExpressiveShapesEnabled()) {
            // shape_style's preference entry is UI-disabled while expressive_shapes is off, so
            // it doesn't apply here regardless of its stored value - flatten to plain Material3.
            theme.applyStyle(R.style.ThemeOverlay_Shapes_Standard, true)
        } else if (roundedEdges) {
            val shapeStyleRes =
                when (ShizukuSettings.getShapeStyle()) {
                    "zen" -> 0 // "zen": keep the base Material3Expressive corner scale
                    "classic" -> R.style.ThemeOverlay_Shape_Classic
                    "squircle" -> R.style.ThemeOverlay_Shape_Squircle
                    "cut" -> R.style.ThemeOverlay_Shape_Cut
                    else -> R.style.ThemeOverlay_Shape_Modern // "modern" (default)
                }
            if (shapeStyleRes != 0) {
                theme.applyStyle(shapeStyleRes, true)
            }
        }

        // Bold typography overlay applied before One UI so One UI's values win when both are on.
        if (ShizukuSettings.isBoldTypographyEnabled()) {
            theme.applyStyle(R.style.ThemeOverlay_Typography_Bold, true)
        }

        // One UI theme overlay is structure-only (shapes/typography, see themes_overlay.xml) -
        // no color attrs, so it composes with whichever color source (dynamic/custom accent/
        // default) was applied above instead of competing with it, and needs no day/night variant.
        if (ShizukuSettings.isOneUiThemeEnabled()) {
            theme.applyStyle(R.style.ThemeOverlay_OneUI, true)
        }

        // Corner rounding overlay applied last so it wins over both shape_style and One UI corners.
        // "default" = Modern's 32dp ExtraLarge (already set by shape overlay); "system" = no overlay.
        val cornerOverlayRes =
            when (ShizukuSettings.getCornerRoundingOverride()) {
                "compact" -> R.style.ThemeOverlay_CornerRounding_Compact
                "subtle" -> R.style.ThemeOverlay_CornerRounding_Subtle
                "gentle" -> R.style.ThemeOverlay_CornerRounding_Gentle
                "moderate" -> R.style.ThemeOverlay_CornerRounding_Moderate
                "standard" -> R.style.ThemeOverlay_CornerRounding_Standard
                "large" -> R.style.ThemeOverlay_CornerRounding_Large
                "expanded" -> R.style.ThemeOverlay_CornerRounding_Expanded
                "maximum" -> R.style.ThemeOverlay_CornerRounding_Maximum
                "ultra" -> R.style.ThemeOverlay_CornerRounding_Ultra
                else -> 0
            }
        if (cornerOverlayRes != 0) {
            theme.applyStyle(cornerOverlayRes, true)
        }

        theme.applyStyle(ThemeHelper.getThemeStyleRes(context), true)

        // FORK: the house black-yellow baseline goes on LAST so it wins over dynamic colour, the
        // custom accents and the black-night overlay. Compose reads the resolved attributes from
        // this theme (see core/ui AppTheme), so this one line is what makes both halves of the app
        // come up black-and-yellow on a fresh install, with no user action.
        theme.applyStyle(R.style.ThemeOverlay_Shiroikuma, true)
    }
}
