package com.shellrs.android.terminal

import com.shellrs.android.TEST_KEY
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.draft
import com.shellrs.android.waitUntil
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Against a real SSH server, only when one is named: for example the openssh-server the README
 * starts in Docker. Gradle passes the `SHELLRS_TEST_*` variables on to the tests.
 */
class ServerTests {
    private val test = TestCore()

    @Before
    fun server() = assumeTrue("set SHELLRS_TEST_SSH to host:port", TestServer.address != null)

    @After
    fun tearDown() = test.close()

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
