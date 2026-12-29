package com.shellrs.android.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.ads.AdsModel
import com.shellrs.android.ads.AdsService
import com.shellrs.android.assistant.AssistantModel
import com.shellrs.android.credentials.CredentialsPage
import com.shellrs.android.describe.Describe
import com.shellrs.android.files.FileFolders
import com.shellrs.android.hosts.HostsModel
import com.shellrs.android.hosts.HostsPage
import com.shellrs.android.hosts.isSsh
import com.shellrs.android.snippets.SnippetsModel
import com.shellrs.android.status.StatusModel
import com.shellrs.android.status.StatusRoute
import com.shellrs.android.sync.SyncModel
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.core.Core
import com.shellrs.core.Host
import com.shellrs.core.StoreException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * What the window shows: a narrow one's tabs, or the page chosen in the sidebar of a wide one, as
 * an admin console's menu. A narrow window has no tab for the credentials: they are in its settings.
 */
enum class AppTab {
    STATUS,
    HOSTS,

    /** The terminals open, one of them shown in their place until 收起; on a wide window the hosts connected lately while none is open. */
    TERMINALS,

    /** A wide window's only. */
    CREDENTIALS,
    SETTINGS,
}

/**
 * The tools of a terminal, as the desktop's right sidebar has them and in its order, one at a time:
 * beside the terminal where the window has room for both, else in a panel drawn up from under it.
 */
enum class SideTool(
    /** What the desktop calls it in its settings (`sidebar_tools`), never changed once released. */
    val key: String,
    /** Its width beside a terminal, in dp. */
    val width: Float,
    /** A tap in it types into the terminal: its panel opens half up, what is typed in sight above. */
    val types: Boolean = false,
    /** Whether it is offered until 设置 › 侧栏功能 says otherwise; few hosts have a GPU. */
    val shownAtFirst: Boolean = true,
) {
    SNIPPETS("snippets", AppLayout.FILES, types = true),
    HISTORY("history", AppLayout.FILES, types = true),
    FILES("files", AppLayout.FILES),
    ASSISTANT("assistant", AppLayout.ASSISTANT),
    TMUX("tmux", AppLayout.FILES, types = true),
    DOCKER("docker", AppLayout.FILES),
    SERVICES("services", AppLayout.FILES),
    PROCESSES("processes", AppLayout.FILES),
    CONNECTIONS("connections", AppLayout.FILES),
    MONITOR("monitor", AppLayout.FILES),
    GPU("gpu", AppLayout.FILES, shownAtFirst = false),
    ;

    companion object {
        /** The keys of those not offered at first, as on the desktop. */
        val hiddenAtFirst: Set<String> = entries.filterNot { it.shownAtFirst }.map { it.key }.toSet()

        fun of(key: String): SideTool? = entries.firstOrNull { it.key == key }
    }
}

/** The pages of the settings; a [wide] window's own are on the settings themselves in a narrow one. */
enum class SettingsRoute(val wide: Boolean = false) {
    APPEARANCE(wide = true),
    TERMINAL(wide = true),
    SIDE_TOOLS,

    /** A narrow window's: a wide one has them in its sidebar. */
    CREDENTIALS,
    SYNC,
    ASSISTANT,
    ABOUT(wide = true),
}

/** Light or dark, as the system has it or as chosen here. */
enum class Appearance {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    val isDark: Boolean
        @Composable get() = this == DARK || (this == SYSTEM && isSystemInDarkTheme())
}

/** This device's own settings, not synced. */
interface LocalSettings {
    /** The terminals' text size in points; 0 when never set. */
    var fontSize: Float

    /** 设置 › 外观. */
    var appearance: Appearance

    /** Whether the app has asked to show notifications, which it does once. */
    var askedForNotifications: Boolean

    /** Whether the files show the hidden ones, whose names start with a dot. */
    var showHidden: Boolean

    /** The public ids of the hosts 状态 shows: this device's choice, not synced. */
    var statusHosts: Set<String>

    /** Whether 状态's rings are turned to their other side: the load where the CPU is, the swap for the memory, how busy the disks are for how full. */
    var statusTurned: Boolean

    /** Whether AI 助手 is on: 设置 › AI 助手's first switch, off from the factory as on the desktop. */
    var assistantEnabled: Boolean

    /** The model new conversations use: a model service's public id and one of its models; null until chosen. */
    var assistantProvider: String?
    var assistantModel: String?

    /** 批准方式, as the desktop writes it (`ask`, `approve_for_me`, `full_access`); null until chosen. */
    var assistantApproval: String?

