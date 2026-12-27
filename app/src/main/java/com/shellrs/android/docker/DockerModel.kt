package com.shellrs.android.docker

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.docker
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.Unread
import com.shellrs.android.tools.askHost
import com.shellrs.core.ChannelError
import com.shellrs.core.ContainerCommand
import com.shellrs.core.DockerContainer
import com.shellrs.core.DockerDetails
import com.shellrs.core.DockerItem
import com.shellrs.core.DockerObject
import com.shellrs.core.DockerProject
import com.shellrs.core.DockerReading
import com.shellrs.core.FailureLink
import com.shellrs.core.SshException
import com.shellrs.core.dockerCommand
import com.shellrs.core.dockerControlCommand
import com.shellrs.core.dockerInspectCommand
import com.shellrs.core.dockerLogsCommand
import com.shellrs.core.dockerPatienceSeconds
import com.shellrs.core.dockerRefusal
import com.shellrs.core.dockerRemoveCommand
import com.shellrs.core.parseDocker
import com.shellrs.core.parseDockerDetails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tabs over the lists, in the desktop's order. */
enum class DockerTab { CONTAINERS, VOLUMES, IMAGES, NETWORKS }

/** What a command starts, stops or restarts: a container, or a compose project's all at once. */
data class Containers(val name: String, val ids: List<String>, val project: Boolean) {
    constructor(container: DockerContainer) : this(container.name, listOf(container.id), project = false)
    constructor(project: DockerProject) : this(project.name, project.containers.map { it.id }, project = true)
}

/** Something to remove, by what Docker knows it by. */
data class Removal(val target: DockerObject, val id: String, val name: String)

/**
 * Docker beside a terminal: its host's containers by compose project, volumes, images and
 * networks, as the desktop's right sidebar has them, read on a channel of the terminal's own
 * connection ([exec]) when the tool shows, on 刷新 and after a command. [execWithin] waits as
 * many seconds as it is told: a container has ten to stop by itself. Its state changes on [scope]'s thread, the main
 * one in the app.
 */
