package com.shellrs.android.processes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.android.describe.processState
import com.shellrs.android.design.CopyAction
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Space
import com.shellrs.android.design.Toasts
import com.shellrs.android.files.BackAction
import com.shellrs.android.status.ProcessHeadings
import com.shellrs.android.status.ProcessRow
import com.shellrs.android.status.StatusFormat
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.Asked
import com.shellrs.android.tools.CardSection
import com.shellrs.android.tools.Fact
import com.shellrs.android.tools.FactCard
import com.shellrs.android.tools.NothingFound
import com.shellrs.android.tools.PrintedCard
import com.shellrs.android.tools.ReadDetails
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.SearchAction
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolCards
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolList
import com.shellrs.android.tools.ToolPrompts
import com.shellrs.android.tools.ToolSearch
import com.shellrs.android.tools.ToolStack
import com.shellrs.android.tools.ToolSteps
import com.shellrs.android.tools.ToolWords
import com.shellrs.android.tools.WhileConnected
import com.shellrs.android.tools.rememberToolSteps
import com.shellrs.core.ProcessDetails
import com.shellrs.core.statusProcessLimit

/**
 * 进程管理 beside a terminal or over it, as the desktop's right sidebar has it: the host's
 * processes by memory or CPU; a tap opens one's details, to end it from.
 */
@Composable
fun ProcessesPane(session: TerminalSession) {
    val processes = session.openProcesses()
    // The process opened, as it was then.
    val steps = rememberToolSteps<ProcessDetails>()
    var asked by remember { mutableStateOf<Asked?>(null) }
    WhileConnected(session, processes::notConnected, processes::watch)
    Toasts(processes.notice, { processes.notice = null }) {
        ToolStack(steps, first = { Lists(processes, steps) }) { ProcessPage(processes, it, steps) { question -> asked = question } }
    }
    ToolPrompts(asked, { asked = it }, processes.problem) { processes.problem = null }
}

@Composable
private fun words(): ToolWords {
    val only = stringResource(R.string.tools_only_linux)
    val unsupported = ToolWords.Said(stringResource(R.string.processes_unsupported), only)
    return ToolWords(stringResource(R.string.processes_not_connected), unsupported) { system ->
        if (system == null) unsupported else ToolWords.Said(stringResource(R.string.processes_unsupported_system, system), only)
    }
}

@Composable
private fun Lists(processes: ProcessesModel, steps: ToolSteps<ProcessDetails>) {
    var searching by remember { mutableStateOf(processes.query.isNotEmpty()) }
    Column(Modifier.fillMaxSize()) {
        ToolBar(
            stringResource(R.string.tool_processes),
            processes.read?.let {
                val count = it.processes.size
                pluralStringResource(R.plurals.processes_summary, count, count, ProcessesModel.INTERVAL.inWholeSeconds.toInt())
            },
        ) {
            if (processes.read != null) {
                SearchAction(searching, { searching = it }) { processes.query = it }
            }
            RefreshButton(processes.reading, processes::refresh)
        }
        ToolContent(processes.read, processes.unread, words(), again = processes::refresh) { read ->
            if (searching) {
                ToolSearch(processes.query, stringResource(R.string.processes_search)) { processes.query = it }
            }
            val order = processes.order
            // Sorted once for each reading, search and order, not at every frame.
            val shown = remember(read, processes.query, order) { processes.shown }
            when {
                shown.isNotEmpty() -> {
                    ProcessHeadings(order) { processes.order = it }
                    ToolList(of = order to processes.query, sides = 0.dp) {
                        if (read.truncated) {
                            item(key = "truncated") {
                                Notice(
                                    stringResource(R.string.processes_truncated, statusProcessLimit().toInt()),
                                    NoticeKind.WARN,
                                    Modifier.padding(horizontal = Space.x20, vertical = Space.x8),
                                )
                            }
                        }
                        items(shown, key = { it.pid.toLong() }) { process ->
                            ProcessRow(
                                process.name,
                                listOf("PID ${process.pid}", process.user ?: "—", Describe.processState(process.state)),
                                process.cpu,
                                process.memory,
                                order,
                                onOpen = { processes.details(process.pid)?.let(steps::open) },
                            )
                        }
                    }
                }
                processes.query.isBlank() -> EmptyPage(stringResource(R.string.processes_empty))
                else -> NothingFound(processes.query) { processes.query = "" }
            }
        }
    }
}

/** A process in full, as it was when it was opened [first] and as each reading has it since, its command line, and ending it. */
@Composable
private fun ProcessPage(processes: ProcessesModel, first: ProcessDetails, steps: ToolSteps<ProcessDetails>, onAsk: (Asked) -> Unit) {
    var details by remember { mutableStateOf(first) }
    var command by remember { mutableStateOf<Result<String>?>(null) }
    val process = details.process
    // As it last was once it is gone; another may have its number by then.
    LaunchedEffect(processes.read) { processes.details(process.pid)?.let { if (it.started == first.started) details = it } }
    LaunchedEffect(Unit) { command = processes.commandLine(process.pid) }
    Column(Modifier.fillMaxSize()) {
        ToolBar(process.name, "PID ${process.pid} · ${process.user ?: "—"}", mono = true, lead = { BackAction(steps::back) }) {
            CopyAction(stringResource(R.string.snippets_copy), command?.getOrNull())
        }
        ToolCards {
            EndProcessButtons(process.pid, process.name, process.user, onAsk) { force -> processes.end(process, force, steps::clear) }
            CardSection(stringResource(R.string.processes_command)) { ReadDetails(command) { PrintedCard(it) } }
            CardSection(stringResource(R.string.processes_info)) { FactCard(facts(details)) }
        }
    }
}

@Composable
private fun facts(details: ProcessDetails): List<Fact> {
    val process = details.process
    return listOf(
        Fact(
            stringResource(R.string.processes_field_parent),
            details.parent?.let { parent -> details.parentName?.let { "$it ($parent)" } ?: "PID $parent" },
            mono = true,
        ),
        Fact(stringResource(R.string.processes_field_state), "${Describe.processState(process.state)} (${details.letters})"),
        Fact(stringResource(R.string.processes_field_started), Format.longDate(details.started)),
        Fact(stringResource(R.string.processes_field_running), Format.duration(details.runningSeconds)),
        Fact(stringResource(R.string.processes_field_cpu), process.cpu?.let(StatusFormat::percent), mono = true),
        Fact(stringResource(R.string.processes_field_cpu_time), Format.duration(details.cpuSeconds)),
        Fact(
            stringResource(R.string.processes_field_memory),
            "${StatusFormat.bytes(process.memory)} (${StatusFormat.percent(process.memoryPercent)})",
            mono = true,
        ),
        Fact(stringResource(R.string.processes_field_virtual_memory), StatusFormat.bytes(details.virtualMemory), mono = true),
        Fact(stringResource(R.string.processes_field_threads), details.threads.toString(), mono = true),
        Fact(stringResource(R.string.processes_field_terminal), details.terminal, mono = true),
        Fact(stringResource(R.string.processes_field_priority), details.priority.toString(), mono = true),
        Fact("Nice", details.nice.toString(), mono = true),
        Fact(stringResource(R.string.processes_field_children), details.children.toString(), mono = true),
        Fact(stringResource(R.string.processes_field_descendants), details.descendants.toString(), mono = true),
    )
}
