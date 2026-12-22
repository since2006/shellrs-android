package com.shellrs.android.processes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.FormSection
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.copyText
import com.shellrs.android.app.warningColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.android.describe.processState
import com.shellrs.android.snippets.SearchField
import com.shellrs.android.status.ProcessHeadings
import com.shellrs.android.status.ProcessRow
import com.shellrs.android.status.StatusFormat
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.DetailField
import com.shellrs.android.tools.DetailsDialog
import com.shellrs.android.tools.Printed
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.Said
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.ToolSummary
import com.shellrs.android.tools.WhileConnected
import com.shellrs.core.HostProcess
import com.shellrs.core.ProcessDetails
import com.shellrs.core.statusProcessLimit

/** A process to end, once the user agrees. */
private class Ending(val process: HostProcess, val force: Boolean)

/**
 * 进程管理 beside a terminal or over it, as the desktop's right sidebar has it: the host's
 * processes by memory or CPU; a tap opens one's details, to end it from.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProcessesPane(session: TerminalSession, place: ToolPlace, onClose: () -> Unit) {
    val processes = session.openProcesses()
    var searching by remember { mutableStateOf(processes.query.isNotEmpty()) }
    var opened by remember { mutableStateOf<ProcessDetails?>(null) }
    var ending by remember { mutableStateOf<Ending?>(null) }
    WhileConnected(session, processes::notConnected, processes::watch)
    Said(processes.notice) { processes.notice = null }

    Column(Modifier.fillMaxSize()) {
        ToolBar(
            stringResource(R.string.tool_processes),
            place,
            onClose,
            subtitle = processes.read?.let {
                {
                    val count = it.processes.size
                    ToolSummary(pluralStringResource(R.plurals.processes_summary, count, count, ProcessesModel.INTERVAL.inWholeSeconds.toInt()))
                }
            },
        ) {
            if (processes.read != null) {
                IconButton(onClick = {
                    searching = !searching
                    if (!searching) processes.query = ""
                }) {
                    Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = stringResource(R.string.tools_search))
                }
            }
            RefreshButton(processes.reading, processes::refresh)
        }
        ToolContent(processes.read, processes.unread, Icons.AutoMirrored.Outlined.ListAlt, words = { problemText(it) }) { read ->
            if (searching) {
                SearchField(processes.query, stringResource(R.string.processes_search)) { processes.query = it }
            }
            if (read.truncated) {
                Text(
                    stringResource(R.string.processes_truncated, statusProcessLimit().toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = warningColor(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            val order = processes.order
            // Sorted once for each reading, search and order, not at every frame.
            val shown = remember(read, processes.query, order) { processes.shown }
            val list = rememberLazyListState()
            LaunchedEffect(order, processes.query) { list.scrollToItem(0) }
            LazyColumn(Modifier.fillMaxSize(), state = list) {
                stickyHeader(key = "heading") {
                    ProcessHeadings(order, Modifier.background(MaterialTheme.colorScheme.surface)) { processes.order = it }
                }
                if (shown.isEmpty()) {
                    item { ToolNote(stringResource(if (processes.query.isBlank()) R.string.processes_empty else R.string.processes_no_match)) }
                }
                items(shown, key = { it.pid.toLong() }) { process ->
                    ProcessRow(
                        process.name,
                        listOf("PID ${process.pid}", process.user ?: "—", Describe.processState(process.state)),
                        process.cpu,
                        process.memory,
                        order,
                        Modifier.clickable { opened = processes.details(process.pid) },
                    )
                }
            }
        }
    }

    opened?.let { first ->
        // As each reading has it, and as it last was once it is gone.
        LaunchedEffect(processes.read) { processes.details(first.process.pid)?.let { if (it.started == first.started) opened = it } }
        Details(processes, first, onEnd = { ending = Ending(first.process, it) }, onClose = { opened = null })
    }
    ending?.let {
        val process = it.process
        val user = process.user ?: "—"
        ConfirmDialog(
            stringResource(if (it.force) R.string.processes_kill_title else R.string.processes_end_title, process.name),
            stringResource(if (it.force) R.string.processes_kill_message else R.string.processes_end_message, process.pid.toString(), user),
            stringResource(if (it.force) R.string.processes_kill else R.string.processes_end),
            onConfirm = { processes.end(process, it.force) { opened = null } },
            onDismiss = { ending = null },
        )
    }
    ProblemDialog(processes.problem) { processes.problem = null }
}

@Composable
private fun problemText(problem: ToolProblem): String = when (problem) {
    ToolProblem.NotConnected -> stringResource(R.string.processes_not_connected)
    ToolProblem.Missing -> stringResource(R.string.processes_unsupported)
    is ToolProblem.Unsupported ->
        problem.system?.let { stringResource(R.string.processes_unsupported_system, it) } ?: stringResource(R.string.processes_unsupported)
    is ToolProblem.Failed -> problem.reason
}

/** A process in full, its command line, and ending it. */
@Composable
private fun Details(processes: ProcessesModel, details: ProcessDetails, onEnd: (Boolean) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val process = details.process
    var command by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(process.pid) { command = processes.commandLine(process.pid) }
    val none = stringResource(R.string.processes_none)
    DetailsDialog(
        process.name,
        "PID ${process.pid} · ${process.user ?: "—"}",
        onClose,
        commands = {
            FilledTonalButton(onClick = { onEnd(false) }) {
                Icon(Icons.Default.StopCircle, contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp))
                Text(stringResource(R.string.processes_end))
            }
            FilledTonalButton(
                onClick = { onEnd(true) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Icon(Icons.Default.Dangerous, contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp))
                Text(stringResource(R.string.processes_kill))
            }
        },
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { FormSection(stringResource(R.string.processes_command)) }
                command?.getOrNull()?.let {
                    IconButton(onClick = { copyText(context, it) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.snippets_copy))
                    }
                }
            }
            when (val command = command) {
                null -> CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
                else -> command.fold(
                    onSuccess = { Printed(it, Modifier.padding(vertical = 8.dp)) },
                    onFailure = { Text(it.message.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)) },
                )
            }
            FormSection(stringResource(R.string.processes_info))
            DetailField(
                stringResource(R.string.processes_field_parent),
                details.parent?.let { parent -> details.parentName?.let { "$it ($parent)" } ?: "PID $parent" } ?: none,
            )
            DetailField(stringResource(R.string.processes_field_state), "${Describe.processState(process.state)} (${details.letters})")
            DetailField(stringResource(R.string.processes_field_started), Format.longDate(details.started))
            DetailField(stringResource(R.string.processes_field_running), Format.duration(details.runningSeconds))
            DetailField(stringResource(R.string.processes_field_cpu), process.cpu?.let(StatusFormat::percent) ?: "—")
            DetailField(stringResource(R.string.processes_field_cpu_time), Format.duration(details.cpuSeconds))
            DetailField(stringResource(R.string.processes_field_memory), "${StatusFormat.bytes(process.memory)} (${StatusFormat.percent(process.memoryPercent)})")
            DetailField(stringResource(R.string.processes_field_virtual_memory), StatusFormat.bytes(details.virtualMemory))
            DetailField(stringResource(R.string.processes_field_threads), details.threads.toString())
            DetailField(stringResource(R.string.processes_field_terminal), details.terminal ?: none)
            DetailField(stringResource(R.string.processes_field_priority), details.priority.toString())
            DetailField("Nice", details.nice.toString())
            DetailField(stringResource(R.string.processes_field_children), details.children.toString())
            DetailField(stringResource(R.string.processes_field_descendants), details.descendants.toString())
        }
    }
}
