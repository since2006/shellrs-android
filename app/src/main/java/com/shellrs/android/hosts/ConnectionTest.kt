package com.shellrs.android.hosts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.describe.Describe
import com.shellrs.core.Connection
import com.shellrs.core.ConnectionEvent
import com.shellrs.core.Core
import com.shellrs.core.HostDraft
import com.shellrs.core.Prompt
import com.shellrs.core.PromptReply
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The host form's 测试连接, as the desktop's: log in with what the form holds, saved or not, and say
 * whether it got in. Nothing is saved, and the host does not go among the recent ones; a host key
 * the user trusts is kept, as any connection keeps it. As iOS's `ConnectionTest`.
 *
 * Its state changes on [scope]'s thread, the main one in the app.
 */
class ConnectionTest(private val scope: CoroutineScope) {
    sealed interface Outcome {
        /** In, and the round trip once in. */
        data class Connected(val latency: ULong?) : Outcome

        data class Failed(val reason: String) : Outcome
    }

    var running by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<Outcome?>(null)
        private set

    /** What the login asks the user now: a host key to trust, a password. */
    var prompt by mutableStateOf<Prompt?>(null)
        private set

    private var connection: Connection? = null

    /** Events of an earlier try are dropped. */
    private var attempt = 0

    /** Tries [draft], the form of [editing] or of a new host, with the [password] typed for a host logging in with its own; `null` asks. */
    fun run(core: Core, editing: ULong?, draft: HostDraft, password: String?) {
        stop()
        val attempt = ++attempt
        outcome = null
        val connection = try {
            core.testHost(editing, draft, password)
        } catch (e: Exception) {
            outcome = Outcome.Failed(Describe.store(e))
            return
        }
        this.connection = connection
        running = true
        scope.launch {
            while (true) {
                val event = connection.nextEvent() ?: break
                if (this@ConnectionTest.attempt != attempt) {
                    connection.disconnect()
                    return@launch
                }
                when (event) {
                    is ConnectionEvent.Prompt -> prompt = event.prompt
                    is ConnectionEvent.Connected -> {
                        prompt = null
                        val latency = runCatching { connection.checkAlive() }.getOrNull()
                        if (this@ConnectionTest.attempt != attempt) {
                            return@launch
                        }
                        finish(Outcome.Connected(latency))
                        connection.disconnect()
                    }
                    is ConnectionEvent.Latency -> Unit
                    is ConnectionEvent.Closed -> {
                        val failure = event.failure
                        if (failure != null) {
                            finish(Outcome.Failed(Describe.failure(failure)))
                        } else if (running) {
                            // Closed here, without an outcome.
                            finish(null)
                        }
                        return@launch
                    }
                }
            }
        }
    }

    fun answer(reply: PromptReply) {
        val prompt = prompt ?: return
        val connection = connection ?: return
        this.prompt = null
        connection.answer(prompt.id, reply)
    }

    /** The form cannot be tried as it is. */
    fun fail(reason: String) {
        stop()
        outcome = Outcome.Failed(reason)
    }

    /** Stops trying; the last outcome stays. */
    fun stop() {
        attempt++
        connection?.disconnect()
        connection = null
        running = false
        prompt = null
    }

    /** The form changed: what was tried is not what it holds now. */
    fun reset() {
        stop()
        outcome = null
    }

    private fun finish(outcome: Outcome?) {
        running = false
        prompt = null
        connection = null
        this.outcome = outcome
    }
}
