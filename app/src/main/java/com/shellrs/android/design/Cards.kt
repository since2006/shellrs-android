package com.shellrs.android.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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

/** A fact in a card: its name, and what it is at the row's end; under it when the text is large. */
@Composable
fun FactRow(label: String, value: String, mono: Boolean = false) {
    val name = @Composable { modifier: Modifier -> Text(label, modifier, style = Type.body, color = Theme.colors.text) }
    val said = @Composable { modifier: Modifier, align: TextAlign ->
        Text(value, modifier, style = if (mono) Type.dataLg else Type.body, color = Theme.colors.textMuted, textAlign = align)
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
    } else {
        Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x16)) {
            name(Modifier)
            said(Modifier.weight(1f), TextAlign.End)
        }
    }
}

/** Something in a card that is on or off: a tap anywhere on the row switches it. */
@Composable
fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(on, role = Role.Switch, onValueChange = onChange)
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
fun ActionRow(label: String, danger: Boolean = false, onClick: () -> Unit) {
    PressRow(onClick) {
        Text(label, style = Type.body, color = if (danger) Theme.colors.danger else Theme.colors.accent, modifier = Modifier.weight(1f))
    }
}

/** A card's row that goes somewhere or does something: what is in it is its caller's. */
@Composable
fun PressRow(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(radius = 0.dp, resting = Color.Unspecified, onClick = onClick)
            .heightIn(min = Dimens.rowSetting)
            .padding(horizontal = Space.x16, vertical = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
        content = content,
    )
}
