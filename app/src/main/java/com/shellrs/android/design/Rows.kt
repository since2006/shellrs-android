package com.shellrs.android.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Deeper in a tree than this, a row goes no further in. */
const val DEEPEST = 3

private val INDENT = 25.dp

/** How far in a row at [depth] is, and the lines from what it is in to it. */
@Composable
fun Modifier.inTree(depth: Int): Modifier {
    val line = Theme.colors.line
    val steps = depth.coerceAtMost(DEEPEST)
    return drawBehind {
        repeat(steps) { step ->
            val x = (24.dp + INDENT * step).toPx() + 0.5.dp.toPx()
            drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
    }.padding(start = Space.x4 + INDENT * steps, end = Space.x8)
}

/** What folds away what is under it: its [name], and how many that is, with [end] after them. */
@Composable
fun FoldLine(name: String, count: Int, open: Boolean, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit = {}) {
    val colors = Theme.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.rowCompact)
            .padding(horizontal = Space.x12, vertical = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x8),
    ) {
        FoldMark(open)
        Text(name, style = Type.button, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("$count", style = Type.data, color = colors.textMuted)
        end()
    }
}

/** Down while what is under it shows, else to the right. */
@Composable
fun FoldMark(open: Boolean) {
    val turn by animateFloatAsState(if (open) 90f else 0f, tween(PRESS_MILLIS), label = "fold")
    LucideIcon(Lucide.CHEVRON_RIGHT, null, Modifier.rotate(turn), size = 18.dp, tint = Theme.colors.textMuted, weight = Weight.STRONG)
}

/** Says to TalkBack whether what a row folds is [open], and lets it fold or open it. */
fun Modifier.folds(open: Boolean, onFold: () -> Unit): Modifier = semantics {
    val turn = {
        onFold()
        true
    }
    if (open) collapse(action = turn) else expand(action = turn)
}

/** How something does, in a colour: what it says is said beside it in words. */
@Composable
fun StatusDot(color: Color) {
    Box(Modifier.size(8.dp).background(color, CircleShape))
}
