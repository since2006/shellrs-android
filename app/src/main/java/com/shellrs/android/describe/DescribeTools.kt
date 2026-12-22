package com.shellrs.android.describe

import androidx.annotation.StringRes
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.status.StatusFormat
import com.shellrs.core.ContainerCommand
import com.shellrs.core.ContainerState
import com.shellrs.core.DockerField
import com.shellrs.core.DockerItem
import com.shellrs.core.DockerLabel
import com.shellrs.core.DockerObject
import com.shellrs.core.DockerRefusal
import com.shellrs.core.DockerSection
import com.shellrs.core.DockerUsage
import com.shellrs.core.DockerValue
import com.shellrs.core.GpuError
import com.shellrs.core.GpuHealth
import com.shellrs.core.HostRefusal
import com.shellrs.core.HostSocket
import com.shellrs.core.ProcessState
import com.shellrs.core.ServiceCommand
import com.shellrs.core.ServiceState
import com.shellrs.core.SocketRole
import com.shellrs.core.SocketState

// What the tools beside a terminal say of its host, in the desktop's words (its locales/tmux.yml,
// services.yml, processes.yml, docker.yml, netstat.yml, gpu.yml and tools.yml).

/** Why a command did not do what it was for; [status] words the status of a program that said nothing. */
private fun refusal(refusal: HostRefusal, @StringRes status: Int): String = when (refusal) {
    HostRefusal.NoAnswer -> Words.get(R.string.tools_no_answer)
    HostRefusal.NeedsRoot -> Words.get(R.string.services_needs_root)
    HostRefusal.NeedsRootNoSudo -> Words.get(R.string.services_needs_root_no_sudo)
    HostRefusal.NotPermitted -> Words.get(R.string.processes_not_permitted)
    HostRefusal.Gone -> Words.get(R.string.processes_gone)
    is HostRefusal.Said -> refusal.words
    is HostRefusal.Status -> Words.get(status, refusal.status)
}

/** Why tmux did not do as told, or would not list its sessions. */
fun Describe.tmux(refusal: HostRefusal): String = refusal(refusal, R.string.tmux_error_status)

/** Why systemd did not do as told. */
fun Describe.service(refusal: HostRefusal): String = refusal(refusal, R.string.services_error_status)

/** Why a process did not end. */
fun Describe.process(refusal: HostRefusal): String = refusal(refusal, R.string.processes_error_status)

fun Describe.processState(state: ProcessState): String = Words.get(
    when (state) {
        ProcessState.RUNNING -> R.string.processes_state_running
        ProcessState.SLEEPING -> R.string.processes_state_sleeping
        ProcessState.UNINTERRUPTIBLE -> R.string.processes_state_uninterruptible
        ProcessState.STOPPED -> R.string.processes_state_stopped
        ProcessState.ZOMBIE -> R.string.processes_state_zombie
        ProcessState.IDLE -> R.string.processes_state_idle
        ProcessState.OTHER -> R.string.processes_state_misc
    },
)

/** What a service is doing: systemd's `ActiveState`. */
fun Describe.serviceState(state: ServiceState): String = Words.get(
    when (state) {
        ServiceState.ACTIVE -> R.string.services_active
        ServiceState.RELOADING -> R.string.services_reloading
        ServiceState.INACTIVE, ServiceState.OTHER -> R.string.services_inactive
        ServiceState.FAILED -> R.string.services_failed
        ServiceState.ACTIVATING -> R.string.services_activating
        ServiceState.DEACTIVATING -> R.string.services_deactivating
    },
)

/** The button: 「停止」「禁用开机启动」. */
fun Describe.serviceCommand(command: ServiceCommand): String = Words.get(
    when (command) {
        ServiceCommand.START -> R.string.services_start
        ServiceCommand.STOP -> R.string.services_stop
        ServiceCommand.RESTART -> R.string.services_restart
        ServiceCommand.ENABLE -> R.string.services_enable
        ServiceCommand.DISABLE -> R.string.services_disable
    },
)

/** What systemd's `SubState` says: 「已退出」 for a one-shot service that did its work. */
fun Describe.serviceSubState(state: String): String = when {
    state == "running" -> Words.get(R.string.services_sub_running)
    state == "exited" -> Words.get(R.string.services_sub_exited)
    state == "dead" -> Words.get(R.string.services_sub_dead)
    state == "failed" -> Words.get(R.string.services_failed)
    state == "waiting" -> Words.get(R.string.services_sub_waiting)
    state == "listening" -> Words.get(R.string.services_sub_listening)
    state == "reload" -> Words.get(R.string.services_reloading)
    state == "auto-restart" -> Words.get(R.string.services_sub_auto_restart)
    state == "condition" -> Words.get(R.string.services_sub_condition)
    state.startsWith("start") -> Words.get(R.string.services_sub_starting)
    state.startsWith("stop") || state.startsWith("final") -> Words.get(R.string.services_sub_stopping)
    else -> state
}

