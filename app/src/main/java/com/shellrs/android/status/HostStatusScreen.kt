package com.shellrs.android.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FactRow
import com.shellrs.android.design.Figure
import com.shellrs.android.design.FigureGrid
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.ReadingCard
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.SectionTitle
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.largeText
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.login
import com.shellrs.android.hosts.subtitle
import com.shellrs.android.hosts.title
import com.shellrs.core.DiskRate
import com.shellrs.core.HostSnapshot
import com.shellrs.core.InterfaceRate

/**
 * A host's details on 状态, as someone looking after it would want them at a glance: how busy the
 * CPU is and on what, the load, memory and swap, each network interface and TCP, the disks filling
 * and how hard they work, the services that failed, and what the host is. The processes are a page
 * of their own, from its first line. As iOS's `HostStatusView`.
 */
@Composable
fun HostStatusScreen(model: AppModel, monitor: HostMonitor, actions: StatusActions) {
    StatusPage(model, monitor)
    val scroll = rememberScrollState()
    val snapshot = monitor.snapshot
    val state = monitor.state
    Column(Modifier.fillMaxSize()) {
        Head(monitor, actions)
        ScrollEdge(scroll.canScrollBackward)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = maxWidth >= CARD_MINIMUM * 2 + Space.x12 + Space.x16 * 2
            Column(
                Modifier.verticalScroll(scroll).padding(start = Space.x16, end = Space.x16, top = Space.x4),
                verticalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                Trouble(monitor, onAnswer = { actions.answer(monitor) })
                if (state is HostMonitor.State.Unsupported) {
                    // Nothing more to read.
                } else if (snapshot != null) {
                    Readings(monitor, snapshot, columns)
                } else if (state == HostMonitor.State.Live || state == HostMonitor.State.Connecting) {
                    Waiting(Modifier.fillMaxWidth().padding(Space.x32))
                }
                PageFoot(Space.x12)
            }
        }
    }
}

/** That something is on its way. */
@Composable
internal fun Waiting(modifier: Modifier = Modifier) {
    val said = stringResource(R.string.status_reading)
    Box(modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = said }, color = Theme.colors.accent, strokeWidth = 2.dp)
    }
}

/** The page's first line: the host and how it is, its processes and a terminal; in words where there is room. */
@Composable
private fun Head(monitor: HostMonitor, actions: StatusActions) {
    val live = monitor.state == HostMonitor.State.Live
    val processes = { actions.open(StatusRoute.Processes(monitor.id)) }
    val connect = { actions.connect(monitor.host) }
    BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
        val words = maxWidth >= 600.dp && !largeText()
        Row(
            Modifier.fillMaxWidth().heightIn(min = Dimens.header).padding(start = Space.x4, end = if (words) Space.x16 else Space.x8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(Lucide.ARROW_LEFT, stringResource(R.string.back), actions.back)
            HostMark(monitor.host, dimmed = !live, size = 32.dp)
            Column(Modifier.weight(1f).padding(start = Space.x12, end = Space.x8).padding(vertical = Space.x4)) {
                Text(
                    monitor.host.title,
                    style = Type.panelTitle,
                    color = Theme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                when (monitor.state) {
                    // What is wrong is the first card's to say.
                    is HostMonitor.State.Asking, is HostMonitor.State.Failed, is HostMonitor.State.Unsupported ->
                        Text(monitor.host.login, style = Type.data, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else -> StatusLine(monitor)
                }
            }
            if (words) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
                    ActionButton(stringResource(R.string.status_view_processes), processes, kind = ButtonKind.SECONDARY, icon = Lucide.LIST_FILTER, enabled = live)
                    ActionButton(stringResource(R.string.status_open_terminal), connect, icon = Lucide.SQUARE_TERMINAL)
                }
            } else {
                IconAction(Lucide.LIST_FILTER, stringResource(R.string.status_view_processes), processes, enabled = live, size = Dimens.icon)
                IconAction(Lucide.SQUARE_TERMINAL, stringResource(R.string.status_open_terminal), connect, size = Dimens.icon)
            }
        }
    }
}

