package com.shellrs.android.gpu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.gpuError
import com.shellrs.android.describe.gpuHealth
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.CopyAction
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.FactRow
import com.shellrs.android.design.Figure
import com.shellrs.android.design.FigureGrid
import com.shellrs.android.design.FoldMark
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.PressRow
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Toasts
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.folds
import com.shellrs.android.design.pressable
import com.shellrs.android.files.BackAction
import com.shellrs.android.processes.EndProcessButtons
import com.shellrs.android.status.StatusFormat
import com.shellrs.android.status.ThinMeter
import com.shellrs.android.status.uptime
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.Asked
import com.shellrs.android.tools.CardSection
import com.shellrs.android.tools.Fact
import com.shellrs.android.tools.FactCard
import com.shellrs.android.tools.PrintedCard
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolCards
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolPrompts
import com.shellrs.android.tools.ToolStack
import com.shellrs.android.tools.ToolSteps
import com.shellrs.android.tools.ToolWords
import com.shellrs.android.tools.WhileConnected
import com.shellrs.android.tools.rememberToolSteps
import com.shellrs.core.GpuDevice
import com.shellrs.core.GpuProcess
import com.shellrs.core.GpuReading
import com.shellrs.core.LoadLevel

/**
 * GPU/NPU beside a terminal or over it, as the desktop's right sidebar has it: the figures over
 * every device, the devices, each unfolding to its details, and what computes on them, to end one
 * from its details.
 */
@Composable
fun GpuPane(session: TerminalSession) {
    val gpu = session.openGpu()
    val steps = rememberToolSteps<GpuProcess>()
    var asked by remember { mutableStateOf<Asked?>(null) }
    WhileConnected(session, gpu::notConnected, gpu::watch)
    Toasts(gpu.notice, { gpu.notice = null }) {
        ToolStack(steps, first = { Devices(gpu, steps) }) { ProcessPage(gpu, it, steps) { question -> asked = question } }
    }
    ToolPrompts(asked, { asked = it }, gpu.problem) { gpu.problem = null }
}

/** 「共 8 个设备 · 已运行 32 天」. */
private fun summary(read: GpuReading): String = listOfNotNull(
    Words.count(R.plurals.gpu_summary, read.devices.size),
    read.uptimeSeconds?.let { Words.get(R.string.gpu_uptime, StatusFormat.uptime(it.toDouble())) },
).joinToString(" · ")

@Composable
private fun words(): ToolWords {
    val without = ToolWords.Said(stringResource(R.string.gpu_no_tools), stringResource(R.string.gpu_no_tools_note))
    return ToolWords(stringResource(R.string.gpu_not_connected), without) { without }
}

@Composable
private fun Devices(gpu: GpuModel, steps: ToolSteps<GpuProcess>) {
    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.tool_gpu), gpu.read?.let(::summary)) {
            RefreshButton(gpu.reading, gpu::refresh)
        }
        ToolContent(gpu.read, gpu.unread, words(), again = gpu::refresh) { read ->
            if (read.devices.isEmpty() && read.errors.isEmpty()) {
                EmptyPage(stringResource(R.string.gpu_no_devices))
            } else {
                ToolCards(Space.x12) {
                    About(read, gpu.paused)
                    if (read.devices.isNotEmpty()) {
                        Overview(read)
                        // With one device there is nothing to do all at once.
                        if (read.devices.size > 1) {
                            DevicesHeading(read.devices.size, gpu.everyUnfolded, gpu::toggleAll)
                        }
                        for (device in read.devices) {
                            // One model for all of them is said above already.
                            Device(device, named = read.model == null, open = gpu.isUnfolded(device)) { gpu.toggle(device) }
                        }
                        Processes(read.processes, steps::open)
                    }
                }
            }
        }
    }
}

