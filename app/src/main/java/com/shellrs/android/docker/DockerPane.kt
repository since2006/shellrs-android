package com.shellrs.android.docker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.containerCommand
import com.shellrs.android.describe.containerState
import com.shellrs.android.describe.dockerItem
import com.shellrs.android.describe.dockerKept
import com.shellrs.android.describe.dockerLabel
import com.shellrs.android.describe.dockerObject
import com.shellrs.android.describe.dockerSection
import com.shellrs.android.describe.dockerUsage
import com.shellrs.android.describe.dockerValue
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.FoldMark
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.RowAction
import com.shellrs.android.design.Segments
import com.shellrs.android.design.Space
import com.shellrs.android.design.StatusDot
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Toasts
import com.shellrs.android.design.Type
import com.shellrs.android.design.folds
import com.shellrs.android.design.pressable
import com.shellrs.android.files.BackAction
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.ActionGrid
import com.shellrs.android.tools.Asked
import com.shellrs.android.tools.BusyMark
import com.shellrs.android.tools.CardSection
import com.shellrs.android.tools.Fact
import com.shellrs.android.tools.FactCard
import com.shellrs.android.tools.LogCard
import com.shellrs.android.tools.LogPage
import com.shellrs.android.tools.PrintedCard
import com.shellrs.android.tools.ReadDetails
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.RowState
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolCards
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolHeading
import com.shellrs.android.tools.ToolList
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolPrompts
import com.shellrs.android.tools.ToolRow
import com.shellrs.android.tools.ToolStack
import com.shellrs.android.tools.ToolSteps
import com.shellrs.android.tools.ToolWords
import com.shellrs.android.tools.rememberToolSteps
import com.shellrs.core.ContainerCommand
import com.shellrs.core.ContainerState
import com.shellrs.core.DockerBody
import com.shellrs.core.DockerContainer
import com.shellrs.core.DockerDetails
import com.shellrs.core.DockerItem
import com.shellrs.core.DockerObject
import com.shellrs.core.DockerProject
import com.shellrs.core.DockerReading
import com.shellrs.core.DockerUsage

/** The pages over Docker's lists, each of what was listed when it opened. */
private sealed interface Step {
    data class Container(val container: DockerContainer) : Step
    data class Logs(val container: DockerContainer) : Step
    data class Item(val item: DockerItem) : Step
}

/** What the pages do to Docker, each asked about first if it takes something away. */
private class Doing(
    val control: (Containers, ContainerCommand, onDone: () -> Unit) -> Unit,
    val remove: (Removal, onRemoved: () -> Unit) -> Unit,
)

/**
 * Docker beside a terminal or over it, as the desktop's right sidebar has it: the host's
 * containers by compose project, its volumes, images and networks; a tap opens one in full, a
 * container with its output.
 */
@Composable
fun DockerPane(session: TerminalSession) {
    val docker = session.openDocker()
    val connected = session.state == TerminalSession.State.Connected
    val steps = rememberToolSteps<Step>()
    var asked by remember { mutableStateOf<Asked?>(null) }
    val doing = remember(docker) {
        Doing(
            control = { containers, command, onDone ->
                val question = DockerModel.question(containers, command)
                val run = { docker.control(containers, command, onDone) }
                if (question == null) run() else asked = Asked(question.first, question.second, Describe.containerCommand(command), run = run)
            },
            remove = { removal, onRemoved ->
                val (title, message) = DockerModel.question(removal)
                asked = Asked(title, message, Words.get(R.string.delete), danger = true) { docker.remove(removal, onRemoved) }
            },
        )
    }
    LaunchedEffect(docker, connected) { docker.read() }

    Toasts(docker.notice, { docker.notice = null }) {
        ToolStack(steps, first = { Lists(docker, steps, doing) }) { step ->
            when (step) {
                is Step.Container -> ContainerPage(docker, step.container, steps, doing)
                is Step.Logs -> LogPage(stringResource(R.string.docker_tab_logs), step.container.name, steps::back) { docker.logs(step.container.id) }
                is Step.Item -> ItemPage(docker, step.item, steps, doing)
            }
        }
    }
    ToolPrompts(asked, { asked = it }, docker.problem) { docker.problem = null }
}

@Composable
private fun words() = ToolWords(
    away = stringResource(R.string.docker_not_connected),
    missing = ToolWords.Said(stringResource(R.string.docker_missing)),
) { ToolWords.Said(stringResource(R.string.docker_unsupported)) }

