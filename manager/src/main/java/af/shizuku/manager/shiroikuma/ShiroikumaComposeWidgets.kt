package af.shizuku.manager.shiroikuma

import af.shizuku.core.ui.compose.AppThemeOverride
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.chrome.SkRoles
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FloatingActionButtonElevation
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/*
 * FORK: the black-yellow widgets of the COMPOSE half of the app.
 *
 * Every composable here has the name and the parameters of the Material one it stands in for, so a
 * screen takes it by changing one import line and nothing else — the fork is rebased onto every
 * upstream commit, and an import is the smallest diff there is. A file that star-imports
 * `androidx.compose.material3.*` adds an explicit import of the fork's name, which wins over the
 * star.
 *
 *  - an action is a PILL: fully round, a frame, the ground showing through, never filled. `Button`,
 *    `FilledTonalButton` and `ElevatedButton` — what upstream drew filled — are the MAIN pill
 *    (3 dp, bold); `OutlinedButton` and `TextButton` the regular one (1.25 dp, normal). A disabled
 *    pill keeps its shape at 38 %. `destructive` lends the delete red to frame and label;
 *  - a switch is an outlined pill with a solid dot: right and SWITCH_ON when on, left and
 *    SWITCH_OFF when off. Never filled;
 *  - a check box stays a selection mark, in the mark roles;
 *  - a floating button is an outlined ring;
 *  - a dialog has the dialog roles and a frame; the button of its confirm slot is the main pill.
 *
 * The menu rows are in ShiroikumaComposeMenus.kt. Every colour is a role of [SkRoles]; none is
 * written here.
 */

/** The colour [role] has now. A screen built from older colours is recreated when it is resumed. */
@Composable
@ReadOnlyComposable
internal fun skRole(role: SkRole): Color = Color(SkRoles[role])

internal fun Color.skDisabled(): Color = copy(alpha = alpha * 0.38f)

private val MAIN_FRAME = 3.dp
private val REGULAR_FRAME = 1.25.dp

/** Set inside a dialog: its buttons take the dialog's button roles */
private val LocalSkInDialog = compositionLocalOf { false }

/** Set inside a dialog's confirm slot: the button there is the main action of the dialog */
private val LocalSkDialogConfirm = compositionLocalOf { false }

@Composable
private fun Pill(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    main: Boolean,
    destructive: Boolean,
    lent: Color,
    contentPadding: PaddingValues,
    interactionSource: MutableInteractionSource?,
    content: @Composable RowScope.() -> Unit,
) {
    val inDialog = LocalSkInDialog.current
    val heavy = main || LocalSkDialogConfirm.current
    val frame =
        when {
            destructive -> skRole(if (inDialog) SkRole.DIALOG_DELETE else SkRole.DELETE)
            lent.isSpecified -> lent
            else -> skRole(if (inDialog) SkRole.DIALOG_BUTTON_FRAME else SkRole.PILL_FRAME)
        }
    val label =
        when {
            destructive || lent.isSpecified -> frame
            else -> skRole(if (inDialog) SkRole.DIALOG_BUTTON_TEXT else SkRole.PILL_TEXT)
        }
    val ground = skRole(SkRole.PILL_GROUND)
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = CircleShape,
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = ground,
                contentColor = label,
                disabledContainerColor = ground,
                disabledContentColor = label.skDisabled(),
            ),
        elevation = null,
        border = BorderStroke(if (heavy) MAIN_FRAME else REGULAR_FRAME, if (enabled) frame else frame.skDisabled()),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    ) {
        val row = this
        // a button inside this one's content (there is none) would not inherit the confirm weight
        CompositionLocalProvider(LocalSkDialogConfirm provides false) {
            ProvideTextStyle(LocalTextStyle.current.copy(fontWeight = if (heavy) FontWeight.Bold else FontWeight.Normal)) {
                row.content()
            }
        }
    }
}

/** A colour the call site gave an outlined or text button: the pill lends it to frame and label */
private fun lentBy(colors: ButtonColors?): Color = colors?.contentColor ?: Color.Unspecified

