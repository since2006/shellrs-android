package com.shellrs.android.connections

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.socketState
import com.shellrs.android.tools.ToolProblem
import com.shellrs.core.ConnectionsReading
import com.shellrs.core.HostSocket
import com.shellrs.core.SocketProtocol
import com.shellrs.core.SocketState
import com.shellrs.core.SshException
import com.shellrs.core.connectionsCommand
import com.shellrs.core.parseConnections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which protocol's sockets the list shows. */
enum class ProtocolFilter(private val protocol: SocketProtocol?) {
    ALL(null),
    TCP(SocketProtocol.TCP),
    UDP(SocketProtocol.UDP),
    ;

    fun letsThrough(socket: HostSocket): Boolean = protocol == null || socket.protocol == protocol
}

/** Which states' sockets the list shows; [OTHER] for those without a line of their own. */
enum class StateFilter(val state: SocketState?) {
    ALL(null),
    LISTEN(SocketState.LISTEN),
    ESTABLISHED(SocketState.ESTABLISHED),
    TIME_WAIT(SocketState.TIME_WAIT),
    CLOSE_WAIT(SocketState.CLOSE_WAIT),
    OTHER(null),
    ;

    fun letsThrough(socket: HostSocket): Boolean = when (this) {
        ALL -> true
        OTHER -> entries.none { it.state == socket.state }
        else -> socket.state == state
    }
}

/**
 * 网络连接 beside a terminal: its host's TCP and UDP sockets with the processes holding them, as
 * the desktop's right sidebar has them, read on a channel of the terminal's own connection ([exec])
 * when the tool shows and on 刷新. Its state changes on [scope]'s thread, the main one in the app.
 */
class ConnectionsModel(private val exec: suspend (String) -> ByteArray, private val scope: CoroutineScope) {
    /** The host's sockets as last read. */
    var read by mutableStateOf<ConnectionsReading.Sockets?>(null)
        private set

    /** Why the last reading gave none. */
    var unread by mutableStateOf<ToolProblem?>(null)
        private set

    var reading by mutableStateOf(false)
        private set

    var protocol by mutableStateOf(ProtocolFilter.ALL)
    var state by mutableStateOf(StateFilter.ALL)

    /** What the search box holds: in the addresses, the state, the processes, their PIDs and the owner, in any case. */
    var query by mutableStateOf("")

    private var job: Job? = null

    fun read() {
        job?.cancel()
        reading = true
        if (unread == ToolProblem.NotConnected) {
            unread = null
        }
        job = scope.launch {
            unread = try {
                val output = exec(connectionsCommand())
                when (val parsed = withContext(Dispatchers.Default) { parseConnections(output) }) {
                    is ConnectionsReading.Sockets -> {
                        read = parsed
                        null
                    }
                    is ConnectionsReading.Unsupported -> ToolProblem.Unsupported(parsed.system)
                }
            } catch (e: SshException.NotConnected) {
                ToolProblem.NotConnected
            } catch (e: SshException) {
                ToolProblem.Failed(Words.get(R.string.tools_read_failed, Describe.ssh(e)))
            }
            reading = false
        }
    }

    /** 「共 96 条 · 15 个监听端口 · 21 条已连接」. */
    val summary: String?
        get() = read?.let {
            listOf(
                Words.count(R.plurals.connections_total, it.total.toInt()),
                Words.count(R.plurals.connections_listening, it.listening.toInt()),
                Words.get(R.string.connections_connected, it.connected.toInt()),
            ).joinToString(" · ")
        }

    /** Whether the list is narrowed at all. */
    val filtered: Boolean
        get() = protocol != ProtocolFilter.ALL || state != StateFilter.ALL || query.isNotBlank()

    /** The sockets the filters and the search let through, in the host's order: what listens first. */
    val shown: List<HostSocket>
        get() {
            val query = query.trim().lowercase()
            return read?.sockets.orEmpty().filter {
                protocol.letsThrough(it) && state.letsThrough(it) &&
                    (query in it.search || query in Describe.socketState(it).lowercase())
            }
        }
}
