package com.shellrs.android.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.Footer
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.subtitle
import com.shellrs.android.hosts.title
import com.shellrs.android.terminal.PromptDialog
import com.shellrs.core.HostSnapshot
import com.shellrs.core.LoadAverage

/**
 * A host's details on 状态, as someone looking after it would want them at a glance: how busy the
 * CPU is and on what, the load, memory and swap, each network interface and TCP, the disks filling
 * and how hard they work, the services that failed, and what the host is. The processes are a
 * panel of their own, from the bar. As iOS's `HostStatusView`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostStatusScreen(model: AppModel, monitor: HostMonitor, onBack: () -> Unit) {
    var answering by remember { mutableStateOf(false) }
    var showsProcesses by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    StatusPage(model, monitor)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(monitor.host.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { showsProcesses = true }, enabled = monitor.state == HostMonitor.State.Live) {
                        Icon(Icons.AutoMirrored.Outlined.ListAlt, contentDescription = stringResource(R.string.status_view_processes))
                    }
                    IconButton(onClick = { model.openTerminal(monitor.host) { failure = it } }) {
                        Icon(Icons.Outlined.Terminal, contentDescription = stringResource(R.string.status_open_terminal))
                    }
                },
            )
        },
    ) { padding ->
        val snapshot = monitor.snapshot
        val state = monitor.state
        val sections = DetailSections(monitor)
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "header") { Header(monitor, onAnswer = { answering = true }) }
            when {
                // Nothing more to read.
                state is HostMonitor.State.Unsupported -> Unit
                snapshot != null -> with(sections) { all(snapshot) }
                state == HostMonitor.State.Live || state == HostMonitor.State.Connecting -> item(key = "reading") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
    if (answering) {
        val prompt = (monitor.state as? HostMonitor.State.Asking)?.prompt
        if (prompt != null) {
            key(prompt.id) {
                PromptDialog(monitor.host.subtitle, prompt) { reply ->
                    monitor.answer(reply)
                    answering = false
                }
            }
        }
    }
    if (showsProcesses) {
        ProcessSheet(model, monitor, asDialog = model.isWide) { showsProcesses = false }
    }
    ProblemDialog(failure) { failure = null }
}

@Composable
private fun Header(monitor: HostMonitor, onAnswer: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HostMark(monitor.host, dimmed = monitor.state != HostMonitor.State.Live, size = 44.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    monitor.host.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StatusLine(monitor, MaterialTheme.typography.bodyMedium)
            }
        }
        when (monitor.state) {
            is HostMonitor.State.Asking -> TextButton(onClick = onAnswer) { Text(stringResource(R.string.sync_notice_review)) }
            is HostMonitor.State.Failed, is HostMonitor.State.Unsupported -> TextButton(onClick = monitor::reconnect) {
                Text(stringResource(R.string.terminal_reconnect))
            }
            HostMonitor.State.Idle, HostMonitor.State.Connecting, HostMonitor.State.Live -> Unit
        }
    }
    HorizontalDivider()
}

/** The detail page's sections, each a heading, its rows and what it says under them. */
class DetailSections(private val monitor: HostReadings) {
    fun LazyListScope.all(snapshot: HostSnapshot) {
        cpu(snapshot)
        memory(snapshot)
        network(snapshot)
        disks(snapshot)
        services()
        system(snapshot)
    }

    private fun LazyListScope.cpu(snapshot: HostSnapshot) = section("cpu", { CpuHeading(snapshot) }, footer = { CpuFooter(snapshot) }) {
        val cpu = snapshot.cpu
        if (cpu != null) {
            Hero(
                cpu.total,
                first = {
                    StatTile(stringResource(R.string.status_user), StatusFormat.percent(cpu.user), Modifier.weight(1f))
                    StatTile(stringResource(R.string.status_system), StatusFormat.percent(cpu.system), Modifier.weight(1f))
                },
                second = {
                    StatTile(stringResource(R.string.status_iowait), StatusFormat.percent(cpu.iowait), Modifier.weight(1f), note = cpu.iowait >= 10)
                    StatTile(stringResource(R.string.status_steal), StatusFormat.percent(cpu.steal), Modifier.weight(1f), note = cpu.steal >= 10)
                },
            )
        }
        HistoryChart(
            monitor.history,
            listOf(ChartSeries("CPU", MaterialTheme.colorScheme.primary) { it.cpu }),
            percent = true,
            format = StatusFormat::percent,
        )
        snapshot.load?.let { load ->
            LoadAverageRow(load, snapshot.cores)
            if (load.running != null && load.tasks != null) {
                Figure(stringResource(R.string.status_processes), stringResource(R.string.status_running_of, load.running.toString(), load.tasks.toString()))
            }
        }
        val cores = cpu?.cores.orEmpty()
        if (cores.size > 1) {
            Box(Modifier.padding(vertical = 4.dp)) { CoreBars(cores) }
        }
    }