    /** 设置 › 侧栏功能: the tools' order, by [SideTool.key]; empty for the desktop's. */
    var sideToolOrder: List<String>

    /** 设置 › 侧栏功能: the tools not offered, by [SideTool.key]; null for [SideTool.hiddenAtFirst]. */
    var hiddenSideTools: Set<String>?
}

/**
 * What the app holds while it runs: the core, the saved hosts, sync and the terminals open. Its
 * state changes on [scope]'s thread, the main one in the app.
 */
class AppModel(
    val core: Core,
    private val settings: LocalSettings,
    val scope: CoroutineScope,
    /** Where files go on this device. */
    val folders: FileFolders,
    /** What the other devices call this one in sync. */
    deviceName: String,
    /** Keeps the app running in the background for sync's last round: see [SyncModel]. */
    holdForSync: () -> Unit = {},
    /** AdMob, after its consent form; none in the tests, nor in a build without ads. */
    adsService: AdsService? = null,
) {
    val hosts = HostsModel(core.store(), scope)
    val sync = SyncModel(core.sync(), deviceName, scope, holdForSync)

    /** 状态's hosts and their monitors. Its connections are not terminals: they never keep the app running. */
    val status = StatusModel(core, hosts, settings, scope)

    /** AI 助手: the model services and this device's choices. */
    val assistant = AssistantModel(core, hosts.store, settings, scope)

    /** 命令片段, the desktop's and synced with it. */
    val snippets = SnippetsModel(hosts.store)

    /** The ads, as on iOS: one per placement, after Google's consent form where the law asks for it. */
    val ads = AdsModel(adsService, scope)

    /** 状态 first, once it has hosts to show; the hosts until then. */
    var tab by mutableStateOf(if (status.shownHosts.isNotEmpty()) AppTab.STATUS else AppTab.HOSTS)

    /** Goes up as the tab shown is tapped again, which takes its page back to the top. */
    var tabAgain by mutableIntStateOf(0)
        private set

    /** A tab or a page of the sidebar tapped. */
    fun choose(tab: AppTab) {
        if (tab == this.tab) {
            tabAgain++
        } else {
            this.tab = tab
        }
    }

    /** Whether a narrow window shows its tabs: under each page, not under one that is over another. */
    val tabsShown: Boolean
        get() = !isWide && when (tab) {
            AppTab.STATUS -> statusPath.isEmpty()
            AppTab.HOSTS -> hostsPage.forms.form == null
            AppTab.SETTINGS -> settingsRoute == null
            else -> true
        }

    /** What 状态 shows over its list, one page over another. */
    val statusPath = mutableStateListOf<StatusRoute>()

    val hostsPage = HostsPage()
    val credentialsPage = CredentialsPage()

    /** The page of the settings shown: over them, or beside them where a wide window has the room; null for them alone. */
    var settingsRoute by mutableStateOf<SettingsRoute?>(null)

    /** The form open over a page of the settings: a model service, a step of setting sync up. */
    val settingsForms = FormSlot()

    /** The forms open in a terminal's tools: a snippet or a category, and a model service. */
    val snippetForms = FormSlot()
    val assistantForms = FormSlot()

    /** Goes to [route] of the settings and does [then], from the form open in them if there is one: it may ask first. */
    fun openSettings(route: SettingsRoute, then: () -> Unit = {}) {
        tab = AppTab.SETTINGS
        settingsForms.leave {
            settingsRoute = route
            then()
        }
    }

    private var look by mutableStateOf(settings.appearance)

    /** 设置 › 外观, this device's own. The terminals are dark in each. */
    var appearance: Appearance
        get() = look
        set(value) {
            look = value
            settings.appearance = value
        }

    /** The copy from shellrs.com updating itself; none from Google Play, nor in the tests. */
    var updates: AppUpdates? = null

    init {
        assistant.onConversationDeleted = { id -> openSessions.forEach { it.assistant?.conversationGone(id) } }
        hosts.onChange = {
            sync.storeChanged()
            status.hostsChanged()
            assistant.reload()
            snippets.reload()
        }
    }

    private val openSessions = mutableStateListOf<TerminalSession>()

    /** The terminals open, oldest first. */
    val sessions: List<TerminalSession>
        get() = openSessions

    private var chosen by mutableStateOf<TerminalSession?>(null)

    /**
     * The terminal chosen last: over the tabs of a narrow window, in the place of the list on a wide
     * window's terminals' page.
     */
    var shownSession: TerminalSession?
        get() = chosen
        set(value) {
            if (value !== chosen) {
                chosen = value
                terminalPresented = value != null
                // A wide window shows it on its terminals' page.
                if (isWide && value != null) {
                    tab = AppTab.TERMINALS
                }
            }
        }

    /** Whether the terminal chosen is shown rather than the list of them, in either layout. The choice survives 收起 and changes of layout. */
    var terminalPresented by mutableStateOf(false)

    /** The window's room, measured by the root screen. */
    var layout by mutableStateOf(AppLayout.COMPACT)
        private set

    /** Whether the window has been measured: the first time, a wide one opens on its terminals. */
    private var laidOut = false

    /** Whether the window is a wide one: a sidebar and the page chosen in it beside, rather than the phone's tabs. */
    val isWide: Boolean
        get() = layout.isWide

    /** Whether a wide window's sidebar has the pages' names, as the user has it, or their icons alone. */
    var sidebarFull by mutableStateOf(true)
        private set

    /**
     * The tool each host's terminals show, while the app runs, as the desktop keeps its right
     * sidebar: a terminal shown shows what its host's showed.
     */
    private var sideTools by mutableStateOf(emptyMap<ULong, SideTool>())

    /** The tool each host showed last, to open on again. */
    private var lastSideTools by mutableStateOf(emptyMap<ULong, SideTool>())

    /** The tool of the terminal shown; none when none is open. */
    var sideTool: SideTool?
        get() = shownSession?.let { sideTools[it.host.id] }
        set(value) {
            val host = shownSession?.host?.id ?: return
            sideTools = if (value == null) sideTools - host else sideTools + (host to value)
            if (value != null) {
                lastSideTools = lastSideTools + (host to value)
            }
        }

    private var toolOrder by mutableStateOf(settings.sideToolOrder)
    private var hiddenTools by mutableStateOf(settings.hiddenSideTools ?: SideTool.hiddenAtFirst)

    /** Every tool in the order 设置 › 侧栏功能 gives them: the keys it keeps, unknown ones ignored, the rest after in the desktop's order. */
    val orderedSideTools: List<SideTool>
        get() = (toolOrder.mapNotNull(SideTool::of) + SideTool.entries).distinct()

    /** The tools a terminal offers, in their order. */
    val sideToolsShown: List<SideTool>
        get() = orderedSideTools.filter { it.key !in hiddenTools }

    fun isSideToolShown(tool: SideTool): Boolean = tool.key !in hiddenTools

    /** Offers [tool] with the terminals or not; one put away while it is open goes. */
    fun setSideToolShown(tool: SideTool, shown: Boolean) {
        hiddenTools = if (shown) hiddenTools - tool.key else hiddenTools + tool.key
        keepHiddenTools()
        if (!shown) {
            sideTools = sideTools.filterValues { it != tool }
        }
    }

    /** Moves [tool] to [index] among them all, as 设置 › 侧栏功能 orders them. */
    fun moveSideTool(tool: SideTool, index: Int) {
        val order = orderedSideTools.toMutableList()
        order.remove(tool)
        order.add(index.coerceIn(0, order.size), tool)
        // The desktop's own order is no choice of the user's.
        toolOrder = if (order == SideTool.entries) emptyList() else order.map { it.key }
        settings.sideToolOrder = toolOrder
    }

    /** Whether 侧栏功能 is as it came: the desktop's tools, in its order. */
    val sideToolsAreDefault: Boolean
        get() = orderedSideTools == SideTool.entries && hiddenTools == SideTool.hiddenAtFirst

    fun resetSideTools() {
        toolOrder = emptyList()
        hiddenTools = SideTool.hiddenAtFirst
        settings.sideToolOrder = toolOrder
        keepHiddenTools()
    }

    private fun keepHiddenTools() {
        // As it came is no choice of the user's.
        settings.hiddenSideTools = hiddenTools.takeIf { it != SideTool.hiddenAtFirst }
    }

    /** Whether the files of the terminal shown are shown. */
    var showsFiles: Boolean
        get() = sideTool == SideTool.FILES
        set(value) = show(SideTool.FILES, value)

    /** Whether AI 助手 is shown with the terminal shown. */
    var showsAssistant: Boolean
        get() = sideTool == SideTool.ASSISTANT
        set(value) = show(SideTool.ASSISTANT, value)

    private fun show(tool: SideTool, shown: Boolean) {
        if (shown) {
            sideTool = tool
        } else if (sideTool == tool) {
            sideTool = null
        }
    }

    /** The window measured: wide or narrow, the page stays the same one. */
    fun updateLayout(layout: AppLayout) {
        val wasWide = isWide
        val first = !laidOut
        laidOut = true
        this.layout = layout
        if (first && isWide) {
            // As the desktop's start page: the hosts connected lately.
            tab = AppTab.TERMINALS
        } else if (wasWide && !isWide) {
            // The terminal over the tabs only if it was the page shown.
            terminalPresented = terminalPresented && shownSession != null && tab == AppTab.TERMINALS
            if (tab == AppTab.CREDENTIALS) {
                tab = AppTab.SETTINGS
                settingsRoute = SettingsRoute.CREDENTIALS
            } else if (settingsRoute?.wide == true) {
                // A narrow window has these on the settings themselves.
                settingsRoute = null
            }
        } else if (!wasWide && isWide) {
            if (terminalPresented) {
                tab = AppTab.TERMINALS
            } else if (settingsRoute == SettingsRoute.CREDENTIALS) {
                settingsRoute = null
                if (tab == AppTab.SETTINGS) {
                    tab = AppTab.CREDENTIALS
                }
            }
        }
    }

    /**
     * Shows [session]: in the place of the list, as a tap on it does, or of another terminal, from
     * that one's title. The panel under that one stays, on the same tool of this one's host.
     * Connected, and not the one in sight already, it is typed into straight away.
     */
    fun show(session: TerminalSession) {
        if (session.state == TerminalSession.State.Connected && !(terminalShown && shownSession === session)) {
            session.wantsKeyboard = true
        }
        val panel = sideTool.takeIf { sideToolInPanel }
        shownSession = session
        terminalsForward()
        if (panel != null) {
            sideTool = panel
        }
    }

    /** 收起: back to the list, the terminal still chosen and connected. */
    fun hideTerminal() {
        terminalPresented = false
    }

    /** Whether the terminal chosen is in sight: over a narrow window's tabs, or on a wide window's terminals' page. */
    val terminalShown: Boolean
        get() = shownSession != null && terminalPresented && (!isWide || tab == AppTab.TERMINALS)

    /** Whether the terminal covers the tabs, as on a narrow window: the pages under it are not in sight. */
    val terminalCoversTabs: Boolean
        get() = !isWide && terminalShown

    /** The tool of the terminal in sight, if it shows one. */
    private val toolInSight: SideTool?
        get() = sideTool?.takeIf { terminalShown }

    /** What of the sidebar is in sight: less than asked for where the tool beside the terminal needs the room. */
    val sidebar: SidebarSize
        get() = layout.sidebar(sidebarFull, toolInSight?.takeIf { sideToolBeside }?.width)

    /** How wide a list is with the details of what is chosen beside it; null where those take the list's place. */
    val listBesideDetail: Float?
        get() = layout.listBesideDetail(sidebar)

    /** Whether the window has room for a tool beside the terminal. */
    val sideToolsFitBeside: Boolean
        get() = isWide && layout.fitsBesideTerminal(AppLayout.FILES)

    /** Whether the tool shown is beside the terminal, with room for both. */
    val sideToolBeside: Boolean
        get() = toolInSight?.let { isWide && layout.fitsBesideTerminal(it.width) } ?: false

    /** Whether the tool shown is in the panel drawn up from under the terminal: the two do not fit side by side. */
    val sideToolInPanel: Boolean
        get() = toolInSight != null && !sideToolBeside

    /** The sidebar in full, or its icons alone. In full where the tool shown leaves no room for that, the tool goes. */
    fun expandSidebar(full: Boolean) {
        sidebarFull = full
        if (full && sidebar != SidebarSize.FULL) {
            sideTool = null
        }
    }

    /** The files of the terminal shown. */
    fun toggleFiles() = toggle(SideTool.FILES)

    /** AI 助手 of the terminal shown. */
    fun toggleAssistant() = toggle(SideTool.ASSISTANT)

    /** [tool] of the terminal shown, or put away if it is the one there. */
    fun toggle(tool: SideTool) {
        if (terminalShown) {
            show(tool, sideTool != tool)
        }
    }

    /** The terminal's 工具 button: the tools put away, or shown on the one its host showed last, else the first. */
    fun toggleSideTools() {
        if (!terminalShown) {
            return
        }
        if (sideTool != null) {
            sideTool = null
            return
        }
        val shown = sideToolsShown
        val last = shownSession?.let { lastSideTools[it.host.id] }
        sideTool = last?.takeIf { it in shown } ?: shown.firstOrNull()
    }

    /** A terminal chosen is shown, even the one chosen already: over a narrow window's tabs, on a wide window's terminals' page. */
    private fun terminalsForward() {
        if (shownSession == null) {
            return
        }
        terminalPresented = true
        if (isWide) {
            tab = AppTab.TERMINALS
        }
    }

    private var size by mutableFloatStateOf(settings.fontSize.takeIf { it in FONT_SIZES } ?: DEFAULT_FONT_SIZE)

    /** The terminals' text size in points, the same in all of them; this device's own, not synced. */
    var fontSize: Float
        get() = size
        set(value) {
            val clamped = value.coerceIn(FONT_SIZES)
            if (clamped != size) {
                size = clamped
                settings.fontSize = clamped
            }
        }

    private var hidden by mutableStateOf(settings.showHidden)

    /** Whether the files show the hidden ones; this device's own, as the text size is. */
    var showHidden: Boolean
        get() = hidden
        set(value) {
            hidden = value
            settings.showHidden = value
        }

    /** The terminals connected or connecting: while there are any, the app stays alive. */
    val liveSessions: Int
        get() = openSessions.count { !it.isClosed }

    /** Whether a terminal's files are being transferred, which the notification says. */
    val transferring: Boolean
        get() = openSessions.any { it.files?.busy == true }

    /** Opens a terminal on [host] and shows it. Only SSH connects here: a Telnet host fails. */
    fun connect(host: Host) {
        if (!host.isSsh) {
            throw StoreException.NotSsh()
        }
        val session = TerminalSession(host, core, scope)
        session.onClose = { close(session) }
        openSessions += session
        show(session)
        session.start()
    }

    /** Whether the settings have something waiting for the user: sync to settle, a newer version. */
    val settingsAttention: Boolean
        get() = sync.attention != null || updates?.attention == true

    /** The host a terminal is wanted on that has some open already, until the user chose one of them or another. */
    var askingToOpen by mutableStateOf<Host?>(null)

    /** The terminals open on [host], the disconnected ones too, in the list's order. */
    fun sessionsOn(host: Host): List<TerminalSession> = openSessions.filter { it.host.id == host.id }

    /**
     * Opens a terminal on [host], as a tap on it in the hosts does; [failed] says why not. One with
     * terminals open already asks first, through [askingToOpen].
     */
    fun openTerminal(host: Host, failed: (String) -> Unit) {
        if (host.isSsh && sessionsOn(host).isNotEmpty()) {
            askingToOpen = host
            return
        }
        try {
            connect(host)
        } catch (e: Exception) {
            failed(Describe.store(e))
        }
    }

    /** The app started or came back to the foreground: the connections may have died while it was away, and sync may be due. */
    fun cameForward() {
        checkAlive()
        sync.cameForward()
        status.cameForward()
        updates?.cameForward()
        ads.cameForward()
    }

    /** Gone to the background: sync's last round, and 状态 stops looking. */
    fun wentToBackground() {
        sync.goingToBackground()
        status.wentToBackground()
    }

    /** The hosts, to connect to another from a terminal: a narrow window puts the terminal away first. */
    fun showHosts() {
        if (!isWide) {
            hideTerminal()
        }
        tab = AppTab.HOSTS
    }

    /** Shows what [host] is on a wide window's hosts, as from the credential it uses. */
    fun showHost(host: Host) {
        tab = AppTab.HOSTS
        hostsPage.forms.leave { hostsPage.chosen = host.id }
    }

    /** Opens the sync page on what sync waits for the user to settle. */
    fun reviewSync() {
        openSettings(SettingsRoute.SYNC) { sync.reviewRequested = true }
    }

    /** Opens 设置 › AI 助手, as the panel beside a terminal does to set it up: a narrow window puts the terminal away first. */
    fun openAssistantSettings() {
        if (!isWide) {
            hideTerminal()
        }
        openSettings(SettingsRoute.ASSISTANT)
    }

    /** Asks each terminal's server whether the connection still stands, as after a network change. */
    fun checkAlive() {
        for (session in openSessions.toList()) {
            scope.launch { session.checkAlive() }
        }
    }

    /** Ends [session] and forgets it. Closing the terminal shown goes back to the list, in either layout. */
    fun close(session: TerminalSession) {
        if (!openSessions.remove(session)) {
            return
        }
        session.files?.end()
        session.assistant?.end()
        session.disconnect()
        if (shownSession === session) {
            shownSession = null
        }
    }

    /** Ends every terminal's connection, from the notification; their screens stay. */
    fun disconnectAll() {
        for (session in openSessions) {
            session.disconnect()
        }
    }

    /** A point bigger or smaller, within the range: pinching the terminal. */
    fun biggerText() {
        fontSize += 1
    }

    fun smallerText() {
        fontSize -= 1
    }

    companion object {
        /** The desktop's default text size and range. */
        const val DEFAULT_FONT_SIZE = 13f
        val FONT_SIZES = 10f..28f
    }
}
