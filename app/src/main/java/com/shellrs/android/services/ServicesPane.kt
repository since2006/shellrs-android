package com.shellrs.android.services

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.serviceCommand
import com.shellrs.android.describe.serviceFileState
import com.shellrs.android.describe.serviceLoadState
import com.shellrs.android.describe.serviceState
import com.shellrs.android.describe.serviceSubState
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.RowAction
import com.shellrs.android.design.Segments
import com.shellrs.android.design.Space
import com.shellrs.android.design.StatusDot
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Toasts
import com.shellrs.android.files.BackAction
import com.shellrs.android.status.StatusFormat
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.ActionGrid
import com.shellrs.android.tools.Asked
import com.shellrs.android.tools.CardSection
import com.shellrs.android.tools.Fact
import com.shellrs.android.tools.FactCard
import com.shellrs.android.tools.LogCard
import com.shellrs.android.tools.LogPage
import com.shellrs.android.tools.NothingFound
import com.shellrs.android.tools.ReadDetails
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.RowState
import com.shellrs.android.tools.SearchAction
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolCards
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolHeading
import com.shellrs.android.tools.ToolList
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolPrompts
import com.shellrs.android.tools.ToolRow
import com.shellrs.android.tools.ToolSearch
import com.shellrs.android.tools.ToolStack
import com.shellrs.android.tools.ToolSteps
import com.shellrs.android.tools.ToolWords
import com.shellrs.android.tools.rememberToolSteps
import com.shellrs.core.HostService
import com.shellrs.core.ServiceCommand
import com.shellrs.core.ServiceKind
import com.shellrs.core.ServiceState
import com.shellrs.core.ServiceStatus

/** The pages over the services, each of what was listed when it opened. */
private sealed interface Step {
    val service: HostService

    data class Service(override val service: HostService) : Step
    data class Journal(override val service: HostService) : Step
}

/** Runs a command on a service, once agreed to if it takes something away; then what is given, whether it did it or not. */
private typealias Control = (HostService, ServiceCommand, onDone: () -> Unit) -> Unit

/**
 * 系统服务 beside a terminal or over it, as the desktop's right sidebar has it: the host's systemd
 * services, the administrator's own first; a tap opens one's state, journal and commands.
 */
@Composable
fun ServicesPane(session: TerminalSession) {
    val services = session.openServices()
    val connected = session.state == TerminalSession.State.Connected
    val steps = rememberToolSteps<Step>()
    var asked by remember { mutableStateOf<Asked?>(null) }
    val control: Control = { service, command, onDone ->
        val question = ServicesModel.question(service, command)
        val run = { services.control(service, command, onDone) }
        if (question == null) run() else asked = Asked(question.first, question.second, Describe.serviceCommand(command), run = run)
    }
    LaunchedEffect(services, connected) { services.read() }

    Toasts(services.notice, { services.notice = null }) {
        ToolStack(steps, first = { Lists(services, steps, control) }) { step ->
            when (step) {
                is Step.Service -> ServicePage(services, step.service, steps, control)
                is Step.Journal -> LogPage(stringResource(R.string.services_tab_journal), step.service.name, steps::back) { services.journal(step.service) }
            }
        }
    }
    ToolPrompts(asked, { asked = it }, services.problem) { services.problem = null }
}

@Composable
private fun words(): ToolWords {
    val only = stringResource(R.string.services_only_systemd)
    val without = ToolWords.Said(stringResource(R.string.services_no_systemd), only)
    return ToolWords(stringResource(R.string.services_not_connected), without) { system ->
        when (system) {
            "Linux" -> without
            null -> ToolWords.Said(stringResource(R.string.services_unsupported), only)
            else -> ToolWords.Said(stringResource(R.string.services_unsupported_system, system), only)
        }
    }
}

@Composable
private fun Lists(services: ServicesModel, steps: ToolSteps<Step>, control: Control) {
    var searching by remember { mutableStateOf(services.query.isNotEmpty()) }
    Column(Modifier.fillMaxSize()) {
        ToolBar(
            stringResource(R.string.tool_services),
            services.summary,
            subtitleColor = if (services.degraded) Theme.colors.warn else Theme.colors.textMuted,
        ) {
            if (services.read != null) {
                SearchAction(searching, { searching = it }) { services.query = it }
            }
            RefreshButton(services.reading, services::read)
        }
        ToolContent(services.read, services.unread, words(), again = services::read) { read ->
            if (searching) {
                ToolSearch(services.query, stringResource(R.string.services_search)) { services.query = it }
            }
            Segments(
                ServiceFilter.entries,
                services.filter,
                { services.filter = it },
                Modifier.padding(start = Space.x16, end = Space.x16, bottom = Space.x8),
                count = services::count,
            ) {
                stringResource(
                    when (it) {
                        ServiceFilter.ALL -> R.string.services_filter_all
                        ServiceFilter.RUNNING -> R.string.services_active
                        ServiceFilter.STOPPED -> R.string.services_inactive
                        ServiceFilter.FAILED -> R.string.services_failed
                    },
                )
            }
            val shown = services.shown
            when {
                shown.isNotEmpty() -> ToolList(of = services.filter to services.query) {
                    for ((custom, group) in shown) {
                        item(key = custom) { ToolHeading(stringResource(if (custom) R.string.services_custom else R.string.tool_services), group.size) }
                        items(group, key = { it.name }) { ServiceRow(services, it, control) { steps.open(Step.Service(it)) } }
                    }
                    read.version?.let { item(key = "version") { ToolNote(it) } }
                }
                services.query.isBlank() -> EmptyPage(stringResource(R.string.services_empty))
                else -> NothingFound(services.query) { services.query = "" }
            }
        }
    }
}

