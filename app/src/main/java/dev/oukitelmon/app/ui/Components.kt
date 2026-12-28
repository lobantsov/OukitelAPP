package dev.oukitelmon.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

val GroupRadius = 22.dp
val ScreenMargin = 16.dp
private val RowPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)

/** Side-by-side layouts stack above this font scale, so large text is never squeezed. */
@Composable
fun isLargeText(): Boolean = LocalDensity.current.fontScale > 1.3f

/** Inset group of rows with an optional header above and an explanation below. */
@Composable
fun Group(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        header?.let { GroupHeader(it) }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(GroupRadius)).background(AppTheme.colors.cell), content = content)
        footer?.let { Footnote(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) }
    }
}

@Composable
fun GroupHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = AppType.subhead.copy(fontWeight = AppType.headline.fontWeight), color = AppTheme.colors.secondaryLabel,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
fun Footnote(text: String, modifier: Modifier = Modifier, color: Color = AppTheme.colors.secondaryLabel) {
    Text(text, style = AppType.footnote, color = color, modifier = modifier)
}

@Composable
fun RowDivider(startInset: Dp = 16.dp) {
    HorizontalDivider(Modifier.padding(start = startInset, end = 16.dp), thickness = 0.5.dp, color = AppTheme.colors.separator)
}

@Composable
fun GroupRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun ValueRow(label: String, value: String) {
    GroupRow(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = AppType.body, color = AppTheme.colors.label, modifier = Modifier.weight(1f))
        Text(value, style = AppType.body, color = AppTheme.colors.secondaryLabel, textAlign = TextAlign.End)
    }
}

@Composable
fun ActionRow(text: String, onClick: () -> Unit, enabled: Boolean = true, destructive: Boolean = false) {
    val c = AppTheme.colors
    GroupRow(Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick).alpha(if (enabled) 1f else 0.4f)) {
        Text(text, style = AppType.body, color = if (destructive) c.redText else c.accentText)
    }
}

/** The whole row is the switch, for touch and for TalkBack alike. */
@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    GroupRow(Modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)) {
        leading?.invoke()
        Text(label, style = AppType.body, color = AppTheme.colors.label, modifier = Modifier.weight(1f))
        SwitchMark(checked, Modifier.alpha(if (enabled) 1f else 0.4f))
    }
}

@Composable
private fun SwitchMark(checked: Boolean, modifier: Modifier) {
    val c = AppTheme.colors
    val track by animateColorAsState(if (checked) c.green else c.fill, label = "track")
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, label = "thumb")
    Box(modifier.size(51.dp, 31.dp).clip(CircleShape).background(track), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset(x = x).size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}

/** Text field as a list row. The label stays visible while typing. */
@Composable
fun FieldRow(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val c = AppTheme.colors
    BasicTextField(
        value, onChange,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = AppType.body.copy(color = c.label),
        cursorBrush = SolidColor(c.accentFill),
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        decorationBox = { field ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = AppType.footnote, color = c.secondaryLabel)
                field()
            }
        },
    )
}

@Composable
fun <T> SegmentedControl(options: List<T>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, label: (T) -> String) {
    val c = AppTheme.colors
    Row(modifier.clip(CircleShape).background(c.fill).padding(2.dp).selectableGroup()) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).clip(CircleShape)
                    .background(if (on) c.accentFill else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onSelect(o) }
                    .heightIn(min = 40.dp).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o), style = AppType.subhead.copy(fontWeight = AppType.headline.fontWeight),
                    color = if (on) Color.White else c.label,
                )
            }
        }
    }
}

enum class ButtonKind { Prominent, Gray, Plain, Destructive }

@Composable
fun CapsuleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Prominent,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    val c = AppTheme.colors
    val back = when (kind) {
        ButtonKind.Prominent -> c.accentFill
        ButtonKind.Gray, ButtonKind.Destructive -> c.fill
        ButtonKind.Plain -> Color.Transparent
    }
    val front = when (kind) {
        ButtonKind.Prominent -> Color.White
        ButtonKind.Gray -> c.label
        ButtonKind.Plain -> c.accentText
        ButtonKind.Destructive -> c.redText
    }
    Box(
        modifier.clip(CircleShape)
            .background(if (enabled || busy) back else c.fill)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .heightIn(min = 50.dp).padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = text }, strokeWidth = 2.dp, color = front)
        } else {
            Text(text, style = AppType.headline, color = if (enabled) front else c.secondaryLabel, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun CircleIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Box(
        modifier.size(48.dp).padding(2.dp).floating(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, Modifier.size(22.dp), tint = c.label) }
}

/** The one look of everything that floats above the content: nearly opaque, hairline edge, soft shadow. */
@Composable
private fun Modifier.floating(shape: Shape): Modifier {
    val c = AppTheme.colors
    return shadow(10.dp, shape, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
        .clip(shape).background(c.elevated).border(0.5.dp, c.separator, shape)
}

/** Fades scrolled content out under the status bar and shows the small title once the large one is gone. */
@Composable
fun TopBar(title: String, collapsed: Boolean, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val c = AppTheme.colors
    Box(modifier.fillMaxWidth()) {
        AnimatedVisibility(collapsed, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to c.background, 0.8f to c.background, 1f to c.background.copy(alpha = 0f))))
        }
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                androidx.compose.animation.AnimatedVisibility(collapsed, enter = fadeIn(), exit = fadeOut()) {
                    Text(title, style = AppType.headline, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            actions()
        }
    }
}

class TabItem(val label: String, val icon: ImageVector)

@Composable
fun FloatingTabBar(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Row(modifier.widthIn(max = 280.dp).floating(CircleShape).padding(4.dp).selectableGroup()) {
        items.forEachIndexed { i, item ->
            val on = i == selected
            val tint = if (on) c.accentText else c.label
            Column(
                Modifier.weight(1f).clip(CircleShape)
                    .background(if (on) c.fill else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onSelect(i) }
                    .heightIn(min = 54.dp).padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(item.icon, null, Modifier.size(24.dp), tint = tint)
                Text(item.label, style = AppType.caption, color = tint, maxLines = 1)
            }
        }
    }
}

/** Confirmation of a step that can't be undone. */
@Composable
fun ConfirmAlert(title: String, message: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) { ConfirmAlertContent(title, message, action, onConfirm, onDismiss) }
}

@Composable
internal fun ConfirmAlertContent(title: String, message: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val c = AppTheme.colors
    Column(
        Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(32.dp)).background(c.elevated)
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = AppType.headline, color = c.label, modifier = Modifier.semantics { heading() })
            Text(message, style = AppType.subhead, color = c.secondaryLabel)
        }
        if (isLargeText()) {
            CapsuleButton(action, onConfirm, Modifier.fillMaxWidth(), ButtonKind.Destructive)
            CapsuleButton("Скасувати", onDismiss, Modifier.fillMaxWidth(), ButtonKind.Gray)
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CapsuleButton("Скасувати", onDismiss, Modifier.weight(1f), ButtonKind.Gray)
            CapsuleButton(action, onConfirm, Modifier.weight(1f), ButtonKind.Destructive)
        }
    }
}
