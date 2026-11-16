package com.shellrs.android.status

import com.shellrs.android.MemorySettings
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.closedPort
import com.shellrs.android.draft
import com.shellrs.android.hosts.HostsModel
import com.shellrs.android.waitUntil
import com.shellrs.core.Host
import com.shellrs.core.HostAuth
import com.shellrs.core.HostProtocol
import com.shellrs.core.SecretChange
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which hosts 状态 shows, and how its monitors say what went wrong: as iOS's `StatusModelTests`. */
class StatusModelTest {
    private val test = TestCore()
    private val settings = MemorySettings()
    private val hosts = TestMain.run { HostsModel(test.core.store(), test.scope) }

    @After
    fun tearDown() = test.close()

    private suspend fun add(name: String, port: Int = 22, telnet: Boolean = false): Host {
        val protocol = if (telnet) HostProtocol.Telnet("", "") else HostProtocol.Ssh
        val id = hosts.save(null, draft(name = name, port = port, auth = HostAuth.NoPassword, protocol = protocol), SecretChange.Keep)
        return hosts.host(id)!!
    }

    private fun status() = StatusModel(test.core, hosts, settings, test.scope)

    @Test
    fun theChoiceIsThisDevicesKeptByPublicId() = TestMain.run {
        val web = add("web")
        val db = add("db")
        val status = status()
        assertTrue(status.shownHosts.isEmpty())

        status.setShown(true, db)
        status.setShown(true, web)
        // In the host list's order, not the order chosen.
        assertEquals(listOf("web", "db"), status.shownHosts.map { it.name })
        assertEquals(setOf(db.publicId, web.publicId), settings.statusHosts)

        // Read back at the next launch.
        val again = status()
        assertTrue(again.isShown(web) && again.isShown(db))
        again.setShown(false, web)
        assertEquals(listOf("db"), again.shownHosts.map { it.name })

        // A host deleted is shown no more.
        hosts.delete(db)
        assertTrue(again.shownHosts.isEmpty())
    }

    @Test
    fun onlySshHostsAreShown() = TestMain.run {
        val switch = add("switch", port = 23, telnet = true)
        val status = status()
        assertTrue(status.candidates.isEmpty())
        status.setShown(true, switch)
        assertTrue(status.shownHosts.isEmpty())
    }

    @Test
    fun theDetailsAreReadWhileAnythingShowsThem() = TestMain.run {
        val host = add("web")
        val monitor = status().monitor(host)
        assertFalse(monitor.detailed)
        // The details, and the processes over them.
        monitor.showDetails()
        monitor.showDetails()
        monitor.hideDetails()
        assertTrue("the details still show", monitor.detailed)
        monitor.hideDetails()
        assertFalse(monitor.detailed)
        // One too many: the next still counts.
        monitor.hideDetails()
        monitor.showDetails()
        assertTrue(monitor.detailed)
    }

    /** A port nothing listens on: the monitor says why in the desktop's words, and only while a page of 状态 is shown does it try. */
    @Test
    fun aMonitorSaysWhyItCouldNotConnect() = TestMain.run {
        val host = add("web", port = closedPort())
        val status = status()
        status.setShown(true, host)
        val monitor = status.monitor(host)
        assertEquals("no page shown", HostMonitor.State.Idle, monitor.state)

        status.pageAppeared()
        waitUntil("the connection fails") { monitor.state is HostMonitor.State.Failed }
        val reason = (monitor.state as HostMonitor.State.Failed).reason
        assertTrue(reason, reason.contains("连接被拒绝，该端口上没有服务在监听"))
        // Looking at it is not connecting to it.
        hosts.reload()
        assertTrue(hosts.recent.isEmpty())

        status.wentToBackground()
        status.cameForward()
        status.pageDisappeared()
    }
}