/** Why the host is not read now, and what to do about it. */
@Composable
private fun Trouble(monitor: HostMonitor, onAnswer: () -> Unit) {
    val state = monitor.state
    val (text, kind) = when (state) {
        is HostMonitor.State.Asking -> asking(state.prompt) to NoticeKind.WARN
        is HostMonitor.State.Failed -> state.reason to NoticeKind.BAD
        is HostMonitor.State.Unsupported -> Describe.unsupportedSystem(state.system) to NoticeKind.WARN
        else -> return
    }
    CardColumn {
        Column(Modifier.padding(Space.x16), verticalArrangement = Arrangement.spacedBy(Space.x12)) {
            Notice(text, kind)
            if (state is HostMonitor.State.Asking) {
                ActionButton(stringResource(R.string.sync_notice_review), onAnswer)
            } else {
                ActionButton(stringResource(R.string.terminal_reconnect), monitor::reconnect, kind = ButtonKind.SECONDARY)
            }
        }
    }
}

/**
 * What was read of a host, a card for each part: in [columns], the CPU and the memory beside the
 * rest. On a host's details, and in 系统监控 beside a terminal.
 */
@Composable
fun Readings(monitor: HostReadings, snapshot: HostSnapshot, columns: Boolean) {
    val load = @Composable {
        CpuCard(monitor, snapshot)
        MemoryCard(monitor, snapshot)
    }
    val rest = @Composable {
        NetworkCard(monitor, snapshot)
        DiskCard(monitor, snapshot)
        monitor.failedUnits?.let { ServicesCard(it) }
        SystemCard(monitor, snapshot)
    }
    if (columns) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x12)) { load() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x12)) { rest() }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Space.x12)) {
            load()
            rest()
        }
    }
}

/** A share's last minutes, in the colour of how full it is now. */
@Composable
private fun ShareChart(monitor: HostReadings, name: String, now: Double?, height: Int, value: (HostMonitor.Point) -> Double?) {
    HistoryChart(
        monitor.history,
        listOf(ChartSeries(name, Severity.of(now).mark, value)),
        top = 100.0,
        height = height.dp,
        axis = { "${it.toInt()}%" },
        format = StatusFormat::percent,
    )
}

@Composable
private fun CpuCard(monitor: HostReadings, snapshot: HostSnapshot) {
    val cpu = snapshot.cpu
    val load = snapshot.load
    val cores = snapshot.cores
    ReadingCard(
        "CPU",
        note = cores.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.status_cores, it, it) },
        value = cpu?.total?.let(StatusFormat::percent) ?: "—",
        alert = Severity.of(cpu?.total) == Severity.CRITICAL,
    ) {
        ShareChart(monitor, "CPU", cpu?.total, 96) { it.cpu }
        if (cpu != null) {
            FigureGrid(
                Figure(stringResource(R.string.status_user), StatusFormat.percent(cpu.user)),
                Figure(stringResource(R.string.status_system), StatusFormat.percent(cpu.system)),
                Figure(stringResource(R.string.status_iowait), StatusFormat.percent(cpu.iowait), alert = cpu.iowait >= 10),
                Figure(stringResource(R.string.status_steal), StatusFormat.percent(cpu.steal), alert = cpu.steal >= 10),
            )
            if (cpu.cores.size > 1) {
                CoreBars(cpu.cores)
            }
        }
        if (load != null) {
            fun over(value: Double) = cores > 0 && value >= cores
            FigureGrid(
                Figure(stringResource(R.string.status_load_one_minute), StatusFormat.load(load.one), over(load.one)),
                Figure(stringResource(R.string.status_five_minutes), StatusFormat.load(load.five), over(load.five)),
                Figure(stringResource(R.string.status_fifteen_minutes), StatusFormat.load(load.fifteen), over(load.fifteen)),
            )
            if (load.running != null && load.tasks != null) {
                FigureGrid(Figure(stringResource(R.string.status_processes), stringResource(R.string.status_running_of, load.running.toString(), load.tasks.toString())))
            }
        }
        when {
            cpu != null && (cpu.iowait >= 10 || cpu.steal >= 10) -> Notice(stringResource(R.string.status_iowait_steal_note), NoticeKind.WARN)
            load != null && cores > 0 && load.one >= cores -> Notice(stringResource(R.string.status_load_over_cores), NoticeKind.WARN)
        }
    }
}

