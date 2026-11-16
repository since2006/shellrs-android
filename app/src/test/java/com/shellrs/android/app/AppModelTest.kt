package com.shellrs.android.app

import com.shellrs.android.MemorySettings
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.closedPort
import com.shellrs.android.draft
import com.shellrs.android.waitUntil
import com.shellrs.core.HostAuth
import com.shellrs.core.HostProtocol
import com.shellrs.core.SecretChange
import com.shellrs.core.StoreException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AppModelTest {
    private val test = TestCore()
    private val settings = MemorySettings()
    private val model = TestMain.run { AppModel(test.core, settings, test.scope, test.files, "Test") }

    @After
    fun tearDown() = test.close()

    @Test
    fun onlySshConnects() = TestMain.run {
        val store = test.core.store()
        val id = store.addHost(draft(name = "router", protocol = HostProtocol.Telnet("", "")), SecretChange.Keep, SecretChange.Keep)
        try {
            model.connect(store.host(id)!!)
            fail("a Telnet host connected")
        } catch (e: StoreException.NotSsh) {
        }
        assertTrue(model.sessions.isEmpty())
    }

    @Test
    fun aTerminalOpensShownAndClosingItGoesBackToTheList() = TestMain.run {
        val store = test.core.store()
        val id = store.addHost(draft(port = closedPort(), auth = HostAuth.NoPassword), SecretChange.Keep, SecretChange.Keep)
        model.connect(store.host(id)!!)
        val session = model.sessions.single()
        assertSame(session, model.shownSession)
        assertEquals(1, model.liveSessions)

        waitUntil("the terminal closes") { session.isClosed }
        // Closed, it no longer keeps the app alive, but stays until closed.
        assertEquals(0, model.liveSessions)
        assertEquals(1, model.sessions.size)
        // Space on the closed terminal closes it, as 关闭 does.
        session.surface.screen.write(" ")
        assertTrue(model.sessions.isEmpty())
        assertNull(model.shownSession)
    }

    /** 状态 first, once it has hosts to show; the hosts until then. */
    @Test
    fun theAppStartsOnStatusOnceItHasHosts() = TestMain.run {
        assertEquals(AppTab.HOSTS, model.tab)
        val id = model.hosts.save(null, draft(name = "web", auth = HostAuth.NoPassword), SecretChange.Keep)
        model.status.setShown(true, model.hosts.host(id)!!)
        assertEquals(AppTab.STATUS, AppModel(test.core, settings, test.scope, test.files, "Test").tab)
    }

    /** All the cards' rings turn over together, and stay so at the next launch. */
    @Test
    fun theRingsStayTurnedOver() = TestMain.run {
        model.status.showsLoad = true
        model.status.showsDiskBusy = true
        val again = AppModel(test.core, settings, test.scope, test.files, "Test").status
        assertTrue(again.showsLoad && again.showsDiskBusy)
        assertFalse(again.showsSwap)
    }

    /** The credentials are in the settings, as iOS has them: no tab of their own. */
    @Test
    fun theCredentialsAreInTheSettings() = TestMain.run {
        // The credentials' page is a wide window's sidebar's only (see WideLayoutTest).
        assertEquals(listOf(AppTab.STATUS, AppTab.HOSTS, AppTab.TERMINALS, AppTab.CREDENTIALS, AppTab.SETTINGS), AppTab.entries)
        model.tab = AppTab.SETTINGS
        model.showingCredentials = true
        model.showingCredentials = false
        // Back where they were opened from.
        assertEquals(AppTab.SETTINGS, model.tab)
        assertFalse(model.showingSync)
    }

    @Test
    fun theTextSizeStaysInItsRangeAndIsKept() = TestMain.run {
        assertEquals(13f, model.fontSize)
        repeat(20) { model.biggerText() }
        assertEquals(28f, model.fontSize)
        repeat(30) { model.smallerText() }
        assertEquals(10f, model.fontSize)

        model.fontSize = 16f
        // This device's, kept for the next launch.
        assertEquals(16f, AppModel(test.core, settings, test.scope, test.files, "Test").fontSize)
        settings.fontSize = 99f
        assertEquals(13f, AppModel(test.core, settings, test.scope, test.files, "Test").fontSize)
    }
}
