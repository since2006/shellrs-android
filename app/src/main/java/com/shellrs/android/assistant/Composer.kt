package com.shellrs.android.assistant

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FloatingMenu
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuChoice
import com.shellrs.android.design.MenuHeading
import com.shellrs.android.design.MenuRule
import com.shellrs.android.design.Opacity
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.Wheel
import com.shellrs.android.design.pressable
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.Asked
import com.shellrs.core.Approval

/**
 * The box to ask in, as the desktop's (after Codex's): 批准方式 and the model under it. Without a
 * connection, a line says so in its place. [onSay] says something in a dialog of its own.
 */
@Composable
internal fun Composer(chat: ChatModel, session: TerminalSession, onAsk: (Asked) -> Unit, onSay: (String) -> Unit) {
    val colors = Theme.colors
    val shape = RoundedCornerShape(Radius.lg)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val connected = session.state == TerminalSession.State.Connected
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(start = Space.x12, end = Space.x12, top = Space.x8, bottom = Space.x12)
            .then(if (connected) Modifier.background(colors.surface, shape) else Modifier)
            .border(1.dp, if (connected && focused) colors.accent else colors.line, shape),
    ) {
        if (connected) {
            Asking(chat, interaction, onAsk, onSay)
        } else {
            Away(session)
        }
    }
}

@Composable
private fun Away(session: TerminalSession) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = Space.x16, end = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        if (session.isClosed) {
            LucideIcon(Lucide.UNPLUG, null, tint = Theme.colors.textMuted)
        } else {
            Wheel()
        }
        Text(
            stringResource(if (session.isClosed) R.string.assistant_not_connected_note else R.string.sessions_connecting),
            Modifier.weight(1f),
            style = Type.note,
            color = Theme.colors.textSoft,
        )
        if (session.isClosed) {
            ActionButton(stringResource(R.string.terminal_reconnect), { session.start() }, kind = ButtonKind.PLAIN)
        }
    }
}

@Composable
private fun Asking(chat: ChatModel, interaction: MutableInteractionSource, onAsk: (Asked) -> Unit, onSay: (String) -> Unit) {
    val colors = Theme.colors
    val prompt = stringResource(R.string.assistant_placeholder)
    val focus = LocalFocusManager.current
    val keyboard = LocalConfiguration.current.run {
        keyboard == Configuration.KEYBOARD_QWERTY && hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    }
    Column {
        BasicTextField(
            chat.draft,
            { chat.draft = it },
            Modifier.fillMaxWidth().semantics { contentDescription = prompt },
            textStyle = Type.body.copy(color = colors.text),
            maxLines = 6,
            cursorBrush = SolidColor(colors.accent),
            interactionSource = interaction,
        ) { field ->
            Box(Modifier.padding(horizontal = Space.x16, vertical = Space.x12)) {
                if (chat.draft.isEmpty()) {
                    Text(prompt, style = Type.body, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                field()
            }
        }
        Row(
            Modifier.padding(start = Space.x4, end = Space.x6, bottom = Space.x6),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x4),
        ) {
            ApprovalButton(chat, onAsk)
            // What is left, the name at its end.
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { ModelButton(chat, onSay) }
            if (chat.busy) {
                RoundAction(null, stringResource(R.string.assistant_stop), onClick = chat::stop)
            } else {
                RoundAction(Lucide.ARROW_UP, stringResource(R.string.assistant_send), enabled = chat.draft.isNotBlank() && chat.canSend) {
                    if (chat.send(chat.draft)) {
                        chat.draft = ""
                        // The answer gets the room; typing on a keyboard attached goes on.
                        if (!keyboard) {
                            focus.clearFocus()
                        }
                    }
                }
            }
        }
    }
}

/** What the question is asked with, [value] now: a tap opens the menu to change it. */
@Composable
private fun ChoiceOf(
    label: String,
    value: String,
    menu: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .semantics {
                    contentDescription = label
                    stateDescription = value
                }
                .pressable(resting = if (open) Theme.colors.selected else Color.Unspecified, role = Role.DropdownList) { open = true }
                .heightIn(min = Dimens.touch)
                .padding(horizontal = Space.x8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x6),
        ) { content() }
        FloatingMenu(open, { open = false }) { menu { open = false } }
    }
}

private val Approval.icon: Lucide
    get() = when (this) {
        Approval.ASK -> Lucide.CIRCLE_QUESTION_MARK
        Approval.APPROVE_FOR_ME -> Lucide.SHIELD_CHECK
        Approval.FULL_ACCESS -> Lucide.SHIELD_ALERT
    }

