package com.shellrs.android.services

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.copyText
import com.shellrs.android.app.goodColor
import com.shellrs.android.app.warningColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.serviceCommand
import com.shellrs.android.describe.serviceFileState
import com.shellrs.android.describe.serviceLoadState
import com.shellrs.android.describe.serviceState
import com.shellrs.android.describe.serviceSubState
import com.shellrs.android.snippets.SearchField
import com.shellrs.android.status.StatusFormat
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.DetailField
import com.shellrs.android.tools.DetailsDialog
import com.shellrs.android.tools.Printed
import com.shellrs.android.tools.Reading
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.Said
import com.shellrs.android.tools.StateTag
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.ToolSummary
import com.shellrs.core.HostService
import com.shellrs.core.ServiceCommand
import com.shellrs.core.ServiceKind
import com.shellrs.core.ServiceState
import com.shellrs.core.ServiceStatus

/** Something to do to a service, once the user agrees. */
private class Asked(val service: HostService, val command: ServiceCommand, val title: String, val message: String, val onDone: () -> Unit)

/**
 * 系统服务 beside a terminal or over it, as the desktop's right sidebar has it: the host's systemd
 * services, the administrator's own first; a tap opens one's state, journal and commands.
 */
@Composable
fun ServicesPane(session: TerminalSession, place: ToolPlace, onClose: () -> Unit) {
    val services = session.openServices()
    val connected = session.state == TerminalSession.State.Connected
    var searching by remember { mutableStateOf(services.query.isNotEmpty()) }
    var opened by remember { mutableStateOf<HostService?>(null) }
    var asked by remember { mutableStateOf<Asked?>(null) }

    /** Runs [command], once agreed to if it takes something away. */
    fun control(service: HostService, command: ServiceCommand, onDone: () -> Unit = {}) {
        val question = ServicesModel.question(service, command)
        if (question == null) {
            services.control(service, command, onDone)
        } else {
            asked = Asked(service, command, question.first, question.second, onDone)
        }
    }

    LaunchedEffect(services, connected) { services.read() }
    Said(services.notice) { services.notice = null }

    Column(Modifier.fillMaxSize()) {
        ToolBar(
            stringResource(R.string.tool_services),
            place,
            onClose,
            subtitle = services.summary?.let { { ToolSummary(it, if (services.degraded) warningColor() else MaterialTheme.colorScheme.onSurfaceVariant) } },
        ) {
            if (services.read != null) {
                IconButton(onClick = {
                    searching = !searching
                    if (!searching) services.query = ""
                }) {
                    Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = stringResource(R.string.tools_search))
                }
            }
            RefreshButton(services.reading, services::read)
        }
        ToolContent(services.read, services.unread, Icons.Outlined.Dns, words = { problemText(it) }) {
            if (searching) {
                SearchField(services.query, stringResource(R.string.services_search)) { services.query = it }
            }
            Filters(services)
            Services(services, onOpen = { opened = it }, onCommand = { service, command -> control(service, command) })
        }
    }

    opened?.let { service ->
        ServiceDetails(services, service, onCommand = { now, command, onDone -> control(now, command, onDone) }, onClose = { opened = null })
    }
    asked?.let {
        ConfirmDialog(
            it.title,
            it.message,
            Describe.serviceCommand(it.command),
            onConfirm = { services.control(it.service, it.command, it.onDone) },
            onDismiss = { asked = null },
        )
    }
    ProblemDialog(services.problem) { services.problem = null }
}

@Composable
private fun problemText(problem: ToolProblem): String = when (problem) {
    ToolProblem.NotConnected -> stringResource(R.string.services_not_connected)
    ToolProblem.Missing -> stringResource(R.string.services_no_systemd)
    is ToolProblem.Unsupported -> when (val system = problem.system) {
        null -> stringResource(R.string.services_unsupported)
        "Linux" -> stringResource(R.string.services_no_systemd)
        else -> stringResource(R.string.services_unsupported_system, system)
    }
    is ToolProblem.Failed -> problem.reason
}

/** 全部, 运行中, 已停止 and 失败, each with how many the search finds. */
@Composable
private fun Filters(services: ServicesModel) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (filter in ServiceFilter.entries) {
            val label = when (filter) {
                ServiceFilter.ALL -> R.string.services_filter_all
                ServiceFilter.RUNNING -> R.string.services_active
                ServiceFilter.STOPPED -> R.string.services_inactive
                ServiceFilter.FAILED -> R.string.services_failed
            }
            FilterChip(
                selected = services.filter == filter,
                onClick = { services.filter = filter },
                label = { Text("${stringResource(label)} ${services.count(filter)}") },
            )
        }
    }
}

@Composable
private fun Services(services: ServicesModel, onOpen: (HostService) -> Unit, onCommand: (HostService, ServiceCommand) -> Unit) {
    val shown = services.shown
    val list = rememberLazyListState()
    // Another tab or another search is another list.
    LaunchedEffect(services.filter, services.query) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        if (shown.isEmpty()) {
            item { ToolNote(stringResource(if (services.query.isBlank()) R.string.services_empty else R.string.services_no_match)) }
        }
        for ((custom, group) in shown) {
            item(key = custom) {
                Text(
                    "${stringResource(if (custom) R.string.services_custom else R.string.tool_services)} ${group.size}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                )
            }
            items(group, key = { it.name }) { service ->
                ServiceRow(service, busy = services.busy == service.name, enabled = services.busy == null, { onOpen(service) }) { onCommand(service, it) }
            }
        }
    }
}

