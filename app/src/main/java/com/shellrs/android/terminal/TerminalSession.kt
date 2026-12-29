package com.shellrs.android.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.assistant.AssistantModel
import com.shellrs.android.assistant.ChatModel
import com.shellrs.android.describe.Describe
import com.shellrs.android.files.FileFolders
import com.shellrs.android.files.FilesModel
import com.shellrs.android.history.HistoryModel
import com.shellrs.android.processes.ProcessesModel
import com.shellrs.android.connections.ConnectionsModel
import com.shellrs.android.docker.DockerModel
import com.shellrs.android.gpu.GpuModel
import com.shellrs.android.services.ServicesModel
import com.shellrs.android.status.TerminalMonitor
import com.shellrs.android.tmux.TmuxModel
import com.shellrs.core.Connection
import com.shellrs.core.ConnectionEvent
import com.shellrs.core.Core
import com.shellrs.core.Host
import com.shellrs.core.HostStore
import com.shellrs.core.Prompt
import com.shellrs.core.PromptReply
import com.shellrs.core.SshException
import com.shellrs.core.Terminal
import com.shellrs.core.TerminalEvent
import com.shellrs.core.TerminalOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * A terminal on a saved host: its connection, the shell on it and the screen. It keeps the host
 * as it was when opened, as the desktop's tabs do; reconnecting reads the saved host again.
 *
 * Its state changes on [scope]'s thread, the main one in the app.
 */
