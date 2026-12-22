package com.shellrs.android.docker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.FormSection
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.Words
import com.shellrs.android.app.copyText
import com.shellrs.android.app.goodColor
import com.shellrs.android.app.warningColor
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
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.DetailsDialog
import com.shellrs.android.tools.Printed
import com.shellrs.android.tools.PrintedLog
import com.shellrs.android.tools.ReadDetails
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.Said
import com.shellrs.android.tools.StateTag
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.ToolSummary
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

/** Something that takes something away, done once the user agrees. */
private class Asked(val question: Pair<String, String>, val button: String, val run: () -> Unit)

/**
 * Docker beside a terminal or over it, as the desktop's right sidebar has it: the host's
 * containers by compose project, its volumes, images and networks; a tap opens one in full, a
 * container with its output.
 */
@Composable
fun DockerPane(session: TerminalSession, place: ToolPlace, onClose: () -> Unit) {
    val docker = session.openDocker()
    val connected = session.state == TerminalSession.State.Connected
    var openedContainer by remember { mutableStateOf<DockerContainer?>(null) }
    var openedItem by remember { mutableStateOf<DockerItem?>(null) }
    var asked by remember { mutableStateOf<Asked?>(null) }

    fun control(containers: Containers, command: ContainerCommand, onDone: () -> Unit = {}) {
        val question = DockerModel.question(containers, command)
        if (question == null) {
            docker.control(containers, command, onDone)
        } else {
            asked = Asked(question, Describe.containerCommand(command)) { docker.control(containers, command, onDone) }
        }
    }

    fun remove(removal: Removal) {
        asked = Asked(DockerModel.question(removal), Words.get(R.string.delete)) {
            docker.remove(removal) {
                openedContainer = null
                openedItem = null
            }
        }
    }

    LaunchedEffect(docker, connected) { docker.read() }
    Said(docker.notice) { docker.notice = null }

    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.tool_docker), place, onClose, subtitle = docker.summary?.let { { ToolSummary(it) } }) {
            RefreshButton(docker.reading, docker::read)
        }
        ToolContent(docker.read, docker.unread, Icons.Outlined.Inventory2, words = { problemText(it) }) { read ->
            Tabs(docker)
            Lists(
                docker,
                read,
                onContainer = { openedContainer = it },
                onItem = { openedItem = it },
                onCommand = { containers, command -> control(containers, command) },
                onRemove = ::remove,
            )
        }
    }

    openedContainer?.let { first ->
        ContainerDialog(
            docker,
            docker.container(first.id) ?: first,
            onCommand = ::control,
            onRemove = ::remove,
            onClose = { openedContainer = null },
        )
    }
    openedItem?.let { first ->
        ItemDialog(docker, docker.item(first.`object`, first.id) ?: first, onRemove = ::remove, onClose = { openedItem = null })
    }
    asked?.let {
        ConfirmDialog(it.question.first, it.question.second, it.button, onConfirm = it.run, onDismiss = { asked = null })
    }
    ProblemDialog(docker.problem) { docker.problem = null }
}

@Composable
private fun problemText(problem: ToolProblem): String = when (problem) {
    ToolProblem.NotConnected -> stringResource(R.string.docker_not_connected)
    ToolProblem.Missing -> stringResource(R.string.docker_missing)
    is ToolProblem.Unsupported -> stringResource(R.string.docker_unsupported)
    is ToolProblem.Failed -> problem.reason
}

/** 容器, 卷, 镜像 and 网络, each with how many there are. */
@Composable
private fun Tabs(docker: DockerModel) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (tab in DockerTab.entries) {
            val label = when (tab) {
                DockerTab.CONTAINERS -> R.string.docker_containers
                DockerTab.VOLUMES -> R.string.docker_volumes
                DockerTab.IMAGES -> R.string.docker_images
                DockerTab.NETWORKS -> R.string.docker_networks
            }
            FilterChip(
                selected = docker.tab == tab,
                onClick = { docker.tab = tab },
                label = { Text("${stringResource(label)} ${docker.count(tab)}") },
            )
        }
    }
}

