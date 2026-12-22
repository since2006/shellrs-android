package com.shellrs.android.gpu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.FormSection
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.Words
import com.shellrs.android.app.goodColor
import com.shellrs.android.app.warningColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.gpuError
import com.shellrs.android.describe.gpuHealth
import com.shellrs.android.processes.EndProcessButtons
import com.shellrs.android.processes.EndProcessDialog
import com.shellrs.android.status.StatusFormat
import com.shellrs.android.status.ThinMeter
import com.shellrs.android.status.uptime
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.DetailField
import com.shellrs.android.tools.DetailsDialog
import com.shellrs.android.tools.Printed
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.Said
import com.shellrs.android.tools.StateTag
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.ToolSummary
import com.shellrs.android.tools.WhileConnected
import com.shellrs.core.GpuDevice
import com.shellrs.core.GpuProcess
import com.shellrs.core.GpuReading
import com.shellrs.core.LoadLevel

/** A process to end, once the user agrees. */
private class Ending(val process: GpuProcess, val force: Boolean)

/**
 * GPU/NPU beside a terminal or over it, as the desktop's right sidebar has it: the figures over
 * every device, the devices, each unfolding to its details, and what computes on them, to end one
 * from its details.
 */
@Composable
fun GpuPane(session: TerminalSession, place: ToolPlace, onClose: () -> Unit) {
    val gpu = session.openGpu()
    var opened by remember { mutableStateOf<GpuProcess?>(null) }
    var ending by remember { mutableStateOf<Ending?>(null) }
    WhileConnected(session, gpu::notConnected, gpu::watch)
    Said(gpu.notice) { gpu.notice = null }

    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.tool_gpu), place, onClose, subtitle = gpu.read?.let { { ToolSummary(summary(it)) } }) {
            RefreshButton(gpu.reading, gpu::refresh)
        }
        ToolContent(gpu.read, gpu.unread, Icons.Outlined.Memory, words = { problemText(it) }) { read ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                item(key = "about") { About(read, gpu.paused) }
                if (read.devices.isEmpty()) {
                    if (read.errors.isEmpty()) {
                        item { ToolNote(stringResource(R.string.gpu_no_devices)) }
                    }
                    return@LazyColumn
                }
                item(key = "overview") { Overview(read) }
                item(key = "devices") {
                    Heading(stringResource(R.string.gpu_devices), read.devices.size) {
                        // With one device there is nothing to do all at once.
                        if (read.devices.size > 1) {
                            TextButton(onClick = gpu::toggleAll) {
                                Text(stringResource(if (gpu.everyUnfolded) R.string.gpu_fold_all else R.string.gpu_unfold_all))
                            }
                        }
                    }
                }
                items(read.devices, key = { "device ${it.key}" }) { device ->
                    // One model for all of them is said above already.
                    Device(device, named = read.model == null, unfolded = gpu.isUnfolded(device)) { gpu.toggle(device) }
                }
                item(key = "processes") { Heading(stringResource(R.string.gpu_processes), read.processes.size) }
                if (read.processes.isEmpty()) {
                    item { ToolNote(stringResource(R.string.gpu_no_processes)) }
                }
                // Without keys: one process may compute on several devices, or on two slices of one.
                items(read.processes) { process -> Process(process) { opened = process } }
            }
        }
    }

    opened?.let { process ->
        ProcessDetails(process, onEnd = { ending = Ending(process, it) }, onClose = { opened = null })
    }
    ending?.let {
        EndProcessDialog(
            it.process.pid,
            it.process.program,
            it.process.user,
            it.force,
            onConfirm = { gpu.end(it.process, it.force) { opened = null } },
            onDismiss = { ending = null },
        )
    }
    ProblemDialog(gpu.problem) { gpu.problem = null }
}

/** 「共 8 个设备 · 已运行 32 天」. */
private fun summary(read: GpuReading): String = listOfNotNull(
    Words.count(R.plurals.gpu_summary, read.devices.size),
    read.uptimeSeconds?.let { Words.get(R.string.gpu_uptime, StatusFormat.uptime(it.toDouble())) },
).joinToString(" · ")

@Composable
private fun problemText(problem: ToolProblem): String = when (problem) {
    ToolProblem.NotConnected -> stringResource(R.string.gpu_not_connected)
    ToolProblem.Missing, is ToolProblem.Unsupported -> stringResource(R.string.gpu_no_tools)
    is ToolProblem.Failed -> problem.reason
}

@Composable
private fun levelColor(level: LoadLevel, normal: Color): Color = when (level) {
    LoadLevel.NORMAL -> normal
    LoadLevel.HIGH -> warningColor()
    LoadLevel.CRITICAL -> MaterialTheme.colorScheme.error
}

