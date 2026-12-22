package com.shellrs.android.status

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.Footer
import com.shellrs.android.hosts.title
import com.shellrs.core.ProcessLoad
import com.shellrs.core.ProcessState
import kotlinx.coroutines.launch

/** Which column sorts the processes, biggest first. */
enum class ProcessOrder { CPU, MEMORY }

/** The figures' columns: as wide as 「157.1%」 and 「5.96 GB」. */
private val CPU_WIDTH = 64.dp
private val MEMORY_WIDTH = 76.dp

/**
 * A host's processes, over the 状态 list or a host's details: a sheet rising from the bottom on a
 * phone, some 80% of the screen; [asDialog], a dialog of its own (where there is room). A table whose
 * CPU and 内存 headings choose which column sorts it. While it shows, the readings take the
 * processes. As iOS's `ProcessPanel`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProcessSheet(model: AppModel, monitor: HostMonitor, asDialog: Boolean = false, onDismiss: () -> Unit) {
    StatusPage(model, monitor)
    if (asDialog) {
        Dialog(onDismissRequest = onDismiss) {
            Surface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.width(420.dp).heightIn(max = 560.dp)) {
                ProcessPanel(monitor, Modifier.fillMaxSize(), onDone = onDismiss)
            }
        }
        return
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        ProcessPanel(
            monitor,
            Modifier.fillMaxHeight(0.88f),
            onDone = { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProcessPanel(monitor: HostMonitor, modifier: Modifier, onDone: () -> Unit) {
    var order by rememberSaveable { mutableStateOf(ProcessOrder.CPU) }
    val processes = monitor.snapshot?.processes
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.status_processes), style = MaterialTheme.typography.titleMedium)
                // 「web-01 · 共 268 个」.
                val subtitle = processes?.let {
                    "${monitor.host.title} · ${pluralStringResource(R.plurals.status_in_all_count, it.size, it.size)}"
                } ?: monitor.host.title
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onDone) { Text(stringResource(R.string.done)) }
        }
        when {
            processes != null -> {
                // They come by CPU.
                val sorted = when (order) {
                    ProcessOrder.CPU -> processes
                    ProcessOrder.MEMORY -> processes.sortedWith(compareByDescending<ProcessLoad> { it.memory }.thenByDescending { it.cpu ?: 0.0 })
                }
                LazyColumn(Modifier.weight(1f)) {
                    // The table's headings, staying at the top as it scrolls.
                    stickyHeader(key = "heading") {
                        ProcessHeadings(order, Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) { order = it }
                    }
                    items(sorted, key = { it.pid.toLong() }) { process ->
                        ProcessRow(process, order)
                    }
                    item(key = "note") {
                        Footer(stringResource(R.string.status_processes_note))
                    }
                }
            }
            monitor.state == HostMonitor.State.Live || monitor.state == HostMonitor.State.Connecting ->
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> Box(Modifier.weight(1f)) {
                EmptyState(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.status_no_processes)) {
                    StatusLine(monitor, MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** The table's headings: the name, then the CPU and the memory, which choose the order. */
@Composable
fun ProcessHeadings(order: ProcessOrder, modifier: Modifier = Modifier, onOrder: (ProcessOrder) -> Unit) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.field_name),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            SortHeading("CPU", order == ProcessOrder.CPU, CPU_WIDTH) { onOrder(ProcessOrder.CPU) }
            SortHeading(stringResource(R.string.status_memory), order == ProcessOrder.MEMORY, MEMORY_WIDTH) { onOrder(ProcessOrder.MEMORY) }
        }
        HorizontalDivider()
    }
}

/** A heading that sorts by its column: the one sorting in the accent, with its arrow. */
@Composable
private fun SortHeading(title: String, active: Boolean, width: Dp, onClick: () -> Unit) {
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val hint = stringResource(R.string.status_sort_hint)
    Row(
        Modifier
            .width(width)
            .heightIn(min = 28.dp)
            .semantics { selected = active }
            .clickable(onClickLabel = hint, role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = color, maxLines = 1)
        Icon(
            Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            Modifier.size(14.dp),
            tint = if (active) color else color.copy(alpha = 0f),
        )
    }
}

/** A process in the table: its name and who runs it, then what it takes, the column sorting by stronger. */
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

/** A line of the table: a process's [name] over what else is said of it, then its CPU and memory. */
@Composable
fun ProcessRow(name: String, parts: List<String>, cpu: Double?, memory: ULong, order: ProcessOrder, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                parts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ProcessFigure(cpu?.let(StatusFormat::percent) ?: "—", order == ProcessOrder.CPU, CPU_WIDTH)
        ProcessFigure(StatusFormat.bytes(memory), order == ProcessOrder.MEMORY, MEMORY_WIDTH)
    }
}

@Composable
private fun ProcessFigure(value: String, sorting: Boolean, width: Dp) {
    Box(Modifier.width(width), contentAlignment = Alignment.CenterEnd) {
        ShrinkingText(
            value,
            MaterialTheme.typography.bodyMedium.merge(Figures).copy(
                fontWeight = if (sorting) FontWeight.SemiBold else FontWeight.Normal,
                color = if (sorting) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )
    }
}
