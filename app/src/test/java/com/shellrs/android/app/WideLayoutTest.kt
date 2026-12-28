package com.shellrs.android.app

import com.shellrs.android.MemorySettings
import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.closedPort
import com.shellrs.android.draft
import com.shellrs.android.hosts.GroupForm
import com.shellrs.android.hosts.GroupSubject
import com.shellrs.android.status.StatusRoute
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.core.HostAuth
import com.shellrs.core.SecretChange
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The terminals and the pages in either layout: a list of terminals in both, the one chosen shown
 * over a narrow window's tabs or on a wide window's terminals' page, the credentials in the
 * settings of a narrow one and in the sidebar of a wide one. As iOS's `AppModelTests`.
 */
class WideLayoutTest {
    private val test = TestCore()
    private val model = TestMain.run { AppModel(test.core, MemorySettings(), test.scope, test.files, "Test") }

    @After
    fun tearDown() = test.close()

    /** Opens a terminal on each of [names], saved on a port nothing listens on: what the list does does not need them connected. */
    private suspend fun open(vararg names: String): List<TerminalSession> {
        val port = closedPort()
        val store = test.core.store()
        for (name in names) {
            val id = store.addHost(draft(name = name, port = port, auth = HostAuth.NoPassword), SecretChange.Keep, SecretChange.Keep)
            model.connect(store.host(id)!!)
        }
        // As they are now: the model's own list changes as terminals close.
        return model.sessions.toList()
    }

    private val front: String?
        get() = model.shownSession?.host?.name

    @Test
    fun whatIsWide() {
        assertFalse("a phone", AppLayout(411f, 891f).isWide)
        assertFalse("a phone on its side", AppLayout(891f, 411f).isWide)
        assertFalse("half a tablet", AppLayout(600f, 960f).isWide)
        assertTrue("a tablet", AppLayout(800f, 1280f).isWide)
        assertTrue("a foldable open", AppLayout(841f, 701f).isWide)
        assertTrue(AppLayout(800f, 1280f).fitsFilesBesideTerminal)
    }

    /** In full, its icons alone, or nothing: what a terminal and the tool beside it leave of what was asked for. */
    @Test
    fun theSidebarMakesRoomInSteps() {
        val upright = AppLayout(834f, 1194f)
        assertEquals(SidebarSize.FULL, upright.sidebar(full = true, pane = null))
        assertEquals(SidebarSize.RAIL, upright.sidebar(full = false, pane = null))
        assertEquals(SidebarSize.RAIL, upright.sidebar(full = true, pane = AppLayout.FILES))
        assertEquals(SidebarSize.RAIL, upright.sidebar(full = true, pane = AppLayout.ASSISTANT))
        // 400 + 320 + 220 and a line between each two.
        assertEquals(SidebarSize.RAIL, AppLayout(941f, 800f).sidebar(full = true, pane = AppLayout.FILES))
        assertEquals(SidebarSize.FULL, AppLayout(942f, 800f).sidebar(full = true, pane = AppLayout.FILES))
        assertEquals(SidebarSize.RAIL, AppLayout(942f, 800f).sidebar(full = false, pane = AppLayout.FILES))
        assertEquals(SidebarSize.HIDDEN, AppLayout(785f, 800f).sidebar(full = true, pane = AppLayout.FILES))
        assertEquals(SidebarSize.RAIL, AppLayout(786f, 800f).sidebar(full = true, pane = AppLayout.FILES))
        assertEquals("a phone", SidebarSize.HIDDEN, AppLayout(411f, 891f).sidebar(full = true, pane = null))
    }

    @Test
    fun detailsStandBesideAListWhereThereIsRoom() {
        assertEquals("a tablet on its side", 380f, AppLayout(1280f, 800f).listBesideDetail(SidebarSize.FULL)!!, 0f)
        assertNull("one upright, its sidebar in the way", AppLayout(800f, 1280f).listBesideDetail(SidebarSize.FULL))
        assertEquals("and that as icons, the list a little narrower", 334f, AppLayout(800f, 1280f).listBesideDetail(SidebarSize.RAIL)!!, 0f)
        assertNull(AppLayout(785f, 1280f).listBesideDetail(SidebarSize.RAIL))
        assertNull("a phone", AppLayout(411f, 891f).listBesideDetail(SidebarSize.HIDDEN))
    }

