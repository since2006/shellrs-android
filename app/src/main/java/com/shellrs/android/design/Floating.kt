package com.shellrs.android.design

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.shellrs.android.R

/** A menu beside what opened it, of [MenuAction]s; a tap elsewhere puts it away. */
@Composable
fun FloatingMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = Theme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier.widthIn(min = 240.dp, max = 320.dp),
        shape = RoundedCornerShape(Radius.lg),
        containerColor = colors.chrome,
        tonalElevation = 0.dp,
        // As far as its window goes past it: a longer shadow is cut off there.
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, colors.line),
        content = content,
    )
}

/** One of a menu's: what it does, in a word or two. What deletes is last and [danger]. */
@Composable
fun MenuAction(text: String, icon: Lucide, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = Theme.colors
    MenuRow(enabled = enabled, onClick = onClick) {
        LucideIcon(icon, null, tint = if (danger) colors.danger else colors.text)
        Text(text, style = Type.body, color = if (danger) colors.danger else colors.text)
    }
}

/** Something that can be done to what a row is about, for its menu. */
class RowAction(val text: String, val icon: Lucide, val danger: Boolean = false, val enabled: Boolean = true, val run: () -> Unit)

/** A menu's [actions], what deletes kept apart. */
@Composable
fun MenuActions(actions: List<RowAction>, dismiss: () -> Unit) {
    actions.forEachIndexed { index, each ->
        if (each.danger && index > 0) {
            MenuRule()
        }
        MenuAction(each.text, each.icon, each.danger, each.enabled) {
            dismiss()
            each.run()
        }
    }
}

/** A row of a menu: what is in it is its caller's. */
@Composable
fun MenuRow(
    modifier: Modifier = Modifier,
    height: Dp = Dimens.rowCompact,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.x6)
            .alpha(if (enabled) 1f else Opacity.disabled)
            .then(modifier)
            .pressable(radius = Radius.sm, enabled = enabled, onClick = onClick)
            .heightIn(min = height)
            .padding(horizontal = Space.x12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
        content = content,
    )
}

/** What keeps the last of a menu apart. */
@Composable
fun MenuRule() {
    Box(
        Modifier
            .padding(horizontal = Space.x16, vertical = Space.x6)
            .fillMaxWidth()
            .height(1.dp)
            .background(Theme.colors.line),
    )
}

/**
 * A question answered with a name, typed: the one there, [initial], is chosen, to type over.
 * [commit] says why one will not do, which is said under it while it stays to be changed; none once
 * it is taken.
 */
@Composable
fun NameDialog(
    title: String,
    confirm: String,
    initial: String,
    onDismiss: () -> Unit,
    placeholder: String? = null,
    note: String? = null,
    commit: (String) -> String?,
) {
    var name by remember { mutableStateOf(initial) }
    var problem by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val done = { problem = commit(name) }
    QuestionDialog(
        title,
        null,
        listOf(
            DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY, onDismiss),
            DialogAnswer(confirm, ButtonKind.PRIMARY, done),
        ),
        onDismiss,
    ) {
        FormField(
            stringResource(R.string.field_name),
            name,
            {
                name = it
                problem = null
            },
            Modifier.focusRequester(focus),
            placeholder = placeholder,
            kind = FieldKind.PLAIN,
            error = problem,
            note = note,
            chosen = TextRange(0, initial.length),
            onDone = done,
        )
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    }
}

/** One of a dialog's answers. */
class DialogAnswer(val text: String, val kind: ButtonKind, val onClick: () -> Unit)

/**
 * A question the user has to answer first. [title] asks it, naming what it is about; [text] says
 * what follows. [answers] stand side by side, 取消 first; [stacked], one under another with 取消
 * last, for more than two or longer ones. A tap outside does nothing; the system's back is
 * [onDismiss], as 取消 is.
 */
@Composable
fun QuestionDialog(
    title: String,
    text: String?,
    answers: List<DialogAnswer>,
    onDismiss: () -> Unit,
    stacked: Boolean = false,
    /** What else it has to show, or asks for, under [text]. */
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        val colors = Theme.colors
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(colors.scrim.alpha) }
        val shape = RoundedCornerShape(Radius.xl)
        Column(
            Modifier
                .padding(Space.x24)
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(colors.chrome)
                .border(1.dp, colors.line, shape)
                .padding(Space.x20),
            verticalArrangement = Arrangement.spacedBy(Space.x20),
        ) {
            val stack = stacked || largeText()
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.x8),
            ) {
                Text(title, style = Type.panelTitle, color = colors.text, modifier = Modifier.semantics { heading() })
                if (text != null) {
                    Text(text, style = Type.body, color = colors.textSoft)
                }
                if (content != null) {
                    Spacer(Modifier.height(Space.x4))
                    content()
                }
                if (stack) {
                    // With the words, so that however many there are they can all be reached. What is
                    // asked about is on top, whichever way the answers stand.
                    Spacer(Modifier.height(Space.x4))
                    val order = if (stacked) answers else answers.reversed()
                    order.forEach { ActionButton(it.text, it.onClick, Modifier.fillMaxWidth(), it.kind) }
                }
            }
            if (!stack) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                    answers.forEach { ActionButton(it.text, it.onClick, Modifier.weight(1f), it.kind) }
                }
            }
        }
    }
}
