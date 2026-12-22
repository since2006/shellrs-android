package com.shellrs.android.describe

import androidx.annotation.StringRes
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.core.HostRefusal
import com.shellrs.core.ProcessState
import com.shellrs.core.ServiceCommand
import com.shellrs.core.ServiceState

// What the tools beside a terminal say of its host, in the desktop's words (its locales/tmux.yml,
// services.yml, processes.yml and tools.yml).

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
