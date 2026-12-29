package com.shellrs.android.terminal

import com.shellrs.android.MemorySettings
import com.shellrs.android.TEST_KEY
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.app.AppLayout
import com.shellrs.android.app.AppModel
import com.shellrs.android.assistant.AssistantModel
import com.shellrs.android.assistant.ChatModel
import com.shellrs.android.assistant.FakeModelService
import com.shellrs.android.assistant.input
import com.shellrs.android.docker.Containers
import com.shellrs.android.draft
import com.shellrs.android.files.FilesModel
import com.shellrs.android.files.PickedFile
import com.shellrs.android.files.RemotePath
import com.shellrs.android.files.TransferEntry
import com.shellrs.android.files.isFolder
import com.shellrs.android.history.HistoryModel
import com.shellrs.android.hosts.ConnectionTest
import com.shellrs.android.hosts.HostsModel
import com.shellrs.android.status.HostMonitor
import com.shellrs.android.status.StatusModel
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.waitUntil
import com.shellrs.core.AiProtocol
import com.shellrs.core.AiProviderDraft
import com.shellrs.core.AssistantCall
import com.shellrs.core.CallStatus
import com.shellrs.core.ConnectionEvent
import com.shellrs.core.ContainerCommand
import com.shellrs.core.CredentialDraft
import com.shellrs.core.CredentialKind
import com.shellrs.core.HostAuth
import com.shellrs.core.HostProxy
import com.shellrs.core.HostRoute
import com.shellrs.core.KeyChange
import com.shellrs.core.PromptKind
import com.shellrs.core.PromptReply
import com.shellrs.core.ProxyKind
import com.shellrs.core.SecretChange
import com.shellrs.core.ServiceCommand
import com.shellrs.core.ServiceKind
import com.shellrs.core.SocketOwners
import com.shellrs.core.SocketRole
import com.shellrs.core.StatusReader
import com.shellrs.core.TransferChoice
import com.shellrs.core.TransferQuestionKind
import com.shellrs.core.TurnEnd
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Against a real SSH server, only when one is named: for example the openssh-server docs/DEVELOPMENT.md
 * starts in Docker. Gradle passes the `SHELLRS_TEST_*` variables on to the tests.
 */
class ServerTests {
    private val test = TestCore()

    @Before
    fun server() = assumeTrue("set SHELLRS_TEST_SSH to host:port", TestServer.address != null)

    @After
    fun tearDown() = test.close()

    /** Connected, a terminal wants the keyboard; so does one gone to again, but not the one in sight, nor one that has closed. */
    @Test
    fun aTerminalGoneToWantsTheKeyboard() = TestMain.run {
        val server = TestServer.address!!
        val store = test.core.store()
        val id = store.addHost(
            draft(address = server.host, port = server.port, user = TestServer.user),
            SecretChange.Set(TestServer.password),
            SecretChange.Keep,
        )
        for (layout in listOf(AppLayout.COMPACT, AppLayout(1280f, 800f))) {
            val model = AppModel(test.core, MemorySettings(), test.scope, test.files, "Test")
            model.updateLayout(layout)
            model.connect(store.host(id)!!)
            val session = model.sessions.single()
            assertFalse("$layout: while it connects", session.wantsKeyboard)
            waitUntil("the shell starts") {
                if (session.prompt?.kind is PromptKind.UnknownHost) session.answer(PromptReply.TrustAndSave)
                session.state == TerminalSession.State.Connected
            }
            assertTrue("$layout: connected", session.wantsKeyboard)

            // Its screen brought the keyboard up, and the user put it away.
            session.wantsKeyboard = false
            model.show(session)
            assertFalse("$layout: in sight already", session.wantsKeyboard)
            model.hideTerminal()
            assertFalse("$layout: put away", session.wantsKeyboard)
            model.show(session)
            assertTrue("$layout: gone to", session.wantsKeyboard)

            session.wantsKeyboard = false
            model.hideTerminal()
            session.disconnect()
            model.show(session)
            assertFalse("$layout: closed", session.wantsKeyboard)
        }
    }

