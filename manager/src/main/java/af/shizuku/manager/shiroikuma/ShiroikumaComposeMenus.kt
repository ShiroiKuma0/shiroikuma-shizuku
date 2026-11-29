package af.shizuku.manager.shiroikuma

import af.shizuku.manager.shiroikuma.chrome.SkRole
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

/*
 * FORK: the menus of the Compose half of the app, as drop-ins for Material's `DropdownMenu` and
 * `DropdownMenuItem` (see ShiroikumaComposeWidgets.kt for how a screen takes them).
 *
 *  - the menu panel has the menu ground and a frame, since every surface of this theme is the
 *    ground and a panel without a frame cannot be seen;
 *  - an action row is an outlined pill spanning the full width of the menu, 1.25 dp, its icon
 *    inside at the left; a › at its right end when it opens something; frame, icon and label red
 *    when it deletes; at 38 % when disabled;
 *  - a toggle row (`checked` given) is plain, 36 dp, with the compact outlined switch at the right;
 *  - [MenuDivider] is the clear 1 dp darker-accent line between groups.
 *
 * Compose's own dropdown already uses the whole window height before it scrolls, so no offset is
 * needed for the no-scroll rule.
 */

private val ROW_FRAME = 1.25.dp
private val ROW_SIDE = 8.dp
private val ROW_GAP = 3.dp
private val ROW_INSET = 14.dp

/** Material's dropdown with the menu ground and a frame in the menu roles. */
@Composable
fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    val frame = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_BORDER_WIDTH).coerceAtLeast(1)
    androidx.compose.material3.DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        properties = properties,
        shape = RoundedCornerShape(ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_CORNER_RADIUS).dp),
        containerColor = skRole(SkRole.MENU_GROUND),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(frame.dp, skRole(SkRole.MENU_FRAME)),
        content = content,
    )
}

/**
 * A row of a menu.
 *
 * @param opens the row opens a screen, a dialog, a picker or a submenu: a › at its right end
 * @param destructive the row deletes: frame, icon and label in the delete red
 * @param checked not null makes this a toggle row: plain, with the outlined switch at its right
 * @param iconRole the role that colours the leading icon, by what the row does; the view role
 *   (the accent) when not given
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors? = null,
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    opens: Boolean = false,
    destructive: Boolean = false,
    checked: Boolean? = null,
    iconRole: SkRole? = null,
) {
    fun Color.shown() = if (enabled) this else skDisabled()
    val delete = skRole(SkRole.DELETE)
    val label = (if (destructive) delete else skRole(SkRole.MENU_LABEL)).shown()
    val frame = (if (destructive) delete else skRole(SkRole.MENU_ROW_FRAME)).shown()
    val icon = (if (destructive) delete else skRole(iconRole ?: SkRole.ICON_VIEW)).shown()
    val toggle = checked != null

    val outer =
        modifier
            .fillMaxWidth()
            .sizeIn(minWidth = 112.dp, maxWidth = 320.dp)
            .padding(horizontal = ROW_SIDE, vertical = if (toggle) 0.dp else ROW_GAP)
    val shaped =
        if (toggle) {
            outer.height(36.dp)
        } else {
            outer.heightIn(min = 42.dp).clip(CircleShape).border(ROW_FRAME, frame, CircleShape)
        }
    Row(
        modifier =
            shaped
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = frame),
                    enabled = enabled,
                    role = if (toggle) Role.Switch else Role.Button,
                    onClick = onClick,
                ).padding(horizontal = ROW_INSET),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides icon) { leadingIcon() }
            Spacer(Modifier.width(12.dp))
        }
        CompositionLocalProvider(LocalContentColor provides label) {
            Box(Modifier.weight(1f)) {
                ProvideTextStyle(
                    MaterialTheme.typography.bodyLarge.merge(LocalTextStyle.current).copy(fontWeight = FontWeight.Normal),
                ) { text() }
            }
            if (trailingIcon != null) {
                Spacer(Modifier.width(8.dp))
                trailingIcon()
            }
        }
        if (checked != null) {
            // the label stops 8 dp short of the switch
            Spacer(Modifier.width(8.dp))
            Switch(checked = checked, onCheckedChange = null, enabled = enabled, compact = true)
        } else if (opens) {
            Spacer(Modifier.width(8.dp))
            // the › stays in the row's own colour, not the icon's
            Canvas(Modifier.size(14.dp)) {
                val stroke = 1.75.dp.toPx()
                val w = size.width
                val h = size.height
                drawLine(label, Offset(w * 0.36f, h * 0.18f), Offset(w * 0.68f, h * 0.5f), stroke, StrokeCap.Round)
                drawLine(label, Offset(w * 0.68f, h * 0.5f), Offset(w * 0.36f, h * 0.82f), stroke, StrokeCap.Round)
            }
        }
    }
}

/** The line between two groups of a menu: 1 dp, the darker accent, its ends on the pill edges. */
@Composable
fun MenuDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = ROW_SIDE, vertical = 4.dp)
            .height(1.dp)
            .background(skRole(SkRole.MENU_DIVIDER)),
    )
}
