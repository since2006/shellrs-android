package com.shellrs.android.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import sh.calvin.reorderable.ReorderableColumn
import sh.calvin.reorderable.ReorderableItem

/** A part of a form or of a page of cards: what it is over it, and what is said of it, [note], under it. */
@Composable
fun FormSection(
    title: String? = null,
    note: String? = null,
    gap: Dp = Space.x16,
    /** It begins with a field's name, which would be read as one with [title] right under it. */
    named: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            SectionTitle(title, if (named) Modifier.padding(bottom = Space.x6) else Modifier)
        }
        Column(verticalArrangement = Arrangement.spacedBy(gap), content = content)
        if (note != null) {
            Hint(note, Modifier.padding(start = Space.x4, end = Space.x4, top = Space.x6))
        }
    }
}

/** What is said of something, under it. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = Type.note, color = Theme.colors.textMuted)
}

/** Two of a form's side by side, the [second] as wide as [width]; one under another when the text is large. */
@Composable
fun FieldPair(width: Dp = 96.dp, first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (largeText()) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.x16)) {
            first()
            second()
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
            Box(Modifier.weight(1f)) { first() }
            Box(Modifier.width(width)) { second() }
        }
    }
}

/**
 * One of a form's that is chosen, not typed: its label over the box, which says the one that is and
 * opens a menu of [values]. One that is none of them, or none yet, is the [placeholder].
 */
@Composable
fun <T> SelectField(
    label: String,
    values: List<T>,
    chosen: T?,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    error: String? = null,
    note: String? = null,
    name: @Composable (T) -> String,
) {
    val colors = Theme.colors
    var open by remember { mutableStateOf(false) }
    // By where it is: a null may be one of them, such as no group.
    val said = values.indexOfFirst { it == chosen }.takeIf { it >= 0 }?.let { name(values[it]) }
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else Opacity.disabled), verticalArrangement = Arrangement.spacedBy(Space.x6)) {
        // The box says its name itself.
        Text(label, style = Type.note, color = colors.textSoft, modifier = Modifier.semantics { contentDescription = "" })
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = label
                        stateDescription = said ?: placeholder
                        if (error != null) error(error)
                    }
                    .pressable(resting = colors.bg, role = Role.DropdownList, enabled = enabled) { open = true }
                    .border(
                        if (open) 2.dp else 1.dp,
                        if (error != null) colors.danger else if (open) colors.accent else colors.control,
                        RoundedCornerShape(Radius.md),
                    )
                    .heightIn(min = Dimens.touch)
                    .padding(horizontal = Space.x12, vertical = Space.x8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x8),
            ) {
                Text(
                    said ?: placeholder,
                    Modifier.weight(1f),
                    style = Type.body,
                    color = if (said != null) colors.text else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LucideIcon(Lucide.CHEVRON_DOWN, null, size = 18.dp, tint = colors.textMuted, weight = Weight.STRONG)
            }
            FloatingMenu(open, { open = false }) {
                for (value in values) {
                    MenuChoice(name(value), chosen = value == chosen) {
                        open = false
                        onChoose(value)
                    }
                }
            }
        }
        if (error != null) {
            Notice(error, NoticeKind.BAD)
        } else if (note != null) {
            Hint(note)
        }
    }
}

