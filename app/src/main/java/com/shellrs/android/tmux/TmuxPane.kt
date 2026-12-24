package com.shellrs.android.tmux

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.FieldKind
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.LabeledField
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.goodColor
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.Said
import com.shellrs.android.tools.StateTag
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.ToolSummary
import com.shellrs.core.TmuxSession

/**
 * tmux beside a terminal or under it, as the desktop's right sidebar has it: the host's sessions,
 * a tap taking the terminal into one. Under the terminal it goes then, for the session to have the
 * screen.
 */
@Composable
fun TmuxPane(session: TerminalSession, place: ToolPlace, onClose: () -> Unit) {
    val tmux = session.openTmux()
    val connected = session.state == TerminalSession.State.Connected
    var naming by remember { mutableStateOf<Naming?>(null) }
    var killing by remember { mutableStateOf<TmuxSession?>(null) }
    val entered = {
        if (place == ToolPlace.DOCKED) {
            onClose()
        }
    }
    LaunchedEffect(tmux, connected) { tmux.read() }
    Said(tmux.notice) { tmux.notice = null }

    Column(Modifier.fillMaxSize()) {
        ToolBar("tmux", place, onClose, subtitle = tmux.read?.let { { ToolSummary(listOfNotNull(it.version, it.user?.name).joinToString(" · ")) } }) {
            IconButton(onClick = tmux::detach, enabled = connected && tmux.read?.client != null) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = stringResource(R.string.tmux_detach))
            }
            IconButton(onClick = { naming = Naming(null) }, enabled = connected && tmux.read != null) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.tmux_new_title))
            }
            RefreshButton(tmux.reading, onClick = { tmux.read() })
        }
        ToolContent(tmux.read, tmux.unread, Icons.Outlined.GridView, words = { problemText(it) }) { read ->
            if (read.sessions.isEmpty()) {
                EmptyState(Icons.Outlined.GridView, stringResource(R.string.tmux_no_sessions), body = stringResource(R.string.tmux_no_sessions_body))
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(read.sessions, key = { it.id }) { each ->
                        SessionRow(
                            each,
                            current = each.id == read.current,
                            onAttach = { tmux.attach(each, entered) },
                            onRename = { naming = Naming(each) },
                            onKill = { killing = each },
                        )
                    }
                }
            }
        }
    }

    naming?.let { subject ->
        NameForm(tmux, subject.session, onCancel = { naming = null }) { name ->
            naming = null
            when (val old = subject.session) {
                null -> tmux.start(name.ifEmpty { null }, entered)
                else -> if (name != old.name) tmux.rename(old, name)
            }
        }
    }
    killing?.let { each ->
        ConfirmDialog(
            stringResource(R.string.tmux_kill_title, each.name),
            stringResource(if (each.id == tmux.read?.current) R.string.tmux_kill_message_current else R.string.tmux_kill_message),
            stringResource(R.string.tmux_kill),
            onConfirm = { tmux.kill(each) },
            onDismiss = { killing = null },
        )
    }
    ProblemDialog(tmux.problem) { tmux.problem = null }
}

/** What the name form is for: a new session, or one to rename. */
private class Naming(val session: TmuxSession?)

@Composable
private fun problemText(problem: ToolProblem): String = when (problem) {
    ToolProblem.NotConnected -> stringResource(R.string.tmux_not_connected)
    ToolProblem.Missing -> stringResource(R.string.tmux_missing)
    is ToolProblem.Unsupported -> stringResource(R.string.tmux_unsupported)
    is ToolProblem.Failed -> problem.reason
}

/** A session: its name, marked when the terminal is in it, over how many are attached, its windows and its folder. */
@Composable
private fun SessionRow(session: TmuxSession, current: Boolean, onAttach: () -> Unit, onRename: () -> Unit, onKill: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.tmux_attach), onClick = onAttach)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(session.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (current) {
                    StateTag(stringResource(R.string.tmux_current), MaterialTheme.colorScheme.primary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val attached = session.attached.toInt()
                StateTag(
                    if (attached > 0) stringResource(R.string.tmux_attached, attached) else stringResource(R.string.tmux_detached),
                    if (attached > 0) goodColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val windows = session.windows.toInt()
                ToolSummary(listOf(pluralStringResource(R.plurals.tmux_windows, windows, windows), session.path).filter { it.isNotEmpty() }.joinToString(" · "))
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.terminal_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (!current) {
                    MenuItem(R.string.tmux_attach, Icons.AutoMirrored.Filled.Login) {
                        menu = false
                        onAttach()
                    }
                }
                MenuItem(R.string.tmux_rename, Icons.Default.Edit) {
                    menu = false
                    onRename()
                }
                MenuItem(R.string.tmux_kill, Icons.Default.Delete, destructive = true) {
                    menu = false
                    onKill()
                }
            }
        }
    }
}

/** 新建 and 重命名: a session's name. */
@Composable
private fun NameForm(tmux: TmuxModel, renaming: TmuxSession?, onCancel: () -> Unit, onName: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(renaming?.name.orEmpty()) }
    var problem by remember { mutableStateOf<String?>(null) }
    FormDialog(
        title = stringResource(if (renaming == null) R.string.tmux_new_title else R.string.tmux_rename_title),
        confirm = stringResource(if (renaming == null) R.string.tmux_new_confirm else R.string.save),
        onCancel = onCancel,
        onConfirm = {
            val typed = name.trim()
            // Its own name, which may be one that could not be given here, stays.
            problem = if (renaming != null && typed == renaming.name) null else tmux.nameProblem(typed, renaming)
            if (problem == null) {
                onName(typed)
            }
        },
    ) {
        LabeledField(
            stringResource(R.string.field_name),
            name,
            {
                name = it
                problem = null
            },
            placeholder = stringResource(R.string.tmux_name_placeholder),
            kind = FieldKind.PLAIN,
        )
        problem?.let { FormNote(it, error = true) }
        FormNote(stringResource(if (renaming == null) R.string.tmux_name_description else R.string.tmux_rename_description))
    }
}
