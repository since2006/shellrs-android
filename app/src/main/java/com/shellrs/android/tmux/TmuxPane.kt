package com.shellrs.android.tmux

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.NameDialog
import com.shellrs.android.design.RowAction
import com.shellrs.android.design.Toasts
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.Asked
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolList
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolPrompts
import com.shellrs.android.tools.ToolRow
import com.shellrs.android.tools.ToolWords
import com.shellrs.core.TmuxSession

/**
 * tmux beside a terminal or under it, as the desktop's right sidebar has it: the host's sessions,
 * a tap taking the terminal into one. Under the terminal it goes then, for the session to have the
 * screen.
 */
@Composable
fun TmuxPane(session: TerminalSession, onTyped: () -> Unit) {
    val tmux = session.openTmux()
    val connected = session.state == TerminalSession.State.Connected
    var naming by remember { mutableStateOf<Naming?>(null) }
    var asked by remember { mutableStateOf<Asked?>(null) }
    LaunchedEffect(tmux, connected) { tmux.read() }

    fun end(each: TmuxSession, current: Boolean) {
        asked = Asked(
            Words.get(R.string.tmux_kill_title, each.name),
            Words.get(if (current) R.string.tmux_kill_message_current else R.string.tmux_kill_message),
            Words.get(R.string.tmux_kill),
            danger = true,
        ) { tmux.kill(each) }
    }

    Toasts(tmux.notice, { tmux.notice = null }) {
        Column(Modifier.fillMaxSize()) {
            // The version, and whose sessions they are when not the login's.
            ToolBar(
                stringResource(R.string.tool_tmux),
                tmux.read?.let { listOfNotNull(it.version, it.user?.name).joinToString(" · ") },
                mono = true,
            ) {
                if (tmux.read?.client != null) {
                    IconAction(Lucide.LOG_OUT, stringResource(R.string.tmux_detach), tmux::detach, enabled = connected, size = Dimens.icon)
                }
                IconAction(
                    Lucide.PLUS,
                    stringResource(R.string.tmux_new_title),
                    { naming = Naming(null) },
                    enabled = connected && tmux.read != null,
                    size = Dimens.icon,
                )
                RefreshButton(tmux.reading, onClick = { tmux.read() })
            }
            ToolContent(tmux.read, tmux.unread, words(), again = { tmux.read() }) { read ->
                val note = stringResource(R.string.tmux_no_sessions_body)
                if (read.sessions.isEmpty()) {
                    EmptyPage(stringResource(R.string.tmux_no_sessions), icon = Lucide.LAYERS, text = note) {
                        ActionButton(stringResource(R.string.tmux_new_title), { naming = Naming(null) }, enabled = connected)
                    }
                } else {
                    ToolList {
                        items(read.sessions, key = { it.id }) { each ->
                            val current = each.id == read.current
                            SessionRow(
                                each,
                                current,
                                onAttach = { tmux.attach(each, onTyped) },
                                onRename = { naming = Naming(each) },
                                onEnd = { end(each, current) },
                            )
                        }
                        item { ToolNote(note) }
                    }
                }
            }
        }
    }

    naming?.let { subject ->
        val renaming = subject.session
        NameDialog(
            stringResource(if (renaming == null) R.string.tmux_new_title else R.string.tmux_rename_title),
            stringResource(if (renaming == null) R.string.tmux_new_confirm else R.string.tmux_rename),
            renaming?.name.orEmpty(),
            onDismiss = { naming = null },
            placeholder = stringResource(R.string.tmux_name_placeholder),
            note = stringResource(if (renaming == null) R.string.tmux_name_description else R.string.tmux_rename_description),
        ) { typed ->
            val name = typed.trim()
            // Its own name, which may be one that could not be given here, stays.
            val problem = if (name == renaming?.name) null else tmux.nameProblem(name, renaming)
            if (problem == null) {
                naming = null
                when {
                    renaming == null -> tmux.start(name.ifEmpty { null }, onTyped)
                    name != renaming.name -> tmux.rename(renaming, name)
                }
            }
            problem
        }
    }
    ToolPrompts(asked, { asked = it }, tmux.problem) { tmux.problem = null }
}

/** What a name is asked for: a new session, or one to rename. */
private class Naming(val session: TmuxSession?)

@Composable
private fun words() = ToolWords(
    away = stringResource(R.string.tmux_not_connected),
    missing = ToolWords.Said(stringResource(R.string.tmux_missing)),
) { ToolWords.Said(stringResource(R.string.tmux_unsupported)) }

/** A session: its name, marked when the terminal is in it, over its windows, how many are attached and its folder. */
@Composable
private fun SessionRow(session: TmuxSession, current: Boolean, onAttach: () -> Unit, onRename: () -> Unit, onEnd: () -> Unit) {
    val windows = session.windows.toInt()
    val attached = session.attached.toInt()
    ToolRow(
        session.name,
        onAttach,
        details = listOfNotNull(
            if (current) stringResource(R.string.tmux_current) else null,
            pluralStringResource(R.plurals.tmux_windows, windows, windows),
            if (attached > 0) stringResource(R.string.tmux_attached, attached) else null,
            session.path.ifEmpty { null },
        ).joinToString(" · "),
        here = current,
        actions = listOfNotNull(
            if (current) null else RowAction(stringResource(R.string.tmux_attach), Lucide.LOG_IN, run = onAttach),
            RowAction(stringResource(R.string.tmux_rename), Lucide.PENCIL, run = onRename),
            RowAction(stringResource(R.string.tmux_kill), Lucide.CIRCLE_X, danger = true, run = onEnd),
        ),
        lead = { LucideIcon(Lucide.LAYERS, null) },
    )
}