@Composable
private fun Lists(
    docker: DockerModel,
    read: DockerReading.Engine,
    onContainer: (DockerContainer) -> Unit,
    onItem: (DockerItem) -> Unit,
    onCommand: (Containers, ContainerCommand) -> Unit,
    onRemove: (Removal) -> Unit,
) {
    val tab = docker.tab
    val list = rememberLazyListState()
    LaunchedEffect(tab) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
        if (docker.count(tab) == 0) {
            item {
                ToolNote(
                    stringResource(
                        when (tab) {
                            DockerTab.CONTAINERS -> R.string.docker_no_containers
                            DockerTab.VOLUMES -> R.string.docker_no_volumes
                            DockerTab.IMAGES -> R.string.docker_no_images
                            DockerTab.NETWORKS -> R.string.docker_no_networks
                        },
                    ),
                )
            }
        }
        when (tab) {
            DockerTab.CONTAINERS -> {
                items(read.projects, key = { "project ${it.name}" }) { ProjectCard(docker, it, onContainer, onCommand) }
                if (read.standalone.isNotEmpty()) {
                    item(key = "standalone") {
                        Text(
                            stringResource(R.string.docker_standalone),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(read.standalone, key = { it.id }) { ContainerRow(docker, it, onContainer, onCommand) }
                }
            }
            DockerTab.VOLUMES -> items(read.volumes, key = { it.id }) { ItemRow(docker, it, onItem, onRemove) }
            DockerTab.IMAGES -> items(read.images, key = { it.id }) { ItemRow(docker, it, onItem, onRemove) }
            DockerTab.NETWORKS -> items(read.networks, key = { it.id }) { ItemRow(docker, it, onItem, onRemove) }
        }
    }
}

/** Green up, yellow on its way or paused, red dead, the rest quiet. */
@Composable
private fun stateColor(state: ContainerState): Color = when (state) {
    ContainerState.RUNNING -> goodColor()
    ContainerState.PAUSED, ContainerState.RESTARTING, ContainerState.REMOVING -> warningColor()
    ContainerState.DEAD -> MaterialTheme.colorScheme.error
    ContainerState.CREATED, ContainerState.EXITED -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(8.dp).background(color, CircleShape))
}

private fun ContainerCommand.icon(): ImageVector = when (this) {
    ContainerCommand.START -> Icons.Default.PlayArrow
    ContainerCommand.STOP -> Icons.Default.Stop
    ContainerCommand.RESTART -> Icons.Default.RestartAlt
}

/** Stop while something in it is up, else start; and restart. */
private fun commands(up: Boolean): List<ContainerCommand> =
    listOf(if (up) ContainerCommand.STOP else ContainerCommand.START, ContainerCommand.RESTART)

@Composable
private fun CommandButtons(docker: DockerModel, containers: Containers, up: Boolean, onCommand: (Containers, ContainerCommand) -> Unit) {
    if (docker.busy == containers.name) {
        CircularProgressIndicator(Modifier.padding(horizontal = 14.dp).size(20.dp), strokeWidth = 2.dp)
        return
    }
    for (command in commands(up)) {
        IconButton(onClick = { onCommand(containers, command) }, enabled = docker.busy == null) {
            Icon(command.icon(), contentDescription = Describe.containerCommand(command))
        }
    }
}

/** A compose project: how many of its containers run, all of them started or stopped at once, and the containers when unfolded. */
@Composable
private fun ProjectCard(
    docker: DockerModel,
    project: DockerProject,
    onContainer: (DockerContainer) -> Unit,
    onCommand: (Containers, ContainerCommand) -> Unit,
) {
    val unfolded = docker.isUnfolded(project)
    val total = project.containers.size
    val running = project.running.toInt()
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { docker.toggle(project) }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    if (unfolded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Dot(
                    when (running) {
                        0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        total -> goodColor()
                        else -> warningColor()
                    },
                )
                Column(Modifier.weight(1f)) {
                    Text(project.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    Detail(stringResource(R.string.docker_project_running, running, total))
                    project.workingDir?.let { Detail(it) }
                }
                Row { CommandButtons(docker, Containers(project), up = running > 0, onCommand) }
            }
            if (unfolded) {
                for (container in project.containers) {
                    HorizontalDivider()
                    ContainerRow(docker, container, onContainer, onCommand, inProject = true)
                }
            }
        }
    }
}

@Composable
private fun Detail(text: String, lines: Int = 1) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = lines,
        overflow = if (lines == 1) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis,
    )
}

@Composable
private fun ContainerRow(
    docker: DockerModel,
    container: DockerContainer,
    onOpen: (DockerContainer) -> Unit,
    onCommand: (Containers, ContainerCommand) -> Unit,
    inProject: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen(container) }
            .padding(start = if (inProject) 36.dp else 16.dp, end = if (inProject) 0.dp else 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Dot(stateColor(container.state))
        Column(Modifier.weight(1f)) {
            Text(container.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Detail("${Describe.containerState(container.state)} · ${container.ports.ifEmpty { container.image }}", lines = 2)
        }
        Row { CommandButtons(docker, Containers(container), container.up, onCommand) }
    }
}

private fun removal(item: DockerItem) = Removal(item.`object`, item.id, Describe.dockerItem(item))