/** 批准方式's three, each with what it means, 完全访问权限 in the colour of harm. */
@Composable
private fun ApprovalButton(chat: ChatModel, onAsk: (Asked) -> Unit) {
    val color = if (chat.approval == Approval.FULL_ACCESS) Theme.colors.warn else Theme.colors.textSoft
    val said = stringResource(chat.approval.labelRes)
    ChoiceOf(stringResource(R.string.assistant_approval), said, menu = { dismiss ->
        MenuHeading(stringResource(R.string.assistant_approval_title))
        for (each in Approval.entries) {
            MenuChoice(stringResource(each.labelRes), each == chat.approval, note = stringResource(each.noteRes), icon = each.icon) {
                dismiss()
                if (each == Approval.FULL_ACCESS && chat.approval != Approval.FULL_ACCESS) {
                    onAsk(
                        Asked(
                            Words.get(R.string.assistant_full_access_title),
                            Words.get(R.string.assistant_full_access_message),
                            Words.get(R.string.assistant_full_access_confirm),
                            danger = true,
                        ) { chat.setApproval(Approval.FULL_ACCESS) },
                    )
                } else {
                    chat.setApproval(each)
                }
            }
        }
    }) {
        LucideIcon(chat.approval.icon, null, size = Dimens.iconSm, tint = color)
        Text(said, style = Type.note, color = color, maxLines = 1)
    }
}

/** Each model service's models under its name, the one used checked, and what the conversation took. */
@Composable
private fun ModelButton(chat: ChatModel, onSay: (String) -> Unit) {
    val name = chat.model?.model.orEmpty()
    ChoiceOf(stringResource(R.string.assistant_models), name, menu = { dismiss ->
        for ((provider, models) in chat.choices) {
            MenuHeading(provider.name)
            for (choice in models) {
                MenuChoice(choice.model, sameModel(choice, chat.model), mono = true, enabled = !chat.busy) {
                    dismiss()
                    chat.chooseModel(choice)
                }
            }
        }
        val total = with(chat.usage) { input + output + cacheRead + cacheWrite }
        if (total > 0uL || chat.usageUnknown) {
            MenuRule()
            MenuAction(
                if (total > 0uL) stringResource(R.string.assistant_usage, tokens(total)) else stringResource(R.string.assistant_usage_title),
                Lucide.GAUGE,
            ) {
                dismiss()
                onSay(usage(chat))
            }
        }
    }) {
        Text(
            name,
            Modifier.weight(1f, fill = false),
            style = Type.data,
            color = Theme.colors.textSoft,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
        LucideIcon(Lucide.CHEVRON_DOWN, null, size = 14.dp, tint = Theme.colors.textSoft, weight = Weight.STRONG)
    }
}

private fun usage(chat: ChatModel): String = buildList {
    if (chat.usageUnknown) {
        add(Words.get(R.string.assistant_usage_unknown))
    }
    with(chat.usage) {
        add(Words.get(R.string.assistant_usage_tokens, tokens(input), tokens(output)))
        add(Words.get(R.string.assistant_usage_cache, tokens(cacheRead), tokens(cacheWrite)))
    }
    chat.context?.let { (used, window) -> add(Words.get(R.string.assistant_usage_context, tokens(used), tokens(window))) }
}.joinToString("\n")

/** The one thing to do in a box, round and filled at its end; without an [icon], it stops, as a player's button does. */
@Composable
private fun RoundAction(icon: Lucide?, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = Theme.colors
    Box(
        Modifier
            .alpha(if (enabled) 1f else Opacity.disabled)
            .semantics { contentDescription = label }
            .pressable(radius = 20.dp, resting = colors.accent, pressed = colors.onAccent.copy(alpha = 0.16f).compositeOver(colors.accent), enabled = enabled, onClick = onClick)
            .size(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            LucideIcon(icon, null, size = 20.dp, tint = colors.onAccent, weight = Weight.STRONG)
        } else {
            Box(Modifier.size(13.dp).background(colors.onAccent, RoundedCornerShape(2.dp)))
        }
    }
}

/** Tokens as the desktop counts them: 950, 12.3K, 1.2M. */
fun tokens(count: ULong): String = when {
    count < 1_000uL -> count.toString()
    count < 1_000_000uL -> String.format(java.util.Locale.ROOT, "%.1fK", count.toDouble() / 1_000).replace(".0K", "K")
    else -> String.format(java.util.Locale.ROOT, "%.1fM", count.toDouble() / 1_000_000).replace(".0M", "M")
}