    @Test
    fun closingTheShownTerminalGoesBackToTheList() = TestMain.run {
        for (layout in listOf(AppLayout.COMPACT, WIDE)) {
            model.updateLayout(layout)
            val terminals = open("a", "b", "c")
            assertEquals("c", front)
            assertTrue(model.terminalShown)

            // One not shown closes without changing the one shown.
            model.close(terminals[0])
            assertEquals("c", front)
            assertTrue(model.terminalShown)
            model.close(terminals[2])
            assertNull(model.shownSession)
            assertFalse(model.terminalShown)
            assertEquals(listOf("b"), model.sessions.map { it.host.name })
            model.close(terminals[1])
        }
    }

    @Test
    fun aWideWindowsTerminalsPageIsTheirListUntilOneIsShown() = TestMain.run {
        model.updateLayout(WIDE)
        val terminals = open("a", "b")
        assertEquals(AppTab.TERMINALS, model.tab)
        assertTrue(model.terminalShown)

        // 收起: the list, the terminal still the one chosen and open.
        model.hideTerminal()
        assertFalse(model.terminalShown)
        assertEquals(AppTab.TERMINALS, model.tab)
        assertEquals("b", front)
        // The files are for a terminal in sight.
        model.toggleFiles()
        assertFalse(model.showsFiles)
        // Another page and back: still the list.
        model.tab = AppTab.HOSTS
        model.tab = AppTab.TERMINALS
        assertFalse(model.terminalShown)

        // A tap on one shows it; the page keeps it through another.
        model.show(terminals[0])
        assertEquals("a", front)
        assertTrue(model.terminalShown)
        model.tab = AppTab.STATUS
        assertFalse(model.terminalShown)
        model.tab = AppTab.TERMINALS
        assertTrue(model.terminalShown)
        // Shown from another page, even the one chosen already.
        model.hideTerminal()
        model.tab = AppTab.STATUS
        model.show(terminals[0])
        assertEquals(AppTab.TERMINALS, model.tab)
        assertTrue(model.terminalShown)
    }

    @Test
    fun aWideWindowOpensOnItsTerminalsAndShowsOneThere() = TestMain.run {
        // 状态 has nothing to show: a narrow window opens on the hosts.
        assertEquals(AppTab.HOSTS, model.tab)
        model.updateLayout(WIDE)
        // The start page, the hosts connected lately.
        assertEquals(AppTab.TERMINALS, model.tab)
        assertFalse(model.terminalShown)

        // Connecting from another page brings the terminals' page forward.
        model.tab = AppTab.STATUS
        open("a")
        assertEquals(AppTab.TERMINALS, model.tab)
        assertTrue(model.terminalShown)

        // Behind another page, the terminal is not given its files.
        model.tab = AppTab.HOSTS
        assertFalse(model.terminalShown)
        model.toggleFiles()
        assertFalse(model.showsFiles)
        model.showsFiles = true
        assertFalse(model.sideToolInPanel)
        model.showsFiles = false

        // Once measured, a window keeps its page as it widens again.
        model.tab = AppTab.STATUS
        model.updateLayout(AppLayout.COMPACT)
        model.updateLayout(WIDE)
        assertEquals(AppTab.STATUS, model.tab)
    }

    /** The tabs are under a narrow window's pages, not under what opens over them; tapped again, one goes to its top. */
    @Test
    fun theTabsAreUnderThePagesThemselves() = TestMain.run {
        assertTrue(model.tabsShown)
        val before = model.tabAgain
        model.choose(AppTab.SETTINGS)
        assertEquals(before, model.tabAgain)
        model.choose(AppTab.SETTINGS)
        assertEquals(before + 1, model.tabAgain)
        model.settingsRoute = SettingsRoute.SYNC
        assertFalse(model.tabsShown)
        model.choose(AppTab.HOSTS)
        assertTrue(model.tabsShown)
        // A form is the whole page.
        model.hostsPage.forms.open(GroupForm(model, GroupSubject.New(null)))
        assertFalse(model.tabsShown)
        model.hostsPage.forms.back()
        assertTrue(model.tabsShown)
        model.statusPath += StatusRoute.Host("gone")
        model.choose(AppTab.STATUS)
        assertFalse(model.tabsShown)
        model.statusPath.clear()
        model.updateLayout(WIDE)
        assertFalse(model.tabsShown)
    }