@Composable
private fun MemoryCard(monitor: HostReadings, snapshot: HostSnapshot) {
    val memory = snapshot.memory
    val title = stringResource(R.string.status_memory)
    ReadingCard(
        title,
        note = stringResource(R.string.status_total_of, StatusFormat.bytes(memory.total)),
        value = StatusFormat.percent(memory.percent),
        alert = Severity.of(memory.percent) == Severity.CRITICAL,
    ) {
        ShareChart(monitor, title, memory.percent, 72) { it.memory }
        FigureGrid(
            Figure(stringResource(R.string.status_used), StatusFormat.bytes(memory.used)),
            Figure(stringResource(R.string.status_available), StatusFormat.bytes(memory.available)),
            Figure(stringResource(R.string.status_cache), StatusFormat.bytes(memory.buffers + memory.cached)),
            Figure(
                stringResource(R.string.status_swap_space),
                if (memory.swapTotal > 0uL) StatusFormat.outOf(StatusFormat.bytes(memory.swapUsed), StatusFormat.bytes(memory.swapTotal)) else stringResource(R.string.status_off),
                alert = memory.swapTotal > 0uL && Severity.of(memory.swapPercent) != Severity.NORMAL,
            ),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkCard(monitor: HostReadings, snapshot: HostSnapshot) {
    val colors = Theme.colors
    val main = snapshot.mainInterface
    val received = stringResource(R.string.status_received)
    val sent = stringResource(R.string.status_sent)
    ReadingCard(stringResource(R.string.status_network), note = main?.let { stringResource(R.string.status_main_interface, it.name) }) {
        if (main == null) {
            Text(stringResource(R.string.status_no_interfaces), style = Type.body, color = colors.textMuted)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.x20), verticalArrangement = Arrangement.spacedBy(Space.x4)) {
                NamedRate(received, main.received, Lucide.ARROW_DOWN, colors.chartIn)
                NamedRate(sent, main.transmitted, Lucide.ARROW_UP, colors.chartOut)
            }
            val history = monitor.history
            HistoryChart(
                history,
                listOf(ChartSeries(received, colors.chartIn) { it.received }, ChartSeries(sent, colors.chartOut) { it.transmitted }),
                top = StatusFormat.rateTop(history.maxOfOrNull { maxOf(it.received ?: 0.0, it.transmitted ?: 0.0) } ?: 0.0),
                axis = { rate -> StatusFormat.compactRate(rate).let { "${it.number} ${it.unit}" } },
                format = StatusFormat::rate,
            )
        }
        snapshot.busyInterfaces.filter { it.name != main?.name }.forEach { OtherInterface(it) }
        val figures = listOfNotNull(
            main?.let { Figure(stringResource(R.string.status_traffic), StatusFormat.bytes(it.bytes)) },
            snapshot.tcp?.established?.let { Figure(stringResource(R.string.status_tcp_established), it.toString()) },
            snapshot.tcp?.timeWait?.let { Figure(stringResource(R.string.status_time_wait), it.toString()) },
        )
        if (figures.isNotEmpty()) {
            FigureGrid(*figures.toTypedArray())
        }
    }
}

@Composable
private fun NamedRate(name: String, value: Double?, icon: Lucide, color: Color) {
    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
        LucideIcon(icon, null, size = 14.dp, tint = color, weight = 2.25f)
        Text(name, style = Type.note, color = Theme.colors.textMuted)
        Text(StatusFormat.rate(value), style = Type.dataLg, color = Theme.colors.text, maxLines = 1)
    }
}