/** The model and the driver, that the readings stopped, and what a tool said instead of answering. */
@Composable
private fun About(read: GpuReading, paused: Boolean) {
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val driver = read.drivers.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.gpu_driver, it.joinToString(", ")) }
        listOfNotNull(read.model, driver).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        }
        if (paused) {
            Text(stringResource(R.string.gpu_paused), style = MaterialTheme.typography.bodySmall, color = warningColor())
        }
        for (error in read.errors) {
            Text(Describe.gpuError(error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

/** The four figures over every device, two by two. */
@Composable
private fun Overview(read: GpuReading) {
    val summary = read.summary
    val normal = MaterialTheme.colorScheme.onSurface
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row {
            Figure(R.string.gpu_overview_utilization, GpuFormat.share(summary.utilization), normal, Modifier.weight(1f))
            Figure(
                R.string.gpu_overview_memory,
                GpuFormat.share(summary.memoryPercent),
                normal,
                Modifier.weight(1f),
                GpuFormat.memory(summary.memoryUsed, summary.memoryTotal),
            )
        }
        Row {
            Figure(R.string.gpu_overview_temperature, GpuFormat.temperature(summary.temperature), levelColor(summary.heat, normal), Modifier.weight(1f))
            Figure(R.string.gpu_overview_power, GpuFormat.power(summary.power), normal, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Figure(label: Int, value: String, color: Color, modifier: Modifier, under: String? = null) {
    Column(modifier) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = color)
        under?.let { ToolSummary(it) }
    }
}

@Composable
private fun Heading(title: String, count: Int, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$title $count", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
        action()
    }
}

/** A device: its heat and power, how busy it is and its memory; a tap unfolds what it is. */
@Composable
private fun Device(device: GpuDevice, named: Boolean, unfolded: Boolean, onToggle: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    if (unfolded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = quiet,
                    modifier = Modifier.size(18.dp),
                )
                Text(device.label, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(
                    if (named) device.name else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = quiet,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(GpuFormat.temperature(device.temperature), style = MaterialTheme.typography.bodySmall, color = levelColor(device.heat, MaterialTheme.colorScheme.onSurface))
                Text(GpuFormat.power(device.power), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
            if (device.healthLevel != LoadLevel.NORMAL) {
                StateTag(Describe.gpuHealth(device.health), levelColor(device.healthLevel, quiet))
            }
            // Busy or full is how training and serving run, so neither is coloured as a worry.
            Bar(R.string.gpu_utilization, device.utilization, GpuFormat.share(device.utilization), goodColor())
            Bar(R.string.gpu_overview_memory, device.memoryPercent, GpuFormat.memory(device.memoryUsed, device.memoryTotal), MaterialTheme.colorScheme.primary)
            if (unfolded) {
                Column {
                    DetailField(stringResource(R.string.gpu_model), device.name)
                    device.uuid?.let { DetailField("UUID", it) }
                    device.busId?.let { DetailField(stringResource(R.string.gpu_bus), it) }
                    device.pstate?.let { DetailField(stringResource(R.string.gpu_pstate), it) }
                    DetailField(stringResource(R.string.gpu_power), GpuFormat.power(device.power, device.powerLimit))
                    device.fan?.let { DetailField(stringResource(R.string.gpu_fan), GpuFormat.share(it)) }
                    if (device.showsHealth) {
                        DetailField(stringResource(R.string.gpu_health), Describe.gpuHealth(device.health))
                    }
                }
            }
        }
    }
}

/** What is measured, its bar and its figure, the first and the last as wide on every line. */
@Composable
private fun Bar(label: Int, percent: Float?, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.width(52.dp))
        ThinMeter(percent?.toDouble(), Modifier.weight(1f), fill = color)
        Text(text, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(100.dp))
    }
}

@Composable
private fun Process(process: GpuProcess, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                process.title,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(GpuFormat.amount(process.memory), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        ToolSummary("${process.device ?: "—"} · PID ${process.pid} · ${process.user ?: "—"}")
    }
}

/** A process with its whole command line, and ending it. */
@Composable
private fun ProcessDetails(process: GpuProcess, onEnd: (Boolean) -> Unit, onClose: () -> Unit) {
    DetailsDialog(process.program, "PID ${process.pid} · ${process.user ?: "—"}", onClose, commands = { EndProcessButtons(onEnd) }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            FormSection(stringResource(R.string.processes_command))
            Printed(process.title, Modifier.padding(vertical = 8.dp))
            DetailField(stringResource(R.string.gpu_device), process.device ?: "—")
            DetailField(stringResource(R.string.gpu_overview_memory), GpuFormat.amount(process.memory))
        }
    }
}
