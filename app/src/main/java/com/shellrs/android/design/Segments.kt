package com.shellrs.android.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * Two to four that exclude each other, chosen at once; each may say [count] how many are under it.
 * More than fit slide.
 */
@Composable
fun <T> Segments(
    values: List<T>,
    chosen: T,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    count: ((T) -> Int)? = null,
    label: @Composable (T) -> String,
) {
    val colors = Theme.colors
    val shape = RoundedCornerShape(Radius.md)
    BoxWithConstraints(modifier.fillMaxWidth().clip(shape).background(colors.surface).border(1.dp, colors.line, shape)) {
        val density = LocalDensity.current
        val room = with(density) { (maxWidth - 6.dp).roundToPx() }
        val gap = with(density) { Space.x2.roundToPx() }
        Layout(
            content = {
                for (value in values) {
                    Segment(label(value), count?.invoke(value), here = value == chosen) { onChoose(value) }
                }
            },
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(3.dp).selectableGroup(),
        ) { measurables, _ ->
            // As wide as each other where that is wide enough for all; else each with its share of what is left.
            val own = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
            val free = room - gap * (own.size - 1)
            val even = free / own.size
            val more = ((free - own.sum()) / own.size).coerceAtLeast(0)
            val placed = measurables.mapIndexed { index, it ->
                val width = if (own.all { each -> each <= even }) even else own[index] + more
                it.measure(Constraints.fixedWidth(width))
            }
            layout(placed.sumOf { it.width } + gap * (placed.size - 1), placed.maxOf { it.height }) {
                var x = 0
                for (each in placed) {
                    each.placeRelative(x, 0)
                    x += each.width + gap
                }
            }
        }
    }
}

@Composable
private fun Segment(label: String, count: Int?, here: Boolean, onClick: () -> Unit) {
    val colors = Theme.colors
    Row(
        Modifier
            .semantics { selected = here }
            .pressable(radius = Radius.sm, resting = if (here) colors.selected else Color.Unspecified, role = Role.Tab, onClick = onClick)
            .heightIn(min = 38.dp)
            .padding(horizontal = if (count == null) Space.x12 else Space.x4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x4, Alignment.CenterHorizontally),
    ) {
        Text(label, style = if (here) Type.button else Type.body, color = if (here) colors.text else colors.textSoft, maxLines = 1)
        if (count != null) {
            Text("$count", style = Type.dataSm, color = colors.textMuted, maxLines = 1)
        }
        if (here) {
            Cursor(height = 14)
        }
    }
}

/** One of [values], from a menu under it: it says which. [title] is what it chooses, for TalkBack. */
@Composable
fun <T> ChoiceButton(
    values: List<T>,
    chosen: T,
    title: String,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (T) -> String,
) {
    var open by remember { mutableStateOf(false) }
    val colors = Theme.colors
    val said = label(chosen)
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = title
                    stateDescription = said
                }
                .pressable(resting = if (open) colors.selected else Color.Unspecified, role = Role.DropdownList) { open = true }
                .border(1.dp, colors.line, RoundedCornerShape(Radius.md))
                .heightIn(min = Dimens.touch)
                .padding(horizontal = Space.x12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x8),
        ) {
            Text(said, Modifier.weight(1f), style = Type.note, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LucideIcon(Lucide.CHEVRON_DOWN, null, size = 16.dp, tint = colors.textMuted, weight = Weight.STRONG)
        }
        FloatingMenu(open, { open = false }) {
            for (value in values) {
                MenuChoice(label(value), chosen = value == chosen) {
                    open = false
                    onChoose(value)
                }
            }
        }
    }
}

/** One of several to choose from in a menu, a check after the one that is; [note] says more of it. */
@Composable
fun MenuChoice(text: String, chosen: Boolean, note: String? = null, icon: Lucide? = null, mono: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = Theme.colors
    MenuRow(Modifier.semantics { selected = chosen }, enabled = enabled, onClick = onClick) {
        if (icon != null) {
            LucideIcon(icon, null, tint = colors.text)
        }
        Column(Modifier.weight(1f).padding(vertical = if (note == null) 0.dp else Space.x8), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(text, style = if (mono) Type.dataLg else Type.body, color = colors.text)
            if (note != null) {
                Text(note, style = Type.note, color = colors.textMuted)
            }
        }
        if (chosen) {
            LucideIcon(Lucide.CHECK, null, size = 18.dp, tint = colors.accent, weight = Weight.STRONG)
        }
    }
}

/** What those under it in a menu are. */
@Composable
fun MenuHeading(text: String) {
    Text(
        text,
        Modifier.semantics { heading() }.padding(start = Space.x16 + Space.x2, end = Space.x16, top = Space.x8, bottom = Space.x4),
        style = Type.section,
        color = Theme.colors.textMuted,
    )
}