    @Test
    fun narrowingFromAnotherPageLeavesTheTerminalBehindTheTabs() = TestMain.run {
        model.updateLayout(WIDE)
        val a = open("a")[0]
        model.tab = AppTab.STATUS
        model.updateLayout(AppLayout.COMPACT)
        assertFalse(model.terminalPresented)
        assertSame(a, model.shownSession)
        assertEquals(AppTab.STATUS, model.tab)

        // Shown over the tabs, it is the page a wide window widens to.
        model.show(a)
        model.tab = AppTab.HOSTS
        model.updateLayout(WIDE)
        assertEquals(AppTab.TERMINALS, model.tab)
        model.updateLayout(AppLayout.COMPACT)
        assertTrue(model.terminalPresented)
        assertTrue(model.terminalCoversTabs)
    }

    @Test
    fun theCredentialsAreInTheSettingsOfANarrowWindow() = TestMain.run {
        model.updateLayout(WIDE)
        model.tab = AppTab.CREDENTIALS
        model.updateLayout(AppLayout.COMPACT)
        assertEquals(AppTab.SETTINGS, model.tab)
        assertEquals(SettingsRoute.CREDENTIALS, model.settingsRoute)
        model.updateLayout(WIDE)
        assertEquals(AppTab.CREDENTIALS, model.tab)
        assertNull(model.settingsRoute)

        // Sync stays where it was.
        model.tab = AppTab.SETTINGS
        model.settingsRoute = SettingsRoute.SYNC
        model.updateLayout(AppLayout.COMPACT)
        model.updateLayout(WIDE)
        assertEquals(AppTab.SETTINGS, model.tab)
        assertEquals(SettingsRoute.SYNC, model.settingsRoute)
        // What a narrow window has on the settings themselves is no page of its own there.
        model.settingsRoute = SettingsRoute.ABOUT
        model.updateLayout(AppLayout.COMPACT)
        assertNull(model.settingsRoute)
        assertTrue(model.tabsShown)
    }

    @Test
    fun syncsReviewOpensWhereTheWindowHasTheSettings() = TestMain.run {
        for (layout in listOf(WIDE, AppLayout.COMPACT)) {
            model.updateLayout(layout)
            model.tab = AppTab.STATUS
            model.settingsRoute = null
            model.sync.reviewRequested = false
            model.reviewSync()
            assertEquals(AppTab.SETTINGS, model.tab)
            assertEquals(SettingsRoute.SYNC, model.settingsRoute)
            assertTrue(model.sync.reviewRequested)
        }
    }

    @Test
    fun theFilesShowBesideATerminalOfAWideWindow() = TestMain.run {
        model.updateLayout(WIDE)
        // The start page has no terminal to show the files of.
        model.toggleFiles()
        assertFalse(model.showsFiles)
        val a = open("a")[0]
        model.toggleFiles()
        assertTrue(model.showsFiles)
        model.toggleFiles()
        assertFalse(model.showsFiles)

        // Kept by host, as the desktop's right sidebar: a host connected after shows none, and
        // another terminal of the first host's shows what its host had.
        model.toggleFiles()
        val b = open("b")[1]
        assertFalse(model.showsFiles)
        model.shownSession = a
        assertTrue(model.showsFiles)
        model.connect(a.host)
        assertTrue(model.showsFiles)
        model.shownSession = b
        assertFalse(model.showsFiles)
        model.toggleFiles()
        model.shownSession = a
        model.toggleFiles()
        assertFalse(model.showsFiles)
        model.shownSession = b
        assertTrue(model.showsFiles)

        // A narrow window has them in the panel under the terminal.
        model.updateLayout(AppLayout.COMPACT)
        assertTrue(model.showsFiles)
        assertTrue(model.sideToolInPanel)
        model.toggleFiles()
        assertFalse(model.showsFiles)
    }