    /**
     * Trust the key, type the password, run a command and see what it printed on Termux's screen;
     * then disconnect and reconnect, with the key now trusted.
     */
    @Test
    fun logsInAndRunsACommand() = TestMain.run {
        val server = TestServer.address!!
        val store = test.core.store()
        val id = store.addHost(
            draft(address = server.host, port = server.port, user = TestServer.user),
            SecretChange.Keep,
            SecretChange.Keep,
        )
        val session = TerminalSession(store.host(id)!!, test.core, test.scope)
        session.start()

        waitUntil("the server's key is asked about") { session.prompt != null }
        assertTrue("asked ${session.prompt?.kind}", session.prompt?.kind is PromptKind.UnknownHost)
        session.answer(PromptReply.TrustAndSave)

        waitUntil("the password is asked for") { session.prompt != null }
        assertEquals(PromptKind.Password(savedRejected = false), session.prompt?.kind)
        session.answer(PromptReply.Answers(listOf(TestServer.password)))

        waitUntil("the shell starts") { session.state == TerminalSession.State.Connected }
        session.surface.screen.write("echo shellrs-$((6*7))\r")
        waitUntil("the command's output shows") { session.surface.text.contains("shellrs-42") }
        // Back in the foreground, the connection answers.
        assertTrue(session.checkAlive())
        assertNotNull(session.latency)

        session.disconnect()
        assertTrue(session.isClosed)
        assertFalse(session.checkAlive())
        // Enter on a closed terminal connects again, as on the desktop.
        session.surface.screen.write("\r")
        waitUntil("the password is asked for again") { session.prompt != null }
        assertTrue("asked ${session.prompt?.kind}", session.prompt?.kind is PromptKind.Password)
        session.answer(PromptReply.Cancel)
        waitUntil("the cancelled login ends") { session.isClosed }
    }

    /** A key credential logs in with nothing asked but the server's key: the server trusts [TEST_KEY]. */
    @Test
    fun logsInWithAKeyCredential() = TestMain.run {
        val server = TestServer.address!!
        val store = test.core.store()
        val credential = store.addCredential(
            CredentialDraft("test key", CredentialKind.KEY, TestServer.user),
            KeyChange.Text(TEST_KEY, null),
            SecretChange.Keep,
        )
        val id = store.addHost(
            draft(address = server.host, port = server.port, user = "", auth = HostAuth.Credential(credential)),
            SecretChange.Keep,
            SecretChange.Keep,
        )
        val session = TerminalSession(store.host(id)!!, test.core, test.scope)
        session.start()

        assertEquals(listOf<String?>(null), trustEachKey(session))
        expectAShell(session)
    }

    /** Through the server to a host only it reaches: the jump host's key is asked about first. */
    @Test
    fun goesThroughAJumpHost() {
        assumeTrue("set SHELLRS_TEST_SSH_TARGET", TestServer.target != null)
        TestMain.run {
            val server = TestServer.address!!
            val target = TestServer.target!!
            val store = test.core.store()
            val jump = store.addHost(
                draft(name = "jump", address = server.host, port = server.port, user = TestServer.user),
                SecretChange.Set(TestServer.password),
                SecretChange.Keep,
            )
            val id = store.addHost(
                draft(
                    name = "target",
                    address = target.host,
                    port = target.port,
                    user = TestServer.user,
                    route = HostRoute.Jump(listOf(jump)),
                ),
                SecretChange.Set(TestServer.password),
                SecretChange.Keep,
            )
            val session = TerminalSession(store.host(id)!!, test.core, test.scope)
            session.start()

            assertEquals(listOf("jump", null), trustEachKey(session))
            expectAShell(session)
        }
    }

    /** Through a SOCKS5 proxy, which resolves the host's address itself. */
    @Test
    fun goesThroughAProxy() {
        assumeTrue("set SHELLRS_TEST_SSH_TARGET and SHELLRS_TEST_SOCKS", TestServer.target != null && TestServer.socks != null)
        TestMain.run {
            val target = TestServer.target!!
            val socks = TestServer.socks!!
            val store = test.core.store()
            val proxy = HostProxy(ProxyKind.SOCKS5, socks.host, socks.port.toUShort(), null)
            val id = store.addHost(
                draft(address = target.host, port = target.port, user = TestServer.user, route = HostRoute.Proxy(proxy)),
                SecretChange.Set(TestServer.password),
                SecretChange.Keep,
            )
            val session = TerminalSession(store.host(id)!!, test.core, test.scope)
            session.start()

            assertEquals(listOf<String?>(null), trustEachKey(session))
            expectAShell(session)
        }
    }

