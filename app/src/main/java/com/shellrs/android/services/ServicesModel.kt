package com.shellrs.android.services

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.service
import com.shellrs.android.describe.systemState
import com.shellrs.android.tools.ToolProblem
import com.shellrs.core.HostService
import com.shellrs.core.ServiceCommand
import com.shellrs.core.ServiceKind
import com.shellrs.core.ServiceReading
import com.shellrs.core.ServiceStatus
import com.shellrs.core.SshException
import com.shellrs.core.parseServiceStatus
import com.shellrs.core.parseServices
import com.shellrs.core.serviceControlCommand
import com.shellrs.core.serviceLogCommand
import com.shellrs.core.serviceRefusal
import com.shellrs.core.serviceStatusCommand
import com.shellrs.core.servicesCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tabs over the services. */
enum class ServiceFilter(private val kind: ServiceKind?) {
    ALL(null),
    RUNNING(ServiceKind.RUNNING),
    STOPPED(ServiceKind.STOPPED),
    FAILED(ServiceKind.FAILED),
    ;

    fun letsThrough(service: HostService): Boolean = kind == null || service.kind == kind
}

/**
 * 系统服务 beside a terminal: its host's systemd services, as the desktop's right sidebar has them,
 * read on a channel of the terminal's own connection ([exec]) when the tool shows, on 刷新 and
 * after a command: they change seldom, and a reading starts a handful of `systemctl`s. Its state
 * changes on [scope]'s thread, the main one in the app.
 */
class ServicesModel(private val exec: suspend (String) -> ByteArray, private val scope: CoroutineScope) {
    /** The host's services as last read. */
    var read by mutableStateOf<ServiceReading.Services?>(null)
        private set

    /** Why the last reading gave none. */
    var unread by mutableStateOf<ToolProblem?>(null)
        private set

    var reading by mutableStateOf(false)
        private set

    var filter by mutableStateOf(ServiceFilter.ALL)

    /** What the search box holds: in a service's name or description, in any case. */
    var query by mutableStateOf("")

    /** The service a command is running on, by name. */
    var busy by mutableStateOf<String?>(null)
        private set

    /** What a command could not do, until the user has seen it. */
    var problem by mutableStateOf<String?>(null)

    /** What a command did, until said. */
    var notice by mutableStateOf<String?>(null)

    private var job: Job? = null

    fun read() {
        job?.cancel()
        reading = true
        if (unread == ToolProblem.NotConnected) {
            unread = null
        }
        job = scope.launch {
            unread = try {
                val output = exec(servicesCommand())
                when (val parsed = withContext(Dispatchers.Default) { parseServices(output) }) {
                    is ServiceReading.Services -> {
                        read = parsed
                        null
                    }
                    is ServiceReading.Unsupported -> ToolProblem.Unsupported(parsed.system)
                }
            } catch (e: SshException.NotConnected) {
                ToolProblem.NotConnected
            } catch (e: SshException) {
                ToolProblem.Failed(Words.get(R.string.tools_read_failed, Describe.ssh(e)))
            }
            reading = false
        }
    }

    /** 「systemd 249 · 降级运行」. */
    val summary: String?
        get() = read?.let { listOfNotNull(it.version, it.state?.let(Describe::systemState)).joinToString(" · ") }

    /** Whether some unit failed, so the machine is not quite well. */
    val degraded: Boolean
        get() = read?.state == "degraded"

    private val found: List<HostService>
        get() {
            val query = query.trim()
            return read?.services.orEmpty().filter {
                it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
            }
        }

    /** How many services the search finds under [filter]. */
    fun count(filter: ServiceFilter): Int = found.count(filter::letsThrough)

    /** The services under the tab and the search: the administrator's own (true) first, then the rest, each only if there are any. */
    val shown: List<Pair<Boolean, List<HostService>>>
        get() {
            val (custom, rest) = found.filter(filter::letsThrough).partition { it.custom }
            return listOf(true to custom, false to rest).filter { it.second.isNotEmpty() }
        }

    /** Runs [command] on [service], and reads the services again; [onDone] once it ran, whether it did it or not. */
    fun control(service: HostService, command: ServiceCommand, onDone: () -> Unit = {}) {
        val script = serviceControlCommand(service.name, command) ?: return
        if (busy != null) {
            return
        }
        busy = service.name
        scope.launch {
            val why = try {
                serviceRefusal(exec(script))?.let(Describe::service)
            } catch (e: SshException) {
                Describe.ssh(e)
            }
            busy = null
            if (why == null) {
                notice = Words.get(done(command), service.name)
            } else {
                problem = Words.get(failed(command), service.name, why)
            }
            onDone()
            read()
        }
    }

    /** [service]'s state in full, or why it could not be read. */
    suspend fun status(service: HostService): Result<ServiceStatus> = ask(serviceStatusCommand(service.name)) {
        parseServiceStatus(service, it) ?: throw Unread(Words.get(R.string.services_unreadable))
    }

    /** The last of [service]'s journal, the newest last, or why there is none. */
    suspend fun journal(service: HostService): Result<String> = ask(serviceLogCommand(service.name)) {
        it.decodeToString().trimEnd().ifEmpty { throw Unread(Words.get(R.string.services_no_journal)) }
    }

    private suspend fun <T> ask(command: String?, parse: (ByteArray) -> T): Result<T> = try {
        Result.success(parse(exec(command ?: throw Unread(Words.get(R.string.services_unreadable)))))
    } catch (e: Unread) {
        Result.failure(e)
    } catch (e: SshException.NotConnected) {
        Result.failure(Unread(Words.get(R.string.terminal_command_not_connected)))
    } catch (e: SshException) {
        Result.failure(Unread(Words.get(R.string.tools_read_failed, Describe.ssh(e))))
    }

    /** Why something of a service could not be read, in words. */
    private class Unread(words: String) : Exception(words)

    companion object {
        /** What to ask before [command] on [service]: stopping and restarting take something away, if only for a moment; the rest ask nothing. */
        fun question(service: HostService, command: ServiceCommand): Pair<String, String>? = when (command) {
            ServiceCommand.STOP -> Words.get(R.string.services_stop_title, service.name) to Words.get(
                if (service.name == "ssh.service" || service.name == "sshd.service") R.string.services_stop_message_ssh else R.string.services_stop_message,
            )
            ServiceCommand.RESTART ->
                Words.get(R.string.services_restart_title, service.name) to Words.get(R.string.services_restart_message)
            ServiceCommand.START, ServiceCommand.ENABLE, ServiceCommand.DISABLE -> null
        }

        private fun done(command: ServiceCommand): Int = when (command) {
            ServiceCommand.START -> R.string.services_start_done
            ServiceCommand.STOP -> R.string.services_stop_done
            ServiceCommand.RESTART -> R.string.services_restart_done
            ServiceCommand.ENABLE -> R.string.services_enable_done
            ServiceCommand.DISABLE -> R.string.services_disable_done
        }

        private fun failed(command: ServiceCommand): Int = when (command) {
            ServiceCommand.START -> R.string.services_start_failed
            ServiceCommand.STOP -> R.string.services_stop_failed
            ServiceCommand.RESTART -> R.string.services_restart_failed
            ServiceCommand.ENABLE -> R.string.services_enable_failed
            ServiceCommand.DISABLE -> R.string.services_disable_failed
        }
    }
}
