package com.shellrs.android.assistant

import com.shellrs.android.MemorySettings
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.closedPort
import com.shellrs.android.draft
import com.shellrs.android.terminal.TerminalSurface
import com.shellrs.android.waitUntil
import com.shellrs.core.AiProtocol
import com.shellrs.core.AiProviderDraft
import com.shellrs.core.Approval
import com.shellrs.core.AssistantCall
import com.shellrs.core.CallStatus
import com.shellrs.core.Connection
import com.shellrs.core.Host
import com.shellrs.core.Login
import com.shellrs.core.LoginMethod
import com.shellrs.core.MessageRole
import com.shellrs.core.Route
import com.shellrs.core.SecretChange
import com.shellrs.core.SecretRef
import com.shellrs.core.TurnEnd
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CountDownLatch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A conversation beside a terminal, against a real core and a model service on this computer. Its
 * connection goes nowhere: a session starts without logging in, and what these conversations do
 * needs none. Commands that run on a server are in ServerTests.
 */
class ChatModelTest {
    private val test = TestCore()
    private val service = FakeModelService()
    private val settings = MemorySettings().apply { assistantEnabled = true }
    private val assistant = TestMain.run { AssistantModel(test.core, test.core.store(), settings, test.scope) }
    private val surface = TerminalSurface()
    private val host: Host = TestMain.run {
        val store = test.core.store()
        store.host(store.addHost(draft(name = "web-01", port = closedPort()), SecretChange.Keep, SecretChange.Keep))!!
    }
    private val connection: Connection = test.core.connect(
        Login("127.0.0.1", closedPort().toUShort(), "root", LoginMethod.NO_PASSWORD, null, SecretRef.Temporary(1u), Route.Direct),
    )

    @After
    fun tearDown() {
        connection.disconnect()
        service.close()
        test.close()
    }

    private suspend fun provider(vararg models: String = arrayOf("model-a")): String =
        assistant.save(null, AiProviderDraft("Fake", AiProtocol.OPEN_AI, service.baseUrl, models.toList()), "sk-test")

    private fun chat() = ChatModel(assistant, test.core, host, { null }, surface, { connection }, test.scope)

    private suspend fun ChatModel.turn(text: String) {
        assertTrue("not sent: $text", send(text))
        waitUntil("the turn ends") { !busy }
    }