/** A card's row that goes to more of what it names: [value] in a word, or a [note] under the name. */
@Composable
fun LinkRow(
    label: String,
    onClick: () -> Unit,
    icon: Lucide? = null,
    note: String? = null,
    /** The note is a machine's: an address, a model. */
    mono: Boolean = false,
    value: String? = null,
    /** It leaves the app. */
    out: Boolean = false,
    /** What a tap does, at the row's end: it goes on to a page, unless it leaves the app or opens a menu. */
    end: Lucide = if (out) Lucide.SQUARE_ARROW_OUT_UP_RIGHT else Lucide.CHEVRON_RIGHT,
    enabled: Boolean = true,
    /** Before that, in place of [value]. */
    tail: (@Composable () -> Unit)? = null,
) {
    val colors = Theme.colors
    PressRow(onClick, enabled) {
        if (icon != null) {
            LucideIcon(icon, null)
        }
        // Under the name when the text is large: beside it neither would have room.
        val below = value.takeIf { largeText() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(label, style = Type.body, color = colors.text)
            if (note != null) {
                Text(note, style = if (mono) Type.data else Type.note, color = colors.textMuted)
            }
            if (below != null) {
                Text(below, style = Type.body, color = colors.textMuted)
            }
        }
        if (value != null && below == null) {
            Text(value, style = Type.body, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        tail?.invoke()
        LucideIcon(
            end,
            null,
            size = 18.dp,
            tint = colors.textMuted,
            weight = Weight.STRONG,
        )
    }
}

/** One of a card's that exclude each other, what it means under its name; a check after the one that is. */
@Composable
fun ChoiceRow(label: String, note: String?, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { selected = chosen }
            .pressable(radius = 0.dp, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = Dimens.rowSetting)
            .padding(horizontal = Space.x16, vertical = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(label, style = Type.body, color = Theme.colors.text)
            if (note != null) {
                Hint(note)
            }
        }
        // Its room is kept: the words stay where they are.
        Box(Modifier.size(Dimens.icon)) {
            if (chosen) {
                LucideIcon(Lucide.CHECK, null, tint = Theme.colors.accent, weight = Weight.STRONG)
            }
        }
    }
}

/** A number in a card, a step [less] or [more] at a tap; null where it goes no further. */
@Composable
fun StepperRow(
    label: String,
    value: String,
    lessLabel: String,
    less: (() -> Unit)?,
    moreLabel: String,
    more: (() -> Unit)?,
    icon: Lucide? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.rowSetting).padding(start = Space.x16, end = Space.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            LucideIcon(icon, null, Modifier.padding(end = Space.x12))
        }
        Text(label, style = Type.body, color = Theme.colors.text, modifier = Modifier.weight(1f))
        IconAction(Lucide.MINUS, lessLabel, { less?.invoke() }, enabled = less != null, size = Dimens.icon)
        Text(
            value,
            style = Type.dataLg,
            color = Theme.colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        IconAction(Lucide.PLUS, moreLabel, { more?.invoke() }, enabled = more != null, size = Dimens.icon)
    }
}

/**
 * Something that takes a moment and can be given up: its button, or while it is at it what it is
 * doing with 停止 beside it. What came of it is under it, [outcome].
 */
@Composable
fun TryRow(label: String, icon: Lucide?, doing: String?, stop: String, onStop: () -> Unit, onRun: () -> Unit, outcome: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.x8)) {
        if (doing != null) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = Dimens.touch),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                Wheel(18.dp)
                Text(doing, Modifier.weight(1f), style = Type.body, color = Theme.colors.textSoft)
                ActionButton(stop, onStop, kind = ButtonKind.PLAIN)
            }
        } else {
            ActionButton(label, onRun, Modifier.fillMaxWidth(), ButtonKind.SECONDARY, icon)
        }
        outcome()
    }
}

/**
 * A card's rows that are dragged into their order by the handle each is given; what follows them
 * gets a line of its own. TalkBack, which cannot drag, has 上移 and 下移 on the handle. [onMove]
 * hears of each step from one place to another.
 */
@Composable
fun <T> ReorderRows(
    items: List<T>,
    onMove: (from: Int, to: Int) -> Unit,
    /** Tells the rows apart. */
    key: (T) -> Any? = { it },
    row: @Composable (index: Int, item: T, handle: @Composable () -> Unit) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    ReorderableColumn(items, onSettle = onMove) { index, item, dragging ->
        key(key(item)) {
            ReorderableItem {
                Column(Modifier.background(if (dragging) Theme.colors.selected else Theme.colors.chrome)) {
                    row(index, item) {
                        DragHandle(
                            Modifier.draggableHandle(onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }),
                            up = { onMove(index, index - 1) }.takeIf { index > 0 },
                            down = { onMove(index, index + 1) }.takeIf { index < items.lastIndex },
                        )
                    }
                    CardLine()
                }
            }
        }
    }
}

/** What a row is dragged by; [up] and [down] move it for who cannot drag. */
@Composable
fun DragHandle(modifier: Modifier, up: (() -> Unit)?, down: (() -> Unit)?) {
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    LucideIcon(
        Lucide.GRIP_VERTICAL,
        stringResource(R.string.hosts_drag),
        modifier.semantics {
            customActions = listOfNotNull(
                up?.let { CustomAccessibilityAction(moveUp) { it(); true } },
                down?.let { CustomAccessibilityAction(moveDown) { it(); true } },
            )
        },
        tint = Theme.colors.textMuted,
    )
}
