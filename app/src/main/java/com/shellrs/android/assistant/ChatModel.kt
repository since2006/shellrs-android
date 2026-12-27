package com.shellrs.android.assistant

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.assistant
import com.shellrs.android.describe.keyRejected
import com.shellrs.android.describe.turnEnd
import com.shellrs.android.terminal.TerminalSurface
import com.shellrs.core.Approval
import com.shellrs.core.AssistantCall
import com.shellrs.core.AssistantContext
import com.shellrs.core.AssistantEvent
import com.shellrs.core.AssistantFailure
import com.shellrs.core.AssistantMessage
import com.shellrs.core.AssistantSession
import com.shellrs.core.AssistantStart
import com.shellrs.core.AssistantToolResult
import com.shellrs.core.AssistantUsage
import com.shellrs.core.Connection
import com.shellrs.core.ConversationInfo
import com.shellrs.core.Core
import com.shellrs.core.Host
import com.shellrs.core.MessageRole
import com.shellrs.core.ProviderErrorKind
import com.shellrs.core.TurnEnd
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * AI 助手 beside one terminal, as the desktop's panel keeps a chat per terminal: the conversation
 * shown, the model and 批准方式 it goes on with, and the session that runs it, started on the first
 * message and attached to the terminal's connection. A session is for one connection and one model:
 * changing either ends it, and the next message starts another on the same conversation.
 *
 * Its state changes on [scope]'s thread, the main one, where the terminal's screen is read too.
 */
