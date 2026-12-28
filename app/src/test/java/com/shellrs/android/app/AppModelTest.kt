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

    /** A tap on a host with terminals open already asks: one of them, or another. */
    @Test
    fun aHostWithATerminalOpenAsksBeforeOpeningAnother() = TestMain.run {
        val store = test.core.store()
        val port = closedPort()
        val web = store.host(store.addHost(draft(name = "web", port = port, auth = HostAuth.NoPassword), SecretChange.Keep, SecretChange.Keep))!!
        val db = store.host(store.addHost(draft(name = "db", port = port, auth = HostAuth.NoPassword), SecretChange.Keep, SecretChange.Keep))!!
        val failed = { why: String -> fail(why) }
        model.openTerminal(web, failed)
        assertNull("none open: it connects at once", model.askingToOpen)
        val first = model.sessions.single()

        model.openTerminal(web, failed)
        assertEquals(web, model.askingToOpen)
        assertEquals(listOf(first), model.sessions)
        model.askingToOpen = null
        // Another host's terminals are not its own.
        model.openTerminal(db, failed)
        assertNull(model.askingToOpen)
        assertEquals(2, model.sessions.size)

        // A disconnected one still in the list counts, until it is closed.
        waitUntil("the terminal closes") { first.isClosed }
        model.openTerminal(web, failed)
        assertEquals(web, model.askingToOpen)
        model.askingToOpen = null
        // Another one, as 新开终端 does: both are offered from then on.
        model.connect(web)
        assertEquals(listOf(first, model.sessions.last()), model.sessionsOn(web))
        model.sessionsOn(web).forEach(model::close)
        model.openTerminal(web, failed)
        assertNull(model.askingToOpen)
        assertEquals(1, model.sessionsOn(web).size)
    }

    /** A host turned to Telnet with its terminal open says it can't connect, rather than asks. */
    @Test
    fun aTelnetHostIsNotAskedAbout() = TestMain.run {
        val store = test.core.store()
        val id = store.addHost(draft(name = "router", port = closedPort(), auth = HostAuth.NoPassword), SecretChange.Keep, SecretChange.Keep)
        model.connect(store.host(id)!!)
        store.updateHost(id, draft(name = "router", protocol = HostProtocol.Telnet("", "")), SecretChange.Keep, SecretChange.Keep)
        var why: String? = null
        model.openTerminal(store.host(id)!!) { why = it }
        assertNull(model.askingToOpen)
        assertTrue(why != null)
        assertEquals(1, model.sessions.size)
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
        assertFalse(model.status.turned)
        model.status.turned = true
        assertTrue(AppModel(test.core, settings, test.scope, test.files, "Test").status.turned)
    }

    /** The credentials are in the settings, as iOS has them: no tab of their own. */
    @Test
    fun theCredentialsAreInTheSettings() = TestMain.run {
        // The credentials' page is a wide window's sidebar's only (see WideLayoutTest).
        assertEquals(listOf(AppTab.STATUS, AppTab.HOSTS, AppTab.TERMINALS, AppTab.CREDENTIALS, AppTab.SETTINGS), AppTab.entries)
        model.tab = AppTab.SETTINGS
        model.openSettings(SettingsRoute.CREDENTIALS)
        assertEquals(SettingsRoute.CREDENTIALS, model.settingsRoute)
        model.settingsRoute = null
        // Back where they were opened from.
        assertEquals(AppTab.SETTINGS, model.tab)
    }

    @Test
    fun theAppearanceIsKept() = TestMain.run {
        assertEquals(Appearance.SYSTEM, model.appearance)
        model.appearance = Appearance.LIGHT
        assertEquals(Appearance.LIGHT, AppModel(test.core, settings, test.scope, test.files, "Test").appearance)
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

    /** 设置 › 侧栏功能: the desktop's tools in its order at first; what is changed kept on this device. */
    @Test
    fun theSideToolsOrderAndWhichAreShownAreKept() = TestMain.run {
        val added = listOf(
            SideTool.TMUX,
            SideTool.DOCKER,
            SideTool.SERVICES,
            SideTool.PROCESSES,
            SideTool.CONNECTIONS,
            SideTool.MONITOR,
        )
        val all = listOf(SideTool.SNIPPETS, SideTool.HISTORY, SideTool.FILES, SideTool.ASSISTANT) + added
        assertEquals(all, model.sideToolsShown)
        assertTrue(model.sideToolsAreDefault)
        // Few hosts have a GPU: it is there to turn on.
        assertEquals(all + SideTool.GPU, model.orderedSideTools)
        model.setSideToolShown(SideTool.GPU, true)
        assertFalse(model.sideToolsAreDefault)
        assertTrue(AppModel(test.core, settings, test.scope, test.files, "Test").isSideToolShown(SideTool.GPU))
        model.setSideToolShown(SideTool.GPU, false)
        assertTrue(model.sideToolsAreDefault)
        assertNull("as it came is no choice kept", settings.hiddenSideTools)

        model.moveSideTool(SideTool.ASSISTANT, 0)
        model.setSideToolShown(SideTool.HISTORY, false)
        assertEquals(listOf(SideTool.ASSISTANT, SideTool.SNIPPETS, SideTool.FILES) + added, model.sideToolsShown)
        assertFalse(model.sideToolsAreDefault)
        val again = AppModel(test.core, settings, test.scope, test.files, "Test")
        assertEquals(listOf(SideTool.ASSISTANT, SideTool.SNIPPETS, SideTool.HISTORY, SideTool.FILES) + added + SideTool.GPU, again.orderedSideTools)
        assertFalse(again.isSideToolShown(SideTool.HISTORY))

        // Moved back where it was, the order is the desktop's again, not a choice kept.
        model.moveSideTool(SideTool.ASSISTANT, 3)
        assertEquals(emptyList<String>(), settings.sideToolOrder)
        // A key this version does not know, from a later one, is passed over.
        settings.sideToolOrder = listOf("kubernetes", "files")
        assertEquals(
            listOf(SideTool.FILES, SideTool.SNIPPETS, SideTool.HISTORY, SideTool.ASSISTANT) + added + SideTool.GPU,
            AppModel(test.core, settings, test.scope, test.files, "Test").orderedSideTools,
        )
        model.resetSideTools()
        assertTrue(model.sideToolsAreDefault)
        assertNull(settings.hiddenSideTools)
    }
}
