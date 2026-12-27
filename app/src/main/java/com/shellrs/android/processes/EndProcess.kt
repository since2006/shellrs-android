package com.shellrs.android.processes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.process
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.RowAction
import com.shellrs.android.tools.ActionGrid
import com.shellrs.android.tools.Asked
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

/**
 * 结束进程 and 强制结束, over a process's details; each asks first, saying whose it is and what that
 * way of ending it does. [onEnd] with true for the latter.
 */
@Composable
internal fun EndProcessButtons(pid: UInt, name: String, user: String?, onAsk: (Asked) -> Unit, onEnd: (Boolean) -> Unit) {
    val ask = { force: Boolean ->
        onAsk(
            Asked(
                Words.get(if (force) R.string.processes_kill_title else R.string.processes_end_title, name),
                Words.get(if (force) R.string.processes_kill_message else R.string.processes_end_message, pid.toString(), user ?: "—"),
                Words.get(if (force) R.string.processes_kill else R.string.processes_end),
                danger = force,
            ) { onEnd(force) },
        )
    }
    ActionGrid(
        listOf(
            RowAction(stringResource(R.string.processes_end), Lucide.CIRCLE_STOP) { ask(false) },
            RowAction(stringResource(R.string.processes_kill), Lucide.CIRCLE_X) { ask(true) },
        ),
    )
}