/** The model and the driver, that the readings stopped, and what a tool said instead of answering. */
@Composable
private fun About(read: GpuReading, paused: Boolean) {
    val driver = read.drivers.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.gpu_driver, it.joinToString(", ")) }
    val what = listOfNotNull(read.model, driver)
    if (what.isEmpty() && !paused && read.errors.isEmpty()) {
        return
    }
    Column(Modifier.padding(horizontal = Space.x4), verticalArrangement = Arrangement.spacedBy(Space.x8)) {
        if (what.isNotEmpty()) {
            Text(what.joinToString(" · "), style = Type.note, color = Theme.colors.textMuted)
        }
        if (paused) {
            Notice(stringResource(R.string.gpu_paused), NoticeKind.WARN)
        }
        for (error in read.errors) {
            Notice(Describe.gpuError(error), NoticeKind.BAD)
        }
    }
}

/** The four figures over every device, two by two. */
@Composable
private fun Overview(read: GpuReading) {
    val summary = read.summary
    CardColumn {
        Box(Modifier.padding(Space.x16)) {
            FigureGrid(
                Figure(stringResource(R.string.gpu_overview_utilization), GpuFormat.share(summary.utilization)),
                Figure(stringResource(R.string.gpu_overview_memory), GpuFormat.memory(summary.memoryUsed, summary.memoryTotal)),
                Figure(
                    stringResource(R.string.gpu_overview_temperature),
                    GpuFormat.temperature(summary.temperature),
                    alert = summary.heat != LoadLevel.NORMAL,
                ),
                Figure(stringResource(R.string.gpu_overview_power), GpuFormat.power(summary.power)),
            )
        }
    }
}

@Composable
private fun DevicesHeading(count: Int, allOpen: Boolean, onToggleAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Space.x4), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${stringResource(R.string.gpu_devices)} $count",
            Modifier.weight(1f).semantics { heading() },
            style = Type.section,
            color = Theme.colors.textMuted,
        )
        ActionButton(stringResource(if (allOpen) R.string.gpu_fold_all else R.string.gpu_unfold_all), onToggleAll, kind = ButtonKind.PLAIN)
    }
}

