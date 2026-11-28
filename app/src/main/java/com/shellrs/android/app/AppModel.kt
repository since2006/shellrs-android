package com.shellrs.android.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.ads.AdsModel
import com.shellrs.android.ads.AdsService
import com.shellrs.android.assistant.AssistantModel
import com.shellrs.android.describe.Describe
import com.shellrs.android.files.FileFolders
import com.shellrs.android.hosts.HostsModel
import com.shellrs.android.hosts.isSsh
import com.shellrs.android.status.StatusModel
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

/** What shows beside a terminal on a wide window, one at a time, as the desktop's right sidebar. */
enum class SideTool(
    /** Its width, in dp. */
    val width: Float,
) {
    FILES(AppLayout.FILES),
    ASSISTANT(AppLayout.ASSISTANT),
}

/** This device's own settings, not synced. */
interface LocalSettings {
    /** The terminals' text size in points; 0 when never set. */
    var fontSize: Float

    /** Whether the app has asked to show notifications, which it does once. */
    var askedForNotifications: Boolean

    /** Whether the files show the hidden ones, whose names start with a dot. */
    var showHidden: Boolean

    /** The public ids of the hosts 状态 shows: this device's choice, not synced. */
    var statusHosts: Set<String>

    /** Whether 状态's cards show the load where the CPU is, the swap for the memory, how busy the disks are for how full. */
    var statusShowsLoad: Boolean
    var statusShowsSwap: Boolean
    var statusShowsDiskBusy: Boolean

    /** Whether AI 助手 is on: 设置 › AI 助手's first switch, off from the factory as on the desktop. */
    var assistantEnabled: Boolean

    /** The model new conversations use: a model service's public id and one of its models; null until chosen. */
    var assistantProvider: String?
    var assistantModel: String?

    /** 批准方式, as the desktop writes it (`ask`, `approve_for_me`, `full_access`); null until chosen. */
    var assistantApproval: String?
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

    /** The ads, as on iOS: one per placement, after Google's consent form where the law asks for it. */
    val ads = AdsModel(adsService, scope)

    /** 状态 first, once it has hosts to show; the hosts until then. */
    var tab by mutableStateOf(if (status.shownHosts.isNotEmpty()) AppTab.STATUS else AppTab.HOSTS)

    /** The host whose details 状态 shows over its list, by its public id. */
    var statusHost by mutableStateOf<String?>(null)

    /** The sync page, over the settings. */
    var showingSync by mutableStateOf(false)

    /** The credentials, over the settings. */
    var showingCredentials by mutableStateOf(false)

    /** 设置 › AI 助手, over the settings. */
    var showingAssistant by mutableStateOf(false)

    /** The copy from shellrs.com updating itself; none from Google Play, nor in the tests. */
    var updates: AppUpdates? = null

    init {
        assistant.onConversationDeleted = { id -> openSessions.forEach { it.assistant?.conversationGone(id) } }
        hosts.onChange = {
            sync.storeChanged()
            status.hostsChanged()
            assistant.reload()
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

    /** Whether a wide window shows its sidebar, as asked; hidden, the page has the width. */
    var sidebarShown by mutableStateOf(true)
        private set

    /**
     * What shows beside each host's terminal on a wide window, while the app runs, as the desktop
     * keeps its right sidebar: a terminal shown shows what its host's showed.
     */
    private var sideTools by mutableStateOf(emptyMap<ULong, SideTool>())

    /** What shows beside the terminal shown; none when nothing does. */
    var sideTool: SideTool?
        get() = shownSession?.let { sideTools[it.host.id] }
        set(value) {
            val host = shownSession?.host?.id ?: return
            sideTools = if (value == null) sideTools - host else sideTools + (host to value)
        }

    /** Whether the files of the terminal shown are shown beside it. */
    var showsFiles: Boolean
        get() = sideTool == SideTool.FILES
        set(value) = show(SideTool.FILES, value)

    /** Whether AI 助手 is shown beside the terminal shown. */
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
                showingCredentials = true
            }
        } else if (!wasWide && isWide) {
            if (terminalPresented) {
                tab = AppTab.TERMINALS
            } else if (tab == AppTab.SETTINGS && showingCredentials) {
                tab = AppTab.CREDENTIALS
                showingCredentials = false
            }
        }
    }

    /** Shows [session] in the place of the list, as a tap on it does. */
    fun show(session: TerminalSession) {
        shownSession = session
        terminalsForward()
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

    /** The tool beside the terminal in sight, if one is. */
    private val toolInSight: SideTool?
        get() = sideTool?.takeIf { terminalShown }

    /** Whether the sidebar is in sight: put away for the tool beside the terminal where there is no room for both. */
    val sidebarVisible: Boolean
        get() = layout.showsSidebar(sidebarShown, toolInSight?.width)

    /** Whether the tool beside the terminal takes the whole window: the two do not fit side by side. */
    val sideToolCoversTerminal: Boolean
        get() = toolInSight?.let { !layout.fitsBesideTerminal(it.width) } ?: false

    /** Whether the files take the whole window: a terminal and its files do not fit side by side. */
    val filesCoverTerminal: Boolean
        get() = showsFiles && sideToolCoversTerminal

    /** The sidebar, shown or put away. Shown where there is no room for it beside the tool shown, the tool goes. */
    fun setSidebarVisible(visible: Boolean) {
        // Making room for the tool is for now, not a change of mind.
        val beside = toolInSight
        if (beside != null && !layout.fitsThreeColumns(beside.width)) {
            if (!visible) {
                return
            }
            sideTool = null
        }
        sidebarShown = visible
    }

    /** The files beside the terminal shown on a wide window. */
    fun toggleFiles() = toggle(SideTool.FILES)

    /** AI 助手 beside the terminal shown on a wide window. */
    fun toggleAssistant() = toggle(SideTool.ASSISTANT)

    private fun toggle(tool: SideTool) {
        if (isWide && terminalShown) {
            show(tool, sideTool != tool)
        }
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

    /** Opens a terminal on [host], as a tap on it in the hosts does; [failed] says why not. */
    fun openTerminal(host: Host, failed: (String) -> Unit) {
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

    /** Opens the sync page on what sync waits for the user to settle. */
    fun reviewSync() {
        tab = AppTab.SETTINGS
        showingSync = true
        sync.reviewRequested = true
    }

    /** Opens 设置 › AI 助手, as the panel beside a terminal does to set it up: a narrow window puts the terminal away first. */
    fun openAssistantSettings() {
        if (!isWide) {
            hideTerminal()
        }
        tab = AppTab.SETTINGS
        showingAssistant = true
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
