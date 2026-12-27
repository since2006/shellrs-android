package com.shellrs.android.history

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.Footer
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.copyText
import com.shellrs.android.snippets.SearchField
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.ToolBar
import com.shellrs.core.HistoryEntry
import com.shellrs.core.HistoryReading
import com.shellrs.core.HistoryShell
import com.shellrs.core.historyLimit

/**
 * 历史命令 beside a terminal, under it or over it, as the desktop's right sidebar has it: the
 * commands the host's shell kept, the newest first and each once, read on the terminal's own
 * connection. A tap types one into [session], a long press runs or copies it; the file read can be
 * changed when the host has several.
 */
@Composable
fun HistoryPane(model: AppModel, session: TerminalSession, onTyped: () -> Unit) {
    val history = session.openHistory(model.hosts.store)
    val context = LocalContext.current
    var searching by remember { mutableStateOf(false) }

    fun enter(entry: HistoryEntry, run: Boolean) {
        val problem = session.enterCommand(entry.command, run)
        if (problem != null) {
            Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
        } else if (!run) {
            onTyped()
        }
    }

    val read = (history.state as? HistoryModel.State.Read)?.history
    Column(Modifier.fillMaxSize()) {
        ToolBar(
            stringResource(R.string.tool_history),
            subtitle = read?.let { { FilePicker(it, history::pick) } },
        ) {
            if (read != null && read.entries.isNotEmpty()) {
                IconButton(onClick = {
                    searching = !searching
                    if (!searching) history.query = ""
                }) {
                    Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = stringResource(R.string.tools_search))
                }
            }
            IconButton(onClick = history::read, enabled = history.state != HistoryModel.State.Reading) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.tools_refresh))
            }
        }
        if (searching && read != null) {
            SearchField(history.query, stringResource(R.string.history_search)) { history.query = it }
        }
        when (val state = history.state) {
            HistoryModel.State.Reading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            HistoryModel.State.NotConnected -> EmptyState(Icons.Outlined.LinkOff, stringResource(R.string.history_not_connected))
            HistoryModel.State.Missing -> EmptyState(Icons.Outlined.History, stringResource(R.string.history_empty), body = stringResource(R.string.history_missing))
            HistoryModel.State.Unsupported -> EmptyState(Icons.Outlined.History, stringResource(R.string.history_unsupported))
            is HistoryModel.State.Failed -> EmptyState(Icons.Outlined.History, stringResource(R.string.history_failed, state.reason))
            is HistoryModel.State.Read -> Entries(history, state.history, ::enter, onCopy = { copyText(context, it.command) })
        }
    }
    ProblemDialog(history.problem) { history.problem = null }
}

@Composable
private fun Entries(
    history: HistoryModel,
    read: HistoryReading.History,
    enter: (HistoryEntry, Boolean) -> Unit,
    onCopy: (HistoryEntry) -> Unit,
) {
    val shown = history.shown
    val now = remember(read) { System.currentTimeMillis() / 1000 }
    if (read.entries.isEmpty()) {
        EmptyState(Icons.Outlined.History, stringResource(R.string.history_empty), body = note(read.shell))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        if (shown.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.history_no_match),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
        items(shown, key = { it.command }) { entry ->
            EntryRow(entry, now, onTap = { enter(entry, false) }, onRun = { enter(entry, true) }, onCopy = { onCopy(entry) })
        }
        item {
            Column(Modifier.padding(vertical = 8.dp)) {
                if (read.truncated) {
                    Footer(stringResource(R.string.history_truncated, (historyLimit() / 1024u).toInt()))
                }
                note(read.shell)?.let { Footer(it) }
            }
        }
    }
}

/** Why a command just run may not be listed yet, for the shells that write their file on exit. */
@Composable
private fun note(shell: HistoryShell): String? = when (shell) {
    HistoryShell.BASH -> stringResource(R.string.history_note_bash)
    HistoryShell.ZSH -> stringResource(R.string.history_note_zsh)
    HistoryShell.FISH -> null
}

/** The file read, under the bar's title: a menu of the others when the host has more than one. */
@Composable
private fun FilePicker(read: HistoryReading.History, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val several = read.found.size > 1
    Box {
        Row(
            Modifier.then(if (several) Modifier.clickable { open = true } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                read.file,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (several) {
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = stringResource(R.string.history_pick_file),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (found in read.found) {
                DropdownMenuItem(
                    text = { Text(found.file, fontFamily = FontFamily.Monospace) },
                    leadingIcon = {
                        if (found.file == read.file) Icon(Icons.Default.Check, contentDescription = null)
                    },
                    onClick = {
                        open = false
                        if (found.file != read.file) onPick(found.file)
                    },
                )
            }
        }
    }
}

/** A command: on one line, when it last ran and how often under it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(entry: HistoryEntry, now: Long, onTap: () -> Unit, onRun: () -> Unit, onCopy: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    HoldBox {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onTap, onLongClick = { menu = true })
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                HistoryModel.oneLine(entry.command),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                HistoryModel.summary(entry, now),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            MenuItem(R.string.tools_insert, Icons.AutoMirrored.Filled.KeyboardReturn) {
                menu = false
                onTap()
            }
            MenuItem(R.string.tools_run, Icons.Default.PlayArrow) {
                menu = false
                onRun()
            }
            MenuItem(R.string.history_copy, Icons.Default.ContentCopy) {
                menu = false
                onCopy()
            }
        }
    }
}
