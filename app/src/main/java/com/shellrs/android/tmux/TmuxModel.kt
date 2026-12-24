package com.shellrs.android.tmux

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.tmux
import com.shellrs.android.tools.ToolProblem
import com.shellrs.core.SshException
import com.shellrs.core.TmuxReading
import com.shellrs.core.TmuxSession
import com.shellrs.core.isTmuxName
import com.shellrs.core.parseTmux
import com.shellrs.core.tmuxAttachTyped
import com.shellrs.core.tmuxCommand
import com.shellrs.core.tmuxDetachCommand
import com.shellrs.core.tmuxKillCommand
import com.shellrs.core.tmuxNewCommand
import com.shellrs.core.tmuxNewTyped
import com.shellrs.core.tmuxRefusal
import com.shellrs.core.tmuxRenameCommand
import com.shellrs.core.tmuxSwitchCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * tmux beside a terminal: its host's sessions with the one the terminal is in, as the desktop's
 * right sidebar has them: those of the user the terminal is now, another than the login after
 * `sudo -i`. Read on a channel of the terminal's own connection ([exec]) when the
 * tool shows, on 刷新 and after a command.
 *
 * A terminal not in tmux is attached by typing the command into it ([type], which says why not):
 * only the terminal can hold the session. In one that is, what is typed goes to the program in the
 * pane, so its tmux client is told beside the shell. Its state changes on [scope]'s thread, the
 * main one in the app.
 */
class TmuxModel(
    private val exec: suspend (String) -> ByteArray,
    private val type: (String) -> String?,
    private val scope: CoroutineScope,
) {
    /** The host's sessions as last read; none before, without tmux there, and where they are not the login's to see. */
    var read by mutableStateOf<TmuxReading.Sessions?>(null)
        private set

    /** Why the last reading gave none. */
    var unread by mutableStateOf<ToolProblem?>(null)
        private set

    var reading by mutableStateOf(false)
        private set

    /** What a command could not do, until the user has seen it. */
    var problem by mutableStateOf<String?>(null)

    /** What a command did that nothing else shows, until said. */
    var notice by mutableStateOf<String?>(null)

    /** The user the commands run as, when not the login. */
    private val uid get() = read?.user?.uid

    private var job: Job? = null

    /** Reads the sessions again, [after] a while: tmux attaches a moment after its command is typed. */
    fun read(after: Duration = Duration.ZERO) {
        job?.cancel()
        reading = true
        if (unread == ToolProblem.NotConnected) {
            unread = null
        }
        job = scope.launch {
            delay(after)
            unread = try {
                when (val parsed = parseTmux(exec(tmuxCommand()))) {
                    is TmuxReading.Sessions -> {
                        read = parsed
                        null
                    }
                    TmuxReading.Missing -> {
                        read = null
                        ToolProblem.Missing
                    }
                    is TmuxReading.Denied -> {
                        // What was read before is another user's.
                        read = null
                        ToolProblem.Failed(Words.get(R.string.tmux_denied, parsed.user.name))
                    }
                    is TmuxReading.Failed -> ToolProblem.Failed(Words.get(R.string.tmux_unlisted, Describe.tmux(parsed.refusal)))
                    TmuxReading.Unsupported -> ToolProblem.Unsupported(null)
                }
            } catch (e: SshException.NotConnected) {
                ToolProblem.NotConnected
            } catch (e: SshException) {
                ToolProblem.Failed(Words.get(R.string.tools_read_failed, Describe.ssh(e)))
            }
            reading = false
        }
    }

    /** The terminal into [session]; [onEntered] once it is. */
    fun attach(session: TmuxSession, onEntered: () -> Unit) {
        val read = read ?: return
        if (read.current == session.id) {
            onEntered()
            return
        }
        val failed = { why: String -> Words.get(R.string.tmux_attach_failed, session.name, why) }
        when (val client = read.client) {
            null -> enter(tmuxAttachTyped(session), failed, onEntered)
            else -> tell(tmuxSwitchCommand(client, session.id, uid), failed, onEntered)
        }
    }

    /** The terminal into a new session called [name], or numbered by tmux. */
    fun start(name: String?, onEntered: () -> Unit) {
        val read = read ?: return
        val failed = { why: String -> Words.get(R.string.tmux_new_failed, why) }
        when (val client = read.client) {
            null -> tmuxNewTyped(name)?.let { enter(it, failed, onEntered) }
            else -> tell(tmuxNewCommand(name, client, uid), failed, onEntered)
        }
    }

    /** The terminal out of its session, which runs on. */
    fun detach() {
        val client = read?.client ?: return
        tell(tmuxDetachCommand(client, uid), { Words.get(R.string.tmux_detach_failed, it) })
    }

    fun rename(session: TmuxSession, name: String) =
        tell(tmuxRenameCommand(session.id, name, uid), { Words.get(R.string.tmux_rename_failed, session.name, it) })

    /** Ends [session] and every program in it. */
    fun kill(session: TmuxSession) =
        tell(tmuxKillCommand(session.id, uid), { Words.get(R.string.tmux_kill_failed, session.name, it) }) {
            notice = Words.get(R.string.tmux_kill_done, session.name)
        }

    /** Why a session cannot be called [name], a new one or [renaming]: none when it can. An empty name lets tmux number a new one. */
    fun nameProblem(name: String, renaming: TmuxSession? = null): String? = when {
        name.isEmpty() -> if (renaming != null) Words.get(R.string.tmux_name_missing) else null
        !isTmuxName(name) -> Words.get(R.string.tmux_name_invalid)
        read?.sessions.orEmpty().any { it.name == name && it.id != renaming?.id } -> Words.get(R.string.tmux_name_taken, name)
        else -> null
    }

    /** Types [command] into the terminal and runs it. */
    private fun enter(command: String, failed: (String) -> String, onDone: () -> Unit) {
        val why = type(command)
        if (why != null) {
            problem = failed(why)
            return
        }
        read(after = AFTER_TYPING)
        onDone()
    }

    /** Runs [command] beside the shell, and reads the sessions again. */
    private fun tell(command: String?, failed: (String) -> String, onDone: () -> Unit = {}) {
        command ?: return
        scope.launch {
            val why = try {
                tmuxRefusal(exec(command))?.let(Describe::tmux)
            } catch (e: SshException) {
                Describe.ssh(e)
            }
            if (why != null) problem = failed(why) else onDone()
            read()
        }
    }

    private companion object {
        val AFTER_TYPING = 1.seconds
    }
}
