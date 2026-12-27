package com.shellrs.android.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.ConcurrentHashMap

/** How thick an icon's lines are, on its grid of 24: thicker where it is the one chosen. */
object Weight {
    const val NORMAL = 1.75f
    const val STRONG = 2f
    const val THIN = 1.5f
}

/** How long a press and a choice take to show. */
internal const val PRESS_MILLIS = 120

/** An icon in [tint], the colour of the words beside it. [label] is for one that stands alone. */
@Composable
fun LucideIcon(
    icon: Lucide,
    label: String?,
    modifier: Modifier = Modifier,
    size: Dp = Dimens.icon,
    tint: Color = Theme.colors.textSoft,
    weight: Float = Weight.NORMAL,
) {
    Image(
        remember(icon, weight) { icon.vector(weight) },
        contentDescription = label,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

/** A folder: with the marks of the hosts, the only icon that has a colour of its own. */
@Composable
fun FolderIcon(modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val colors = Theme.colors
    val icon = remember(colors) {
        ImageVector.Builder("folder", 24.dp, 24.dp, 24f, 24f).addPath(
            addPathNodes(Lucide.FOLDER.data),
            fill = SolidColor(colors.folder),
            stroke = SolidColor(colors.folderLine),
            strokeLineWidth = Weight.NORMAL,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
    }
    Image(icon, contentDescription = null, modifier = modifier.size(size))
}

private val vectors = ConcurrentHashMap<Pair<Lucide, Float>, ImageVector>()

/** The icon with lines [weight] thick. */
fun Lucide.vector(weight: Float = Weight.NORMAL): ImageVector = vectors.getOrPut(this to weight) {
    val black = SolidColor(Color.Black)
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes(data),
        fill = black.takeIf { solid },
        stroke = black.takeIf { !solid },
        strokeLineWidth = if (solid) 0f else weight,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
}

/**
 * The logo's cursor, after the name of where the user is: the only thing that says so, and used for
 * nothing else. What it says is said again to TalkBack, by `selected`. [height] is that of the words.
 */
@Composable
fun Cursor(modifier: Modifier = Modifier, height: Int = 15) {
    val tall = with(LocalDensity.current) { height.sp.toDp() }
    Box(modifier.size(Dimens.cursor, tall).background(Theme.colors.accent, CircleShape))
}

/**
 * Something pressed by touch: its background turns to [pressed] for as long as it is, instead of a
 * ripple; a keyboard's focus is a ring around it.
 */
@Composable
fun Modifier.pressable(
    radius: Dp = Radius.md,
    resting: Color = Color.Unspecified,
    pressed: Color = Theme.colors.selected,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    clickLabel: String? = null,
    holdLabel: String? = null,
    onHold: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val touches = remember { MutableInteractionSource() }
    val down by touches.collectIsPressedAsState()
    val focused by touches.collectIsFocusedAsState()
    // From the same colour unseen, not from a transparent black, which darkens on its way.
    val still = if (resting == Color.Unspecified) pressed.copy(alpha = 0f) else resting
    val fill by animateColorAsState(if (down) pressed else still, tween(PRESS_MILLIS), label = "press")
    return focusRing(focused, radius)
        .clip(RoundedCornerShape(radius))
        .background(fill)
        .combinedClickable(
            interactionSource = touches,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = clickLabel,
            onLongClickLabel = holdLabel,
            onLongClick = onHold,
            onClick = onClick,
        )
}

/** The ring around what has the focus, 2 wide and 2 clear of it. */
@Composable
fun Modifier.focusRing(focused: Boolean, radius: Dp, gap: Dp = 2.dp): Modifier {
    val color = Theme.colors.accent
    return drawWithContent {
        drawContent()
        if (focused) {
            val out = gap.toPx() + 1.dp.toPx()
            drawRoundRect(
                color,
                topLeft = Offset(-out, -out),
                size = Size(size.width + 2 * out, size.height + 2 * out),
                cornerRadius = CornerRadius(radius.toPx() + out),
                style = Stroke(2.dp.toPx()),
            )
        }
    }
}

/** What a part of a page is, over it. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Type.section,
        color = Theme.colors.textMuted,
        modifier = modifier.padding(start = Space.x4, end = Space.x4, bottom = Space.x6).semantics { heading() },
    )
}

/** Whether the system's text is so large that what stands side by side has to stack. */
@Composable
fun largeText(): Boolean = LocalDensity.current.fontScale > 1.3f