@Composable
private fun Lists(docker: DockerModel, steps: ToolSteps<Step>, doing: Doing) {
    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.tool_docker), docker.summary) {
            RefreshButton(docker.reading, docker::read)
        }
        ToolContent(docker.read, docker.unread, words(), again = docker::read) { read ->
            Segments(
                DockerTab.entries,
                docker.tab,
                { docker.tab = it },
                Modifier.padding(start = Space.x16, end = Space.x16, bottom = Space.x8),
                count = docker::count,
            ) {
                stringResource(
                    when (it) {
                        DockerTab.CONTAINERS -> R.string.docker_containers
                        DockerTab.VOLUMES -> R.string.docker_volumes
                        DockerTab.IMAGES -> R.string.docker_images
                        DockerTab.NETWORKS -> R.string.docker_networks
                    },
                )
            }
            if (docker.count(docker.tab) == 0) {
                EmptyPage(
                    stringResource(
                        when (docker.tab) {
                            DockerTab.CONTAINERS -> R.string.docker_no_containers
                            DockerTab.VOLUMES -> R.string.docker_no_volumes
                            DockerTab.IMAGES -> R.string.docker_no_images
                            DockerTab.NETWORKS -> R.string.docker_no_networks
                        },
                    ),
                )
            } else {
                Listed(docker, read, steps, doing)
            }
        }
    }
}

@Composable
private fun Listed(docker: DockerModel, read: DockerReading.Engine, steps: ToolSteps<Step>, doing: Doing) {
    val container = @Composable { it: DockerContainer -> ContainerRow(docker, it, doing) { steps.open(Step.Container(it)) } }
    val item = @Composable { it: DockerItem -> ItemRow(docker, it, doing) { steps.open(Step.Item(it)) } }
    ToolList(of = docker.tab) {
        when (docker.tab) {
            DockerTab.CONTAINERS -> {
                items(read.projects, key = { "project ${it.name}" }) { ProjectCard(docker, it, doing, container) }
                if (read.standalone.isNotEmpty()) {
                    if (read.projects.isNotEmpty()) {
                        item(key = "standalone") { ToolHeading(stringResource(R.string.docker_standalone), read.standalone.size) }
                    }
                    items(read.standalone, key = { it.id }) { container(it) }
                }
            }
            DockerTab.VOLUMES -> items(read.volumes, key = { it.id }) { item(it) }
            DockerTab.IMAGES -> items(read.images, key = { it.id }) { item(it) }
            DockerTab.NETWORKS -> items(read.networks, key = { it.id }) { item(it) }
        }
        docker.engine?.let { item(key = "engine") { ToolNote(it) } }
    }
}

/** Green up, orange on its way or paused, red dead, the rest quiet. */
private val ContainerState.color: Color
    @Composable get() = when (this) {
        ContainerState.RUNNING -> Theme.colors.ok
        ContainerState.PAUSED, ContainerState.RESTARTING, ContainerState.REMOVING -> Theme.colors.warn
        ContainerState.DEAD -> Theme.colors.danger
        ContainerState.CREATED, ContainerState.EXITED -> Theme.colors.control
    }

private val ContainerCommand.icon: Lucide
    get() = when (this) {
        ContainerCommand.START -> Lucide.PLAY
        ContainerCommand.STOP -> Lucide.CIRCLE_STOP
        ContainerCommand.RESTART -> Lucide.ROTATE_CW
    }

/** Stop while something in it is up, else start; and restart. */
private fun commands(up: Boolean): List<ContainerCommand> =
    listOf(if (up) ContainerCommand.STOP else ContainerCommand.START, ContainerCommand.RESTART)

private fun removal(item: DockerItem) = Removal(item.`object`, item.id, Describe.dockerItem(item))

private fun removal(container: DockerContainer) = Removal(DockerObject.CONTAINER, container.id, container.name)

/** A compose project: how many of its containers run, all of them started or stopped at once; a tap shows them. */
@Composable
private fun ProjectCard(docker: DockerModel, project: DockerProject, doing: Doing, container: @Composable (DockerContainer) -> Unit) {
    val open = docker.isUnfolded(project)
    CardColumn(Modifier.padding(start = Space.x8, end = Space.x8, top = Space.x4, bottom = Space.x8)) {
        Row(Modifier.padding(end = Space.x4), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .folds(open) { docker.toggle(project) }
                    .pressable(radius = 0.dp) { docker.toggle(project) }
                    .heightIn(min = Dimens.row)
                    .padding(start = Space.x12, top = Space.x6, bottom = Space.x6),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x8),
            ) {
                FoldMark(open)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                    Text(project.name, style = Type.itemStrong, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    Text(
                        stringResource(R.string.docker_project_running, project.running.toInt(), project.containers.size),
                        style = Type.note,
                        color = Theme.colors.textMuted,
                        maxLines = 1,
                    )
                }
            }
            if (docker.busy == project.name) {
                BusyMark()
            } else {
                for (command in commands(up = project.running > 0u)) {
                    IconAction(
                        command.icon,
                        Describe.containerCommand(command),
                        { doing.control(Containers(project), command) {} },
                        enabled = docker.busy == null,
                        size = Dimens.icon,
                    )
                }
            }
        }
        if (open) {
            CardLine()
            Column(Modifier.padding(vertical = Space.x4)) {
                project.containers.forEach { container(it) }
            }
        }
    }
}

