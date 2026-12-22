package com.shellrs.android.gpu

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.processes.endProcess
import com.shellrs.android.tools.ToolProblem
import com.shellrs.core.GpuDevice
import com.shellrs.core.GpuProcess
import com.shellrs.core.GpuReading
import com.shellrs.core.SshException
import com.shellrs.core.gpuCommand
import com.shellrs.core.parseGpu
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
 * GPU/NPU beside a terminal: its host's accelerators and what computes on them, as the desktop's
 * right sidebar has them, read on a channel of the terminal's own connection ([exec]) every two
 * seconds while the tool shows ([watch]).
 *
 * A reading that fails, or a tool that had to be stopped, stops the readings until 刷新: a GPU
 * fallen off the bus can leave `nvidia-smi` stuck in the driver past being killed, and reading on
 * would leave one more stuck every two seconds.
 */
class GpuModel(
    private val exec: suspend (String) -> ByteArray,
    private val scope: CoroutineScope,
    private val interval: Duration = 2.seconds,
) {
    /** The host's devices as last read. */
    var read by mutableStateOf<GpuReading?>(null)
        private set

    /** Why the last reading gave none. */
    var unread by mutableStateOf<ToolProblem?>(null)
        private set

    /** A reading asked for is on its way: 刷新 turns for that one, not every two seconds. */
    var reading by mutableStateOf(false)
        private set

    /** The readings stopped, until 刷新. */
    var paused by mutableStateOf(false)
        private set

    /** What a command could not do, until the user has seen it. */
    var problem by mutableStateOf<String?>(null)

    /** What a command did, until said. */
    var notice by mutableStateOf<String?>(null)

    /** 全部展开 or 全部收起, the last one used; until then a host of one device shows it unfolded, of more folded. */
    private var allUnfolded by mutableStateOf<Boolean?>(null)

    /** The devices folded the other way since, by key. */
    private var toggled by mutableStateOf(emptySet<String>())

    /** Asks [watch] to read, after the while sent. */
    private val wake = Channel<Duration>(Channel.CONFLATED)

    /** The terminal connected again, maybe to another machine. */
    fun terminalConnected() {
        read = null
        unread = null
        paused = false
    }

    fun notConnected() {
        unread = ToolProblem.NotConnected
    }

    /** Reads the devices now and every two seconds, until cancelled: while the tool shows. */
    suspend fun watch() {
        reading = true
        try {
            while (true) {
                val next = readOnce()
                reading = false
                val asked = if (next) withTimeoutOrNull(interval) { wake.receive() } else wake.receive()
                if (asked != null) {
                    reading = true
                    delay(asked)
                }
            }
        } finally {
            reading = false
        }
    }

    /** Reads now, also after the readings stopped. */
    fun refresh() {
        wake.trySend(Duration.ZERO)
    }

    /** One reading; whether another should follow by itself. */
    private suspend fun readOnce(): Boolean {
        paused = false
        val parsed = try {
            val output = exec(gpuCommand())
            withContext(Dispatchers.Default) { parseGpu(output) }
        } catch (e: SshException.NotConnected) {
            notConnected()
            return false
        } catch (e: SshException) {
            unread = ToolProblem.Failed(Words.get(R.string.tools_read_failed, Describe.ssh(e)))
            paused = true
            return false
        }
        read = parsed
        // No tool turns up by itself: showing the page again looks again.
        unread = if (parsed == null) ToolProblem.Missing else null
        paused = parsed?.timedOut == true
        return parsed != null && !paused
    }

    fun isUnfolded(device: GpuDevice): Boolean =
        (allUnfolded ?: (read?.devices?.size == 1)) != (device.key in toggled)

    fun toggle(device: GpuDevice) {
        toggled = if (device.key in toggled) toggled - device.key else toggled + device.key
    }

    val everyUnfolded: Boolean
        get() = read?.devices.orEmpty().all(::isUnfolded)

    /** 全部展开, or 全部收起 when every device is unfolded already. */
    fun toggleAll() {
        allUnfolded = !everyUnfolded
        toggled = emptySet()
    }

    /** Sends [process] SIGTERM, or SIGKILL with [force]; [onDone] once it was sent. */
    fun end(process: GpuProcess, force: Boolean, onDone: () -> Unit = {}) {
        scope.launch {
            endProcess(exec, process.pid, process.program, force).fold(
                onSuccess = {
                    notice = it
                    onDone()
                },
                onFailure = { problem = it.message },
            )
            // One just told to end takes a moment to let go of its device.
            wake.trySend(1.seconds)
        }
    }
}