    private fun LazyListScope.memory(snapshot: HostSnapshot) = section("memory", { Heading(stringResource(R.string.status_memory)) }) {
        val memory = snapshot.memory
        Hero(
            memory.percent,
            first = {
                StatTile(stringResource(R.string.status_used), StatusFormat.bytes(memory.used), Modifier.weight(1f))
                StatTile(stringResource(R.string.status_total), StatusFormat.bytes(memory.total), Modifier.weight(1f))
            },
            second = {
                StatTile(stringResource(R.string.status_available), StatusFormat.bytes(memory.available), Modifier.weight(1f))
                StatTile(stringResource(R.string.status_cache), StatusFormat.bytes(memory.buffers + memory.cached), Modifier.weight(1f))
            },
        )
        HistoryChart(
            monitor.history,
            listOf(ChartSeries(stringResource(R.string.status_memory), MaterialTheme.colorScheme.primary) { it.memory }),
            percent = true,
            format = StatusFormat::percent,
        )
        if (memory.swapTotal > 0uL) {
            MeterRow(
                stringResource(R.string.status_swap_space),
                memory.swapPercent,
                "${StatusFormat.bytes(memory.swapUsed)} / ${StatusFormat.bytes(memory.swapTotal)}",
            )
        } else {
            Figure(stringResource(R.string.status_swap_space), stringResource(R.string.status_off))
        }
    }

    private fun LazyListScope.network(snapshot: HostSnapshot) = section("network", { Heading(stringResource(R.string.status_network)) }) {
        val received = StatusColors.received()
        val transmitted = StatusColors.transmitted()
        snapshot.mainInterface?.let { main ->
            HistoryChart(
                monitor.history,
                listOf(
                    ChartSeries(stringResource(R.string.status_received), received) { it.received },
                    ChartSeries(stringResource(R.string.status_sent), transmitted) { it.transmitted },
                ),
                format = StatusFormat::rate,
            )
            Text(
                stringResource(R.string.status_chart_main_interface, main.name),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val interfaces = snapshot.busyInterfaces
        if (interfaces.isEmpty()) {
            Text(stringResource(R.string.status_no_interfaces), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (interfaceRate in interfaces) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(interfaceRate.name)
                    Text(
                        stringResource(R.string.status_in_all, StatusFormat.bytes(interfaceRate.bytes)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    RateText(interfaceRate.received, Icons.Filled.ArrowDownward, received)
                    RateText(interfaceRate.transmitted, Icons.Filled.ArrowUpward, transmitted)
                }
            }
        }
        snapshot.tcp?.takeIf { it.established != null || it.timeWait != null }?.let { tcp ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                StatTile(stringResource(R.string.status_tcp_established), tcp.established?.toString() ?: "—", Modifier.weight(1f))
                StatTile(stringResource(R.string.status_time_wait), tcp.timeWait?.toString() ?: "—", Modifier.weight(1f))
            }
        }
    }

    private fun LazyListScope.disks(snapshot: HostSnapshot) = section("disks", { Heading(stringResource(R.string.status_disks)) }) {
        val disks = monitor.disks.orEmpty()
        if (disks.isEmpty()) {
            Text(
                stringResource(if (monitor.disks == null) R.string.status_reading else R.string.status_no_disks),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (disk in disks) {
            MeterRow(disk.mount, disk.percent, "${StatusFormat.size(disk.used)} / ${StatusFormat.size(disk.used + disk.available)}")
        }
        for (disk in snapshot.diskIo.orEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Storage, contentDescription = null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(disk.name)
                // How busy, as the card's I/O ring has the busiest.
                disk.busy?.let { busy ->
                    val severity = Severity.of(busy)
                    Text(
                        stringResource(R.string.status_busy, StatusFormat.percent(busy)),
                        style = MaterialTheme.typography.bodySmall.merge(Figures),
                        color = if (severity == Severity.NORMAL) MaterialTheme.colorScheme.onSurfaceVariant else StatusColors.of(severity),
                    )
                }
                Spacer(Modifier.weight(1f))
                DiskRate(stringResource(R.string.status_read), disk.read)
                DiskRate(stringResource(R.string.status_write), disk.written)
            }
        }
    }

    private fun LazyListScope.services() {
        val failed = monitor.failedUnits ?: return
        section("services", { Heading(stringResource(R.string.status_services)) }) {
            if (failed.isEmpty()) {
                Labelled(Icons.Filled.CheckCircle, StatusColors.good()) {
                    Text(stringResource(R.string.status_no_failed_services), color = StatusColors.good())
                }
            } else {
                for (unit in failed) {
                    Labelled(Icons.Filled.Error, StatusColors.bad()) {
                        SelectionContainer { Text(unit) }
                    }
                }
            }
        }
    }

    private fun LazyListScope.system(snapshot: HostSnapshot) = section("system", { Heading(stringResource(R.string.status_system)) }) {
        monitor.system?.let { system ->
            Figure(stringResource(R.string.status_host_name), system.hostName)
            Figure(stringResource(R.string.status_system), system.os)
            if (system.kernel.isNotEmpty()) {
                Figure(stringResource(R.string.status_kernel), system.kernel)
            }
            Figure(stringResource(R.string.status_arch), system.arch)
            if (system.cpuModel.isNotEmpty()) {
                Figure(stringResource(R.string.status_cpu_model), system.cpuModel)
            }
        }
        snapshot.uptime?.let { Figure(stringResource(R.string.status_uptime), StatusFormat.uptime(it)) }
        Figure(stringResource(R.string.host_address), monitor.host.subtitle)
    }

    /** A section: its heading, its rows 12 apart, what it says under them, and a line under it all. */
    private fun LazyListScope.section(
        key: String,
        heading: @Composable () -> Unit,
        footer: @Composable () -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        item(key = key) {
            Column(Modifier.fillMaxWidth()) {
                heading()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    content()
                }
                footer()
                HorizontalDivider(Modifier.padding(top = 12.dp))
            }
        }
    }
}

@Composable
private fun Heading(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.weight(1f))
        trailing?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun CpuHeading(snapshot: HostSnapshot) {
    Heading("CPU", snapshot.cores.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.status_cores, it, it) })
}