/** A container: its image and ports, and how it is doing. */
@Composable
private fun ContainerRow(docker: DockerModel, container: DockerContainer, doing: Doing, onOpen: () -> Unit) {
    // One command runs at a time.
    val idle = docker.busy == null
    val actions = commands(container.up).map { command ->
        RowAction(Describe.containerCommand(command), command.icon, enabled = idle) { doing.control(Containers(container), command) {} }
    }
    // Docker removes a running container only by force.
    val remove = RowAction(stringResource(R.string.delete), Lucide.TRASH, danger = true, enabled = idle) { doing.remove(removal(container)) {} }
    ToolRow(
        container.name,
        onOpen,
        details = listOf(container.image, container.ports).filter { it.isNotEmpty() }.joinToString(" · "),
        mono = true,
        busy = docker.busy == container.name,
        actions = if (container.up) actions else actions + remove,
        lead = { StatusDot(container.state.color) },
        tail = { RowState(Describe.containerState(container.state), bad = container.state == ContainerState.DEAD) },
    )
}

/** A volume, an image or a network, and removing it when nothing uses it. */
@Composable
private fun ItemRow(docker: DockerModel, item: DockerItem, doing: Doing, onOpen: () -> Unit) {
    val name = Describe.dockerItem(item)
    val usage = Describe.dockerUsage(item)
    ToolRow(
        name,
        onOpen,
        details = item.detail,
        mono = true,
        busy = docker.busy == name,
        actions = if (item.usage == DockerUsage.Unused) {
            listOf(RowAction(stringResource(R.string.delete), Lucide.TRASH, danger = true, enabled = docker.busy == null) { doing.remove(removal(item)) {} })
        } else {
            emptyList()
        },
        tail = usage?.let { { RowState(it) } },
    )
}

/** 删除 on the bar of what it is about, which goes with it. */
@Composable
private fun RemoveAction(docker: DockerModel, removal: Removal, steps: ToolSteps<Step>, doing: Doing) {
    IconAction(
        Lucide.TRASH,
        stringResource(R.string.delete),
        { doing.remove(removal, steps::clear) },
        enabled = docker.busy == null,
        size = Dimens.icon,
    )
}

/** A container in full and the last of its output, with what can be done to it. */
@Composable
private fun ContainerPage(docker: DockerModel, listed: DockerContainer, steps: ToolSteps<Step>, doing: Doing) {
    val container = docker.container(listed.id) ?: listed
    // Counts the commands run: both are read again after one.
    var turn by remember { mutableIntStateOf(0) }
    var details by remember { mutableStateOf<Result<List<DockerDetails>>?>(null) }
    var logs by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(turn) { details = docker.details(DockerObject.CONTAINER, listed.id) }
    LaunchedEffect(turn) { logs = docker.logs(listed.id) }
    Column(Modifier.fillMaxSize()) {
        ToolBar(
            container.name,
            "${Describe.containerState(container.state)} · ${container.image}",
            lead = { BackAction(steps::back) },
        ) {
            if (!container.up) {
                RemoveAction(docker, removal(container), steps, doing)
            }
        }
        ToolCards {
            ActionGrid(
                commands(container.up).map { command ->
                    RowAction(Describe.containerCommand(command), command.icon, enabled = docker.busy == null) {
                        doing.control(Containers(container), command) { turn++ }
                    }
                },
            )
            CardSection(stringResource(R.string.docker_tab_logs)) { LogCard(logs) { steps.open(Step.Logs(container)) } }
            ReadDetails(details) { Sections(it) }
        }
    }
}

/** A volume, an image or a network in full, and removing it. */
@Composable
private fun ItemPage(docker: DockerModel, listed: DockerItem, steps: ToolSteps<Step>, doing: Doing) {
    val item = docker.item(listed.`object`, listed.id) ?: listed
    val kept = Describe.dockerKept(item.usage)
    var details by remember { mutableStateOf<Result<List<DockerDetails>>?>(null) }
    LaunchedEffect(item) { details = docker.details(item.`object`, item.id, item.usedBy) }
    Column(Modifier.fillMaxSize()) {
        ToolBar(
            Describe.dockerItem(item),
            "${Describe.dockerObject(item.`object`)} · ${item.detail}",
            lead = { BackAction(steps::back) },
        ) {
            if (kept == null) {
                RemoveAction(docker, removal(item), steps, doing)
            }
        }
        ToolCards {
            ReadDetails(details) { Sections(it) }
            if (kept != null) {
                Box(Modifier.padding(top = Space.x4)) { ToolNote(kept) }
            }
        }
    }
}

/** What Docker says of something, part by part, those that say anything. */
@Composable
private fun Sections(sections: List<DockerDetails>) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.x16)) {
        for (section in sections) {
            val title = Describe.dockerSection(section.section)
            when (val body = section.body) {
                is DockerBody.Rows -> if (body.rows.isNotEmpty()) {
                    CardSection(title) {
                        FactCard(body.rows.map { Fact(Describe.dockerLabel(it.label), Describe.dockerValue(it.value), mono = true) })
                    }
                }
                is DockerBody.Names -> if (body.names.isNotEmpty()) {
                    CardSection(title) { PrintedCard(body.names.joinToString("\n")) }
                }
                is DockerBody.Lines -> if (body.lines.isNotEmpty()) {
                    CardSection(title) { PrintedCard(body.lines.joinToString("\n")) }
                }
            }
        }
    }
}