/** Whether a service starts at boot: systemd's `UnitFileState`; none with nothing to say. */
fun Describe.serviceFileState(state: String): String? = when (state) {
    "enabled" -> R.string.services_file_enabled
    "enabled-runtime" -> R.string.services_file_enabled_runtime
    "disabled" -> R.string.services_file_disabled
    "static" -> R.string.services_file_static
    "masked", "masked-runtime" -> R.string.services_file_masked
    "generated" -> R.string.services_file_generated
    "indirect" -> R.string.services_file_indirect
    "linked", "linked-runtime" -> R.string.services_file_linked
    "transient" -> R.string.services_file_transient
    "alias" -> R.string.services_file_alias
    "bad" -> R.string.services_file_bad
    else -> null
}?.let { Words.get(it) }

/** Whether the unit file was found and read: systemd's `LoadState`. */
fun Describe.serviceLoadState(state: String): String = when (state) {
    "loaded" -> R.string.services_load_loaded
    "not-found" -> R.string.services_load_not_found
    "masked" -> R.string.services_file_masked
    "error" -> R.string.services_file_bad
    "bad-setting" -> R.string.services_load_bad_setting
    else -> null
}?.let { Words.get(it) } ?: state

/** How the machine as a whole is doing: 「降级运行」 when some unit failed. */
fun Describe.systemState(state: String): String = when (state) {
    "running" -> R.string.services_system_running
    "degraded" -> R.string.services_system_degraded
    "starting" -> R.string.services_system_starting
    "initializing" -> R.string.services_system_initializing
    "maintenance" -> R.string.services_system_maintenance
    "stopping" -> R.string.services_system_stopping
    "offline" -> R.string.services_system_offline
    else -> null
}?.let { Words.get(it) } ?: state

/** Why Docker did not answer, or did not do as told. */
fun Describe.docker(refusal: DockerRefusal): String = when (refusal) {
    DockerRefusal.NoAnswer -> Words.get(R.string.tools_no_answer)
    DockerRefusal.NoPermission -> Words.get(R.string.docker_error_permission)
    DockerRefusal.NotRunning -> Words.get(R.string.docker_error_not_running)
    is DockerRefusal.Said -> refusal.words
    is DockerRefusal.Status -> Words.get(R.string.docker_error_status, refusal.status)
}

/** What a container is doing. */
fun Describe.containerState(state: ContainerState): String = Words.get(
    when (state) {
        ContainerState.RUNNING -> R.string.docker_state_running
        ContainerState.PAUSED -> R.string.docker_state_paused
        ContainerState.RESTARTING -> R.string.docker_state_restarting
        ContainerState.CREATED -> R.string.docker_state_created
        ContainerState.EXITED -> R.string.docker_state_exited
        ContainerState.DEAD -> R.string.docker_state_dead
        ContainerState.REMOVING -> R.string.docker_state_removing
    },
)

fun Describe.containerCommand(command: ContainerCommand): String = Words.get(
    when (command) {
        ContainerCommand.START -> R.string.docker_start
        ContainerCommand.STOP -> R.string.docker_stop
        ContainerCommand.RESTART -> R.string.docker_restart
    },
)

fun Describe.dockerObject(target: DockerObject): String = Words.get(
    when (target) {
        DockerObject.CONTAINER -> R.string.docker_container
        DockerObject.IMAGE -> R.string.docker_image
        DockerObject.VOLUME -> R.string.docker_volume
        DockerObject.NETWORK -> R.string.docker_network
    },
)

/** What a volume, an image or a network is called: an image may have no name. */
fun Describe.dockerItem(item: DockerItem): String = item.name ?: Words.get(R.string.docker_unnamed_image)

/** Whether containers use it, in a word or two; an image nothing runs is nothing to remark on. */
fun Describe.dockerUsage(item: DockerItem): String? = when (val usage = item.usage) {
    DockerUsage.Unused -> if (item.`object` == DockerObject.IMAGE) null else Words.get(R.string.docker_unused)
    DockerUsage.InUse -> Words.get(R.string.docker_in_use)
    is DockerUsage.Containers -> Words.count(R.plurals.docker_network_containers, usage.count.toInt())
    DockerUsage.Builtin -> Words.get(R.string.docker_builtin)
}

/** Why it cannot be deleted; none when it can. */
fun Describe.dockerKept(usage: DockerUsage): String? = when (usage) {
    DockerUsage.Unused -> null
    DockerUsage.InUse -> Words.get(R.string.docker_in_use_kept)
    is DockerUsage.Containers -> Words.get(R.string.docker_network_kept)
    DockerUsage.Builtin -> Words.get(R.string.docker_builtin_kept)
}

