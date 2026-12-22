package com.shellrs.android.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.goodColor
import com.shellrs.android.app.warningColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.socketProcesses
import com.shellrs.android.describe.socketRole
import com.shellrs.android.describe.socketState
import com.shellrs.android.snippets.SearchField
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.StateTag
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.ToolSummary
import com.shellrs.core.HostSocket
import com.shellrs.core.SocketOwners
import com.shellrs.core.SocketRole
import com.shellrs.core.SocketState
import com.shellrs.core.connectionsLimit

/**
 * 网络连接 beside a terminal or over it, as the desktop's right sidebar has it: the host's TCP and
 * UDP sockets, what listens first, by protocol, state and search.
 */
@Composable
fun ConnectionsPane(session: TerminalSession, place: ToolPlace, onClose: () -> Unit) {
    val connections = session.openConnections()
    val connected = session.state == TerminalSession.State.Connected
    var searching by remember { mutableStateOf(connections.query.isNotEmpty()) }
    LaunchedEffect(connections, connected) { connections.read() }

    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.tool_connections), place, onClose, subtitle = connections.summary?.let { { ToolSummary(it) } }) {
            if (connections.read != null) {
                IconButton(onClick = {
                    searching = !searching
                    if (!searching) connections.query = ""
                }) {
                    Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = stringResource(R.string.tools_search))
                }
            }
            RefreshButton(connections.reading, connections::read)
        }
        ToolContent(connections.read, connections.unread, Icons.Outlined.Lan, words = { problemText(it) }) { read ->
            if (searching) {
                SearchField(connections.query, stringResource(R.string.connections_search)) { connections.query = it }
            }
            if (read.truncated) {
                Remark(stringResource(R.string.connections_truncated, connectionsLimit().toInt()), warningColor())
            }
            when (read.owners) {
                SocketOwners.ALL -> {}
                SocketOwners.OWN -> Remark(stringResource(R.string.connections_own_processes))
                SocketOwners.NONE -> Remark(stringResource(R.string.connections_no_ss))
            }
            // Picked once for each reading, search and filter, not at every frame: there may be thousands.
            val shown = remember(read, connections.query, connections.protocol, connections.state) { connections.shown }
            Filters(connections, shown.size)
            Sockets(connections, shown)
        }
    }
}

@Composable
private fun problemText(problem: ToolProblem): String = when (problem) {
    ToolProblem.NotConnected -> stringResource(R.string.connections_not_connected)
    ToolProblem.Missing -> stringResource(R.string.connections_unsupported)
    is ToolProblem.Unsupported ->
        problem.system?.let { stringResource(R.string.connections_unsupported_system, it) } ?: stringResource(R.string.connections_unsupported)
    is ToolProblem.Failed -> problem.reason
}

@Composable
private fun Remark(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
private fun label(filter: ProtocolFilter): String = when (filter) {
    ProtocolFilter.ALL -> stringResource(R.string.connections_all_protocols)
    ProtocolFilter.TCP -> "TCP"
    ProtocolFilter.UDP -> "UDP"
}

@Composable
private fun label(filter: StateFilter): String = when (filter) {
    StateFilter.ALL -> stringResource(R.string.connections_all_states)
    StateFilter.LISTEN -> stringResource(R.string.connections_state_listen)
    StateFilter.ESTABLISHED -> stringResource(R.string.connections_state_established)
    StateFilter.TIME_WAIT, StateFilter.CLOSE_WAIT -> filter.name
    StateFilter.OTHER -> stringResource(R.string.connections_other_states)
}

/** The protocol and the state to list, and how many are left once narrowed. */
@Composable
private fun Filters(connections: ConnectionsModel, shown: Int) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Choice(ProtocolFilter.entries, connections.protocol, ProtocolFilter.ALL, { label(it) }) { connections.protocol = it }
        Choice(StateFilter.entries, connections.state, StateFilter.ALL, { label(it) }) { connections.state = it }
        if (connections.filtered) {
            ToolSummary(pluralStringResource(R.plurals.connections_matches, shown, shown))
        }
    }
}

/** One of [all] from a menu, on a chip that stands out while it narrows the list. */
@Composable
private fun <T> Choice(all: List<T>, chosen: T, none: T, label: @Composable (T) -> String, onChoose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = chosen != none,
            onClick = { open = true },
            label = { Text(label(chosen), maxLines = 1) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, Modifier.size(18.dp)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (each in all) {
                DropdownMenuItem(
                    text = { Text(label(each)) },
                    onClick = {
                        open = false
                        onChoose(each)
                    },
                    trailingIcon = if (each == chosen) { { Icon(Icons.Default.Check, contentDescription = null) } } else null,
                )
            }
        }
    }
}

@Composable
private fun Sockets(connections: ConnectionsModel, shown: List<HostSocket>) {
    val list = rememberLazyListState()
    LaunchedEffect(connections.query, connections.protocol, connections.state) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        if (shown.isEmpty()) {
            item { ToolNote(stringResource(if (connections.filtered) R.string.connections_no_match else R.string.connections_empty)) }
        }
        items(shown, key = { "${it.protocol} ${it.state} ${it.local} ${it.peer}" }) {
            SocketRow(it)
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun stateColor(state: SocketState): Color = when (state) {
    SocketState.LISTEN -> goodColor()
    SocketState.ESTABLISHED -> MaterialTheme.colorScheme.primary
    SocketState.CLOSE_WAIT -> warningColor()
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** A socket in full: its protocol and state, its addresses, and what holds it. A long press selects to copy. */
@Composable
private fun SocketRow(socket: HostSocket) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            StateTag(socket.protocol.name, MaterialTheme.colorScheme.onSurfaceVariant)
            StateTag(Describe.socketState(socket), stateColor(socket.state))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { ToolSummary(Describe.socketRole(socket.role)) }
        }
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Field(stringResource(R.string.connections_local), socket.local, address = true)
                // What listens has no peer to speak of.
                if (socket.role != SocketRole.LISTENING) {
                    Field(stringResource(R.string.connections_peer), socket.peer, address = true)
                }
                val holder = listOfNotNull(Describe.socketProcesses(socket) ?: "—", socket.user).joinToString(" · ")
                Field(stringResource(R.string.connections_process), holder, address = false)
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, address: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = if (address) FontFamily.Monospace else null, modifier = Modifier.weight(1f))
    }
}
