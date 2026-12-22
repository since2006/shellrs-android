package com.shellrs.android.connections

import com.shellrs.android.FakeHost
import com.shellrs.android.TestMain
import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.waitUntil
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.socketProcesses
import com.shellrs.core.SshException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 网络连接 beside a terminal: its counts, its filters and what the search looks in. */
class ConnectionsModelTest {
    private val host = FakeHost { LISTED }

    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    private fun locals(model: ConnectionsModel) = model.shown.map { it.local }

    @Test
    fun theListNarrowsByProtocolStateAndSearch() = TestMain.run {
        val model = ConnectionsModel(host::exec, this)
        model.read()
        waitUntil("read") { !model.reading }
        assertEquals("共 6 条 · 3 个监听端口 · 1 条已连接", model.summary)
        assertEquals(6, model.shown.size)
        assertFalse(model.filtered)

        model.protocol = ProtocolFilter.UDP
        assertTrue(model.filtered)
        assertEquals(listOf("127.0.0.1:323"), locals(model))
        // A UDP socket with no peer waits for whoever comes: it listens.
        assertEquals(1, model.apply { state = StateFilter.LISTEN }.shown.size)
        model.protocol = ProtocolFilter.ALL
        assertEquals(setOf("0.0.0.0:22", "0.0.0.0:80", "127.0.0.1:323"), locals(model).toSet())
        model.state = StateFilter.TIME_WAIT
        assertEquals(listOf("10.0.0.5:80"), locals(model))
        // Whatever has no filter of its own: here one still connecting.
        model.state = StateFilter.OTHER
        assertEquals(listOf("10.0.0.5:40000"), locals(model))
        model.state = StateFilter.ALL

        // The process, its PID, and the state as it is worded here or as TCP names it.
        for ((query, found) in listOf(" NGINX " to 1, "891" to 1, "监听" to 3, "time_wait" to 1, "203.0.113" to 2, "none" to 0)) {
            model.query = query
            assertEquals(query, found, model.shown.size)
        }
    }

    @Test
    fun aSocketSaysWhatHoldsIt() = TestMain.run {
        val model = ConnectionsModel(host::exec, this)
        model.read()
        waitUntil("read") { !model.reading }
        fun held(local: String) = Describe.socketProcesses(model.read!!.sockets.first { it.local == local })
        assertEquals("sshd (PID 891)", held("0.0.0.0:22"))
        assertEquals("nginx (PID 70 等 2 个)", held("0.0.0.0:80"))
        assertNull(held("10.0.0.5:80"))
    }

    @Test
    fun aHostThatCannotBeReadSaysWhy() = TestMain.run {
        val model = ConnectionsModel(host::exec, this)
        host.answer = { "@@unsupported\nDarwin\n" }
        model.read()
        waitUntil("read") { !model.reading }
        assertEquals(ToolProblem.Unsupported("Darwin"), model.unread)
        assertNull(model.summary)
        host.answer = { throw SshException.NotConnected() }
        model.read()
        waitUntil("read") { !model.reading }
        assertEquals(ToolProblem.NotConnected, model.unread)
    }

    private companion object {
        val LISTED = """
            @@uid
            0
            @@users
            0 root
            @@ss
            tcp ESTAB 0 0 10.0.0.5:22 203.0.113.7:51234 ino:5 sk:9 <->
            tcp LISTEN 0 4096 0.0.0.0:22 0.0.0.0:* users:(("sshd",pid=891,fd=3)) ino:4 sk:5 <->
            tcp LISTEN 0 511 0.0.0.0:80 0.0.0.0:* users:(("nginx",pid=70,fd=6),("nginx",pid=71,fd=6)) ino:6 sk:6 <->
            tcp TIME-WAIT 0 0 10.0.0.5:80 203.0.113.7:50000 ino:0 sk:7 <->
            tcp SYN-SENT 0 1 10.0.0.5:40000 198.51.100.9:443 ino:9 sk:10 <->
            udp UNCONN 0 0 127.0.0.1:323 0.0.0.0:* ino:8 sk:8 <->
        """.trimIndent() + "\n"
    }
}
