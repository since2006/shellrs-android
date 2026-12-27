package com.shellrs.android.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.shellrs.android.R
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.socketProcesses
import com.shellrs.android.describe.socketRole
import com.shellrs.android.describe.socketState
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.ChoiceButton
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Space
import com.shellrs.android.design.StatusDot
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.RefreshButton
import com.shellrs.android.tools.SearchAction
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolList
import com.shellrs.android.tools.ToolNote
import com.shellrs.android.tools.ToolSearch
import com.shellrs.android.tools.ToolWords
import com.shellrs.core.ConnectionsReading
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
fun ConnectionsPane(session: TerminalSession) {
    val connections = session.openConnections()
    val connected = session.state == TerminalSession.State.Connected
    var searching by remember { mutableStateOf(connections.query.isNotEmpty()) }
    LaunchedEffect(connections, connected) { connections.read() }

    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.tool_connections), connections.summary) {
            if (connections.read != null) {
                SearchAction(searching, { searching = it }) { connections.query = it }
            }
            RefreshButton(connections.reading, connections::read)
        }
        ToolContent(connections.read, connections.unread, words(), again = connections::read) { read ->
            if (searching) {
                ToolSearch(connections.query, stringResource(R.string.connections_search)) { connections.query = it }
            }
            Filters(connections)
            Sockets(connections, read)
        }
    }
}

@Composable
private fun words(): ToolWords {
    val only = stringResource(R.string.tools_only_linux)
    val unsupported = ToolWords.Said(stringResource(R.string.connections_unsupported), only)
    return ToolWords(stringResource(R.string.connections_not_connected), unsupported) { system ->
        if (system == null) unsupported else ToolWords.Said(stringResource(R.string.connections_unsupported_system, system), only)
    }
}

/** The protocol and the state to list. */
@Composable
private fun Filters(connections: ConnectionsModel) {
    Row(
        Modifier.padding(start = Space.x16, end = Space.x16, bottom = Space.x8),
        horizontalArrangement = Arrangement.spacedBy(Space.x8),
    ) {
        ChoiceButton(
            ProtocolFilter.entries,
            connections.protocol,
            stringResource(R.string.connections_protocol),
            { connections.protocol = it },
            Modifier.weight(1f),
        ) { if (it == ProtocolFilter.ALL) stringResource(R.string.connections_all_protocols) else it.name }
        ChoiceButton(
            StateFilter.entries,
            connections.state,
            stringResource(R.string.connections_state),
            { connections.state = it },
            Modifier.weight(1f),
        ) {
            when (it) {
                StateFilter.ALL -> stringResource(R.string.connections_all_states)
                StateFilter.LISTEN -> stringResource(R.string.connections_state_listen)
                StateFilter.ESTABLISHED -> stringResource(R.string.connections_state_established)
                StateFilter.TIME_WAIT, StateFilter.CLOSE_WAIT -> it.name
                StateFilter.OTHER -> stringResource(R.string.connections_other_states)
            }
        }
    }
}

@Composable
private fun Sockets(connections: ConnectionsModel, read: ConnectionsReading.Sockets) {
    val narrowed = Triple(connections.query, connections.protocol, connections.state)
    // Picked once for each reading, search and filter, not at every frame: there may be thousands.
    val shown = remember(read, narrowed) { connections.shown }
    if (shown.isEmpty()) {
        if (!connections.filtered) {
            EmptyPage(stringResource(R.string.connections_empty))
        } else {
            EmptyPage(stringResource(R.string.connections_no_match)) {
                ActionButton(
                    stringResource(R.string.connections_clear),
                    {
                        connections.query = ""
                        connections.protocol = ProtocolFilter.ALL
                        connections.state = StateFilter.ALL
                    },
                    kind = ButtonKind.PLAIN,
                )
            }
        }
        return
    }
    ToolList(of = narrowed) {
        item(key = "about") {
            Column {
                if (read.truncated) {
                    Notice(
                        stringResource(R.string.connections_truncated, connectionsLimit().toInt()),
                        NoticeKind.WARN,
                        Modifier.padding(horizontal = Space.x12, vertical = Space.x8),
                    )
                }
                if (connections.filtered) {
                    ToolNote(pluralStringResource(R.plurals.connections_matches, shown.size, shown.size))
                }
                when (read.owners) {
                    SocketOwners.ALL -> {}
                    SocketOwners.OWN -> ToolNote(stringResource(R.string.connections_own_processes))
                    SocketOwners.NONE -> ToolNote(stringResource(R.string.connections_no_ss))
                }
            }
        }
        // The core lists a socket of one protocol, state and pair of addresses once.
        items(shown, key = { "${it.protocol} ${it.state} ${it.local} ${it.peer}" }) { SocketRow(it) }
    }
}

private val HostSocket.color: Color
    @Composable get() = when (state) {
        SocketState.LISTEN, SocketState.ESTABLISHED -> Theme.colors.ok
        SocketState.CLOSE_WAIT -> Theme.colors.warn
        else -> Theme.colors.control
    }

/** A socket in full: its state and protocol, what holds it, and its addresses, to select from. */
@Composable
private fun SocketRow(socket: HostSocket) {
    val colors = Theme.colors
    Column {
        Column(Modifier.padding(Space.x12), verticalArrangement = Arrangement.spacedBy(Space.x4)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
                StatusDot(socket.color)
                Text(Describe.socketState(socket), style = Type.button, color = colors.text, maxLines = 1)
                // What listens says so already.
                val about = if (socket.role == SocketRole.LISTENING) socket.protocol.name else "${socket.protocol.name} · ${Describe.socketRole(socket.role)}"
                Text(about, style = Type.dataSm, color = colors.textMuted, maxLines = 1)
                Text(
                    listOfNotNull(Describe.socketProcesses(socket), socket.user).joinToString(" · "),
                    Modifier.weight(1f),
                    style = Type.note,
                    color = colors.textMuted,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            SelectionContainer(Modifier.padding(start = Space.x16)) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                    Address(stringResource(R.string.connections_local), socket.local)
                    // What listens has no peer to speak of.
                    if (socket.role != SocketRole.LISTENING) {
                        Address(stringResource(R.string.connections_peer), socket.peer)
                    }
                }
            }
        }
        CardLine()
    }
}

@Composable
private fun Address(label: String, address: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
        Text(label, Modifier.alignByBaseline(), style = Type.note, color = Theme.colors.textMuted, maxLines = 1)
        Text(address, Modifier.alignByBaseline().weight(1f), style = Type.data, color = Theme.colors.text)
    }
}