/** The heading of a part of the details. */
fun Describe.dockerSection(section: DockerSection): String = Words.get(
    when (section) {
        DockerSection.BASICS -> R.string.docker_section_basics
        DockerSection.PORTS -> R.string.docker_section_ports
        DockerSection.MOUNTS -> R.string.docker_section_mounts
        DockerSection.CONFIG -> R.string.docker_section_config
        DockerSection.ENVIRONMENT -> R.string.docker_section_environment
        DockerSection.USERS -> R.string.docker_section_users
        DockerSection.SUBNETS -> R.string.docker_section_subnets
        DockerSection.CONTAINERS -> R.string.docker_containers
        DockerSection.OPTIONS -> R.string.docker_section_options
        DockerSection.LABELS -> R.string.docker_section_labels
    },
)

/** What a line of the details is labelled with: the host's own as it is. */
fun Describe.dockerLabel(label: DockerLabel): String = when (label) {
    is DockerLabel.Raw -> label.text
    is DockerLabel.Field -> Words.get(
        when (label.field) {
            DockerField.NAME -> R.string.docker_field_name
            DockerField.IMAGE -> R.string.docker_image
            DockerField.CREATED -> R.string.docker_field_created
            DockerField.ENTRYPOINT -> R.string.docker_field_entrypoint
            DockerField.COMMAND -> R.string.docker_field_command
            DockerField.DRIVER -> R.string.docker_field_driver
            DockerField.MOUNTPOINT -> R.string.docker_field_mountpoint
            DockerField.SCOPE -> R.string.docker_field_scope
            DockerField.TAGS -> R.string.docker_field_tags
            DockerField.DIGESTS -> R.string.docker_field_digests
            DockerField.SIZE -> R.string.docker_field_size
            DockerField.PLATFORM -> R.string.docker_field_platform
            DockerField.LAYERS -> R.string.docker_field_layers
            DockerField.AUTHOR -> R.string.docker_field_author
            DockerField.WORKING_DIR -> R.string.docker_field_working_dir
            DockerField.USER -> R.string.docker_field_user
            DockerField.EXPOSED_PORTS -> R.string.docker_field_exposed_ports
            DockerField.INTERNAL -> R.string.docker_field_internal
        },
    )
}

/** A line's value: 「—」 for an empty one. */
fun Describe.dockerValue(value: DockerValue): String = when (value) {
    is DockerValue.Text -> value.text.ifEmpty { "—" }
    is DockerValue.Flag -> Words.get(if (value.on) R.string.docker_yes else R.string.docker_no)
    is DockerValue.Bytes -> StatusFormat.bytes(value.bytes)
    is DockerValue.ReadOnly -> Words.get(R.string.docker_read_only, value.path)
    is DockerValue.Gateway -> Words.get(R.string.docker_gateway, value.address)
}

/** 「监听」「已连接」, and the TCP name for the states only the TCP-minded look for: 「TIME_WAIT」. */
fun Describe.socketState(socket: HostSocket): String = when (socket.state) {
    SocketState.LISTEN -> Words.get(R.string.connections_state_listen)
    SocketState.ESTABLISHED -> Words.get(R.string.connections_state_established)
    else -> socket.stateName
}

fun Describe.socketRole(role: SocketRole): String = Words.get(
    when (role) {
        SocketRole.LISTENING -> R.string.connections_role_listening
        SocketRole.INBOUND -> R.string.connections_role_inbound
        SocketRole.OUTBOUND -> R.string.connections_role_outbound
    },
)

/** 「sshd (PID 891)」「nginx (PID 913756 等 4 个)」; none when no process is known to hold it. */
fun Describe.socketProcesses(socket: HostSocket): String? {
    val first = socket.processes.firstOrNull() ?: return null
    return when (val count = socket.processes.size) {
        1 -> "${first.name} (PID ${first.pid})"
        else -> Words.get(R.string.connections_processes, first.name, first.pid.toString(), count)
    }
}

/** How a device says it is: 「正常」, its ECC errors, or `npu-smi`'s own word. */
fun Describe.gpuHealth(health: GpuHealth): String = when (health) {
    GpuHealth.Ok -> Words.get(R.string.gpu_health_ok)
    is GpuHealth.EccErrors -> {
        val count = health.count.coerceAtMost(Int.MAX_VALUE.toULong()).toInt()
        Words.count(R.plurals.gpu_health_ecc, count)
    }
    is GpuHealth.Reported -> health.word
    GpuHealth.Unknown -> "—"
}

/** What a tool said instead of answering. */
fun Describe.gpuError(error: GpuError): String = when (error) {
    is GpuError.Said -> error.line
    is GpuError.Exited -> Words.get(R.string.gpu_error_status, error.tool, error.status)
    is GpuError.TimedOut -> Words.get(R.string.gpu_error_timed_out, error.tool, error.seconds.toInt())
}