class TerminalSession(
    val host: Host,
    private val core: Core,
    private val scope: CoroutineScope,
) {
    sealed interface State {
        data object Connecting : State

        data object Connected : State

        /** Why it ended, if something went wrong. */
        data class Closed(val reason: String?) : State
    }

    /** Tells terminals of the same host apart, in lists and as the view's key. */
    val id: Long = ids.incrementAndGet()
    val surface = TerminalSurface()

    var state by mutableStateOf<State>(State.Connecting)
        private set

    /** What the login asks the user now. */
    var prompt by mutableStateOf<Prompt?>(null)
        private set

    /** The last round trip to the server, in milliseconds. */
    var latency by mutableStateOf<ULong?>(null)
        private set

    /** The host's files over SFTP on this terminal's connection, once asked for. */
    var files by mutableStateOf<FilesModel?>(null)
        private set

    /** AI 助手 beside this terminal, once asked for. */
    var assistant by mutableStateOf<ChatModel?>(null)
        private set

    /** 历史命令 beside this terminal, once asked for. */
    var history by mutableStateOf<HistoryModel?>(null)
        private set

    /** tmux beside this terminal, once asked for. */
    var tmux by mutableStateOf<TmuxModel?>(null)
        private set

    /** Docker beside this terminal, once asked for. */
    var docker by mutableStateOf<DockerModel?>(null)
        private set

    /** 系统服务 beside this terminal, once asked for. */
    var services by mutableStateOf<ServicesModel?>(null)
        private set

    /** 进程管理 beside this terminal, once asked for. */
    var processes by mutableStateOf<ProcessesModel?>(null)
        private set

    /** 网络连接 beside this terminal, once asked for. */
    var connections by mutableStateOf<ConnectionsModel?>(null)
        private set

    /** GPU/NPU beside this terminal, once asked for. */
    var gpu by mutableStateOf<GpuModel?>(null)
        private set

    /** 系统监控 beside this terminal, once asked for. */
    var monitor by mutableStateOf<TerminalMonitor?>(null)
        private set

    /**
     * To be typed into straight away, as when it has connected or the user goes to it: its screen
     * brings the keyboard up once in sight, and lets this go.
     */
    var wantsKeyboard by mutableStateOf(false)

    /** What to do when the user closes the terminal from its own keys. */
    var onClose: () -> Unit = {}

    private var connection: Connection? = null
    private var terminal: Terminal? = null

    /** Events from an earlier attempt are dropped. */
    private var attempt = 0

    init {
        surface.onInput = ::input
        surface.onResize = ::resize
    }

    val isClosed: Boolean
        get() = state is State.Closed

    /** Connects, or connects again after the terminal closed. */
    fun start() {
        val attempt = ++attempt
        state = State.Connecting
        prompt = null
        latency = null
        val connection = try {
            core.connectHost(host.id)
        } catch (e: Exception) {
            end(Describe.store(e))
            return
        }
        this.connection = connection
        scope.launch {
            while (true) {
                val event = connection.nextEvent() ?: break
                if (this@TerminalSession.attempt != attempt) {
                    return@launch
                }
                handle(event, connection, attempt)
            }
        }
    }

    /** Ends the terminal and its connection; the screen stays. */
    fun disconnect() {
        attempt++
        terminal?.end()
        connection?.disconnect()
        end(null)
    }

    /**
     * Whether the connection survived the time the app was away: one the system closed meanwhile
     * ends the terminal now, through its events. One that does not answer in time stays open with
     * no latency shown (it may only be slow, and ending it would end the programs running there)
     * until the core's keepalive gives up on it.
     */
    suspend fun checkAlive(): Boolean {
        val connection = connection
        if (state != State.Connected || connection == null) {
            return false
        }
        val attempt = attempt
        return try {
            val milliseconds = connection.checkAlive()
            if (this.attempt == attempt) {
                latency = milliseconds
            }
            true
        } catch (e: Exception) {
            if (this.attempt == attempt) {
                latency = null
            }
            false
        }
    }

    /** The files on the host, opening on this terminal's connection; what comes down goes into the host's folder in 已下载的文件. */
    fun openFiles(folders: FileFolders): FilesModel = files ?: FilesModel(folders.downloads(host), folders, scope) {
        connection?.openSftp() ?: throw SshException.NotConnected()
    }.also { files = it }

    /** AI 助手 beside this terminal: its sessions run on the terminal's connection, as it is when each starts. */
    fun openAssistant(app: AssistantModel, savedHost: () -> Host?): ChatModel = assistant
        ?: ChatModel(app, core, host, savedHost, surface, { connection.takeIf { state == State.Connected } }, scope)
            .also { assistant = it }

    /** 历史命令 beside this terminal: its host's history, read on the terminal's connection. */
    fun openHistory(store: HostStore): HistoryModel = history
        ?: HistoryModel(host, store, ::exec, scope).also { history = it }

    /** tmux beside this terminal: its host's sessions, and this terminal into them. */
    fun openTmux(): TmuxModel = tmux
        ?: TmuxModel(::exec, { enterCommand(it, run = true) }, scope).also { tmux = it }

    /** Docker beside this terminal: its host's. */
    fun openDocker(): DockerModel = docker
        ?: DockerModel(::exec, { command, seconds -> exec(command, seconds) }, scope).also { docker = it }

    /** 网络连接 beside this terminal: its host's. */
    fun openConnections(): ConnectionsModel = connections ?: ConnectionsModel(::exec, scope).also { connections = it }

    /** GPU/NPU beside this terminal: its host's. */
    fun openGpu(): GpuModel = gpu ?: GpuModel(::exec, scope).also { gpu = it }

    /** 系统服务 beside this terminal: its host's. */
    fun openServices(): ServicesModel = services ?: ServicesModel(::exec, scope).also { services = it }

    /** 进程管理 beside this terminal: its host's. */
    fun openProcesses(): ProcessesModel = processes ?: ProcessesModel(::exec, scope).also { processes = it }

    /** 系统监控 beside this terminal: its host's load. */
    fun openMonitor(): TerminalMonitor = monitor ?: TerminalMonitor(host, ::exec).also { monitor = it }

    /**
     * Runs [command] on a channel of the terminal's connection, beside the shell, as the desktop's
     * right sidebar does: its output. Fails while the terminal is not connected.
     */
    suspend fun exec(command: String): ByteArray = connected().exec(command).stdout

    /** [exec] for a command that takes its time: it gives up only after [seconds]. */
    private suspend fun exec(command: String, seconds: UInt): ByteArray = connected().execWithin(command, seconds).stdout

    private fun connected(): Connection =
        connection.takeIf { state == State.Connected } ?: throw SshException.NotConnected()

    /**
     * Puts [command] on the shell's line in place of what is typed there, and with [run] runs it,
     * as a tap in 命令片段 or 历史命令 does; why not, in words, when it cannot.
     */
    fun enterCommand(command: String, run: Boolean): String? {
        if (state != State.Connected) {
            return Words.get(R.string.terminal_command_not_connected)
        }
        return when (surface.insertCommand(command, run)) {
            TerminalSurface.InsertProblem.FULL_SCREEN -> Words.get(R.string.terminal_command_full_screen)
            TerminalSurface.InsertProblem.MULTILINE -> Words.get(R.string.terminal_command_multiline)
            null -> null
        }
    }

    fun answer(reply: PromptReply) {
        val prompt = prompt ?: return
        this.prompt = null
        connection?.answer(prompt.id, reply)
    }

    private fun handle(event: ConnectionEvent, connection: Connection, attempt: Int) {
        when (event) {
            is ConnectionEvent.Prompt -> prompt = event.prompt
            is ConnectionEvent.Connected -> {
                prompt = null
                scope.launch { openTerminal(connection, attempt) }
            }
            is ConnectionEvent.Latency -> latency = event.milliseconds
            is ConnectionEvent.Closed -> end(event.failure?.let(Describe::failure))
        }
    }

    private suspend fun openTerminal(connection: Connection, attempt: Int) {
        val size = surface.size
        val options = TerminalOptions("xterm-256color", size.columns, size.rows, size.width, size.height)
        val terminal = try {
            connection.openTerminal(options)
        } catch (e: Exception) {
            if (this.attempt == attempt) {
                connection.disconnect()
                end(Describe.ssh(e))
            }
            return
        }
        if (this.attempt != attempt) {
            terminal.end()
            return
        }
        this.terminal = terminal
        // Before it is connected: a tool showing reads as soon as it is.
        processes?.terminalConnected()
        monitor?.terminalConnected()
        gpu?.terminalConnected()
        state = State.Connected
        wantsKeyboard = true
        files?.terminalConnected()
        assistant?.terminalConnected()
        history?.terminalConnected()
        // The screen may have changed while the shell started.
        resize(surface.size)
        pump(terminal, attempt)
    }

    private fun pump(terminal: Terminal, attempt: Int) {
        scope.launch {
            while (true) {
                val event = terminal.nextEvent() ?: break
                if (this@TerminalSession.attempt != attempt) {
                    return@launch
                }
                when (event) {
                    is TerminalEvent.Output -> surface.feed(event.bytes)
                    is TerminalEvent.OutputDropped ->
                        surface.notice(Words.get(R.string.terminal_output_dropped, event.bytes.toString()))
                    is TerminalEvent.Exited -> {
                        connection?.disconnect()
                        end(null)
                    }
                    is TerminalEvent.Failed -> {
                        connection?.disconnect()
                        end(Describe.failure(event.failure))
                    }
                }
            }
        }
    }

    /** The terminal has ended: say why in it, as the desktop does. */
    private fun end(reason: String?) {
        if (isClosed) {
            return
        }
        state = State.Closed(reason)
        prompt = null
        terminal = null
        connection = null
        files?.terminalClosed()
        assistant?.terminalClosed()
        reason?.let(surface::notice)
        surface.notice(Words.get(R.string.terminal_closed_keys))
    }

    private fun input(bytes: ByteArray) {
        when (state) {
            State.Connected -> runCatching { terminal?.write(bytes) }
            // The desktop's keys on a closed terminal.
            is State.Closed -> when {
                bytes.contentEquals(byteArrayOf(0x0d)) -> start()
                bytes.contentEquals(byteArrayOf(0x20)) -> onClose()
            }
            State.Connecting -> {}
        }
    }

    private fun resize(size: TerminalSize) {
        runCatching { terminal?.resize(size.columns, size.rows, size.width, size.height) }
    }

    private companion object {
        val ids = AtomicLong()
    }
}