    @Test
    fun anAnswerStreamsInAndIsSavedWithItsUsage() = TestMain.run {
        provider()
        val chat = chat()
        service.text("Disk **is** fine.")
        chat.turn("How is the disk?")
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT), chat.messages.map { it.role })
        assertEquals("Disk **is** fine.", chat.messages.last().text)
        assertEquals("", chat.streaming)
        assertNull(chat.status)
        assertEquals("How is the disk?", chat.title)
        assertEquals(50uL, chat.usage.input)
        assertEquals(10uL, chat.usage.output)
        val sent = service.requests.single()
        assertEquals("model-a", sent.json["model"]?.jsonPrimitive?.content)
        assertEquals("Bearer sk-test", sent.headers["authorization"])
        assertTrue(sent.sent, sent.sent.contains("How is the disk?"))
        // The model is told the language to answer in.
        assertTrue(sent.body, sent.body.contains("Simplified Chinese"))
    }

    @Test
    fun aStreamedAnswerTakesTheListItemItsWordsHad() = TestMain.run {
        provider()
        val chat = chat()
        val release = CountDownLatch(1)
        service.textHeld("Part one. ", "Part two.", release)
        assertTrue(chat.send("Tell me a lot."))
        waitUntil("words stream") { chat.streaming.isNotEmpty() }
        val streamed = chat.streamKey
        release.countDown()
        waitUntil("the turn ends") { !chat.busy }
        val answer = chat.messages.last()
        assertEquals("Part one. Part two.", answer.text)
        // The same item: a list scrolled up into the words keeps its place when the answer comes.
        assertEquals(streamed, chat.key(answer))
        // Every message has a key of its own, and the next words another.
        val keys = chat.messages.map(chat::key)
        assertEquals(keys.size, keys.toSet().size)
        assertFalse(chat.streamKey in keys)
    }

    @Test
    fun theTerminalIsReadFromTheScreen() = TestMain.run {
        provider()
        val chat = chat()
        surface.feed("$ uptime\r\n 10:00 up 3 days, load average: 0.42\r\n$ ".toByteArray())
        service.tool("call_1", "read_terminal", input("lines" to 20))
        service.text("The load is low.")
        chat.turn("Is it busy?")
        assertTrue(service.requests[1].sent, service.requests[1].sent.contains("load average: 0.42"))
        val call = chat.messages[1].calls.single()
        assertEquals("read_terminal", call.name)
        assertEquals(CallStatus.OK, chat.results()[call.id]?.status)
        assertEquals("The load is low.", chat.messages.last().text)
    }

    @Test
    fun aCommandIsAskedAboutAndDeclined() = TestMain.run {
        provider()
        assistant.approval = Approval.ASK
        val chat = chat()
        service.tool("call_1", "run_command", input("command" to "df -h"))
        service.text("Then I will not.")
        assertTrue(chat.send("disk?"))
        waitUntil("asked") { chat.calls.values.any { it.phase == ChatModel.Phase.ASKING } }
        val (id, asking) = chat.calls.entries.single().toPair()
        assertTrue(asking.needsApproval)
        assertFalse(asking.dangerous)
        assertEquals("df -h", (asking.call as AssistantCall.RunCommand).command)
        assertTrue(chat.busy)
        chat.deny(id)
        waitUntil("the turn ends") { !chat.busy }
        assertEquals(CallStatus.DENIED, chat.results()[id]?.status)
        assertEquals("Then I will not.", chat.messages.last().text)
    }

    @Test
    fun underApproveForMeOnlyADangerousCommandIsAsked() = TestMain.run {
        provider()
        val chat = chat()
        service.tool("call_1", "run_command", input("command" to "rm -rf /tmp/x"))
        service.text("ok")
        assertTrue(chat.send("clean up"))
        waitUntil("asked") { chat.calls.isNotEmpty() }
        val asking = chat.calls.values.single()
        assertEquals(ChatModel.Phase.ASKING, asking.phase)
        assertTrue(asking.dangerous)
        chat.stop()
        waitUntil("stopped") { !chat.busy }
        assertEquals(TurnEnd.STOPPED, (chat.status as ChatModel.Status.Ended).end)
        assertEquals("已停止。", (chat.status as ChatModel.Status.Ended).text)
    }

    @Test
    fun aSavedConversationComesBackAsItWasLeft() = TestMain.run {
        val provider = provider("model-a", "model-b")
        val chat = chat()
        chat.chooseModel(ModelChoice(assistant.provider(provider)!!, "model-b"))
        chat.setApproval(Approval.FULL_ACCESS)
        service.text("first")
        chat.turn("one")
        assertEquals("model-b", service.requests.last().json["model"]?.jsonPrimitive?.content)
        // The settings' 批准方式 stays as it was.
        assertEquals(Approval.APPROVE_FOR_ME, assistant.approval)

        // Another terminal on the host: its history has it.
        val other = chat()
        assertEquals(Approval.APPROVE_FOR_ME, other.approval)
        val saved = other.history().single()
        other.open(saved)
        assertEquals(listOf("one", "first"), other.messages.map { it.text })
        assertEquals("model-b", other.model?.model)
        assertEquals(Approval.FULL_ACCESS, other.approval)
        assertEquals(chat.usage, other.usage)
        // Going on with it on another model: the same conversation, the new model asked.
        other.chooseModel(ModelChoice(assistant.provider(provider)!!, "model-a"))
        service.text("second")
        other.turn("two")
        assertEquals("model-a", service.requests.last().json["model"]?.jsonPrimitive?.content)
        assertTrue(service.requests.last().sent.contains("first"))
        assertEquals(1, other.history().size)
        assertEquals(4, other.messages.size)
    }

    @Test
    fun aRefusedKeyLeadsToItsService() = TestMain.run {
        provider()
        val chat = chat()
        service.error(401, "authentication_error", "invalid api key")
        chat.turn("hello")
        val failed = chat.status as ChatModel.Status.Failed
        assertTrue(failed.keyRejected)
        assertTrue(failed.text, failed.text.startsWith("API Key 被拒绝"))
        // The question stays; another can be asked.
        assertEquals("hello", chat.messages.first().text)
        service.text("hi")
        chat.turn("again")
        assertNull(chat.status)
    }

    @Test
    fun nothingGoesWhileOffOrWithoutAService() = TestMain.run {
        val chat = chat()
        assertFalse(chat.send("hello"))
        assertEquals("还没有模型服务。添加一个，就能在这里问这台主机的事。", (chat.status as ChatModel.Status.Failed).text)
        provider()
        assistant.enabled = false
        assertFalse(chat.canSend)
        assertFalse(chat.send("hello"))
        assistant.enabled = true
        assertTrue(chat.canSend)
        assertTrue(service.requests.isEmpty())
    }

    @Test
    fun deletedConversationsStartOver() = TestMain.run {
        provider()
        val chat = chat()
        // As the app does: every panel hears of a deletion.
        assistant.onConversationDeleted = chat::conversationGone
        service.text("answer")
        chat.turn("question")
        assertEquals(2, chat.messages.size)
        assistant.deleteAllConversations()
        assertTrue(chat.messages.isEmpty())
        assertNull(chat.conversation)
        assertTrue(chat.history().isEmpty())
        // What goes next is a new conversation.
        service.text("again")
        chat.turn("new question")
        assertEquals(1, chat.history().size)
    }

    @Test
    fun endingLetsTheSessionGo() = TestMain.run {
        provider()
        val chat = chat()
        val held = FakeModelService.Answer.Hang()
        service.push(held)
        assertTrue(chat.send("slow"))
        waitUntil("asked") { service.requests.isNotEmpty() }
        chat.end()
        assertFalse(chat.busy)
        held.release.countDown()
        // A new session afterwards, on the same conversation.
        service.text("fast")
        chat.turn("again")
        assertEquals("fast", chat.messages.last().text)
    }
}
