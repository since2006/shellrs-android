package com.shellrs.android.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.copyText
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.MenuActions
import com.shellrs.android.design.MenuChoice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.RowAction
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Toasts
import com.shellrs.android.design.Type
import com.shellrs.android.design.WaitingPage
import com.shellrs.android.design.pressable
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.NothingFound
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.SearchAction
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolList
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolSearch
import com.shellrs.android.tools.UnreadPage
import com.shellrs.core.HistoryEntry
import com.shellrs.core.HistoryReading
import com.shellrs.core.HistoryShell
import com.shellrs.core.historyLimit

/**
 * 历史命令 beside a terminal, under it or over it, as the desktop's right sidebar has it: the
 * commands the host's shell kept, the newest first and each once, read on the terminal's own
 * connection. A tap types one into [session], a hold runs or copies it; its name opens the files to
 * read when the host has several.
 */
@Composable
fun HistoryPane(model: AppModel, session: TerminalSession, onTyped: () -> Unit) {
    val history = session.openHistory(model.hosts.store)
    val context = LocalContext.current
    var searching by remember { mutableStateOf(history.query.isNotEmpty()) }
    // Why the terminal would not take a command.
    var refused by remember { mutableStateOf<String?>(null) }

    fun enter(entry: HistoryEntry, run: Boolean) {
        refused = session.enterCommand(entry.command, run)
        if (refused == null && !run) {
            onTyped()
        }
    }

    val read = (history.state as? HistoryModel.State.Read)?.history
    Toasts(refused, { refused = null }, NoticeKind.WARN) {
        Column(Modifier.fillMaxSize()) {
            ToolBar(
                stringResource(R.string.tool_history),
                read?.file,
                mono = true,
                menu = read?.takeIf { it.found.size > 1 }?.let {
                    { dismiss ->
                        for (found in it.found) {
                            MenuChoice(found.file, chosen = found.file == it.file, mono = true) {
                                dismiss()
                                if (found.file != it.file) history.pick(found.file)
                            }
                        }
                    }
                },
                opens = stringResource(R.string.history_pick_file),
            ) {
                if (read != null && read.entries.isNotEmpty()) {
                    SearchAction(searching, { searching = it }) { history.query = it }
                }
                RefreshButton(history.state == HistoryModel.State.Reading, history::read)
            }
            if (searching) {
                ToolSearch(history.query, stringResource(R.string.history_search)) { history.query = it }
            }
            when (val state = history.state) {
                HistoryModel.State.Reading -> WaitingPage(stringResource(R.string.tools_reading))
                HistoryModel.State.NotConnected -> EmptyPage(
                    stringResource(R.string.terminal_command_not_connected),
                    icon = Lucide.UNPLUG,
                    text = stringResource(R.string.history_not_connected),
                )
                HistoryModel.State.Missing -> EmptyPage(
                    stringResource(R.string.history_empty),
                    icon = Lucide.ROTATE_CCW_CLOCK,
                    text = stringResource(R.string.history_missing),
                )
                HistoryModel.State.Unsupported -> EmptyPage(
                    stringResource(R.string.history_unsupported),
                    icon = Lucide.BAN,
                    text = stringResource(R.string.history_unsupported_note),
                )
                is HistoryModel.State.Failed -> UnreadPage(state.reason, history::read)
                is HistoryModel.State.Read -> Entries(history, state.history, ::enter, onCopy = { copyText(context, it.command) })
            }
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
    val now = remember(read) { System.currentTimeMillis() / 1000 }
    val note = note(read.shell)
    if (read.entries.isEmpty()) {
        EmptyPage(stringResource(R.string.history_empty), icon = Lucide.ROTATE_CCW_CLOCK, text = note)
        return
    }
    val shown = history.shown
    if (shown.isEmpty()) {
        NothingFound(history.query) { history.query = "" }
        return
    }
    ToolList {
        // The core lists each command once.
        items(shown, key = { it.command }) { entry ->
            EntryRow(entry, now, onEnter = { enter(entry, it) }, onCopy = { onCopy(entry) })
        }
        item {
            if (read.truncated) {
                ToolNote(stringResource(R.string.history_truncated, (historyLimit() / 1024u).toInt()))
            }
            if (note != null) {
                ToolNote(note)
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

/** A command, and when it last ran and how often under it. [onEnter] types it into the terminal, running it when told to. */
@Composable
private fun EntryRow(entry: HistoryEntry, now: Long, onEnter: (Boolean) -> Unit, onCopy: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    // Run once, who knows when: nothing worth a line.
    val ran = if (entry.lastRun == null && entry.runs == 1u) null else HistoryModel.summary(entry, now)
    HoldBox {
        Column(
            Modifier
                .fillMaxWidth()
                .pressable(resting = if (menu) Theme.colors.selected else Color.Unspecified, onHold = { menu = true }) { onEnter(false) }
                .heightIn(min = Dimens.rowCompact)
                .padding(horizontal = Space.x12, vertical = Space.x6),
            verticalArrangement = Arrangement.spacedBy(Space.x2, Alignment.CenterVertically),
        ) {
            Text(HistoryModel.oneLine(entry.command), style = Type.code, color = Theme.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (ran != null) {
                Text(ran, style = Type.note, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            MenuActions(
                listOf(
                    RowAction(stringResource(R.string.tools_insert), Lucide.SQUARE_TERMINAL) { onEnter(false) },
                    RowAction(stringResource(R.string.tools_run), Lucide.PLAY) { onEnter(true) },
                    RowAction(stringResource(R.string.history_copy), Lucide.COPY, run = onCopy),
                ),
            ) { menu = false }
        }
    }
}
