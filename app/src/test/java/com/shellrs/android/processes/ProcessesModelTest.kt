package com.shellrs.android.processes

import com.shellrs.android.FakeHost
import com.shellrs.android.TestMain
import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.android.status.ProcessOrder
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.waitUntil
import com.shellrs.core.SshException
import com.shellrs.core.processesCommand
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 进程管理 beside a terminal: it reads while it is watched, sorts, searches and ends a process. */
class ProcessesModelTest {
    private var uptime = 1000
    private var ticks = 100
    private var told = "@@status 0\n"
    private val host = FakeHost { if (it == processesCommand()) reading() else told }

    private fun reading() = "@@uptime\n$uptime.0 1.0\n@@memory\n2000000\n@@clock\n100\n@@page\n4096\n@@users\n0 root\n@@processes\n" +
        "0 1 (systemd) S 0 1 1 0 -1 4194560 0 0 0 0 150 80 0 0 20 0 1 0 5 1000 3000 0\n" +
        "0 70 (node) R 1 70 70 0 -1 4194560 0 0 0 0 $ticks 0 0 0 20 0 11 0 9000 1000 25 0\n"

    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    @Test
    fun itReadsWhileWatchedAndSortsAndSearches() = TestMain.run {
        val model = ProcessesModel(host::exec, this, now = { 5_000L })
        val watching = launch { model.watch() }
        waitUntil("read") { model.read != null && !model.reading }
        assertNull("one reading has no CPU", model.read!!.processes[0].cpu)
        assertEquals(listOf("systemd", "node"), model.shown.map { it.name })
        uptime += 10
        ticks += 500
        // The second reading comes by itself, soon.
        waitUntil("a second reading") { model.read!!.processes.any { it.cpu != null } }
        model.order = ProcessOrder.CPU
        assertEquals(listOf("node", "systemd"), model.shown.map { it.name })
        model.query = "70"
        assertEquals(listOf("node"), model.shown.map { it.name })
        model.query = "ROOT"
        assertEquals(2, model.shown.size)
        assertEquals("systemd", model.details(70u)!!.parentName)

        // The next is 15 seconds off, unless asked for.
        val before = host.commands.size
        model.refresh()
        waitUntil("read when asked") { host.commands.size > before }
        host.answer = { throw SshException.NotConnected() }
        model.refresh()
        waitUntil("not connected") { model.unread == ToolProblem.NotConnected }
        watching.cancelAndJoin()
        assertFalse(model.reading)
        val after = host.commands.size
        model.refresh()
        assertEquals(after, host.commands.size)
    }

    @Test
    fun endingOneSaysSoAndReadsAgain() = TestMain.run {
        val model = ProcessesModel(host::exec, this, now = { 5_000L })
        val watching = launch { model.watch() }
        waitUntil("read") { model.read != null && !model.reading }
        val node = model.read!!.processes.single { it.name == "node" }
        var ended = 0
        model.end(node, force = false) { ended++ }
        waitUntil("ended") { ended == 1 }
        assertEquals("已向 node（PID 70）发送结束信号", model.notice)
        assertTrue(host.commands.any { "kill -TERM 70" in it })
        told = "kill: Operation not permitted\n@@status 1\n"
        model.end(node, force = true) { ended++ }
        waitUntil("refused") { model.problem != null }
        assertEquals("无法结束 node（PID 70）：没有权限：只能结束自己的进程，root 才能结束所有进程", model.problem)
        assertEquals(1, ended)
        watching.cancelAndJoin()
    }
}