    /**
     * On the terminal's connection: browse, upload, download, a conflict, a preview, rename and
     * delete; the files go with the connection and come back with it.
     */
    @Test
    fun browsesAndTransfersFiles() = TestMain.run {
        val session = passwordSession()
        assertEquals(listOf<String?>(null), trustEachKey(session))
        waitUntil("the shell starts") { session.state == TerminalSession.State.Connected }

        val files = session.openFiles(test.files)
        assertSame(files, session.openFiles(test.files))
        files.open()
        waitUntil("SFTP starts") { files.state == FilesModel.State.Connected }
        val home = files.home
        assertEquals(RemotePath.ancestors(home), files.path)

        val name = "shellrs-files-${UUID.randomUUID().toString().take(8)}"
        val folder = RemotePath.join(home, name)
        files.createFolder(name, home)
        assertTrue(files.list(home).any { it.name == name && it.isFolder })

        // Large enough to go up and come down resumably.
        val bytes = ByteArray(3 shl 20) { (it * 31).toByte() }
        val source = File(test.folder, "big.bin").apply { writeBytes(bytes) }
        files.upload(listOf(PickedFile("big.bin") { source.inputStream() }), folder)
        waitUntil("the upload is done", 30_000) { files.queue.entries.last().state == TransferEntry.State.DONE }
        val uploaded = files.list(folder)
        assertEquals(listOf("big.bin"), uploaded.map { it.name })
        assertEquals(bytes.size.toULong(), uploaded.first().size)
        assertTrue(files.revision(folder) > 0)

        val remote = RemotePath.join(folder, "big.bin")
        files.download(listOf(remote))
        waitUntil("the download is done", 30_000) { files.queue.entries.last().state == TransferEntry.State.DONE }
        // Where it is on the server, in the folder for the host.
        assertTrue(files.local(remote).path.startsWith(test.files.downloads.path))
        assertArrayEquals(bytes, files.local(remote).readBytes())
        assertEquals(1, files.downloads)

        // Downloading it again asks before replacing what came down.
        files.download(listOf(remote))
        waitUntil("asked about the copy there") { files.question != null }
        assertEquals(TransferQuestionKind.CONFLICT, files.question?.kind)
        files.answer(TransferChoice.SKIP)
        waitUntil("the skipped download ends") { files.queue.entries.last().state == TransferEntry.State.DONE }
        assertEquals(1uL, files.queue.entries.last().progress?.skipped)

        // What came down is the same as the server's: shown at once, not brought down again.
        val listed = files.list(folder).first { it.name == "big.bin" }
        val downloaded = files.local(remote)
        assertEquals(downloaded.path, files.downloaded(remote, listed)?.path)
        val batches = files.queue.entries.size
        assertNull(files.preview(remote, listed))
        assertEquals(downloaded.path, files.preview?.path)
        assertEquals(batches, files.queue.entries.size)
        files.preview = null

        // Without it, the file comes down there to look at, and is there the next time.
        assertTrue(downloaded.delete())
        assertNull(files.downloaded(remote, listed))
        val finished = files.downloads
        val job = files.preview(remote, listed)
        assertNotNull(job)
        waitUntil("the preview comes down", 30_000) { files.preview != null }
        assertEquals(job, files.queue.entries.last().id)
        assertEquals(downloaded.path, files.preview?.path)
        assertArrayEquals(bytes, downloaded.readBytes())
        assertEquals(finished + 1, files.downloads)
        files.preview = null
        assertNull(files.preview(remote, listed))
        assertEquals(downloaded.path, files.preview?.path)
        files.preview = null

        // One there that is not the same is asked about: kept, it is the one shown; replaced, the server's is.
        downloaded.writeText("stale")
        assertNull(files.downloaded(remote, listed))
        files.preview(remote, listed)
        waitUntil("asked about the copy there") { files.question != null }
        assertEquals(TransferQuestionKind.CONFLICT, files.question?.kind)
        files.answer(TransferChoice.SKIP)
        waitUntil("the copy there is shown") { files.preview != null }
        assertEquals("stale", files.preview!!.readText())
        files.preview = null
        files.preview(remote, listed)
        waitUntil("asked about the copy there") { files.question != null }
        files.answer(TransferChoice.OVERWRITE)
        waitUntil("the server's is shown", 30_000) { files.preview != null }
        assertArrayEquals(bytes, files.preview!!.readBytes())
        files.preview = null

        files.rename("big.bin", "renamed.bin", folder)
        assertEquals(listOf("renamed.bin"), files.list(folder).map { it.name })
        files.delete(listOf(name), home)
        assertFalse(files.list(home).any { it.name == name })

        session.disconnect()
        waitUntil("SFTP goes with the connection") { files.state is FilesModel.State.Disconnected }
        session.start()
        waitUntil("the shell starts again") { session.state == TerminalSession.State.Connected }
        waitUntil("SFTP opens again") { files.state == FilesModel.State.Connected }
        files.end()
        session.disconnect()
    }

