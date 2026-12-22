package com.shellrs.android.services

import com.shellrs.android.FakeHost
import com.shellrs.android.TestMain
import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.waitUntil
import com.shellrs.core.ServiceCommand
import com.shellrs.core.servicesCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 系统服务 beside a terminal: its tabs and search, what is asked first, and what a command says after. */
class ServicesModelTest {
    private var told = "@@status 0\n"
    private val host = FakeHost { if (it == servicesCommand()) LISTED else told }

    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    private fun names(model: ServicesModel) = model.shown.map { (custom, services) -> custom to services.map { it.name } }

    @Test
    fun theAdministratorsOwnComeFirstUnderEachTabAndSearch() = TestMain.run {
        val model = ServicesModel(host::exec, this)
        model.read()
        waitUntil("read") { !model.reading }
        assertEquals("systemd 249 · 降级运行", model.summary)
        assertTrue(model.degraded)
        assertEquals(listOf(true to listOf("web.service"), false to listOf("cron.service", "ssh.service")), names(model))
        assertEquals(listOf(3, 1, 1, 1), ServiceFilter.entries.map(model::count))
        model.filter = ServiceFilter.FAILED
        assertEquals(listOf(true to listOf("web.service")), names(model))
        model.filter = ServiceFilter.ALL
        // In the description too, in any case; the tabs count what the search finds.
        model.query = " SECURE "
        assertEquals(listOf(false to listOf("ssh.service")), names(model))
        assertEquals(listOf(1, 1, 0, 0), ServiceFilter.entries.map(model::count))
    }

    @Test
    fun stoppingAndRestartingAskFirst() = TestMain.run {
        val model = ServicesModel(host::exec, this)
        model.read()
        waitUntil("read") { !model.reading }
        val services = model.read!!.services.associateBy { it.name }
        val cron = services.getValue("cron.service")
        for (command in listOf(ServiceCommand.START, ServiceCommand.ENABLE, ServiceCommand.DISABLE)) {
            assertNull(ServicesModel.question(cron, command))
        }
        assertEquals("停止服务“cron.service”？", ServicesModel.question(cron, ServiceCommand.STOP)!!.first)
        val ssh = ServicesModel.question(services.getValue("ssh.service"), ServiceCommand.STOP)!!.second
        assertTrue(ssh, ssh.startsWith("这是 SSH 服务"))
        assertTrue(ServicesModel.question(cron, ServiceCommand.RESTART) != null)
    }

    @Test
    fun aCommandSaysWhatItDidAndTheListIsReadAgain() = TestMain.run {
        val model = ServicesModel(host::exec, this)
        model.read()
        waitUntil("read") { !model.reading }
        val cron = model.read!!.services.single { it.name == "cron.service" }
        host.commands.clear()
        var done = 0
        model.control(cron, ServiceCommand.START) { done++ }
        assertEquals("cron.service", model.busy)
        // One at a time.
        model.control(cron, ServiceCommand.ENABLE) { done += 10 }
        waitUntil("started") { done == 1 && !model.reading }
        assertNull(model.busy)
        assertEquals("cron.service 已启动", model.notice)
        assertEquals(servicesCommand(), host.commands.last())
        assertEquals(2, host.commands.size)

        told = "sudo: a password is required\n@@status 1\n"
        model.control(cron, ServiceCommand.STOP)
        waitUntil("refused") { model.problem != null }
        assertEquals("无法停止 cron.service：需要 root 权限：以 root 登录，或给这个用户配置免密码的 sudo", model.problem)

        host.answer = { "" }
        assertEquals("没有日志", model.journal(cron).exceptionOrNull()?.message)
        assertEquals("读不到这个服务的状态", model.status(cron).exceptionOrNull()?.message)
        host.answer = { "@@unsupported\nLinux\n" }
        model.read()
        waitUntil("no systemd") { model.unread != null }
        assertEquals(ToolProblem.Unsupported("Linux"), model.unread)
    }

    private companion object {
        fun unit(name: String, description: String, state: String, folder: String) =
            "Id=$name\nDescription=$description\nActiveState=$state\nUnitFileState=enabled\nFragmentPath=$folder/$name\nLoadState=loaded\n"

        val LISTED = "@@version\nsystemd 249 (249.11)\n@@state\ndegraded\n@@units\n" + listOf(
            unit("cron.service", "Regular jobs", "inactive", "/lib/systemd/system"),
            unit("ssh.service", "OpenBSD Secure Shell server", "active", "/lib/systemd/system"),
            unit("web.service", "Web", "failed", "/etc/systemd/system"),
        ).joinToString("\n")
    }
}