/** The main pill. [shape], [colors], [elevation] and [border] are accepted for the call sites and not used. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    destructive: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = Pill(onClick, modifier, enabled, main = true, destructive, Color.Unspecified, contentPadding, interactionSource, content)

@Suppress("UNUSED_PARAMETER")
@Composable
fun FilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    destructive: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = Pill(onClick, modifier, enabled, main = true, destructive, Color.Unspecified, contentPadding, interactionSource, content)

@Suppress("UNUSED_PARAMETER")
@Composable
fun ElevatedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    destructive: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = Pill(onClick, modifier, enabled, main = true, destructive, Color.Unspecified, contentPadding, interactionSource, content)

/** The regular pill. A content colour given through [colors] is lent to frame and label. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    destructive: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = Pill(onClick, modifier, enabled, main = false, destructive, lentBy(colors), contentPadding, interactionSource, content)

/** The regular pill: a bare-text button does not exist in this theme. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    destructive: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = Pill(onClick, modifier, enabled, main = false, destructive, lentBy(colors), contentPadding, interactionSource, content)

/**
 * The outlined switch: 52 × 28 dp (44 × 24 when [compact], for a menu row), a 2 dp round outline
 * and a solid dot 46 % of its height — right and SWITCH_ON when on, left and SWITCH_OFF when off,
 * travelling in 180 ms. [thumbContent] and [colors] are accepted for the call sites and not drawn.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors? = null,
    interactionSource: MutableInteractionSource? = null,
    compact: Boolean = false,
) {
    val position by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = LinearOutSlowInEasing),
        label = "skSwitch",
    )
    val mixed = lerp(skRole(SkRole.SWITCH_OFF), skRole(SkRole.SWITCH_ON), position)
    val ink = if (enabled) mixed else mixed.skDisabled()
    val toggle =
        if (onCheckedChange != null) {
            Modifier.toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
        } else {
            Modifier
        }
    Canvas(
        modifier
            .then(toggle)
            .size(width = if (compact) 44.dp else 52.dp, height = if (compact) 24.dp else 28.dp),
    ) {
        val stroke = 2.dp.toPx()
        val h = size.height
        val w = size.width
        drawRoundRect(
            color = ink,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(w - stroke, h - stroke),
            cornerRadius = CornerRadius((h - stroke) / 2f),
            style = Stroke(width = stroke),
        )
        val radius = h * 0.46f / 2f
        // the same gap all round: the dot's centre sits half a track height from either end
        val from = h / 2f
        val to = w - h / 2f
        drawCircle(color = ink, radius = radius, center = Offset(from + (to - from) * position, h / 2f))
    }
}

/** A selection mark, not a switch: Material's check box in the mark roles. */
@Composable
fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: CheckboxColors? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val on = skRole(if (LocalSkInDialog.current) SkRole.DIALOG_MARK else SkRole.MARK_ON)
    val off = skRole(SkRole.MARK_OFF)
    androidx.compose.material3.Checkbox(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors =
            colors ?: CheckboxDefaults.colors(
                checkedColor = on,
                uncheckedColor = off,
                checkmarkColor = skRole(SkRole.ON_ACCENT),
                disabledCheckedColor = on.skDisabled(),
                disabledUncheckedColor = off.skDisabled(),
            ),
        interactionSource = interactionSource,
    )
}

/**
 * The floating button: an outlined ring, never filled. [shape], the two colours and [elevation]
 * are accepted for the call sites and not used.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun FloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = 56.dp, minHeight = 56.dp),
        shape = CircleShape,
        color = skRole(SkRole.FAB_GROUND),
        contentColor = skRole(SkRole.FAB_ICON),
        border = BorderStroke(REGULAR_FRAME, skRole(SkRole.FAB_FRAME)),
        interactionSource = interactionSource,
    ) {
        Box(Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 56.dp), contentAlignment = Alignment.Center) { content() }
    }
}

/**
 * The house dialog in Compose: the dialog ground with its frame, title and text in their roles.
 * The button of the confirm slot is the main pill, the one of the dismiss slot a regular pill.
 * The four colours and [tonalElevation] are accepted for the call sites; a colour that is given
 * wins over its role.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape? = null,
    containerColor: Color = Color.Unspecified,
    iconContentColor: Color = Color.Unspecified,
    titleContentColor: Color = Color.Unspecified,
    textContentColor: Color = Color.Unspecified,
    tonalElevation: androidx.compose.ui.unit.Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
) {
    val context = LocalContext.current
    // the panel's frame and corner are the knobs the View dialogs read (ShiroikumaDialogs)
    val frame = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_BORDER_WIDTH).coerceAtLeast(1)
    val panel = shape ?: RoundedCornerShape(ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_CORNER_RADIUS).dp)
    val dismiss: (@Composable () -> Unit)? =
        if (dismissButton != null) {
            { CompositionLocalProvider(LocalSkInDialog provides true) { dismissButton() } }
        } else {
            null
        }
    val body: (@Composable () -> Unit)? =
        if (text != null) {
            { CompositionLocalProvider(LocalSkInDialog provides true) { text() } }
        } else {
            null
        }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            CompositionLocalProvider(LocalSkInDialog provides true, LocalSkDialogConfirm provides true) { confirmButton() }
        },
        modifier = modifier.border(frame.dp, skRole(SkRole.DIALOG_FRAME), panel),
        dismissButton = dismiss,
        icon = icon,
        title = title,
        text = body,
        shape = panel,
        containerColor = if (containerColor.isSpecified) containerColor else skRole(SkRole.DIALOG_GROUND),
        iconContentColor = if (iconContentColor.isSpecified) iconContentColor else skRole(SkRole.DIALOG_TITLE),
        titleContentColor = if (titleContentColor.isSpecified) titleContentColor else skRole(SkRole.DIALOG_TITLE),
        textContentColor = if (textContentColor.isSpecified) textContentColor else skRole(SkRole.DIALOG_TEXT),
        tonalElevation = 0.dp,
        properties = properties,
    )
}

/** Wires the fork's pill into the one button composable that lives in `core:ui`. */
object ShiroikumaComposeWidgets {
    fun install() {
        AppThemeOverride.buttonOverride = { onClick, modifier, enabled, interactionSource, contentPadding, content ->
            Button(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                contentPadding = contentPadding,
                interactionSource = interactionSource,
                content = content,
            )
        }
    }
}