    /**
     * A transfer stopped halfway goes on where it was; one the terminal's disconnecting cut short
     * goes on by itself once the terminal is back, without asking whether to resume.
     */
    @Test
    fun stopsAndResumesTransfers() = TestMain.run {
        val session = passwordSession()
        assertEquals(listOf<String?>(null), trustEachKey(session))
        waitUntil("the shell starts") { session.state == TerminalSession.State.Connected }
        val files = session.openFiles(test.files)
        files.open()
        waitUntil("SFTP starts") { files.state == FilesModel.State.Connected }

        // Large enough to stop halfway; a pattern that shows a misplaced block.
        val bytes = ByteArray(96 shl 20) { (it % 4093 * 31).toByte() }
        val source = File(test.folder, "large.bin").apply { writeBytes(bytes) }
        val picked = listOf(PickedFile("large.bin") { source.inputStream() })
        val name = "shellrs-resume-${UUID.randomUUID().toString().take(8)}"
        val folder = RemotePath.join(files.home, name)
        files.createFolder(name, files.home)

        suspend fun halfway() {
            waitUntil("the upload is under way", 30_000) { (files.queue.head?.progress?.completedBytes ?: 0u) > 0u }
            assertEquals(TransferEntry.State.ACTIVE, files.queue.head?.state)
        }
        suspend fun uploadedSize(): ULong? = files.list(folder).firstOrNull { it.name == "large.bin" }?.size

        files.upload(picked, folder)
        halfway()
        files.cancel()
        waitUntil("the upload stops") { files.queue.head?.state == TransferEntry.State.STOPPED }
        files.resume()
        waitUntil("the upload is done", 60_000) { files.queue.entries.last().state == TransferEntry.State.DONE }
        assertEquals(bytes.size.toULong(), uploadedSize())

        files.delete(listOf("large.bin"), folder)
        files.upload(picked, folder)
        halfway()
        session.disconnect()
        waitUntil("the upload stops with the terminal") { files.queue.head?.state == TransferEntry.State.STOPPED }
        assertTrue("still ${files.state}", files.state is FilesModel.State.Disconnected)
        session.start()
        waitUntil("the upload is done", 60_000) { files.queue.entries.last().state == TransferEntry.State.DONE }
        assertNull(files.question)
        assertEquals(0uL, files.queue.entries.last().progress?.failed)
        assertEquals(bytes.size.toULong(), uploadedSize())

        // What went up is what was sent: back down, byte for byte.
        val remote = RemotePath.join(folder, "large.bin")
        files.download(listOf(remote))
        waitUntil("the download is done", 60_000) { files.queue.entries.last().state == TransferEntry.State.DONE }
        val large = files.local(remote)
        assertArrayEquals(bytes, large.readBytes())

        // One started by mistake is given up halfway, leaving nothing, and the queue goes on.
        assertTrue(large.delete())
        val listed = files.list(folder).first { it.name == "large.bin" }
        val job = files.preview(remote, listed)!!
        waitUntil("the preview is under way", 30_000) { (files.queue.head?.progress?.completedBytes ?: 0u) > 0u }
        files.abandon(job)
        waitUntil("the preview is given up") { files.queue.entries.none { it.id == job } }
        val left = files.local(folder).list().orEmpty().toList()
        assertTrue("left $left", left.none { it.startsWith("large.bin") })
        files.download(listOf(remote))
        waitUntil("the next download is done", 60_000) { files.queue.entries.last().state == TransferEntry.State.DONE }
        assertNull(files.preview)
        assertNull(files.notice)
        files.delete(listOf(name), files.home)
        files.end()
        session.disconnect()
    }

    /**
     * 状态 reads the test server, an Alpine container: BusyBox's `sh` and `df`, no systemd. The CPU
     * comes with the second reading; a container's own disks are its layers and the host's files,
     * none a disk of its own, but `df` answers once `-l` is dropped.
     */
    @Test
    fun aHostIsReadForStatus() = TestMain.run {
        val server = TestServer.address!!
        val hosts = HostsModel(test.core.store(), test.scope)
        val id = hosts.save(null, draft(address = server.host, port = server.port, user = TestServer.user), SecretChange.Set(TestServer.password))
        val host = hosts.host(id)!!
        val status = StatusModel(test.core, hosts, MemorySettings(), test.scope)
        status.timing.interval = 500.milliseconds
        status.setShown(true, host)
        val monitor = status.monitor(host)
        monitor.showDetails()
        status.pageAppeared()
        waitUntil("the server's key is asked about") { monitor.state is HostMonitor.State.Asking }
        monitor.answer(PromptReply.TrustAndSave)
        waitUntil("a second reading", 30_000) { monitor.snapshot?.cpu != null }
        assertEquals(HostMonitor.State.Live, monitor.state)
        val snapshot = monitor.snapshot!!
        assertTrue(snapshot.memory.total > 0uL)
        assertNotNull(snapshot.mainInterface)
        assertNotNull(snapshot.load)
        assertTrue(snapshot.processes.orEmpty().isNotEmpty())
        assertNotNull(monitor.system)
        assertNotNull("the disks were read", monitor.disks)
        assertNull("no systemd: no services at all", monitor.failedUnits)
        assertTrue("a point a reading", monitor.history.size >= 2)
        // Looking at it is not connecting to it.
        hosts.reload()
        assertTrue(hosts.recent.isEmpty())
        monitor.hideDetails()
        status.wentToBackground()
        assertEquals(HostMonitor.State.Idle, monitor.state)

        // BusyBox's df has no -l: the plain one answers.
        val connection = test.core.watchHost(id)
        while (true) {
            val event = connection.nextEvent()
            assertNotNull("the connection ended", event)
            assertFalse("$event", event is ConnectionEvent.Prompt || event is ConnectionEvent.Closed)
            if (event is ConnectionEvent.Connected) {
                break
            }
        }
        // The first reading asks for the disks.
        val output = connection.exec(StatusReader().request(0uL).command).stdout.decodeToString()
        assertTrue(output, output.substringAfter("@@df\n").lines().any { it.startsWith("Filesystem") })
        connection.disconnect()
    }