class ChatModel(
    private val assistant: AssistantModel,
    private val core: Core,
    /** The host as the terminal opened it. */
    val host: Host,
    /** The host as it is saved now, with the system it was last found to run. */
    private val savedHost: () -> Host?,
    private val surface: TerminalSurface,
    /** The terminal's connection now; null while it is closed. */
    private val connection: () -> Connection?,
    private val scope: CoroutineScope,
) {
    /** A call the model made in this session, as the panel shows it until its result is in the conversation. */
    data class LiveCall(val call: AssistantCall, val needsApproval: Boolean, val dangerous: Boolean, val phase: Phase)

    enum class Phase { ASKING, RUNNING, DONE }

    /** What the panel says under the conversation. */
    sealed interface Status {
        data class Retrying(val attempt: Int, val of: Int) : Status

        /** How a turn ended that did not simply end; [canContinue] when the user may say 继续. */
        data class Ended(val end: TurnEnd, val text: String) : Status {
            val canContinue: Boolean
                get() = end == TurnEnd.STEP_LIMIT || end == TurnEnd.MAX_TOKENS
        }

        /** [keyRejected]: the way out is the service's form. */
        data class Failed(val text: String, val keyRejected: Boolean = false) : Status
    }

    /** The conversation's messages: the user's, the model's answers and the tools' results. */
    val messages = mutableStateListOf<AssistantMessage>()

    /** The calls of this session, by id. */
    val calls = mutableStateMapOf<String, LiveCall>()

    /** What is typed to ask next, here still when another tool showed meanwhile. */
    var draft by mutableStateOf("")

    /** What streams of the answer being written, and of its reasoning. */
    var streaming by mutableStateOf("")
        private set
    var thinking by mutableStateOf("")
        private set

    /**
     * The list's key for the words streaming now, and later for the answer they became: one item, so
     * a list scrolled up into the words keeps its place when the answer takes their place.
     */
    var streamKey by mutableStateOf("s0")
        private set
    private var streams = 0
    private val streamedKeys = mutableMapOf<Long, String>()

    /** The list's key for a message: an answer that was streamed has the key its words had. */
    fun key(message: AssistantMessage): String = streamedKeys[message.seq] ?: "m${message.seq}"

    /** A turn goes on: the composer's button stops it. */
    var busy by mutableStateOf(false)
        private set

    var status by mutableStateOf<Status?>(null)
        private set

    /** The conversation shown, once saved; null for a new one. */
    var conversation by mutableStateOf<String?>(null)
        private set
    var title by mutableStateOf("")
        private set

    private var chosenProvider by mutableStateOf<String?>(null)
    private var chosenModel by mutableStateOf<String?>(null)

    /** The model the next message goes to: the one chosen here or the conversation's, else the default. */
    val model: ModelChoice?
        get() = assistant.modelFor(chosenProvider, chosenModel)

    /** Each service and its models, for the menu that picks one. */
    val choices: List<Pair<com.shellrs.core.AiProvider, List<ModelChoice>>>
        get() = assistant.choices

    private var ownApproval by mutableStateOf<Approval?>(null)

    /** 批准方式 here: the conversation's own, else the settings'. */
    val approval: Approval
        get() = ownApproval ?: assistant.approval

    /** What the conversation's requests took, and how much of the model's room the last one filled. */
    var usage by mutableStateOf(AssistantUsage(0u, 0u, 0u, 0u))
        private set
    var context by mutableStateOf<Pair<ULong, ULong>?>(null)
        private set

    /** The service answered without saying what it took. */
    var usageUnknown by mutableStateOf(false)
        private set

    private var session: AssistantSession? = null
    private var events: Job? = null
    private var starting = false

    /** An approval chosen before the session started, to give it once it has. */
    private var approvalToSet: Approval? = null

    /** Whether a message can go now. */
    val canSend: Boolean
        get() = assistant.enabled && !busy && model != null && connection() != null

    /** Asks [text], starting the session the first time. False when it cannot go now. */
    fun send(text: String): Boolean {
        val text = text.trim()
        if (text.isEmpty() || !assistant.enabled || busy) {
            return false
        }
        val choice = model ?: run {
            status = Status.Failed(Words.get(R.string.assistant_no_provider))
            return false
        }
        val connection = connection() ?: run {
            status = Status.Failed(Words.get(R.string.assistant_error_not_connected))
            return false
        }
        status = null
        busy = true
        val running = session
        if (running != null) {
            running.send(text, hostContext())
        } else {
            start(choice, connection, text)
        }
        return true
    }

    /** 继续, after a turn paused at its limit. */
    fun goOn() {
        send(Words.get(R.string.assistant_continue_message))
    }

    private fun start(choice: ModelChoice, connection: Connection, text: String) {
        starting = true
        // Only one the store has goes on: a turn ended before it was saved left nothing to go on with.
        val saved = conversation?.takeIf { runCatching { core.assistantConversation(it) }.getOrNull() != null }
        scope.launch {
            try {
                val started = core.startAssistant(
                    AssistantStart(
                        providerPublicId = choice.provider.publicId,
                        model = choice.model,
                        hostPublicId = host.publicId,
                        hostLabel = host.name.ifEmpty { host.address },
                        conversation = saved,
                        approval = assistant.approval,
                        language = Words.get(R.string.assistant_language),
                    ),
                    connection,
                )
                if (!starting) {
                    // Ended while it started: another conversation, or the terminal went.
                    started.end()
                    started.close()
                    return@launch
                }
                session = started
                approvalToSet?.let(started::setApproval)
                approvalToSet = null
                started.send(text, hostContext())
                events = scope.launch { pump(started) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                busy = false
                status = Status.Failed(Describe.assistant(e), Describe.keyRejected(e))
            } finally {
                starting = false
            }
        }
    }

    private suspend fun pump(running: AssistantSession) {
        var flush: Job? = null
        val text = StringBuilder()
        val reasoning = StringBuilder()
        fun publishSoon() {
            if (flush?.isActive == true) {
                return
            }
            flush = scope.launch {
                delay(STREAM_STEP_MS)
                streaming += text
                thinking += reasoning
                text.clear()
                reasoning.clear()
            }
        }
        fun dropStreamed() {
            flush?.cancel()
            text.clear()
            reasoning.clear()
            streaming = ""
            thinking = ""
            streams += 1
            streamKey = "s$streams"
        }
        while (true) {
            val event = running.nextEvent() ?: break
            if (session !== running) {
                break
            }
            when (event) {
                is AssistantEvent.Opened -> {
                    conversation = event.publicId
                    title = event.title
                    messages.clear()
                    messages += event.messages
                }
                is AssistantEvent.MessageAdded -> {
                    if (event.message.role == MessageRole.ASSISTANT) {
                        streamedKeys[event.message.seq] = streamKey
                        dropStreamed()
                    }
                    messages += event.message
                }
                is AssistantEvent.RequestStarted -> dropStreamed()
                is AssistantEvent.TextDelta -> {
                    if (status is Status.Retrying) {
                        status = null
                    }
                    text.append(event.text)
                    publishSoon()
                }
                is AssistantEvent.ThinkingDelta -> {
                    reasoning.append(event.text)
                    publishSoon()
                }
                is AssistantEvent.ToolCall -> call(running, event)
                is AssistantEvent.ToolFinished -> calls[event.id]?.let { calls[event.id] = it.copy(phase = Phase.DONE) }
                is AssistantEvent.Retrying -> {
                    dropStreamed()
                    status = Status.Retrying(event.attempt.toInt(), event.of.toInt())
                }
                is AssistantEvent.Usage -> {
                    usage = AssistantUsage(event.input, event.output, event.cacheRead, event.cacheWrite)
                    context = event.context to event.window
                    usageUnknown = false
                }
                is AssistantEvent.Trimmed -> {}
                is AssistantEvent.ApprovalChanged -> ownApproval = event.approval
                is AssistantEvent.TurnEnded -> {
                    dropStreamed()
                    turnOver()
                    status = Describe.turnEnd(event.end)?.let { Status.Ended(event.end, it) }
                    val answered = messages.lastOrNull { it.role == MessageRole.ASSISTANT }
                    usageUnknown = answered != null && answered.usage == null && context == null
                    // The turn saved it, and named it the first time.
                    conversation?.let { id ->
                        runCatching { core.assistantConversation(id) }.getOrNull()?.let { title = it.title }
                    }
                }
                is AssistantEvent.Failed -> {
                    dropStreamed()
                    turnOver()
                    val failure = event.failure
                    status = Status.Failed(
                        Describe.assistant(failure),
                        failure is AssistantFailure.Provider && failure.kind == ProviderErrorKind.KEY_REJECTED,
                    )
                }
            }
        }
    }

    /** The model called a tool: the terminal's text is answered here; the rest run on the connection, asked first when the policy says. */
    private fun call(running: AssistantSession, event: AssistantEvent.ToolCall) {
        when (val call = event.call) {
            is AssistantCall.ReadTerminal -> {
                val recent = surface.recentText(call.lines.toInt())
                calls[event.id] = LiveCall(call, needsApproval = false, dangerous = false, phase = Phase.RUNNING)
                running.answerTerminal(event.id, recent.text, recent.fullScreen)
            }
            is AssistantCall.RunCommand, is AssistantCall.ReadFile -> {
                if (event.needsApproval) {
                    calls[event.id] = LiveCall(call, needsApproval = true, dangerous = event.dangerous, phase = Phase.ASKING)
                } else {
                    calls[event.id] = LiveCall(call, needsApproval = false, dangerous = event.dangerous, phase = Phase.RUNNING)
                    running.runCall(event.id, false)
                }
            }
        }
    }

    /** 执行: the call runs on the connection; with [remember], its kind is not asked about again in this conversation. */
    fun approve(id: String, remember: Boolean) {
        val live = calls[id]?.takeIf { it.phase == Phase.ASKING } ?: return
        val running = session ?: return
        calls[id] = live.copy(phase = Phase.RUNNING)
        running.runCall(id, remember)
    }

    /** 拒绝. */
    fun deny(id: String) {
        val live = calls[id]?.takeIf { it.phase == Phase.ASKING } ?: return
        val running = session ?: return
        calls[id] = live.copy(phase = Phase.RUNNING)
        running.deny(id)
    }

    /**
     * 插入终端: the command goes on the shell's line for the user to run, and the model hears so.
     * Null when it went in, else why not.
     */
    fun insert(id: String, connected: Boolean): String? {
        val live = calls[id]?.takeIf { it.phase == Phase.ASKING } ?: return null
        val command = (live.call as? AssistantCall.RunCommand)?.command ?: return null
        val running = session ?: return null
        if (!connected) {
            return Words.get(R.string.assistant_error_not_connected)
        }
        when (surface.insertCommand(command)) {
            TerminalSurface.InsertProblem.FULL_SCREEN -> return Words.get(R.string.assistant_insert_full_screen)
            TerminalSurface.InsertProblem.MULTILINE -> return Words.get(R.string.assistant_insert_multiline)
            null -> {}
        }
        calls[id] = live.copy(phase = Phase.RUNNING)
        running.answerInserted(id, command)
        return null
    }

    /** Stops the turn going on and the commands it runs. */
    fun stop() {
        session?.stop()
        if (starting) {
            starting = false
            busy = false
        }
    }

    /** 批准方式 for this conversation only; the settings' stays as it is. */
    fun setApproval(approval: Approval) {
        ownApproval = approval
        val running = session
        if (running != null) {
            running.setApproval(approval)
        } else {
            approvalToSet = approval
        }
    }

    /** The model the next message goes to; a session on another ends. */
    fun chooseModel(choice: ModelChoice) {
        if (busy || sameModel(choice, model)) {
            return
        }
        chosenProvider = choice.provider.publicId
        chosenModel = choice.model
        endSession()
    }

    /** 新建对话: the same model, the settings' 批准方式. */
    fun newConversation() {
        val choice = model
        endSession()
        reset()
        chosenProvider = choice?.provider?.publicId
        chosenModel = choice?.model
    }

    /** A saved conversation, shown as it was left, to go on with. */
    fun open(info: ConversationInfo) {
        val shown = try {
            core.assistantMessages(info.publicId)
        } catch (e: Exception) {
            status = Status.Failed(Describe.assistant(e))
            return
        }
        endSession()
        reset()
        conversation = info.publicId
        title = info.title
        chosenProvider = info.providerPublicId
        chosenModel = info.model.ifEmpty { null }
        ownApproval = info.approval
        messages += shown
        usage = runCatching { core.assistantUsage(info.publicId) }.getOrDefault(usage)
    }

    /** The saved conversations about this host, the latest first. */
    fun history(): List<ConversationInfo> =
        runCatching { core.assistantConversations(host.publicId) }.getOrDefault(emptyList())

    /** Deletes a saved conversation; every panel showing it starts over. */
    fun delete(info: ConversationInfo) {
        core.deleteAssistantConversation(info.publicId)
        assistant.conversationDeleted(info.publicId)
    }

    /** [publicId] was deleted, or every conversation when null: shown here, this starts over. */
    fun conversationGone(publicId: String?) {
        val shown = conversation ?: return
        if (publicId == null || publicId == shown) {
            newConversation()
        }
    }

    /** The terminal connected again: its session was on the connection that went, the conversation goes on. */
    fun terminalConnected() {
        endSession()
    }

    /** The terminal closed: the turn stops, its commands with it. */
    fun terminalClosed() {
        stop()
    }

    /** The terminal is gone for good. */
    fun end() {
        endSession()
    }

    private fun turnOver() {
        busy = false
        // Calls not answered were cancelled with the turn: their results say so.
        for ((id, live) in calls.toMap()) {
            if (live.phase != Phase.DONE) {
                calls[id] = live.copy(phase = Phase.DONE)
            }
        }
    }

    private fun endSession() {
        starting = false
        val running = session ?: run {
            busy = false
            return
        }
        session = null
        events?.cancel()
        events = null
        running.end()
        running.close()
        busy = false
        streaming = ""
        thinking = ""
        calls.clear()
    }

    private fun reset() {
        messages.clear()
        streamedKeys.clear()
        calls.clear()
        status = null
        conversation = null
        title = ""
        ownApproval = null
        approvalToSet = null
        usage = AssistantUsage(0u, 0u, 0u, 0u)
        context = null
        usageUnknown = false
    }

    private fun hostContext(): AssistantContext {
        val saved = savedHost()
        return AssistantContext(
            os = (saved?.os ?: host.os)?.name,
            user = (saved?.user ?: host.user).ifEmpty { null },
            cwd = null,
        )
    }

    /** What the calls of the conversation came to, by id, from the tools' messages. */
    fun results(): Map<String, AssistantToolResult> =
        messages.filter { it.role == MessageRole.TOOL_RESULTS }.flatMap { it.results }.associateBy { it.callId }

    private companion object {
        /** How often streamed text shows: Markdown is laid out again each time. */
        const val STREAM_STEP_MS = 50L
    }
}
