package com.shellrs.android.status

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.app.LocalSettings
import com.shellrs.android.describe.Describe
import com.shellrs.android.hosts.HostsModel
import com.shellrs.android.hosts.isSsh
import com.shellrs.core.Connection
import com.shellrs.core.ConnectionEvent
import com.shellrs.core.Core
import com.shellrs.core.DiskUsage
import com.shellrs.core.Host
import com.shellrs.core.HostSnapshot
import com.shellrs.core.HostStatus
import com.shellrs.core.HostSystem
import com.shellrs.core.Prompt
import com.shellrs.core.PromptReply
import com.shellrs.core.StatusOutcome
import com.shellrs.core.StatusReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How often the monitors read and try again; tests make them short. */
class MonitorTiming(
    /** Between readings. */
    var interval: Duration = 3.seconds,
    /** How soon a connection the network dropped is tried again. */
    var retryDelay: Duration = 15.seconds,
)

/**
 * 状态: the hosts the user chose to see there, and a monitor on each while a page of it is shown.
 * Which hosts are this device's own choice, kept by their public ids, not synced: sync carries
 * what the desktop has, and the desktop has no such list. As iOS's `StatusModel`.
 *
 * Its state changes on [scope]'s thread, the main one in the app.
 */
class StatusModel(
    private val core: Core,
    private val hosts: HostsModel,
    private val settings: LocalSettings,
    private val scope: CoroutineScope,
    /** Milliseconds now: the readings' clock. */
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** The public ids of the hosts 状态 shows. */
    var shown by mutableStateOf(settings.statusHosts)
        private set

    private val monitors = HashMap<String, HostMonitor>()

    /** The pages of 状态 shown now: the list, a host's details, its processes. */
    private var pages = 0

    /** A page was shown a moment ago: going back to it soon finds the connections still there. */
    private var lingering = false
    private var stopping: Job? = null
    private var foreground = true

    /** How long the connections stay after the last page of 状态 goes, for a look at a terminal and back. */
    var linger: Duration = 30.seconds

    /** The monitors', made before them or after: they read it at each turn. */
    val timing = MonitorTiming()

    private var load by mutableStateOf(settings.statusShowsLoad)
    private var swap by mutableStateOf(settings.statusShowsSwap)
    private var diskBusy by mutableStateOf(settings.statusShowsDiskBusy)

    /** The load's three rings in the CPU's place, on every card: a tap on either swaps them, and it stays so. */
    var showsLoad: Boolean
        get() = load
        set(value) {
            load = value
            settings.statusShowsLoad = value
        }

    /** The swap's ring in the memory's, so too: where there is swap. */
    var showsSwap: Boolean
        get() = swap
        set(value) {
            swap = value
            settings.statusShowsSwap = value
        }

    /** How busy the disks are in the place of how full the main one is. */
    var showsDiskBusy: Boolean
        get() = diskBusy
        set(value) {
            diskBusy = value
            settings.statusShowsDiskBusy = value
        }

    /** Whether 状态 shows [host]. */
    fun isShown(host: Host): Boolean = host.publicId in shown

    fun setShown(isShown: Boolean, host: Host) {
        if (isShown == isShown(host)) {
            return
        }
        shown = if (isShown) shown + host.publicId else shown - host.publicId
        settings.statusHosts = shown
        update()
    }

    /** The hosts 状态 shows, in the order of the host list. Only SSH hosts connect here. */
    val shownHosts: List<Host>
        get() = hosts.hosts.filter { it.isSsh && it.publicId in shown }

    /** The SSH hosts 状态 could show. */
    val candidates: List<Host>
        get() = hosts.hosts.filter { it.isSsh }

    /** [host]'s monitor, made when first asked for. The pages of 状态 start and stop it as they show and go. */
    fun monitor(host: Host): HostMonitor =
        monitors.getOrPut(host.publicId) { HostMonitor(host, core, scope, timing, now) }

    // When to look

    fun pageAppeared() {
        pages++
        stopping?.cancel()
        stopping = null
        lingering = false
        update()
    }

    fun pageDisappeared() {
        pages = max(pages - 1, 0)
        if (pages > 0) {
            return
        }
        lingering = true
        stopping?.cancel()
        stopping = scope.launch {
            delay(linger)
            stopping = null
            lingering = false
            update()
        }
    }

    /** Gone to the background: what nobody looks at is not kept connected, nor given a notification of its own. */
    fun wentToBackground() {
        foreground = false
        lingering = false
        stopping?.cancel()
        stopping = null
        update()
    }

    fun cameForward() {
        foreground = true
        update()
    }

    /** The hosts changed, here or through sync: one edited connects anew, one deleted stops. */
    fun hostsChanged() {
        for (host in hosts.hosts) {
            monitors[host.publicId]?.update(host)
        }
        update()
    }

    private val isActive: Boolean
        get() = foreground && (pages > 0 || lingering)

    private fun update() {
        val wanted = shownHosts.map { it.publicId }.toSet()
        for ((id, monitor) in monitors.toList()) {
            if (id !in wanted) {
                monitor.stop()
                monitors.remove(id)
            }
        }
        if (!isActive && monitors.isEmpty()) {
            return
        }
        for (host in shownHosts) {
            val monitor = monitor(host)
            if (isActive) {
                monitor.start()
            } else {
                monitor.stop()
            }
        }
    }
}

