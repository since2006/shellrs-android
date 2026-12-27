package com.shellrs.android.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.CountBadge
import com.shellrs.android.assistant.ChatModel
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FloatingMenu
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuRow
import com.shellrs.android.design.MenuRule
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.title
import com.shellrs.core.HostOs

/**
 * The line over a terminal: 收起, whose it is and how it does, which opens the other terminals to
 * go to, its tools, and 更多. In the terminal's own dark colours, whatever the system's.
 */
@Composable
fun TerminalBar(model: AppModel, session: TerminalSession, modifier: Modifier = Modifier) {
    val colors = Theme.colors
    Column(modifier.fillMaxWidth().background(colors.bg)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Dimens.header).padding(horizontal = Space.x6),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(Lucide.CHEVRON_DOWN, stringResource(R.string.terminal_hide), model::hideTerminal)
            Box(Modifier.weight(1f)) { TitleButton(model, session) }
            ToolsButton(model, session)
            MoreButton(model, session)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    }
}

/** Shows or puts away the tools; while none shows, it says how many calls of AI 助手 wait there unseen for the user's word. */
@Composable
private fun ToolsButton(model: AppModel, session: TerminalSession) {
    val waiting = if (model.sideTool == null) session.assistant?.calls?.values?.count { it.phase == ChatModel.Phase.ASKING } ?: 0 else 0
    val said = if (waiting > 0) pluralStringResource(R.plurals.assistant_waiting, waiting, waiting) else null
    Box(Modifier.semantics(mergeDescendants = true) { if (said != null) stateDescription = said }) {
        IconAction(
            if (model.sideToolsFitBeside) Lucide.PANEL_RIGHT else Lucide.PANEL_BOTTOM,
            stringResource(R.string.tools),
            model::toggleSideTools,
            on = model.sideTool != null,
            enabled = model.sideToolsShown.isNotEmpty(),
        )
        if (waiting > 0) {
            CountBadge(waiting, Modifier.align(Alignment.TopEnd).offset(y = 2.dp))
        }
    }
}

/** The host's mark and name over how the terminal does: a tap lists the terminals open. */
@Composable
private fun TitleButton(model: AppModel, session: TerminalSession) {
    val colors = Theme.colors
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier
            .pressable(
                resting = if (open) colors.selected else Color.Unspecified,
                role = Role.DropdownList,
                clickLabel = stringResource(R.string.terminal_switch),
                onClick = { open = true },
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        HostMark(session.host, os = session.os(model), size = 28.dp)
        Column(Modifier.weight(1f, fill = false)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
                Text(
                    session.host.title,
                    style = Type.itemStrong,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                LucideIcon(Lucide.CHEVRONS_UP_DOWN, null, size = 14.dp, tint = colors.textMuted, weight = Weight.STRONG)
            }
            StateWord(session)
        }
    }
    FloatingMenu(open, onDismissRequest = { open = false }) {
        for (each in model.sessions) {
            val here = each === session
            MenuRow(
                Modifier.semantics { selected = here },
                height = 52.dp,
                onClick = {
                    open = false
                    model.show(each)
                },
            ) {
                HostMark(each.host, os = each.os(model), size = 28.dp, dimmed = each.isClosed)
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.x6),
                ) {
                    Text(
                        each.host.title,
                        style = Type.body,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (here) {
                        Cursor()
                    }
                }
                StateWord(each)
            }
        }
        MenuRule()
        MenuAction(stringResource(R.string.terminal_connect_other), Lucide.PLUS) {
            open = false
            model.showHosts()
        }
    }
}

/** How a terminal does, in a word: its server's round trip while it is connected. */
@Composable
internal fun StateWord(session: TerminalSession) {
    val colors = Theme.colors
    val latency = session.latency
    when {
        session.isClosed -> Text(stringResource(R.string.terminal_disconnected), style = Type.note, color = colors.warn, maxLines = 1)
        session.prompt != null -> Text(stringResource(R.string.sessions_waiting), style = Type.note, color = colors.warn, maxLines = 1)
        session.state == TerminalSession.State.Connecting ->
            Text(stringResource(R.string.sessions_connecting), style = Type.note, color = colors.textMuted, maxLines = 1)
        latency != null ->
            Text(stringResource(R.string.terminal_latency, latency.toString()), style = Type.data, color = colors.accent, maxLines = 1)
        else -> Text(stringResource(R.string.sessions_connected), style = Type.note, color = colors.textMuted, maxLines = 1)
    }
}

/** The system of its host, learned once connected, after the terminal took its copy of the host. */
internal fun TerminalSession.os(model: AppModel): HostOs? = model.hosts.host(host.id)?.os ?: host.os

/** 更多: paste and disconnect, which closes the terminal too; for one that ended by itself, reconnect or close. */
@Composable
private fun MoreButton(model: AppModel, session: TerminalSession) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(Lucide.ELLIPSIS, stringResource(R.string.terminal_more), { open = true })
        FloatingMenu(open, onDismissRequest = { open = false }) {
            if (session.isClosed) {
                MenuAction(stringResource(R.string.terminal_reconnect), Lucide.REFRESH_CW) {
                    open = false
                    session.start()
                }
            } else {
                MenuAction(
                    stringResource(R.string.terminal_paste),
                    Lucide.CLIPBOARD_PASTE,
                    enabled = session.state == TerminalSession.State.Connected,
                ) {
                    open = false
                    paste(context, session)
                }
            }
            MenuRule()
            MenuAction(
                stringResource(if (session.isClosed) R.string.close else R.string.terminal_disconnect),
                if (session.isClosed) Lucide.X else Lucide.UNPLUG,
                danger = !session.isClosed,
            ) {
                open = false
                model.close(session)
            }
        }
    }
}

/** Puts the clipboard's text into the terminal, as typed. */
internal fun paste(context: Context, session: TerminalSession) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    if (!text.isNullOrEmpty()) {
        session.surface.paste(text)
    }
}

/** Puts [text] on the clipboard, as a terminal's selection or a program in it copies. */
internal fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("ShellRS", text))
}
