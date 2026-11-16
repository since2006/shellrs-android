package com.shellrs.android.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

/** The app's tabs. The credentials have none: they are in the settings. */
enum class AppTab {
    STATUS,
    HOSTS,
    TERMINALS,
    SETTINGS,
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
) {
    val hosts = HostsModel(core.store(), scope)
    val sync = SyncModel(core.sync(), deviceName, scope, holdForSync)

    /** 状态's hosts and their monitors. Its connections are not terminals: they never keep the app running. */
    val status = StatusModel(core, hosts, settings, scope)

    /** 状态 first, once it has hosts to show; the hosts until then. */
    var tab by mutableStateOf(if (status.shownHosts.isNotEmpty()) AppTab.STATUS else AppTab.HOSTS)

    /** The host whose details 状态 shows over its list, by its public id. */
    var statusHost by mutableStateOf<String?>(null)

    /** The sync page, over the settings. */
    var showingSync by mutableStateOf(false)

    /** The credentials, over the settings. */
    var showingCredentials by mutableStateOf(false)

    init {
        hosts.onChange = {
            sync.storeChanged()
            status.hostsChanged()
        }
    }

    private val openSessions = mutableStateListOf<TerminalSession>()

    /** The terminals open, oldest first. */
    val sessions: List<TerminalSession>
        get() = openSessions

    /** The terminal shown over everything else, if any. */
    var shownSession by mutableStateOf<TerminalSession?>(null)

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
        shownSession = session
        session.start()
    }

    /** The app started or came back to the foreground: the connections may have died while it was away, and sync may be due. */
    fun cameForward() {
        checkAlive()
        sync.cameForward()
        status.cameForward()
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

    /** Asks each terminal's server whether the connection still stands, as after a network change. */
    fun checkAlive() {
        for (session in openSessions.toList()) {
            scope.launch { session.checkAlive() }
        }
    }

    /** Ends [session] and forgets it; the terminal shown goes back to the list. */
    fun close(session: TerminalSession) {
        if (!openSessions.remove(session)) {
            return
        }
        session.files?.end()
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