@Composable
private fun CpuFooter(snapshot: HostSnapshot) {
    val cpu = snapshot.cpu
    val load = snapshot.load
    when {
        cpu != null && (cpu.iowait >= 10 || cpu.steal >= 10) -> Footer(stringResource(R.string.status_iowait_steal_note))
        load != null && snapshot.cores > 0 && load.one >= snapshot.cores -> Footer(stringResource(R.string.status_load_over_cores))
    }
}

/** What a section leads with, as the desktop's 系统监控 does: the share as a ring, and its parts as tiles beside it, two rows of two. */
@Composable
private fun Hero(percent: Double?, first: @Composable RowScope.() -> Unit, second: @Composable RowScope.() -> Unit) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        RingGauge(percent, 84.dp, 9.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), content = first)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), content = second)
        }
    }
}

/** The load over the last one, five and fifteen minutes, marked where it is more than the cores can take. */
@Composable
private fun LoadAverageRow(load: LoadAverage, cores: Int) {
    fun over(value: Double) = cores > 0 && value >= cores
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.status_load), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            StatTile(stringResource(R.string.status_one_minute), StatusFormat.load(load.one), Modifier.weight(1f), note = over(load.one))
            StatTile(stringResource(R.string.status_five_minutes), StatusFormat.load(load.five), Modifier.weight(1f), note = over(load.five))
            StatTile(stringResource(R.string.status_fifteen_minutes), StatusFormat.load(load.fifteen), Modifier.weight(1f), note = over(load.fifteen))
        }
    }
}

/** A figure's row: its name, and the value, which a long press selects to copy. */
@Composable
private fun Figure(title: String, value: String, note: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title)
        Spacer(Modifier.weight(1f))
        if (note) {
            Icon(Icons.Filled.Warning, contentDescription = null, Modifier.size(14.dp), tint = StatusColors.warning())
        }
        SelectionContainer(Modifier.widthIn(max = 240.dp)) {
            Text(value, style = Figures, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun RateText(value: Double?, icon: ImageVector, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = null, Modifier.size(14.dp), tint = color)
        Text(StatusFormat.rate(value), style = Figures)
    }
}

@Composable
private fun DiskRate(label: String, value: Double) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(StatusFormat.rate(value), style = MaterialTheme.typography.bodyMedium.merge(Figures))
    }
}

@Composable
private fun Labelled(icon: ImageVector, tint: Color, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = tint)
        content()
    }
}