/** A device: its heat and power, how busy it is and its memory; a tap unfolds what it is. */
@Composable
private fun Device(device: GpuDevice, named: Boolean, open: Boolean, onToggle: () -> Unit) {
    val colors = Theme.colors
    CardColumn {
        Column(
            Modifier.folds(open, onToggle).pressable(radius = 0.dp, onClick = onToggle).padding(Space.x16),
            verticalArrangement = Arrangement.spacedBy(Space.x12),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                    Text(device.label, style = Type.itemStrong, color = colors.text, maxLines = 1)
                    if (named) {
                        Text(device.name, style = Type.note, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (device.heat != LoadLevel.NORMAL) {
                    LucideIcon(Lucide.TRIANGLE_ALERT, null, size = 14.dp, tint = colors.warn, weight = Weight.STRONG)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(GpuFormat.temperature(device.temperature), style = Type.data, color = colors.text, maxLines = 1)
                    Text(GpuFormat.power(device.power), style = Type.data, color = colors.textMuted, maxLines = 1)
                }
                FoldMark(open)
            }
            if (device.healthLevel != LoadLevel.NORMAL) {
                Notice(Describe.gpuHealth(device.health), if (device.healthLevel == LoadLevel.CRITICAL) NoticeKind.BAD else NoticeKind.WARN)
            }
            // Busy or full is how training and serving run, so neither is coloured as a worry.
            Bars(
                Bar(stringResource(R.string.gpu_utilization), device.utilization, GpuFormat.share(device.utilization)),
                Bar(stringResource(R.string.gpu_overview_memory), device.memoryPercent, GpuFormat.memory(device.memoryUsed, device.memoryTotal)),
            )
        }
        if (open) {
            for (fact in facts(device)) {
                CardLine()
                FactRow(fact.label, fact.value.orEmpty(), mono = true, copies = true, long = true)
            }
        }
    }
}

@Composable
private fun facts(device: GpuDevice): List<Fact> = listOf(
    Fact(stringResource(R.string.gpu_model), device.name),
    Fact("UUID", device.uuid),
    Fact(stringResource(R.string.gpu_bus), device.busId),
    Fact(stringResource(R.string.gpu_pstate), device.pstate),
    Fact(stringResource(R.string.gpu_power), GpuFormat.power(device.power, device.powerLimit)),
    Fact(stringResource(R.string.gpu_fan), device.fan?.let(GpuFormat::share)),
    Fact(stringResource(R.string.gpu_health), if (device.showsHealth) Describe.gpuHealth(device.health) else null),
).filter { it.value != null }

private class Bar(val label: String, val percent: Float?, val text: String)

/** What is measured, its bar and its figure, the bars from and to the same place on every line. */
@Composable
private fun Bars(vararg bars: Bar) {
    val colors = Theme.colors
    Layout({
        for (bar in bars) {
            Text(bar.label, style = Type.note, color = colors.textMuted, maxLines = 1)
            ThinMeter(bar.percent?.toDouble(), fill = colors.ok)
            Text(bar.text, style = Type.data, color = colors.text, maxLines = 1)
        }
    }) { measurables, constraints ->
        val rows = measurables.chunked(3)
        val loose = Constraints()
        val names = rows.map { it[0].measure(loose) }
        val figures = rows.map { it[2].measure(loose) }
        val gap = Space.x12.roundToPx()
        val first = names.maxOf { it.width }
        val last = figures.maxOf { it.width }
        val meters = rows.map { it[1].measure(Constraints(maxWidth = (constraints.maxWidth - first - last - 2 * gap).coerceAtLeast(0))) }
        val heights = rows.indices.map { maxOf(names[it].height, figures[it].height, meters[it].height) }
        val between = Space.x4.roundToPx()
        layout(constraints.maxWidth, heights.sum() + between * (rows.size - 1)) {
            var y = 0
            for (row in rows.indices) {
                val middle = { height: Int -> y + (heights[row] - height) / 2 }
                names[row].placeRelative(0, middle(names[row].height))
                meters[row].placeRelative(first + gap, middle(meters[row].height))
                figures[row].placeRelative(constraints.maxWidth - figures[row].width, middle(figures[row].height))
                y += heights[row] + between
            }
        }
    }
}

@Composable
private fun Processes(processes: List<GpuProcess>, onOpen: (GpuProcess) -> Unit) {
    Box(Modifier.padding(top = Space.x4)) {
        CardSection("${stringResource(R.string.gpu_processes)} ${processes.size}") {
            CardColumn {
                if (processes.isEmpty()) {
                    Box(Modifier.heightIn(min = Dimens.rowSetting).padding(horizontal = Space.x16), contentAlignment = Alignment.CenterStart) {
                        Text(stringResource(R.string.gpu_no_processes), style = Type.body, color = Theme.colors.textMuted)
                    }
                }
                processes.forEachIndexed { index, process ->
                    if (index > 0) CardLine()
                    PressRow({ onOpen(process) }) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                            Text(process.title, style = Type.dataLg, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${process.device ?: "—"} · PID ${process.pid} · ${process.user ?: "—"}",
                                style = Type.data,
                                color = Theme.colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(GpuFormat.amount(process.memory), style = Type.dataLg, color = Theme.colors.text, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A process with its whole command line, and ending it. */
@Composable
private fun ProcessPage(gpu: GpuModel, process: GpuProcess, steps: ToolSteps<GpuProcess>, onAsk: (Asked) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ToolBar(process.program, "PID ${process.pid} · ${process.user ?: "—"}", mono = true, lead = { BackAction(steps::back) }) {
            CopyAction(stringResource(R.string.snippets_copy), process.title)
        }
        ToolCards {
            EndProcessButtons(process.pid, process.program, process.user, onAsk) { force -> gpu.end(process, force, steps::clear) }
            CardSection(stringResource(R.string.processes_command)) { PrintedCard(process.title) }
            FactCard(
                listOf(
                    Fact(stringResource(R.string.gpu_device), process.device, mono = true),
                    Fact(stringResource(R.string.gpu_overview_memory), GpuFormat.amount(process.memory), mono = true),
                ),
            )
        }
    }
}
