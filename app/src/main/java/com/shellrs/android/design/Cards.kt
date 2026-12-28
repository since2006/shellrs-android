package com.shellrs.android.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/** Rows that belong together, in a frame, a line between each two: `CardLine()`. */
@Composable
fun CardColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme.colors.chrome)
            .border(1.dp, Theme.colors.line, shape),
        content = content,
    )
}

@Composable
fun CardLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Theme.colors.line))
}

/**
 * A fact in a card: its name, and what it is at the row's end; under it when the text is large. One that [copies] is selected by
 * holding it; where either side may be [long], each has a line of its own once they do not fit on one.
 */
@Composable
fun FactRow(label: String, value: String, mono: Boolean = false, copies: Boolean = false, long: Boolean = false) {
    val name = @Composable { modifier: Modifier -> Text(label, modifier, style = Type.body, color = Theme.colors.text) }
    val said = @Composable { modifier: Modifier, align: TextAlign ->
        val text = @Composable { own: Modifier ->
            Text(value, own, style = if (mono) Type.dataLg else Type.body, color = Theme.colors.textMuted, textAlign = align)
        }
        if (copies) {
            SelectionContainer(modifier) { text(if (long) Modifier else Modifier.fillMaxWidth()) }
        } else {
            text(modifier)
        }
    }
    val frame = Modifier
        .fillMaxWidth()
        .semantics(mergeDescendants = true) {}
        .heightIn(min = Dimens.rowSetting)
        .padding(horizontal = Space.x16, vertical = Space.x12)
    if (largeText() || '\n' in value) {
        Column(frame, verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            name(Modifier)
            said(Modifier, TextAlign.Start)
        }
    } else if (long) {
        Layout({
            name(Modifier)
            Box { said(Modifier, TextAlign.Start) }
        }, frame) { (first, second), constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val gap = Space.x16.roundToPx()
            val beside = first.maxIntrinsicWidth(Constraints.Infinity) + gap + second.maxIntrinsicWidth(Constraints.Infinity) <= constraints.maxWidth
            val a = first.measure(loose)
            val b = second.measure(if (beside) loose.copy(maxWidth = constraints.maxWidth - gap - a.width) else loose)
            if (beside) {
                val height = maxOf(a.height, b.height, constraints.minHeight)
                layout(constraints.maxWidth, height) {
                    a.placeRelative(0, (height - a.height) / 2)
                    b.placeRelative(constraints.maxWidth - b.width, (height - b.height) / 2)
                }
            } else {
                val between = Space.x2.roundToPx()
                layout(constraints.maxWidth, maxOf(a.height + between + b.height, constraints.minHeight)) {
                    a.placeRelative(0, 0)
                    b.placeRelative(0, a.height + between)
                }
            }
        }
    } else {
        Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x16)) {
            name(Modifier)
            said(Modifier.weight(1f), TextAlign.End)
        }
    }
}

/** Something in a card that is on or off: a tap anywhere on the row switches it. */
@Composable
fun SwitchRow(label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else Opacity.disabled)
            .toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = Dimens.rowSetting)
            .padding(horizontal = Space.x16, vertical = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        Text(label, style = Type.body, color = Theme.colors.text, modifier = Modifier.weight(1f))
        ToggleMark(on)
    }
}

/** Something a card's row does: in the accent, or [danger]'s red for what deletes. */
@Composable
fun ActionRow(
    label: String,
    danger: Boolean = false,
    icon: Lucide? = null,
    enabled: Boolean = true,
    /** It is at it: a wheel turns at its end, and it takes no other tap. */
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val color = if (danger) Theme.colors.danger else Theme.colors.accent
    PressRow(onClick, enabled && !busy, dimmed = !enabled) {
        if (icon != null) {
            LucideIcon(icon, null, tint = color, weight = Weight.STRONG)
        }
        Text(label, style = Type.body, color = color, modifier = Modifier.weight(1f))
        if (busy) {
            Wheel()
        }
    }
}

/** A card's row that goes somewhere or does something: what is in it is its caller's. */
@Composable
fun PressRow(onClick: () -> Unit, enabled: Boolean = true, dimmed: Boolean = !enabled, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) Opacity.disabled else 1f)
            .pressable(radius = 0.dp, enabled = enabled, onClick = onClick)
            .heightIn(min = Dimens.rowSetting)
            .padding(horizontal = Space.x16, vertical = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
        content = content,
    )
}

/**
 * A card of readings: its [title] with [note] beside it, and how it is now at the end, marked when
 * [alert].
 */
@Composable
fun ReadingCard(
    title: String,
    note: String? = null,
    value: String? = null,
    alert: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Theme.colors
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.chrome)
            .border(1.dp, colors.line, shape)
            .padding(Space.x16),
        verticalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        Row(Modifier.semantics(mergeDescendants = true) { heading() }, horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
            Text(title, Modifier.alignByBaseline(), style = Type.itemStrong, color = colors.text, maxLines = 1)
            Text(
                note.orEmpty(),
                Modifier.alignByBaseline().weight(1f),
                style = Type.note,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (value != null) {
                if (alert) {
                    LucideIcon(Lucide.TRIANGLE_ALERT, null, Modifier.align(Alignment.CenterVertically), size = 14.dp, tint = colors.danger, weight = Weight.STRONG)
                }
                Text(value, Modifier.alignByBaseline(), style = Type.dataLg.copy(fontWeight = FontWeight.Bold), color = colors.text, maxLines = 1)
            }
        }
        content()
    }
}

/** A figure of a [FigureGrid]: its name, what it is, and whether it is worth a second look. */
class Figure(val name: String, val value: String, val alert: Boolean = false)

/** Figures side by side, their names over them: three in a row, one by itself, else two; three one under another when the text is large. */
@Composable
fun FigureGrid(vararg figures: Figure) {
    val columns = when (figures.size) {
        1 -> 1
        3 -> if (largeText()) 1 else 3
        else -> 2
    }
    val colors = Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Space.x12)) {
        for (row in figures.toList().chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                for (figure in row) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                        Text(figure.name, style = Type.note, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
                            Text(
                                figure.value,
                                Modifier.weight(1f, fill = false),
                                style = Type.dataLg,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (figure.alert) {
                                LucideIcon(Lucide.TRIANGLE_ALERT, null, size = 14.dp, tint = colors.warn, weight = Weight.STRONG)
                            }
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * A row of a [CardColumn] whose rows are a list's own: together they look like the one card, the
 * [first] and [last] with its corners.
 */
@Composable
fun Modifier.cardPart(first: Boolean, last: Boolean, fill: Color = Theme.colors.chrome): Modifier {
    val line = Theme.colors.line
    return clipToBounds().drawBehind {
        // The card goes on past the edges where there is more of it.
        val edge = 1.dp.toPx()
        val radius = CornerRadius(Radius.lg.toPx())
        val over = Radius.lg.toPx() * 2
        val top = if (first) 0f else -over
        val bottom = if (last) size.height else size.height + over
        drawRoundRect(fill, Offset(0f, top), Size(size.width, bottom - top), radius)
        drawRoundRect(line, Offset(edge / 2, top + edge / 2), Size(size.width - edge, bottom - top - edge), radius, Stroke(edge))
        if (!last) {
            drawRect(line, Offset(0f, size.height - edge), Size(size.width, edge))
        }
    }
}