    @Test
    fun foldingKeepsTheTerminalAndItsFiles() = TestMain.run {
        // Too narrow for the sidebar in full, a terminal and its files together.
        val folded = AppLayout(900f, 700f)
        model.updateLayout(folded)
        val session = open("a")[0]
        val surface = session.surface
        val files = session.openFiles(model.folders)
        model.showsFiles = true
        // Made room for the files: by the window, not by the user.
        assertTrue(model.sidebarFull)
        assertEquals(SidebarSize.RAIL, model.sidebar)

        repeat(5) {
            model.updateLayout(AppLayout.COMPACT)
            assertTrue(model.terminalPresented)
            assertSame(session, model.shownSession)
            assertTrue(model.showsFiles)
            model.updateLayout(folded)
        }
        assertSame(surface, session.surface)
        assertSame(files, session.openFiles(model.folders))

        model.showsFiles = false
        assertEquals(SidebarSize.FULL, model.sidebar)
        // Opened in full with the files beside the terminal and no room for all three: the files go.
        model.showsFiles = true
        model.expandSidebar(true)
        assertFalse(model.showsFiles)
        assertEquals(SidebarSize.FULL, model.sidebar)
        // As icons, there is.
        model.expandSidebar(false)
        model.showsFiles = true
        assertEquals(SidebarSize.RAIL, model.sidebar)
        model.showsFiles = false
        assertEquals(SidebarSize.RAIL, model.sidebar)

        model.updateLayout(AppLayout.COMPACT)
        model.hideTerminal()
        assertSame(session, model.shownSession)
        assertFalse(model.terminalPresented)
        model.show(session)
        assertTrue(model.terminalPresented)
    }

    /** AI 助手 beside a terminal takes the files' place, kept by host as they are. */
    @Test
    fun theAssistantOrTheFilesShowBesideATerminal() = TestMain.run {
        model.updateLayout(WIDE)
        val a = open("a")[0]
        model.toggleFiles()
        assertTrue(model.showsFiles)
        model.toggleAssistant()
        assertTrue(model.showsAssistant)
        assertFalse(model.showsFiles)
        assertEquals(SideTool.ASSISTANT, model.sideTool)
        model.toggleAssistant()
        assertNull(model.sideTool)

        model.toggleAssistant()
        val b = open("b")[1]
        assertNull(model.sideTool)
        model.shownSession = a
        assertTrue(model.showsAssistant)
        // Closed from its own button, only it goes.
        model.showsFiles = false
        assertTrue(model.showsAssistant)
        model.showsAssistant = false
        assertNull(model.sideTool)
        model.shownSession = b

        // A narrow window has it in the panel under the terminal.
        model.shownSession = a
        model.toggleAssistant()
        model.updateLayout(AppLayout.COMPACT)
        assertTrue(model.showsAssistant)
        assertTrue(model.sideToolInPanel)
    }

    @Test
    fun theAssistantIsWiderThanTheFiles() {
        // Room for a terminal and its files, not for AI 助手 (400 + 360 + 1).
        val between = AppLayout(740f, 900f)
        assertTrue(between.fitsFilesBesideTerminal)
        assertFalse(between.fitsBesideTerminal(AppLayout.ASSISTANT))
        assertTrue(AppLayout(800f, 1280f).fitsBesideTerminal(AppLayout.ASSISTANT))
        // The sidebar and both beside it: 220 + 400 + 360 + 2.
        assertEquals(SidebarSize.RAIL, AppLayout(960f, 800f).sidebar(full = true, pane = AppLayout.ASSISTANT))
        assertEquals(SidebarSize.FULL, WIDE.sidebar(full = true, pane = AppLayout.ASSISTANT))
    }

    @Test
    fun foldingKeepsTheConversation() = TestMain.run {
        val folded = AppLayout(900f, 700f)
        model.updateLayout(folded)
        val session = open("a")[0]
        val chat = session.openAssistant(model.assistant) { null }
        model.showsAssistant = true
        // Beside the terminal, the sidebar's names put away for it.
        assertTrue(model.sideToolBeside)
        assertEquals(SidebarSize.RAIL, model.sidebar)
        repeat(5) {
            model.updateLayout(AppLayout.COMPACT)
            assertTrue(model.showsAssistant)
            model.updateLayout(folded)
        }
        assertSame(chat, session.openAssistant(model.assistant) { null })
        // No room beside it: under the terminal.
        model.updateLayout(AppLayout(740f, 900f))
        assertTrue(model.sideToolInPanel)
        // Closed, the conversation is still the terminal's.
        model.close(session)
        assertNull(model.shownSession)
    }

