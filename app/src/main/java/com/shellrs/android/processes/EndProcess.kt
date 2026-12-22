package com.shellrs.android.processes

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.process
import com.shellrs.core.SshException
import com.shellrs.core.endProcessCommand
import com.shellrs.core.endProcessRefusal

// Ending a process, for 进程管理 and for what computes on a GPU.

/** Sends a process SIGTERM, or SIGKILL with [force]: that it was sent, or why not, in words. */
internal suspend fun endProcess(exec: suspend (String) -> ByteArray, pid: UInt, name: String, force: Boolean): Result<String> {
    val why = try {
        endProcessRefusal(exec(endProcessCommand(pid, force)))?.let(Describe::process)
    } catch (e: SshException) {
        Describe.ssh(e)
    } ?: return Result.success(Words.get(if (force) R.string.processes_killed else R.string.processes_ended, name, pid.toString()))
    return Result.failure(Exception(Words.get(R.string.processes_end_failed, name, pid.toString(), why)))
}

/** 结束进程 and 强制结束, along the bottom of a process's details; true for the latter. */
@Composable
internal fun EndProcessButtons(onEnd: (Boolean) -> Unit) {
    FilledTonalButton(onClick = { onEnd(false) }) {
        Icon(Icons.Default.StopCircle, contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp))
        Text(stringResource(R.string.processes_end))
    }
    FilledTonalButton(
        onClick = { onEnd(true) },
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Icon(Icons.Default.Dangerous, contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp))
        Text(stringResource(R.string.processes_kill))
    }
}

/** Asks before a process ends: whose it is, and what each way of ending it does. */
@Composable
internal fun EndProcessDialog(pid: UInt, name: String, user: String?, force: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        stringResource(if (force) R.string.processes_kill_title else R.string.processes_end_title, name),
        stringResource(if (force) R.string.processes_kill_message else R.string.processes_end_message, pid.toString(), user ?: "—"),
        stringResource(if (force) R.string.processes_kill else R.string.processes_end),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