/**
 * One host on 状态: its connection, and what its readings say. Each reading is one command on a
 * channel of the connection, every few seconds; the detail page's parts only while it is shown.
 */
class HostMonitor internal constructor(
    host: Host,
    private val core: Core,
    private val scope: CoroutineScope,
    private val timing: MonitorTiming,
    private val now: () -> Long,
) {
    sealed interface State {
        /** Not looking: no page of 状态 is shown. */
        data object Idle : State

        data object Connecting : State

        /** The login waits for the user: a host key to trust, a password. */
        data class Asking(val prompt: Prompt) : State

        data object Live : State

        /** Not a Linux host: `uname -s` when it has one. */
        data class Unsupported(val system: String?) : State

        data class Failed(val reason: String) : State
    }

    /** A moment of the charts. */
    data class Point(
        /** Milliseconds. */
        val at: Long,
        val cpu: Double?,
        val memory: Double,
        val received: Double?,
        val transmitted: Double?,
    )

    var host by mutableStateOf(host)
        private set
    var state by mutableStateOf<State>(State.Idle)
        private set

    /** Read once per connection; the last connection's until then. */
    var system by mutableStateOf<HostSystem?>(null)
        private set
    var snapshot by mutableStateOf<HostSnapshot?>(null)
        private set

    /** Read every half minute. */
    var disks by mutableStateOf<List<DiskUsage>?>(null)
        private set

    /** The detail page's, every half minute; `null` where there is no systemd, or until read. */
    var failedUnits by mutableStateOf<List<String>?>(null)
        private set
    var latency by mutableStateOf<ULong?>(null)
        private set

    /** The last few minutes, oldest first. */
    var history by mutableStateOf(emptyList<Point>())
        private set

    /** Why the last reading failed, the connection still up. */
    var readingProblem by mutableStateOf<String?>(null)
        private set

    /** How many show the detail page's parts: the processes can show over the details, or over the list. */
    private var detailViewers by mutableIntStateOf(0)

    /** Whether something shows the detail page's parts, the page or its processes: the readings take them too. */
    val detailed: Boolean
        get() = detailViewers > 0

    /** The host's public id, which never changes. */
    val id: String = host.publicId

    private var connection: Connection? = null

    /** Events and readings of an earlier connection are dropped. */
    private var attempt = 0

    /** Whether a page wants it running. */
    private var wanted = false

    /**
     * What to ask the host and what the answers say, the core's: one of its own for each connection,
     * so a reading of the last one still on its way counts for nothing.
     */
    private var reader = StatusReader()
    private var pause: Job? = null
    private var retry: Job? = null

    val isAsking: Boolean
        get() = state is State.Asking

    /** A page of the details appeared: read them now, not at the next turn. */
    fun showDetails() {
        detailViewers++
        if (detailViewers == 1) {
            pause?.cancel()
        }
    }

    fun hideDetails() {
        detailViewers = max(detailViewers - 1, 0)
    }

    /**
     * Connects, unless started already: connected, connecting, waiting to try again, or failed in a
     * way only the user can try again after (a login put away, a password refused), which a sync
     * coming in must not ask about again.
     */
    fun start() {
        if (wanted) {
            return
        }
        wanted = true
        connect()
    }

    /** Ends the connection; what it read stays to be shown. */
    fun stop() {
        wanted = false
        retry?.cancel()
        retry = null
        attempt++
        connection?.disconnect()
        connection = null
        pause?.cancel()
        when (state) {
            State.Connecting, is State.Asking, State.Live -> state = State.Idle
            State.Idle, is State.Unsupported, is State.Failed -> Unit
        }
    }

    /** Connects again now: after a failure, or to answer a question the user put away. */
    fun reconnect() {
        stop()
        start()
    }

    /** The host as saved now. A change to how it logs in connects anew. */
    fun update(host: Host) {
        val old = this.host
        val changed = host.address != old.address || host.port != old.port || host.user != old.user ||
            host.auth != old.auth || host.route != old.route
        this.host = host
        if (changed && wanted) {
            reconnect()
        }
    }

    fun answer(reply: PromptReply) {
        val asking = state as? State.Asking ?: return
        val connection = connection ?: return
        state = State.Connecting
        connection.answer(asking.prompt.id, reply)
    }

    private fun connect() {
        val attempt = ++attempt
        retry?.cancel()
        retry = null
        state = State.Connecting
        // Read all of it again: the host may have changed meanwhile, or be another one at the address.
        // What was read shows until then.
        reader = StatusReader()
        history = emptyList()
        latency = null
        readingProblem = null
        val connection = try {
            core.watchHost(host.id)
        } catch (e: Exception) {
            state = State.Failed(Describe.store(e))
            return
        }
        this.connection = connection
        scope.launch {
            while (true) {
                val event = connection.nextEvent() ?: break
                if (this@HostMonitor.attempt != attempt) {
                    connection.disconnect()
                    return@launch
                }
                handle(event, connection, attempt)
            }
        }
    }

    private fun handle(event: ConnectionEvent, connection: Connection, attempt: Int) {
        when (event) {
            is ConnectionEvent.Prompt -> state = State.Asking(event.prompt)
            is ConnectionEvent.Connected -> {
                state = State.Live
                poll(connection, attempt)
            }
            is ConnectionEvent.Latency -> latency = event.milliseconds
            is ConnectionEvent.Closed -> {
                this.connection = null
                latency = null
                val failure = event.failure
                if (failure == null) {
                    state = State.Idle
                    return
                }
                state = State.Failed(Describe.failure(failure))
                if (failure.network && wanted) {
                    retry = scope.launch {
                        delay(timing.retryDelay)
                        retry = null
                        if (wanted) {
                            connect()
                        }
                    }
                }
            }
        }
    }

    private fun poll(connection: Connection, attempt: Int) {
        scope.launch {
            while (this@HostMonitor.attempt == attempt) {
                read(connection, attempt)
                if (this@HostMonitor.attempt != attempt) {
                    return@launch
                }
                // Cancelled by showDetails, to read the details now.
                val pause = scope.launch { delay(timing.interval) }
                this@HostMonitor.pause = pause
                pause.join()
            }
        }
    }

    private suspend fun read(connection: Connection, attempt: Int) {
        val reader = reader
        reader.setDetails(detailed)
        val request = reader.request(now().toULong())
        val outcome = try {
            val stdout = connection.exec(request.command).stdout
            val at = now().toULong()
            // Some hundreds of KB with the processes: not on the main thread.
            withContext(Dispatchers.Default) { reader.read(request.parts, stdout, at) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (this.attempt == attempt) {
                readingProblem = Describe.ssh(e)
            }
            return
        }
        if (this.attempt != attempt) {
            return
        }
        when (outcome) {
            is StatusOutcome.Unsupported -> {
                this.attempt++
                connection.disconnect()
                this.connection = null
                state = State.Unsupported(outcome.system)
            }
            StatusOutcome.Read -> apply(reader.status())
        }
    }

    private fun apply(status: HostStatus) {
        system = status.system
        snapshot = status.snapshot
        disks = status.disks
        failedUnits = status.failedUnits
        history = status.history.map { Point(it.atMs.toLong(), it.cpu, it.memory, it.received, it.transmitted) }
        readingProblem = null
    }
}
