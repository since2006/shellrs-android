package com.shellrs.android.processes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.process
import com.shellrs.android.status.ProcessOrder
import com.shellrs.android.tools.ToolProblem
import com.shellrs.core.HostProcess
import com.shellrs.core.ProcessDetails
import com.shellrs.core.ProcessReader
import com.shellrs.core.ProcessReading
import com.shellrs.core.SshException
import com.shellrs.core.commandLineCommand
import com.shellrs.core.endProcessCommand
import com.shellrs.core.endProcessRefusal
import com.shellrs.core.parseCommandLine
import com.shellrs.core.processesCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 进程管理 beside a terminal: its host's processes with their memory and CPU, as the desktop's right
 * sidebar has them, read on a channel of the terminal's own connection ([exec]) every 15 seconds
 * while the tool shows ([watch]). Its state changes on the main thread, [scope]'s.
 */
class ProcessesModel(
    private val exec: suspend (String) -> ByteArray,
    private val scope: CoroutineScope,
    /** Seconds since 1970: the processes' starts are dated by it. */
    private val now: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    /** The host's processes as last read. */
    var read by mutableStateOf<ProcessReading.Processes?>(null)
        private set

    /** Why the last reading gave none. */
    var unread by mutableStateOf<ToolProblem?>(null)
        private set

    var reading by mutableStateOf(false)
        private set

    var order by mutableStateOf(ProcessOrder.MEMORY)

    /** What the search box holds: in a process's name, PID or user, in any case. */
    var query by mutableStateOf("")

    /** What a command could not do, until the user has seen it. */
    var problem by mutableStateOf<String?>(null)

    /** What a command did, until said. */
    var notice by mutableStateOf<String?>(null)

    /** One for each connection: a share of the CPU needs the reading before, of the same machine. */
    private var reader = ProcessReader()

    /** Asks [watch] to read before its turn, after the while sent. */
    private val wake = Channel<Duration>(Channel.CONFLATED)

    /** The terminal connected again, maybe to another machine. */
    fun terminalConnected() {
        reader = ProcessReader()
        unread = null
    }

    /** Reads the processes now and every 15 seconds, until cancelled: while the tool shows. */
    suspend fun watch() {
        try {
            while (true) {
                reading = true
                val pause = readOnce()
                reading = false
                withTimeoutOrNull(pause) { wake.receive() }?.let { delay(it) }
            }
        } finally {
            reading = false
        }
    }

    /** Reads now, not at the next turn. */
    fun refresh() {
        wake.trySend(Duration.ZERO)
    }

    fun notConnected() {
        unread = ToolProblem.NotConnected
    }

    /** One reading, and how long until the next. */
    private suspend fun readOnce(): Duration {
        val reader = reader
        val parsed = try {
            val output = exec(processesCommand())
            val at = now()
            withContext(Dispatchers.Default) { reader.read(output, at) }
        } catch (e: SshException.NotConnected) {
            notConnected()
            return INTERVAL
        } catch (e: SshException) {
            unread = ToolProblem.Failed(Words.get(R.string.tools_read_failed, Describe.ssh(e)))
            return INTERVAL
        }
        return when (parsed) {
            is ProcessReading.Processes -> {
                read = parsed
                unread = null
                // The second comes sooner: a share of the CPU needs two.
                if (parsed.processes.any { it.cpu != null }) INTERVAL else SECOND_READING
            }
            is ProcessReading.Unsupported -> {
                unread = ToolProblem.Unsupported(parsed.system)
                INTERVAL
            }
        }
    }

    /** The processes the search finds, the most of [order]'s first. */
    val shown: List<HostProcess>
        get() {
            val query = query.trim()
            val found = read?.processes.orEmpty().filter {
                query.isEmpty() || it.name.contains(query, ignoreCase = true) || it.pid.toString().contains(query) ||
                    it.user.orEmpty().contains(query, ignoreCase = true)
            }
            // A share of the CPU not known yet goes below every known one.
            val cpu = compareByDescending<HostProcess> { it.cpu ?: -1.0 }
            val memory = compareByDescending<HostProcess> { it.memory }
            return found.sortedWith(if (order == ProcessOrder.CPU) cpu.then(memory) else memory.then(cpu))
        }

    /** More of a process of the last reading; none once it is gone. */
    fun details(pid: UInt): ProcessDetails? = reader.details(pid)

    /** The process's whole command line, or in words why there is none. */
    suspend fun commandLine(pid: UInt): Result<String> {
        val why = try {
            parseCommandLine(exec(commandLineCommand(pid)))?.let { return Result.success(it) }
            Words.get(R.string.processes_no_command)
        } catch (e: SshException.NotConnected) {
            Words.get(R.string.terminal_command_not_connected)
        } catch (e: SshException) {
            Words.get(R.string.tools_read_failed, Describe.ssh(e))
        }
        return Result.failure(Exception(why))
    }

    /** Sends [process] SIGTERM, or SIGKILL with [force]; [onDone] once it was sent. */
    fun end(process: HostProcess, force: Boolean, onDone: () -> Unit = {}) {
        val pid = process.pid.toString()
        scope.launch {
            val why = try {
                endProcessRefusal(exec(endProcessCommand(process.pid, force)))?.let(Describe::process)
            } catch (e: SshException) {
                Describe.ssh(e)
            }
            if (why == null) {
                notice = Words.get(if (force) R.string.processes_killed else R.string.processes_ended, process.name, pid)
                onDone()
            } else {
                problem = Words.get(R.string.processes_end_failed, process.name, pid, why)
            }
            // One just told to end takes a moment to go.
            wake.trySend(1.seconds)
        }
    }

    companion object {
        val INTERVAL = 15.seconds
        private val SECOND_READING = 2.seconds
    }
}