    /**
     * 测试连接 on the test server: the key asked about and trusted, the password as typed, in, and
     * the round trip measured. Nothing is saved, and the typed password only lives in memory.
     */
    @Test
    fun aTestLogsInOnceAndSavesNothing() = TestMain.run {
        val server = TestServer.address!!
        val connectionTest = ConnectionTest(test.scope)
        connectionTest.run(test.core, null, draft(address = server.host, port = server.port, user = TestServer.user), TestServer.password)
        waitUntil("the server's key is asked about") { connectionTest.prompt != null }
        assertTrue("asked ${connectionTest.prompt?.kind}", connectionTest.prompt?.kind is PromptKind.UnknownHost)
        connectionTest.answer(PromptReply.TrustAndSave)
        waitUntil("the test ends", 30_000) { !connectionTest.running }
        val outcome = connectionTest.outcome
        assertTrue("$outcome", outcome is ConnectionTest.Outcome.Connected)
        assertNotNull((outcome as ConnectionTest.Outcome.Connected).latency)
        assertTrue(test.core.store().hosts().isEmpty())
        assertTrue(test.core.store().recentHosts().isEmpty())
        assertTrue(test.keychain.all.isEmpty())
    }

    /** A terminal on the test server, its password saved. */
    /**
     * AI 助手 on the terminal's connection, with a model service on this computer calling the
     * tools: a command runs beside the shell (nothing of it in the terminal) in the folder asked,
     * a dangerous one is asked about and, remembered, the next of its programs is not, a file is
     * read over SFTP, stopping ends a command running, and after a reconnect the conversation goes
     * on with a new session on the new connection.
     */
    @Test
    fun theAssistantRunsCommandsBesideTheShell() = TestMain.run {
        val service = FakeModelService()
        try {
            val session = passwordSession()
            trustEachKey(session)
            waitUntil("the shell starts") { session.state == TerminalSession.State.Connected }
            val settings = MemorySettings().apply { assistantEnabled = true }
            val assistant = AssistantModel(test.core, test.core.store(), settings, test.scope)
            assistant.save(null, AiProviderDraft("Fake", AiProtocol.OPEN_AI, service.baseUrl, listOf("fake")), null)
            val chat = session.openAssistant(assistant) { null }

            // Its output, not its words: printf writes what the command line does not say.
            service.tool("c1", "run_command", input("command" to "pwd; printf 'out-%s\\n' 42; ls /no-such-folder", "cwd" to "/tmp"))
            service.text("ok")
            assertTrue(chat.send("where?"))
            waitUntil("the turn ends") { !chat.busy }
            val ran = service.requests[1].sent
            assertTrue(ran, ran.contains("/tmp") && ran.contains("out-42") && ran.contains("no-such-folder") && ran.contains("exit code: 1"))
            assertFalse(session.surface.text.contains("out-42"))

            // 帮我批准: a deletion is asked about; remembered, the next deletion runs unasked.
            service.tool("c2", "run_command", input("command" to "rm -f /tmp/shellrs-a"))
            service.tool("c3", "run_command", input("command" to "rm -f /tmp/shellrs-b"))
            service.text("cleaned")
            assertTrue(chat.send("clean up"))
            waitUntil("asked") { chat.calls.values.any { it.phase == ChatModel.Phase.ASKING } }
            val asked = chat.calls.entries.single { it.value.phase == ChatModel.Phase.ASKING }
            assertTrue(asked.value.dangerous)
            chat.approve(asked.key, remember = true)
            waitUntil("the turn ends") { !chat.busy }
            val unasked = chat.calls.entries.single { (it.value.call as? AssistantCall.RunCommand)?.command == "rm -f /tmp/shellrs-b" }
            assertFalse(unasked.value.needsApproval)
            assertEquals(CallStatus.OK, chat.results()[unasked.key]?.status)

            service.tool("c4", "read_file", input("path" to "/etc/os-release"))
            service.text("Alpine it is")
            assertTrue(chat.send("which system?"))
            waitUntil("the turn ends") { !chat.busy }
            val read = service.requests.last().sent
            assertTrue(read, read.contains("Alpine Linux"))

            service.tool("c5", "run_command", input("command" to "sleep 30", "timeout" to 120))
            assertTrue(chat.send("wait a while"))
            waitUntil("the command runs") { chat.calls.values.any { it.phase == ChatModel.Phase.RUNNING } }
            chat.stop()
            waitUntil("stopped") { !chat.busy }
            assertEquals(TurnEnd.STOPPED, (chat.status as ChatModel.Status.Ended).end)
            val slept = chat.messages.flatMap { it.calls }.single { it.input.contains("sleep 30") }
            assertEquals(CallStatus.CANCELLED, chat.results()[slept.id]?.status)

            // The terminal comes back on another connection: the conversation goes on there.
            session.disconnect()
            session.start()
            waitUntil("the shell starts again") { session.state == TerminalSession.State.Connected }
            service.tool("c6", "run_command", input("command" to "printf 'back-%s\\n' 42"))
            service.text("still here")
            assertTrue(chat.send("again"))
            waitUntil("the turn ends") { !chat.busy }
            assertTrue(service.requests[service.requests.size - 1].sent.contains("back-42"))
            assertEquals("still here", chat.messages.last().text)
            assertEquals(1, chat.history().size)
            session.disconnect()
        } finally {
            service.close()
        }
    }

