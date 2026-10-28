package com.shellrs.android.terminal

import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.describe.Describe
import com.shellrs.android.draft
import com.shellrs.android.closedPort
import com.shellrs.android.waitUntil
import com.shellrs.core.HostAuth
import com.shellrs.core.SecretChange
import com.shellrs.core.StoreException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalSessionTest {
    private val test = TestCore()

    @After
    fun tearDown() = test.close()

    /** A port nothing listens on: the terminal closes and says why in the desktop's words. */
    @Test
    fun saysWhyItCouldNotConnect() = TestMain.run {
        val store = test.core.store()
        val id = store.addHost(draft(port = closedPort(), auth = HostAuth.NoPassword), SecretChange.Keep, SecretChange.Keep)
        val session = TerminalSession(store.host(id)!!, test.core, test.scope)
        session.start()
        waitUntil("the terminal closes") { session.isClosed }

        val reason = (session.state as TerminalSession.State.Closed).reason
        assertTrue("$reason", reason?.contains("连接被拒绝，该端口上没有服务在监听") == true)
        // Said in the terminal too, with the keys that work now.
        assertTrue(session.surface.text, session.surface.text.contains("连接被拒绝"))
        assertTrue(session.surface.text, session.surface.text.contains("按 Enter 重新连接，按 Space 关闭"))
        // Nothing to check once closed.
        assertFalse(session.checkAlive())
    }

    @Test
    fun enterOnAClosedTerminalConnectsAgainAndSpaceClosesIt() = TestMain.run {
        val store = test.core.store()
        val id = store.addHost(draft(port = closedPort(), auth = HostAuth.NoPassword), SecretChange.Keep, SecretChange.Keep)
        val session = TerminalSession(store.host(id)!!, test.core, test.scope)
        var closed = false
        session.onClose = { closed = true }
        session.start()
        waitUntil("the terminal closes") { session.isClosed }

        session.surface.screen.write("\r")
        assertEquals(TerminalSession.State.Connecting, session.state)
        waitUntil("the terminal closes again") { session.isClosed }
        session.surface.screen.write(" ")
        assertTrue(closed)
    }

    @Test
    fun aDeletedHostDoesNotConnect() = TestMain.run {
        val store = test.core.store()
        val id = store.addHost(draft(), SecretChange.Keep, SecretChange.Keep)
        val host = store.host(id)!!
        store.deleteHost(id)

        val session = TerminalSession(host, test.core, test.scope)
        session.start()
        assertEquals(TerminalSession.State.Closed(Describe.store(StoreException.NotFound())), session.state)
    }
}
