package com.shellrs.android.status

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.tools.ToolProblem
import com.shellrs.core.Host
import com.shellrs.core.HostStatus
import com.shellrs.core.SshException
import com.shellrs.core.StatusOutcome
import com.shellrs.core.StatusReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 系统监控 beside a terminal: what 状态's detail page shows of a host, read on a channel of the
 * terminal's own connection ([exec]) every few seconds while the tool shows ([watch]), with no
 * login of its own as [HostMonitor] has. Its state changes on the main thread.
 */
class TerminalMonitor(
    override val host: Host,
    private val exec: suspend (String) -> ByteArray,
    private val interval: Duration = 3.seconds,
    /** Milliseconds now: the readings' clock. */
    private val now: () -> Long = System::currentTimeMillis,
) : HostReadings {
    private var status by mutableStateOf<HostStatus?>(null)

    override val system get() = status?.system
    override val snapshot get() = status?.snapshot
    override val disks get() = status?.disks
    override val failedUnits get() = status?.failedUnits

    override var history by mutableStateOf(emptyList<HostMonitor.Point>())
        private set

    /** Why the last reading gave nothing. */
    var unread by mutableStateOf<ToolProblem?>(null)
        private set

    private var reader = newReader()

    private fun newReader() = StatusReader().apply { setDetails(true) }

    /** The terminal connected again, maybe to another machine: all of it is read again. */
    fun terminalConnected() {
        reader = newReader()
        status = null
        history = emptyList()
        unread = null
    }

    fun notConnected() {
        unread = ToolProblem.NotConnected
    }

    /** Reads the host every few seconds until cancelled, or it turns out to be none it can read. */
    suspend fun watch() {
        while (readOnce()) {
            delay(interval)
        }
    }

    private suspend fun readOnce(): Boolean {
        val reader = reader
        val request = reader.request(now().toULong())
        val outcome = try {
            val output = exec(request.command)
            val at = now().toULong()
            withContext(Dispatchers.Default) { reader.read(request.parts, output, at) }
        } catch (e: SshException.NotConnected) {
            notConnected()
            return false
        } catch (e: SshException) {
            unread = ToolProblem.Failed(Words.get(R.string.tools_read_failed, Describe.ssh(e)))
            return true
        }
        if (reader !== this.reader) {
            return true
        }
        return when (outcome) {
            is StatusOutcome.Unsupported -> {
                unread = ToolProblem.Unsupported(outcome.system)
                false
            }
            StatusOutcome.Read -> {
                val read = reader.status()
                status = read
                history = read.points
                unread = null
                true
            }
        }
    }
}