/** An interface besides the main one. */
@Composable
private fun OtherInterface(one: InterfaceRate) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(one.name, style = Type.dataLg, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.status_in_all, StatusFormat.bytes(one.bytes)), style = Type.note, color = Theme.colors.textMuted)
        }
        val described = stringResource(R.string.status_rates, StatusFormat.rate(one.received), StatusFormat.rate(one.transmitted))
        Column(Modifier.semantics { contentDescription = described }, verticalArrangement = Arrangement.spacedBy(Space.x4)) {
            RateFigure(one.received, received = true)
            RateFigure(one.transmitted, received = false)
        }
    }
}

@Composable
private fun DiskCard(monitor: HostReadings, snapshot: HostSnapshot) {
    val disks = monitor.disks
    ReadingCard(stringResource(R.string.status_disks)) {
        if (disks.isNullOrEmpty()) {
            Text(
                stringResource(if (disks == null) R.string.status_reading else R.string.status_no_disks),
                style = Type.body,
                color = Theme.colors.textMuted,
            )
        }
        for (disk in disks.orEmpty()) {
            MeterRow(disk.mount, disk.percent, StatusFormat.outOf(StatusFormat.size(disk.used), StatusFormat.size(disk.used + disk.available)))
        }
        snapshot.diskIo.orEmpty().forEach { DiskWork(it) }
    }
}

/** How hard a disk works: how busy, as the card's I/O ring has the busiest, and what it reads and writes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiskWork(disk: DiskRate) {
    val muted = Theme.colors.textMuted
    FlowRow(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.x16),
        verticalArrangement = Arrangement.spacedBy(Space.x2),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(disk.name, style = Type.data, color = Theme.colors.text)
        disk.busy?.let { Text(stringResource(R.string.status_busy, StatusFormat.percent(it)), style = Type.note, color = Severity.of(it).words) }
        Text("${stringResource(R.string.status_read)} ${StatusFormat.rate(disk.read)}", style = Type.note, color = muted)
        Text("${stringResource(R.string.status_write)} ${StatusFormat.rate(disk.written)}", style = Type.note, color = muted)
    }
}

/** The services that failed, or that none did. */
@Composable
private fun ServicesCard(failed: List<String>) {
    val colors = Theme.colors
    Column {
        SectionTitle(stringResource(R.string.status_services), Modifier.padding(top = Space.x4))
        CardColumn {
            if (failed.isEmpty()) {
                Service(Lucide.CIRCLE_CHECK, colors.ok) { Text(stringResource(R.string.status_no_failed_services), style = Type.body, color = colors.text) }
            }
            failed.forEachIndexed { index, unit ->
                if (index > 0) {
                    CardLine()
                }
                Service(Lucide.CIRCLE_ALERT, colors.danger) {
                    SelectionContainer { Text(unit, style = Type.dataLg, color = colors.text) }
                }
            }
        }
    }
}

@Composable
private fun Service(icon: Lucide, color: Color, text: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.rowSetting).padding(horizontal = Space.x16, vertical = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        LucideIcon(icon, null, size = 18.dp, tint = color, weight = Weight.STRONG)
        text()
    }
}

@Composable
private fun SystemCard(monitor: HostReadings, snapshot: HostSnapshot) {
    val system = monitor.system
    val facts = listOfNotNull(
        system?.let { R.string.status_host_name to it.hostName },
        system?.let { R.string.status_system to it.os },
        system?.let { R.string.status_kernel to it.kernel },
        system?.let { R.string.status_arch to it.arch },
        system?.let { R.string.status_cpu_model to it.cpuModel },
        snapshot.uptime?.let { R.string.status_uptime to StatusFormat.uptime(it) },
        R.string.host_address to monitor.host.subtitle,
    ).filter { (_, value) -> value.isNotEmpty() }
    Column {
        SectionTitle(stringResource(R.string.status_system), Modifier.padding(top = Space.x4))
        CardColumn {
            facts.forEachIndexed { index, (name, value) ->
                if (index > 0) {
                    CardLine()
                }
                FactRow(stringResource(name), value, mono = name != R.string.status_uptime, copies = true)
            }
        }
    }
}