    /**
     * 历史命令 on a channel beside the shell: the history files the login has, one read, the other
     * read once picked and kept with the host; not connected, it says so, and reads again once the
     * terminal is back. The server's own history is set aside and put back.
     */
    @Test
    fun historyIsReadBesideTheShell() = TestMain.run {
        val session = passwordSession()
        trustEachKey(session)
        waitUntil("the shell starts") { session.state == TerminalSession.State.Connected }
        val files = listOf(".bash_history", ".zsh_history")
        session.exec(
            "cd; for f in ${files.joinToString(" ")}; do test -e \$f && mv \$f \$f.shellrs-test; done; " +
                "printf '#1700000000\\ndocker ps\\n#1700000300\\ndf -h\\n' > .bash_history; sleep 1; " +
                "printf ': 1700000600:0;ls -la\\n' > .zsh_history",
        )
        try {
            val store = test.core.store()
            val history = session.openHistory(store)
            waitUntil("read") { history.state !is HistoryModel.State.Reading }
            val first = (history.state as HistoryModel.State.Read).history
            assertEquals(listOf("~/.bash_history", "~/.zsh_history"), first.found.map { it.file })
            val expected = mapOf(
                "~/.bash_history" to listOf("df -h" to 1_700_000_300L, "docker ps" to 1_700_000_000L),
                "~/.zsh_history" to listOf("ls -la" to 1_700_000_600L),
            )
            assertEquals(expected[first.file], first.entries.map { it.command to it.lastRun })

            val other = first.found.single { it.file != first.file }.file
            history.pick(other)
            waitUntil("read again") { history.state !is HistoryModel.State.Reading }
            val picked = (history.state as HistoryModel.State.Read).history
            assertEquals(other, picked.file)
            assertEquals(expected[other], picked.entries.map { it.command to it.lastRun })
            assertEquals(other, store.historyFile(session.host.id))

            session.disconnect()
            history.read()
            waitUntil("not connected") { history.state !is HistoryModel.State.Reading }
            assertEquals(HistoryModel.State.NotConnected, history.state)
            session.start()
            waitUntil("the shell starts again") { session.state == TerminalSession.State.Connected }
            waitUntil("read once back") { history.state is HistoryModel.State.Read }
            assertEquals(other, (history.state as HistoryModel.State.Read).history.file)
        } finally {
            if (session.state == TerminalSession.State.Connected) {
                session.exec(
                    "cd; rm -f ${files.joinToString(" ")}; " +
                        "for f in ${files.joinToString(" ")}; do test -e \$f.shellrs-test && mv \$f.shellrs-test \$f; done; true",
                )
            }
            session.disconnect()
        }
    }