/** Green running, red failed, yellow on its way up or down, the rest quiet. */
@Composable
private fun stateColor(state: ServiceState): Color = when (state) {
    ServiceState.ACTIVE, ServiceState.RELOADING -> goodColor()
    ServiceState.FAILED -> MaterialTheme.colorScheme.error
    ServiceState.ACTIVATING, ServiceState.DEACTIVATING -> warningColor()
    ServiceState.INACTIVE, ServiceState.OTHER -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun ServiceCommand.icon(): ImageVector = when (this) {
    ServiceCommand.START -> Icons.Default.PlayArrow
    ServiceCommand.STOP -> Icons.Default.Stop
    ServiceCommand.RESTART -> Icons.Default.RestartAlt
    ServiceCommand.ENABLE -> Icons.Default.CheckCircle
    ServiceCommand.DISABLE -> Icons.Default.Block
}

/** A service: its name and what it is for, how it is doing, and starting or stopping it. */
@Composable
private fun ServiceRow(service: HostService, busy: Boolean, enabled: Boolean, onOpen: () -> Unit, onCommand: (ServiceCommand) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(service.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                service.description.ifEmpty { stringResource(R.string.services_no_description) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StateTag(Describe.serviceState(service.state), stateColor(service.state))
                Describe.serviceFileState(service.fileState)?.let {
                    StateTag(it, if (service.fileState.startsWith("enabled")) goodColor() else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (busy) {
            CircularProgressIndicator(Modifier.padding(horizontal = 14.dp).size(20.dp), strokeWidth = 2.dp)
        } else {
            for (command in service.commands) {
                IconButton(onClick = { onCommand(command) }, enabled = enabled) {
                    Icon(command.icon(), contentDescription = Describe.serviceCommand(command))
                }
            }
        }
    }
}

/** A service's state in full and its journal, with what can be done to it. */
@Composable
private fun ServiceDetails(
    services: ServicesModel,
    listed: HostService,
    onCommand: (HostService, ServiceCommand, () -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    // Read again after a command.
    var turn by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<Result<ServiceStatus>?>(null) }
    var journal by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(turn) { status = services.status(listed) }
    LaunchedEffect(turn, tab) {
        if (tab == 1) {
            journal = services.journal(listed)
        }
    }
    val service = status?.getOrNull()?.service ?: listed
    DetailsDialog(
        service.name,
        service.description.ifEmpty { stringResource(R.string.services_no_description) },
        onClose,
        actions = {
            val text = journal?.getOrNull()
            if (tab == 1 && text != null) {
                IconButton(onClick = { copyText(context, text) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.services_copy_journal))
                }
            }
        },
        commands = {
            for (command in service.commands + listOfNotNull(service.bootCommand)) {
                FilledTonalButton(onClick = { onCommand(service, command) { turn++ } }, enabled = services.busy == null) {
                    Icon(command.icon(), contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp))
                    Text(Describe.serviceCommand(command))
                }
            }
        },
    ) {
        PrimaryTabRow(tab) {
            Tab(tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.services_tab_status)) })
            Tab(tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.services_tab_journal)) })
        }
        if (tab == 0) {
            Read(status) { StatusFields(it) }
        } else {
            Read(journal) { Journal(it) }
        }
    }
}

/** What was [read] in full, why it could not be, or that it is on its way. */
@Composable
private fun <T> Read(read: Result<T>?, content: @Composable (T) -> Unit) {
    when {
        read == null -> Reading()
        else -> read.fold(onSuccess = { content(it) }, onFailure = { ToolNote(it.message.orEmpty()) })
    }
}

@Composable
private fun StatusFields(status: ServiceStatus) {
    val service = status.service
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
        DetailField(stringResource(R.string.services_field_load), Describe.serviceLoadState(status.load))
        DetailField(stringResource(R.string.services_field_active), "${Describe.serviceState(service.state)} / ${Describe.serviceSubState(status.sub)}")
        DetailField(stringResource(R.string.services_field_boot), Describe.serviceFileState(service.fileState) ?: "—")
        DetailField(stringResource(R.string.services_field_main_pid), status.mainPid?.toString() ?: "—")
        DetailField(stringResource(R.string.status_memory), status.memory?.let(StatusFormat::bytes) ?: "—")
        DetailField(stringResource(R.string.services_field_tasks), status.tasks?.toString() ?: "—")
        DetailField(stringResource(R.string.services_field_restarts), status.restarts?.toString() ?: "—")
        DetailField(stringResource(R.string.services_field_exit_status), status.exitStatus?.toString() ?: "—")
        DetailField(stringResource(R.string.services_field_started), status.started ?: "—")
        // When it last went down; while it runs, that is history.
        DetailField(stringResource(R.string.services_field_stopped), status.stopped?.takeIf { service.kind != ServiceKind.RUNNING } ?: "—")
        DetailField(stringResource(R.string.services_field_unit_file), status.path ?: "—")
    }
}

/** The journal, shown from its newest lines, the last. */
@Composable
private fun Journal(text: String) {
    val scroll = rememberScrollState()
    LaunchedEffect(text) {
        // Once laid out: before that there is nowhere to scroll to.
        withFrameNanos {}
        scroll.scrollTo(scroll.maxValue)
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp)) { Printed(text) }
}