/** Green running, red failed, orange on its way up or down, the rest quiet. */
private val ServiceState.color: Color
    @Composable get() = when (this) {
        ServiceState.ACTIVE, ServiceState.RELOADING -> Theme.colors.ok
        ServiceState.FAILED -> Theme.colors.danger
        ServiceState.ACTIVATING, ServiceState.DEACTIVATING -> Theme.colors.warn
        ServiceState.INACTIVE, ServiceState.OTHER -> Theme.colors.control
    }

private val ServiceCommand.icon: Lucide
    get() = when (this) {
        ServiceCommand.START -> Lucide.PLAY
        ServiceCommand.STOP -> Lucide.CIRCLE_STOP
        ServiceCommand.RESTART -> Lucide.ROTATE_CW
        ServiceCommand.ENABLE -> Lucide.CIRCLE_CHECK
        ServiceCommand.DISABLE -> Lucide.BAN
    }

private val HostService.about: String
    @Composable get() = description.ifEmpty { stringResource(R.string.services_no_description) }

/** A service: its name and what it is for, and how it is doing. */
@Composable
private fun ServiceRow(services: ServicesModel, service: HostService, control: Control, onOpen: () -> Unit) {
    ToolRow(
        service.name,
        onOpen,
        details = service.about,
        busy = services.busy == service.name,
        actions = service.commands.map { command ->
            // One command runs at a time.
            RowAction(Describe.serviceCommand(command), command.icon, enabled = services.busy == null) { control(service, command) {} }
        },
        lead = { StatusDot(service.state.color) },
        tail = { RowState(Describe.serviceState(service.state), bad = service.state == ServiceState.FAILED) },
    )
}

/** A service's state in full and the last of its journal, with what can be done to it. */
@Composable
private fun ServicePage(services: ServicesModel, listed: HostService, steps: ToolSteps<Step>, control: Control) {
    // Counts the commands run: both are read again after one.
    var turn by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<Result<ServiceStatus>?>(null) }
    var journal by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(turn) { status = services.status(listed) }
    LaunchedEffect(turn) { journal = services.journal(listed) }
    val service = status?.getOrNull()?.service ?: listed
    Column(Modifier.fillMaxSize()) {
        ToolBar(service.name, service.about, lead = { BackAction(steps::back) })
        ToolCards {
            ActionGrid(
                (service.commands + listOfNotNull(service.bootCommand)).map { command ->
                    RowAction(Describe.serviceCommand(command), command.icon, enabled = services.busy == null) { control(service, command) { turn++ } }
                },
            )
            CardSection(stringResource(R.string.services_tab_journal)) { LogCard(journal) { steps.open(Step.Journal(listed)) } }
            CardSection(stringResource(R.string.services_tab_status)) { ReadDetails(status) { FactCard(facts(it)) } }
        }
    }
}

@Composable
private fun facts(status: ServiceStatus): List<Fact> {
    val service = status.service
    return listOf(
        Fact(stringResource(R.string.services_field_load), Describe.serviceLoadState(status.load)),
        Fact(stringResource(R.string.services_field_active), "${Describe.serviceState(service.state)} / ${Describe.serviceSubState(status.sub)}"),
        Fact(stringResource(R.string.services_field_boot), Describe.serviceFileState(service.fileState)),
        Fact(stringResource(R.string.services_field_main_pid), status.mainPid?.toString(), mono = true),
        Fact(stringResource(R.string.status_memory), status.memory?.let(StatusFormat::bytes), mono = true),
        Fact(stringResource(R.string.services_field_tasks), status.tasks?.toString(), mono = true),
        Fact(stringResource(R.string.services_field_restarts), status.restarts?.toString(), mono = true),
        Fact(stringResource(R.string.services_field_exit_status), status.exitStatus?.toString(), mono = true),
        Fact(stringResource(R.string.services_field_started), status.started, mono = true),
        // When it last went down; while it runs, that is history.
        Fact(stringResource(R.string.services_field_stopped), status.stopped?.takeIf { service.kind != ServiceKind.RUNNING }, mono = true),
        Fact(stringResource(R.string.services_field_unit_file), status.path, mono = true),
    )
}