    /**
     * tmux, 系统服务, 进程管理 and 系统监控 beside a terminal, on whatever the test server is: Alpine
     * with BusyBox, or Debian with systemd. Without tmux or systemd there, it is said.
     */
    @Test
    fun theToolsReadTheHostBesideTheShell() = TestMain.run {
        val session = passwordSession()
        trustEachKey(session)
        waitUntil("the shell starts") { session.state == TerminalSession.State.Connected }
        // The prompt: until it is there, what is typed may be lost.
        waitUntil("the prompt") { session.surface.text.isNotBlank() }
        suspend fun has(program: String) = session.exec("command -v $program || true").isNotEmpty()

        val tmux = session.openTmux()
        tmux.read()
        waitUntil("tmux read") { !tmux.reading }
        if (has("tmux")) {
            assertNull("$tmux", tmux.unread)
            assertNull(tmux.read!!.client)
            fun current() = tmux.read?.let { read -> read.sessions.find { it.id == read.current }?.name }
            tmux.start("shellrs-a") {}
            waitUntil("in a new session, typed") { current() == "shellrs-a" }
            tmux.start("shellrs-b") {}
            waitUntil("in another, its client told") { current() == "shellrs-b" }
            tmux.rename(tmux.read!!.sessions.single { it.name == "shellrs-b" }, "shellrs-c")
            waitUntil("renamed") { current() == "shellrs-c" }
            tmux.attach(tmux.read!!.sessions.single { it.name == "shellrs-a" }) {}
            waitUntil("switched") { current() == "shellrs-a" }
            tmux.detach()
            waitUntil("out of tmux") { tmux.read?.client == null && !tmux.reading }
            for (name in listOf("shellrs-a", "shellrs-c")) {
                tmux.kill(tmux.read!!.sessions.single { it.name == name })
                waitUntil("$name ended") { tmux.read!!.sessions.none { it.name == name } }
            }
            assertNull(tmux.problem)
        } else {
            assertEquals(ToolProblem.Missing, tmux.unread)
        }

        val services = session.openServices()
        services.read()
        waitUntil("services read") { !services.reading }
        if (has("systemctl")) {
            assertNull(services.unread)
            val cron = services.read!!.services.single { it.name == "cron.service" }
            assertEquals(ServiceKind.RUNNING, cron.kind)
            assertNotNull(services.status(cron).getOrThrow().mainPid)
            assertTrue(services.journal(cron).getOrThrow().isNotEmpty())
            services.control(cron, ServiceCommand.STOP)
            waitUntil("stopped") { services.read!!.services.single { it.name == "cron.service" }.kind == ServiceKind.STOPPED }
            services.control(cron, ServiceCommand.START)
            waitUntil("started") { services.read!!.services.single { it.name == "cron.service" }.kind == ServiceKind.RUNNING }
            assertNull(services.problem)
        } else {
            assertEquals(ToolProblem.Unsupported("Linux"), services.unread)
        }

        session.exec("sleep 987 >/dev/null 2>&1 & echo")
        val processes = session.openProcesses()
        val watching = launch { processes.watch() }
        waitUntil("processes with their CPU") { processes.read?.processes.orEmpty().any { it.cpu != null } }
        var sleep: UInt? = null
        for (process in processes.read!!.processes.filter { it.name == "sleep" || it.name == "busybox" }) {
            if (processes.commandLine(process.pid).getOrNull()?.contains("sleep 987") == true) sleep = process.pid
        }
        assertEquals("root", processes.details(sleep!!)!!.process.user)
        processes.end(processes.details(sleep)!!.process, force = false)
        waitUntil("ended") { processes.read!!.processes.none { it.pid == sleep } }
        assertNull(processes.problem)
        watching.cancel()

        val monitor = session.openMonitor()
        val monitoring = launch { monitor.watch() }
        waitUntil("the load") { monitor.snapshot?.cpu != null }
        assertNotNull(monitor.system)
        assertNotNull(monitor.disks)
        assertEquals("services only where there is systemd", has("systemctl"), monitor.failedUnits != null)
        monitoring.cancel()

        val connections = session.openConnections()
        connections.read()
        waitUntil("sockets read") { !connections.reading }
        assertNull(connections.unread)
        val ssh = connections.read!!.sockets.first { it.role == SocketRole.LISTENING && it.local.endsWith(":22") }
        // Without `ss` the kernel's own tables say who owns a socket, not what holds it.
        assertEquals(if (has("ss")) SocketOwners.ALL else SocketOwners.NONE, connections.read!!.owners)
        if (has("ss")) assertTrue("$ssh", ssh.processes.any { "ssh" in it.name })
        assertTrue(connections.read!!.sockets.any { it.role == SocketRole.INBOUND })

        dockerAndGpu(session)
        session.disconnect()
    }

