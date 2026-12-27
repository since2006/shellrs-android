package com.shellrs.android.status

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.pressable
import com.shellrs.android.hosts.title
import com.shellrs.core.ProcessLoad
import com.shellrs.core.ProcessState

/** Which column sorts the processes, biggest first. */
enum class ProcessOrder { CPU, MEMORY }

/** The figures' columns: as wide as 「157.1%」 and 「5.96 GB」, wider with larger text. */
private val cpuWidth: Dp
    @Composable get() = 52.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
private val memoryWidth: Dp
    @Composable get() = 68.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)

/**
 * A host's processes, over the 状态 list or the host's details: a table whose CPU and 内存 headings
 * choose which column sorts it. While it shows, the readings take the processes. As iOS's
 * `ProcessesPage`.
 */
@Composable
internal fun ProcessesPage(model: AppModel, monitor: HostMonitor, onBack: () -> Unit) {
    StatusPage(model, monitor)
    var order by rememberSaveable { mutableStateOf(ProcessOrder.CPU) }
    val processes = monitor.snapshot?.processes
    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.status_processes), onBack)
        Column(Modifier.widthIn(max = ROWS_MAXIMUM).fillMaxWidth()) {
            // 「web-01 · 共 268 个」.
            val counted = processes?.let { "${monitor.host.title} · ${pluralStringResource(R.plurals.status_in_all_count, it.size, it.size)}" }
            Text(
                counted ?: monitor.host.title,
                Modifier.padding(horizontal = Space.x20),
                style = Type.note,
                color = Theme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when {
                processes != null -> {
                    // They come by CPU.
                    val sorted = remember(processes, order) {
                        when (order) {
                            ProcessOrder.CPU -> processes
                            ProcessOrder.MEMORY -> processes.sortedWith(compareByDescending<ProcessLoad> { it.memory }.thenByDescending { it.cpu ?: 0.0 })
                        }
                    }
                    val list = rememberLazyListState()
                    val first = remember { order }
                    LaunchedEffect(order) {
                        if (order != first || list.canScrollBackward) {
                            list.scrollToItem(0)
                        }
                    }
                    ProcessHeadings(order) { order = it }
                    LazyColumn(Modifier.fillMaxSize(), state = list) {
                        items(sorted, key = { it.pid.toLong() }) { ProcessRow(it, order) }
                        item(key = "note") {
                            Text(
                                stringResource(R.string.status_processes_note),
                                Modifier.padding(horizontal = Space.x20, vertical = Space.x12),
                                style = Type.note,
                                color = Theme.colors.textMuted,
                            )
                            PageFoot(0.dp)
                        }
                    }
                }
                monitor.state == HostMonitor.State.Live || monitor.state == HostMonitor.State.Connecting -> Waiting(Modifier.fillMaxSize())
                else -> EmptyPage(stringResource(R.string.status_no_processes), icon = Lucide.LIST_FILTER) { StatusLine(monitor) }
            }
        }
    }
}

/** The table's headings: the name, then the CPU and the memory, which choose the order. */
@Composable
fun ProcessHeadings(order: ProcessOrder, onOrder: (ProcessOrder) -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.x20),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x12),
        ) {
            Text(stringResource(R.string.field_name), Modifier.weight(1f), style = Type.note, color = Theme.colors.textMuted)
            SortHeading("CPU", order == ProcessOrder.CPU, cpuWidth) { onOrder(ProcessOrder.CPU) }
            SortHeading(stringResource(R.string.status_memory), order == ProcessOrder.MEMORY, memoryWidth) { onOrder(ProcessOrder.MEMORY) }
        }
        Spacer(Modifier.padding(horizontal = Space.x8).fillMaxWidth().height(1.dp).background(Theme.colors.line))
    }
}

/** A heading that sorts by its column: the one sorting has the arrow. */
@Composable
private fun SortHeading(title: String, active: Boolean, width: Dp, onClick: () -> Unit) {
    Row(
        Modifier
            .width(width)
            .semantics { selected = active }
            .pressable(radius = Radius.sm, role = Role.Tab, clickLabel = stringResource(R.string.status_sort_hint), onClick = onClick)
            .heightIn(min = Dimens.touch),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (active) {
            LucideIcon(Lucide.ARROW_DOWN, null, size = 13.dp, tint = Theme.colors.accent, weight = 2.5f)
        }
        Text(title, style = Type.note, color = if (active) Theme.colors.text else Theme.colors.textMuted, maxLines = 1)
    }
}

@Composable
private fun ProcessRow(process: ProcessLoad, order: ProcessOrder) {
    val parts = mutableListOf("PID ${process.pid}")
    // None when it went before its owner could be read.
    process.user?.let { parts += it }
    val threads = process.threads.toInt()
    if (threads > 1) {
        parts += pluralStringResource(R.plurals.status_threads, threads, threads)
    }
    when (process.state) {
        ProcessState.UNINTERRUPTIBLE -> parts += stringResource(R.string.status_waiting_disk)
        ProcessState.ZOMBIE -> parts += stringResource(R.string.status_zombie)
        else -> {}
    }
    ProcessRow(process.name, parts, process.cpu, process.memory, order)
}

/** A line of the table: a process's [name] over what else is said of it, then its CPU and memory; [onOpen] where it has more. */
@Composable
fun ProcessRow(name: String, parts: List<String>, cpu: Double?, memory: ULong, order: ProcessOrder, onOpen: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.x8)
            .then(if (onOpen != null) Modifier.pressable(onClick = onOpen) else Modifier.semantics(mergeDescendants = true) {})
            .heightIn(min = Dimens.row)
            .padding(horizontal = Space.x12, vertical = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(name, style = Type.item, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(parts.joinToString(" · "), style = Type.data, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ProcessFigure(cpu?.let(StatusFormat::percent) ?: "—", order == ProcessOrder.CPU, cpuWidth)
        ProcessFigure(StatusFormat.bytes(memory), order == ProcessOrder.MEMORY, memoryWidth)
    }
}

@Composable
private fun ProcessFigure(value: String, sorting: Boolean, width: Dp) {
    Box(Modifier.width(width), contentAlignment = Alignment.CenterEnd) {
        ShrinkingText(value, Type.data.copy(color = if (sorting) Theme.colors.text else Theme.colors.textMuted))
    }
}