    /**
     * The terminal's 侧栏 button on a wide window: the sidebar of tools opens on the one its host
     * showed last, else the first offered, as the desktop's right sidebar.
     */
    @Test
    fun theSidebarButtonOpensOnTheToolLastShown() = TestMain.run {
        model.updateLayout(WIDE)
        val a = open("a")[0]
        assertTrue(model.sideToolsFitBeside)
        model.toggleSideTools()
        assertEquals(SideTool.SNIPPETS, model.sideTool)
        assertTrue(model.sideToolBeside)
        model.sideTool = SideTool.HISTORY
        model.toggleSideTools()
        assertNull(model.sideTool)
        model.toggleSideTools()
        assertEquals(SideTool.HISTORY, model.sideTool)

        // Another host's opens on the first; the first host's on what it had.
        val b = open("b")[1]
        model.toggleSideTools()
        assertEquals(SideTool.SNIPPETS, model.sideTool)
        model.shownSession = a
        assertEquals(SideTool.HISTORY, model.sideTool)

        // A tool no longer offered goes from beside the terminals, and is not opened on again.
        model.setSideToolShown(SideTool.HISTORY, false)
        assertNull(model.sideTool)
        model.toggleSideTools()
        assertEquals(SideTool.SNIPPETS, model.sideTool)
        model.toggleSideTools()
        for (tool in SideTool.entries) {
            model.setSideToolShown(tool, false)
        }
        model.toggleSideTools()
        assertNull(model.sideTool)
        model.resetSideTools()
        // Hidden, it went from beside the other host's terminal too.
        model.shownSession = b
        assertNull(model.sideTool)

        // A narrow window's button does the same, in a panel under the terminal.
        model.updateLayout(AppLayout.COMPACT)
        model.toggleSideTools()
        assertEquals(SideTool.SNIPPETS, model.sideTool)
        assertTrue(model.sideToolInPanel)
        model.toggleSideTools()
        assertNull(model.sideTool)
    }

    /** Where there is no room beside the terminal, a tool is in the panel under it. */
    @Test
    fun withoutRoomBesideTheTerminalTheToolsGoUnderIt() = TestMain.run {
        model.updateLayout(WIDE)
        open("a")
        model.sideTool = SideTool.SNIPPETS
        assertTrue(model.sideToolBeside)
        assertFalse(model.sideToolInPanel)
        // Beside it, it takes room the sidebar wanted where there is not enough for three.
        val folded = AppLayout(900f, 700f)
        model.updateLayout(folded)
        assertEquals(SidebarSize.RAIL, model.sidebar)

        // Room beside the terminal for the files, not for AI 助手 (400 + 360 + 1).
        model.updateLayout(AppLayout(740f, 900f))
        model.sideTool = SideTool.ASSISTANT
        assertTrue(model.sideToolInPanel)
        model.sideTool = SideTool.HISTORY
        assertTrue(model.sideToolBeside)

        // Room for none: under the terminal, and the sidebar stays.
        for (layout in listOf(AppLayout(700f, 900f), AppLayout.COMPACT)) {
            model.updateLayout(layout)
            assertFalse(model.sideToolsFitBeside)
            for (tool in SideTool.entries) {
                model.sideTool = tool
                assertTrue("$tool", model.sideToolInPanel)
                assertFalse("$tool", model.sideToolBeside)
                assertEquals(if (model.isWide) SidebarSize.FULL else SidebarSize.HIDDEN, model.sidebar)
            }
        }
        // Put away, the terminal takes the panel with it.
        model.hideTerminal()
        assertFalse(model.sideToolInPanel)
    }

    /** Gone to another terminal from its title, the panel stays on the same tool, of the other's host. */
    @Test
    fun thePanelStaysAsAnotherTerminalIsGoneTo() = TestMain.run {
        model.updateLayout(AppLayout.COMPACT)
        val a = open("a")[0]
        val b = open("b")[1]
        model.sideTool = SideTool.FILES
        model.show(a)
        assertSame(a, model.shownSession)
        assertTrue(model.showsFiles)
        model.sideTool = SideTool.DOCKER
        model.show(b)
        assertEquals(SideTool.DOCKER, model.sideTool)

        // Beside the terminals each host has its own, as the desktop keeps them.
        model.updateLayout(WIDE)
        model.sideTool = null
        model.show(a)
        assertEquals(SideTool.DOCKER, model.sideTool)
        model.show(b)
        assertNull(model.sideTool)

        // To connect to another host: the hosts, out from under a narrow window's terminal.
        model.showHosts()
        assertEquals(AppTab.HOSTS, model.tab)
        model.updateLayout(AppLayout.COMPACT)
        model.show(a)
        model.showHosts()
        assertFalse(model.terminalPresented)
        assertEquals(AppTab.HOSTS, model.tab)
    }

    companion object {
        /** A tablet on its side: room for the sidebar, a terminal and its files. */
        val WIDE = AppLayout(1280f, 800f)
    }
}