    /** Docker and GPU/NPU with neither on the host, then with stand-ins for `docker` and `nvidia-smi`, gone after. */
    private suspend fun CoroutineScope.dockerAndGpu(session: TerminalSession) {
        val programs = listOf("docker", "nvidia-smi")
        for (program in programs) {
            assertTrue("a test host without $program", session.exec("command -v $program || true").isEmpty())
        }
        val docker = session.openDocker()
        docker.read()
        waitUntil("no Docker") { !docker.reading }
        assertEquals(ToolProblem.Missing, docker.unread)
        val gpu = session.openGpu()
        val none = launch { gpu.watch() }
        waitUntil("no GPU") { gpu.unread == ToolProblem.Missing }
        none.cancel()

        try {
            session.exec("cat > /usr/bin/docker <<'END'\n${StandIns.DOCKER}\nEND\nchmod +x /usr/bin/docker; echo running > /tmp/shellrs-docker")
            session.exec("cat > /usr/bin/nvidia-smi <<'END'\n${StandIns.NVIDIA_SMI}\nEND\nchmod +x /usr/bin/nvidia-smi")
            docker.read()
            waitUntil("Docker read") { !docker.reading }
            assertNull(docker.unread)
            val web = docker.read!!.standalone.single()
            assertTrue(web.up)
            assertEquals("one\ntwo", docker.logs(web.id).getOrThrow())
            // It takes twelve seconds, longer than a reading may.
            docker.control(Containers(web), ContainerCommand.STOP)
            waitUntil("stopped", 30_000) { docker.notice != null || docker.problem != null }
            assertNull(docker.problem)
            waitUntil("read again") { !docker.reading && docker.container(web.id)?.up == false }

            val watching = launch { gpu.watch() }
            waitUntil("a GPU") { gpu.read != null }
            assertEquals("NVIDIA H100", gpu.read!!.model)
            assertNull(gpu.unread)
            watching.cancel()
        } finally {
            session.exec("rm -f /usr/bin/docker /usr/bin/nvidia-smi /tmp/shellrs-docker")
        }
    }

    private suspend fun passwordSession(): TerminalSession {
        val server = TestServer.address!!
        val store = test.core.store()
        val id = store.addHost(
            draft(address = server.host, port = server.port, user = TestServer.user),
            SecretChange.Set(TestServer.password),
            SecretChange.Keep,
        )
        return TerminalSession(store.host(id)!!, test.core, test.scope).also { it.start() }
    }

    /** Trusts each key the login asks about until it ends asking; whose each was: a jump host's name, or null for the host itself. */
    private suspend fun trustEachKey(session: TerminalSession): List<String?> {
        val asked = mutableListOf<String?>()
        while (true) {
            waitUntil("a key asked about, or the login done") {
                session.prompt != null || session.state != TerminalSession.State.Connecting
            }
            val prompt = session.prompt ?: return asked
            assertTrue("asked ${prompt.kind}", prompt.kind is PromptKind.UnknownHost)
            asked += prompt.jumpHost
            session.answer(PromptReply.TrustAndSave)
        }
    }

    /** The shell starts, runs a command and shows what it printed. */
    private suspend fun expectAShell(session: TerminalSession) {
        waitUntil("the login ends") { session.state != TerminalSession.State.Connecting }
        assertEquals(TerminalSession.State.Connected, session.state)
        session.surface.screen.write("echo shellrs-$((6*7))\r")
        waitUntil("the command's output shows") { session.surface.text.contains("shellrs-42") }
        session.disconnect()
    }
}

/** The servers the environment names. */
object TestServer {
    data class Endpoint(val host: String, val port: Int)

    val address: Endpoint? get() = endpoint("SHELLRS_TEST_SSH")

    /** A server only [address] reaches, logging in as it does. */
    val target: Endpoint? get() = endpoint("SHELLRS_TEST_SSH_TARGET")

    /** A SOCKS5 proxy that reaches [target]. */
    val socks: Endpoint? get() = endpoint("SHELLRS_TEST_SOCKS")

    val user: String get() = System.getenv("SHELLRS_TEST_SSH_USER") ?: "root"

    val password: String get() = System.getenv("SHELLRS_TEST_SSH_PASSWORD") ?: ""

    /** `host:port` from the variable [name]. */
    private fun endpoint(name: String): Endpoint? {
        val value = System.getenv(name) ?: return null
        val colon = value.lastIndexOf(':')
        val port = value.substring(colon + 1).toIntOrNull() ?: return null
        return if (colon > 0) Endpoint(value.substring(0, colon), port) else null
    }
}

/** Stand-ins for programs the test hosts do not have. */
private object StandIns {
    /** A `docker` with one container, that takes twelve seconds to stop. */
    val DOCKER = """
        #!/bin/sh
        case "${'$'}1 ${'$'}2" in
          "version "*) echo 26.0.0;;
          "ps "*) printf '{"ID":"aaa111","Image":"nginx","Labels":"","Names":"web","State":"%s"}\n' "${'$'}(cat /tmp/shellrs-docker)";;
          "logs "*) echo one; echo two;;
          "stop "*) sleep 12; echo exited > /tmp/shellrs-docker; echo aaa111;;
        esac
    """.trimIndent()

    /** An `nvidia-smi` with one GPU and nothing computing on it. */
    val NVIDIA_SMI = """
        #!/bin/sh
        case "${'$'}1" in
          --query-gpu*) echo "0, GPU-aaa, NVIDIA H100, 00000000:1B:00.0, 550.54, P0, 97, 62668, 81559, 65, 512.3, 700.00, [N/A], 0";;
        esac
    """.trimIndent()
}