/** A volume, an image or a network, and removing it when nothing uses it. */
@Composable
private fun ItemRow(docker: DockerModel, item: DockerItem, onOpen: (DockerItem) -> Unit, onRemove: (Removal) -> Unit) {
    val name = Describe.dockerItem(item)
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(item) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Without a button beside it the text ends where the other lists' does.
        val end = if (docker.busy == name || item.usage == DockerUsage.Unused) 0.dp else 12.dp
        Column(Modifier.weight(1f).padding(end = end), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Detail(item.detail)
            UsageTag(item)
        }
        when {
            docker.busy == name -> CircularProgressIndicator(Modifier.padding(horizontal = 14.dp).size(20.dp), strokeWidth = 2.dp)
            item.usage == DockerUsage.Unused -> IconButton(onClick = { onRemove(removal(item)) }, enabled = docker.busy == null) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
            }
        }
    }
}

@Composable
private fun UsageTag(item: DockerItem) {
    Describe.dockerUsage(item)?.let {
        val used = item.usage == DockerUsage.InUse || item.usage is DockerUsage.Containers
        StateTag(it, if (used) goodColor() else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CommandButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp))
        Text(label)
    }
}

/** A container in full and its output, with what can be done to it. */
@Composable
private fun ContainerDialog(
    docker: DockerModel,
    container: DockerContainer,
    onCommand: (Containers, ContainerCommand, () -> Unit) -> Unit,
    onRemove: (Removal) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    // Read again after a command.
    var turn by remember { mutableIntStateOf(0) }
    var details by remember { mutableStateOf<Result<List<DockerDetails>>?>(null) }
    var logs by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(turn) { details = docker.details(DockerObject.CONTAINER, container.id) }
    LaunchedEffect(turn, tab) {
        if (tab == 1) {
            logs = docker.logs(container.id)
        }
    }
    DetailsDialog(
        container.name,
        "${Describe.containerState(container.state)} · ${container.image}",
        onClose,
        actions = {
            val text = logs?.getOrNull()
            if (tab == 1 && text != null) {
                IconButton(onClick = { copyText(context, text) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.docker_copy_logs))
                }
            }
        },
        commands = {
            val idle = docker.busy == null
            for (command in commands(container.up)) {
                CommandButton(command.icon(), Describe.containerCommand(command), idle) {
                    onCommand(Containers(container), command) { turn++ }
                }
            }
            // Docker removes a running container only by force.
            if (!container.up) {
                CommandButton(Icons.Default.Delete, stringResource(R.string.delete), idle) {
                    onRemove(Removal(DockerObject.CONTAINER, container.id, container.name))
                }
            }
        },
    ) {
        PrimaryTabRow(tab) {
            Tab(tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.docker_tab_details)) })
            Tab(tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.docker_tab_logs)) })
        }
        if (tab == 0) {
            ReadDetails(details) { Sections(it) }
        } else {
            ReadDetails(logs) { PrintedLog(it) }
        }
    }
}

/** A volume, an image or a network in full, and removing it. */
@Composable
private fun ItemDialog(docker: DockerModel, item: DockerItem, onRemove: (Removal) -> Unit, onClose: () -> Unit) {
    var details by remember { mutableStateOf<Result<List<DockerDetails>>?>(null) }
    LaunchedEffect(item) { details = docker.details(item.`object`, item.id, item.usedBy) }
    val kept = Describe.dockerKept(item.usage)
    DetailsDialog(
        Describe.dockerItem(item),
        "${Describe.dockerObject(item.`object`)} · ${item.detail}",
        onClose,
        commands = {
            CommandButton(Icons.Default.Delete, stringResource(R.string.delete), enabled = kept == null && docker.busy == null) {
                onRemove(removal(item))
            }
            if (kept != null) {
                Text(
                    kept,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        },
    ) {
        ReadDetails(details) { Sections(it) }
    }
}

@Composable
private fun Sections(sections: List<DockerDetails>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
        for (section in sections) {
            FormSection(Describe.dockerSection(section.section))
            when (val body = section.body) {
                is DockerBody.Rows -> {
                    for (row in body.rows) LongField(Describe.dockerLabel(row.label), Describe.dockerValue(row.value))
                    if (body.rows.isEmpty()) Empty()
                }
                is DockerBody.Names -> {
                    for (name in body.names) SelectionContainer(Modifier.padding(vertical = 4.dp)) { Text(name, style = MaterialTheme.typography.bodyMedium) }
                    if (body.names.isEmpty()) Empty()
                }
                is DockerBody.Lines ->
                    if (body.lines.isEmpty()) Empty() else Printed(body.lines.joinToString("\n"), Modifier.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun Empty() {
    Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
}

/** A field with its value under it: IDs, digests, paths and labels are long, on both sides. */
@Composable
private fun LongField(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyMedium) }
    }
}