class DockerModel(
    private val exec: suspend (String) -> ByteArray,
    private val execWithin: suspend (String, UInt) -> ByteArray,
    private val scope: CoroutineScope,
) {
    /** What the host has, as last read. */
    var read by mutableStateOf<DockerReading.Engine?>(null)
        private set

    /** Why the last reading gave nothing. */
    var unread by mutableStateOf<ToolProblem?>(null)
        private set

    var reading by mutableStateOf(false)
        private set

    var tab by mutableStateOf(DockerTab.CONTAINERS)

    /** The projects folded or unfolded by hand, by name. */
    private var unfolded by mutableStateOf(emptyMap<String, Boolean>())

    /** The name of what a command is running on. */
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
                val output = exec(dockerCommand())
                when (val parsed = withContext(Dispatchers.Default) { parseDocker(output) }) {
                    is DockerReading.Engine -> {
                        read = parsed
                        null
                    }
                    is DockerReading.Unreachable ->
                        ToolProblem.Failed(Describe.docker(parsed.why))
                    DockerReading.Missing -> ToolProblem.Missing
                    DockerReading.Unsupported -> ToolProblem.Unsupported(null)
                }
            } catch (e: SshException.NotConnected) {
                ToolProblem.NotConnected
            } catch (e: SshException) {
                ToolProblem.Failed(Describe.ssh(e))
            }
            reading = false
        }
    }

    /** 「5 个运行中，共 6 个」. */
    val summary: String?
        get() = read?.let {
            val containers = containers(it)
            Words.get(R.string.docker_summary, containers.count { each -> each.up }, containers.size)
        }

    /** 「Docker 26.0.0 · Compose 2.25.0」. */
    val engine: String?
        get() = read?.let { listOfNotNull(it.version?.let { "Docker $it" }, it.compose?.let { "Compose $it" }).joinToString(" · ").ifEmpty { null } }

    private fun containers(read: DockerReading.Engine): List<DockerContainer> = read.projects.flatMap { it.containers } + read.standalone

    fun count(tab: DockerTab): Int {
        val read = read ?: return 0
        return when (tab) {
            DockerTab.CONTAINERS -> containers(read).size
            DockerTab.VOLUMES -> read.volumes.size
            DockerTab.IMAGES -> read.images.size
            DockerTab.NETWORKS -> read.networks.size
        }
    }

    fun isUnfolded(project: DockerProject): Boolean = unfolded[project.name] ?: project.unfoldedAtFirst

    fun toggle(project: DockerProject) {
        unfolded = unfolded + (project.name to !isUnfolded(project))
    }

    /** The container of the last reading, as it is now; none once it is gone. */
    fun container(id: String): DockerContainer? =
        read?.let(::containers)?.find { it.id == id }

    /** The volume, image or network of the last reading, as it is now; none once it is gone. */
    fun item(target: DockerObject, id: String): DockerItem? =
        read?.let { it.volumes + it.images + it.networks }?.find { it.`object` == target && it.id == id }

    /** Runs [command] on [containers], and reads the lists again; [onDone] once it ran, whether it did it or not. */
    fun control(containers: Containers, command: ContainerCommand, onDone: () -> Unit = {}) {
        val (done, failed) = said(containers, command)
        run(dockerControlCommand(containers.ids, command), containers.ids.size, containers.name, done, failed) { onDone() }
    }

    /** Removes it, and reads the lists again; [onRemoved] once it is gone. */
    fun remove(removal: Removal, onRemoved: () -> Unit = {}) {
        val (done, failed) = when (removal.target) {
            DockerObject.CONTAINER -> R.string.docker_remove_container_done to R.string.docker_remove_container_failed
            DockerObject.IMAGE -> R.string.docker_remove_image_done to R.string.docker_remove_image_failed
            DockerObject.VOLUME -> R.string.docker_remove_volume_done to R.string.docker_remove_volume_failed
            DockerObject.NETWORK -> R.string.docker_remove_network_done to R.string.docker_remove_network_failed
        }
        run(dockerRemoveCommand(removal.target, removal.id), 0, removal.name, done, failed) { if (it) onRemoved() }
    }

    /** One command at a time, on that many [containers]; [onDone] with whether it did it. */
    private fun run(script: String?, containers: Int, name: String, done: Int, failed: Int, onDone: (Boolean) -> Unit) {
        if (script == null || busy != null) {
            return
        }
        busy = name
        scope.launch {
            val wrong = try {
                dockerRefusal(execWithin(script, dockerPatienceSeconds(containers.toUInt())))
                    ?.let { Words.get(failed, name, Describe.docker(it)) }
            } catch (e: SshException) {
                // Given up waiting for: it runs on, and did not fail.
                if (e.isTimeout) Words.get(R.string.docker_still_running, name) else Words.get(failed, name, Describe.ssh(e))
            }
            busy = null
            if (wrong == null) {
                notice = Words.get(done, name)
            } else {
                problem = wrong
            }
            onDone(wrong == null)
            read()
        }
    }

    /** A container, a volume, an image or a network in full, or why it could not be read; [usedBy] as its item has it. */
    suspend fun details(target: DockerObject, id: String, usedBy: List<String> = emptyList()): Result<List<DockerDetails>> {
        val gone = when (target) {
            DockerObject.CONTAINER -> R.string.docker_container_gone
            DockerObject.IMAGE -> R.string.docker_image_gone
            DockerObject.VOLUME -> R.string.docker_volume_gone
            DockerObject.NETWORK -> R.string.docker_network_gone
        }
        return askHost(exec, dockerInspectCommand(target, id), gone) {
            parseDockerDetails(target, it, usedBy) ?: throw Unread(Words.get(gone))
        }
    }

    /** The last of a container's output, the newest last, or why there is none. */
    suspend fun logs(id: String): Result<String> = askHost(exec, dockerLogsCommand(id), R.string.docker_container_gone) {
        it.decodeToString().trimEnd().ifEmpty { throw Unread(Words.get(R.string.docker_no_output)) }
    }

    companion object {
        /** What to ask before [command]: stopping and restarting take something away, if only for a moment; starting asks nothing. */
        fun question(containers: Containers, command: ContainerCommand): Pair<String, String>? {
            val (title, message) = when (command) {
                ContainerCommand.START -> return null
                ContainerCommand.STOP ->
                    if (containers.project) {
                        R.string.docker_project_stop_title to R.string.docker_project_stop_message
                    } else {
                        R.string.docker_container_stop_title to R.string.docker_container_stop_message
                    }
                ContainerCommand.RESTART ->
                    if (containers.project) {
                        R.string.docker_project_restart_title to R.string.docker_project_restart_message
                    } else {
                        R.string.docker_container_restart_title to R.string.docker_container_restart_message
                    }
            }
            return Words.get(title, containers.name) to Words.get(message)
        }

        /** What to ask before something is removed. */
        fun question(removal: Removal): Pair<String, String> {
            val (title, message) = when (removal.target) {
                DockerObject.CONTAINER -> R.string.docker_remove_container_title to R.string.docker_remove_container_message
                DockerObject.IMAGE -> R.string.docker_remove_image_title to R.string.docker_remove_image_message
                DockerObject.VOLUME -> R.string.docker_remove_volume_title to R.string.docker_remove_volume_message
                DockerObject.NETWORK -> R.string.docker_remove_network_title to R.string.docker_remove_network_message
            }
            return Words.get(title, removal.name) to Words.get(message)
        }

        /** What is said once [command] did it, and when it did not. */
        private fun said(containers: Containers, command: ContainerCommand): Pair<Int, Int> = when (command) {
            ContainerCommand.START ->
                if (containers.project) {
                    R.string.docker_project_start_done to R.string.docker_project_start_failed
                } else {
                    R.string.docker_container_start_done to R.string.docker_container_start_failed
                }
            ContainerCommand.STOP ->
                if (containers.project) {
                    R.string.docker_project_stop_done to R.string.docker_project_stop_failed
                } else {
                    R.string.docker_container_stop_done to R.string.docker_container_stop_failed
                }
            ContainerCommand.RESTART ->
                if (containers.project) {
                    R.string.docker_project_restart_done to R.string.docker_project_restart_failed
                } else {
                    R.string.docker_container_restart_done to R.string.docker_container_restart_failed
                }
        }
    }
}

/** The command had not ended in the time it was given. */
private val SshException.isTimeout: Boolean
    get() = this is SshException.Failed &&
        failure.links.any { it is FailureLink.Channel && it.error == ChannelError.EXEC_TIMEOUT }
