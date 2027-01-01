package af.shizuku.manager.shiroikuma.files

import af.shizuku.manager.shiroikuma.ShiroikumaUiPrefs
import af.shizuku.manager.shiroikuma.chrome.SkRole
import af.shizuku.manager.shiroikuma.skRole
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// The few widgets the file dialog is made of, in the measures it was approved with: the app's own drop-ins
// (ShiroikumaComposeWidgets.kt) keep Material's paddings, which are larger.

internal fun skPillShape(): Shape = CircleShape

internal fun Modifier.skPillFrame(main: Boolean, color: Color, shape: Shape): Modifier = border(if (main) 3.dp else 1.25.dp, color, shape)

@Composable
internal fun SkPill(
    label: String,
    modifier: Modifier = Modifier,
    main: Boolean = false,
    opens: Boolean = false,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
    textSize: TextUnit = 15.sp,
    onClick: () -> Unit,
) {
    val ink = skRole(if (destructive) SkRole.DELETE else SkRole.PILL_TEXT)
    val shape = skPillShape()
    Row(
        modifier.alpha(if (enabled) 1f else 0.38f).clip(shape).background(skRole(SkRole.PILL_GROUND))
            .skPillFrame(main, skRole(if (destructive) SkRole.DELETE else SkRole.PILL_FRAME), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            val size = with(LocalDensity.current) { (textSize * 1.25f).toDp() }.coerceAtLeast(18.dp)
            Icon(icon, null, tint = iconTint ?: ink, modifier = Modifier.size(size))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = ink, fontSize = textSize, fontWeight = if (main) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (opens) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = ink, modifier = Modifier.padding(start = 4.dp).size(20.dp))
    }
}

/** A small question over the file dialog; the main button comes last in [buttons]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SkDialog(
    onDismiss: () -> Unit,
    title: String,
    icon: ImageVector,
    iconTint: Color,
    wide: Boolean = false,
    warns: Boolean = false,
    buttons: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    val edge = skRole(if (warns) SkRole.ERROR else SkRole.DIALOG_FRAME)
    val shape = RoundedCornerShape(ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_CORNER_RADIUS).dp)
    val frame = ShiroikumaUiPrefs.getInt(context, ShiroikumaUiPrefs.KEY_BORDER_WIDTH).coerceAtLeast(1).dp
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = !wide)) {
        Column(
            (if (wide) Modifier.padding(horizontal = 16.dp).widthIn(max = 560.dp) else Modifier)
                .fillMaxWidth().clip(shape).background(skRole(SkRole.DIALOG_GROUND)).border(frame, edge, shape).padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(title, color = skRole(if (warns) SkRole.ERROR else SkRole.DIALOG_TITLE), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            CompositionLocalProvider(LocalContentColor provides skRole(SkRole.DIALOG_TEXT)) { content() }
            FlowRow(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
        }
    }
}

@Composable
internal fun SkTextField(value: String, onChange: (String) -> Unit, singleLine: Boolean = false, hint: String = "") {
    Box(Modifier.fillMaxWidth().border(1.25.dp, skRole(SkRole.FIELD_FRAME), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (value.isEmpty() && hint.isNotEmpty()) Text(hint, color = skRole(SkRole.NOTE), fontSize = 15.sp)
        BasicTextField(
            value, onChange, Modifier.fillMaxWidth(), singleLine = singleLine,
            textStyle = TextStyle(color = skRole(SkRole.FIELD_TEXT), fontSize = 15.sp), cursorBrush = SolidColor(skRole(SkRole.FIELD_TEXT)),
        )
    }
}
