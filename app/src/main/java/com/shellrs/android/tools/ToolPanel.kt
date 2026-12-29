package com.shellrs.android.tools

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.DragScope
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import kotlin.math.abs
import kotlin.math.roundToInt

/** Less room than this under the terminal's bar has no half: a phone on its side. */
private const val LEAST_TO_HALVE = 420f

/** How high the panel is half up, of [room] under the terminal's bar: the terminal keeps the rest. All of it where there is too little to halve. */
fun halfPanel(room: Dp): Dp = if (room.value < LEAST_TO_HALVE) room - Space.x8 else room * 0.62f

private const val MOVE_MILLIS = 240

/** How high the panel stands, in pixels: where the finger pulls it, or moving by itself to where it goes, one at a time. */
private class PanelHeight : DraggableState, DragScope {
    var up by mutableFloatStateOf(0f)
        private set

    /** As high as it can be pulled. */
    var top = 0f

    private val moves = MutatorMutex()

    suspend fun moveTo(height: Float) = moves.mutate {
        animate(up, height, animationSpec = tween(MOVE_MILLIS, easing = EaseOut)) { at, _ -> up = at }
    }

    override suspend fun drag(dragPriority: MutatePriority, block: suspend DragScope.() -> Unit) =
        moves.mutate(dragPriority) { block() }

    override fun dragBy(pixels: Float) = dispatchRawDelta(pixels)

    /** At once: left for later, the last pull would come after the finger is off, and stop the panel on its way. */
    override fun dispatchRawDelta(delta: Float) {
        up = (up - delta).coerceIn(0f, top)
    }
}

/**
 * The tools of a terminal, drawn up from under it where the window has no room beside it: a handle,
 * what is in [head], which moves the panel too, and [content]. Half up, the terminal is in sight
 * above; pulled up it takes all the room under the terminal's bar, and pulled down it goes. It opens
 * half up if [half]; typing into it takes the whole height, [crowded] without the handle and the
 * head. The system's back puts it away. [onFull] hears whether it leaves nothing of the terminal in
 * sight. On its way out, [leaving], it stays as it is: a keyboard coming up then is the terminal's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolPanel(
    half: Boolean,
    leaving: Boolean,
    crowded: Boolean,
    onClose: () -> Unit,
    onFull: (Boolean) -> Unit,
    head: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    BackHandler(enabled = !leaving, onBack = onClose)
    val close by rememberUpdatedState(onClose)
    var full by rememberSaveable { mutableStateOf(!half) }
    val keyboardUp = WindowInsets.isImeVisible
    var typing by remember { mutableStateOf(keyboardUp) }
    if (!leaving && typing != keyboardUp) {
        typing = keyboardUp
    }
    BoxWithConstraints(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
        val density = LocalDensity.current
        val top = with(density) { (if (crowded) maxHeight else maxHeight - Space.x8).toPx() }
        val middle = with(density) { halfPanel(maxHeight).toPx() }
        val height = remember { PanelHeight() }
        height.top = top
        val rest = if (full || typing) top else middle
        LaunchedEffect(rest == top, leaving) { if (!leaving) onFull(rest == top) }
        LaunchedEffect(rest, leaving) { if (!leaving) height.moveTo(rest) }
        val shape = RoundedCornerShape(topStart = Radius.xl, topEnd = Radius.xl)
        val colors = Theme.colors
        Column(
            Modifier
                .fillMaxWidth()
                // Laid out for where it rests, however far down it is pulled: only cut off.
                .layout { measurable, constraints ->
                    val shown = height.up.roundToInt()
                    val tall = shown.coerceAtLeast(middle.roundToInt())
                    val placeable = measurable.measure(constraints.copy(minHeight = tall, maxHeight = tall))
                    layout(placeable.width, shown) { placeable.place(0, 0) }
                }
                .clip(shape)
                .background(colors.chrome)
                // Nothing touched here is the terminal's under it.
                .pointerInput(Unit) {}
                .topEdge(),
        ) {
            Column(
                Modifier.draggable(height, Orientation.Vertical, onDragStopped = { speed ->
                    val going = height.up - speed * 0.12f
                    val to = listOf(0f, middle, top).minBy { abs(it - going) }
                    if (to == 0f) {
                        height.moveTo(0f)
                        close()
                    } else {
                        full = to == top
                        // Typed into, it has the whole height.
                        height.moveTo(if (typing) top else to)
                    }
                }),
            ) {
                if (!crowded) {
                    Handle(onTap = { full = !full }, onClose)
                    head()
                }
            }
            // Its top is not the window's.
            Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) { content() }
        }
    }
}

/** What the panel is pulled by; a tap puts it half or all the way up. */
@Composable
private fun Handle(onTap: () -> Unit, onClose: () -> Unit) {
    val name = stringResource(R.string.tools)
    Box(
        Modifier
            .fillMaxWidth()
            .height(18.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(R.string.tools_resize),
                onClick = onTap,
            )
            .semantics {
                contentDescription = name
                dismiss {
                    onClose()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp, 4.dp).background(Theme.colors.control, CircleShape))
    }
}

/** The line along the panel's rounded top: its sides are the window's. */
@Composable
private fun Modifier.topEdge(): Modifier {
    val line = Theme.colors.line
    return drawWithContent {
        drawContent()
        val wide = 1.dp.toPx()
        val round = Radius.xl.toPx()
        drawRoundRect(
            line,
            topLeft = Offset(-wide / 2, wide / 2),
            size = Size(size.width + wide, size.height + 2 * round),
            cornerRadius = CornerRadius(round),
            style = Stroke(wide),
        )
    }
}
