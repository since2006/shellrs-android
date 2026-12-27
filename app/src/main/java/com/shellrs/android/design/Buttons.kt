package com.shellrs.android.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shellrs.android.app.copyText
import kotlinx.coroutines.delay

/** What a button is for: at most one [PRIMARY] on a page; [DANGER] only in a dialog that asks first. */
enum class ButtonKind { PRIMARY, SECONDARY, PLAIN, DANGER }

/** A button that says what it does: 连接, 保存, 删除. */
@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PRIMARY,
    icon: Lucide? = null,
    enabled: Boolean = true,
    /** It is at it: a wheel turns in its icon's place, and it takes no other tap. */
    busy: Boolean = false,
) {
    val colors = Theme.colors
    val words = when (kind) {
        ButtonKind.PRIMARY -> colors.onAccent
        ButtonKind.SECONDARY -> colors.text
        ButtonKind.PLAIN -> colors.accent
        ButtonKind.DANGER -> colors.onDanger
    }
    val fill = when (kind) {
        ButtonKind.PRIMARY -> colors.accent
        ButtonKind.SECONDARY -> colors.chrome
        ButtonKind.PLAIN -> Color.Unspecified
        ButtonKind.DANGER -> colors.dangerFill
    }
    val pressed = when (kind) {
        ButtonKind.PRIMARY, ButtonKind.DANGER -> words.copy(alpha = 0.16f).compositeOver(fill)
        else -> colors.selected
    }
    Row(
        modifier
            .alpha(if (enabled) 1f else Opacity.disabled)
            .pressable(resting = fill, pressed = pressed, enabled = enabled && !busy, onClick = onClick)
            .then(
                if (kind == ButtonKind.SECONDARY) {
                    Modifier.border(1.dp, colors.line, RoundedCornerShape(Radius.md))
                } else {
                    Modifier
                },
            )
            .heightIn(min = Dimens.touch)
            .padding(horizontal = if (kind == ButtonKind.PLAIN) Space.x8 else Space.x20, vertical = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x8, Alignment.CenterHorizontally),
    ) {
        if (busy) {
            Wheel(18.dp, words)
        } else if (icon != null) {
            LucideIcon(icon, null, size = 18.dp, tint = words, weight = Weight.STRONG)
        }
        Text(text, style = Type.button, color = words, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Says what an icon alone in [content] is, to a finger held on it or a mouse over it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Tooltip(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = Theme.colors
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            PlainTooltip(
                shape = RoundedCornerShape(Radius.sm),
                containerColor = colors.text,
                contentColor = colors.bg,
            ) { Text(label, style = Type.note) }
        },
        state = rememberTooltipState(),
        modifier = modifier,
        content = content,
    )
}

/** A button that is an icon alone: [label] says what it does to TalkBack, and to a finger held on it. */
@Composable
fun IconAction(
    icon: Lucide,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** What it controls is showing. */
    on: Boolean = false,
    enabled: Boolean = true,
    size: Dp = Dimens.iconLg,
) {
    val colors = Theme.colors
    Tooltip(label, modifier) {
        Box(
            Modifier
                .alpha(if (enabled) 1f else Opacity.disabled)
                .pressable(enabled = enabled, onClick = onClick)
                .size(Dimens.touch),
            contentAlignment = Alignment.Center,
        ) {
            LucideIcon(icon, label, size = size, tint = if (on) colors.accent else colors.textSoft)
        }
    }
}

/** Something is on its way. */
@Composable
fun Wheel(size: Dp = 20.dp, color: Color = Theme.colors.accent) {
    CircularProgressIndicator(Modifier.size(size), color = color, trackColor = Color.Transparent, strokeWidth = 2.dp)
}

/** Copies [text]: a check in place of its icon says it did. */
@Composable
fun CopyAction(label: String, text: String?, size: Dp = Dimens.icon) {
    val context = LocalContext.current
    var copied by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied > 0) {
            shown = true
            delay(1500)
            shown = false
        }
    }
    IconAction(
        if (shown) Lucide.CHECK else Lucide.COPY,
        label,
        {
            if (text != null) {
                copyText(context, text)
                copied++
            }
        },
        on = shown,
        enabled = text != null,
        size = size,
    )
}

/** An icon that opens a menu beside itself. */
@Composable
fun IconMenu(
    icon: Lucide,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = Dimens.icon,
    enabled: Boolean = true,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconAction(icon, label, { open = true }, enabled = enabled, size = size)
        FloatingMenu(open, { open = false }) { content { open = false } }
    }
}

/** Whether something is on, drawn alone: the row it ends takes the tap and says it to TalkBack. */
@Composable
fun ToggleMark(on: Boolean, modifier: Modifier = Modifier) {
    val colors = Theme.colors
    val fill by animateColorAsState(if (on) colors.accent else colors.accent.copy(alpha = 0f), tween(PRESS_MILLIS), label = "track")
    val edge by animateColorAsState(if (on) colors.accent else colors.control, tween(PRESS_MILLIS), label = "edge")
    val knob by animateColorAsState(if (on) colors.onAccent else colors.control, tween(PRESS_MILLIS), label = "knob")
    val at by animateDpAsState(if (on) 24.dp else 4.dp, tween(PRESS_MILLIS), label = "at")
    Box(
        modifier
            .size(48.dp, 28.dp)
            .background(fill, CircleShape)
            .border(1.dp, edge, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = at).size(20.dp).background(knob, CircleShape))
    }
}

/** Whether one of several is chosen, drawn alone, as [ToggleMark]. */
@Composable
fun CheckMark(on: Boolean, modifier: Modifier = Modifier) {
    val colors = Theme.colors
    Box(
        modifier
            .size(22.dp)
            .then(if (on) Modifier.background(colors.accent, CircleShape) else Modifier.border(1.5.dp, colors.control, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (on) {
            LucideIcon(Lucide.CHECK, null, size = 15.dp, tint = colors.onAccent, weight = 3f)
        }
    }
}
