package com.shellrs.android.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.core.Host
import com.shellrs.core.HistoryEntry
import com.shellrs.core.HistoryReading
import com.shellrs.core.HostStore
import com.shellrs.core.SshException
import com.shellrs.core.historyCommand
import com.shellrs.core.parseHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 历史命令 beside a terminal: the commands the login's shell (bash, zsh or fish) kept in its
 * history file on the host, read with the desktop's command on a channel of the terminal's own
 * connection ([exec]), as the desktop's right sidebar reads them. The file read is the one the
 * user picked when the host has several, kept with the host and synced; else the one the core
 * finds.
 *
 * It reads once opened and on 刷新, not by itself; a terminal that connects again reads again if
 * the last reading failed. Its state changes on [scope]'s thread, the main one in the app.
 */
class HistoryModel(
    private val host: Host,
    private val store: HostStore,
    private val exec: suspend (String) -> ByteArray,
    private val scope: CoroutineScope,
) {
    sealed interface State {
        data object Reading : State

        data class Read(val history: HistoryReading.History) : State

        /** No history file, or not one the login can read. */
        data object Missing : State

        /** Not bash, zsh or fish, or no `sh` there. */
        data object Unsupported : State

        data object NotConnected : State

        /** Why it could not be read, in words. */
        data class Failed(val reason: String) : State
    }

    var state by mutableStateOf<State>(State.Reading)
        private set

    /** What the search box holds: every word of it, in any case, is in a command shown. */
    var query by mutableStateOf("")

    /** What picking a file could not keep, until the user has seen it. */
    var problem by mutableStateOf<String?>(null)

    private var reading: Job? = null

    init {
        read()
    }

    /** The commands the search lets through, the newest first. */
    val shown: List<HistoryEntry>
        get() {
            val history = (state as? State.Read)?.history ?: return emptyList()
            return history.entries.filter { matches(it.command, query) }
        }

    /** Reads the history again, from the file picked if there is one. */
    fun read() {
        reading?.cancel()
        state = State.Reading
        val command = historyCommand(store.historyFile(host.id))
        reading = scope.launch {
            state = try {
                val output = exec(command)
                // A long file is some hundreds of KB to read.
                when (val parsed = withContext(Dispatchers.Default) { parseHistory(output) }) {
                    is HistoryReading.History -> State.Read(parsed)
                    is HistoryReading.Missing -> State.Missing
                    is HistoryReading.Unsupported -> State.Unsupported
                }
            } catch (e: SshException.NotConnected) {
                State.NotConnected
            } catch (e: SshException) {
                State.Failed(Describe.ssh(e))
            }
        }
    }

    /** Reads [file] from now on, one of those the host has; kept with the host and synced. */
    fun pick(file: String) {
        try {
            store.setHistoryFile(host.id, file)
        } catch (e: Exception) {
            problem = Describe.store(e)
            return
        }
        read()
    }

    /** The terminal connected again: a reading that could not be made is made now. */
    fun terminalConnected() {
        if (state is State.NotConnected || state is State.Failed) {
            read()
        }
    }

    companion object {
        /** Whether [command] holds every word of [query], regardless of case, as the desktop searches. */
        fun matches(command: String, query: String): Boolean {
            val words = query.split(Regex("\\s+")).filter { it.isNotEmpty() }
            return words.all { command.contains(it, ignoreCase = true) }
        }

        /** 「3 分钟前 · 执行 5 次」, or without a time 「执行 5 次」, at [now] in seconds since 1970. */
        fun summary(entry: HistoryEntry, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
            // 「Ran once」 has no number for the plural's others to share.
            val runs = if (entry.runs == 1u) Words.get(R.string.history_ran_once) else Words.count(R.plurals.history_runs, entry.runs.toInt())
            val at = entry.lastRun ?: return runs
            return Words.get(R.string.history_summary, whenRan(at, now, zone), runs)
        }

        /** How long ago [at] was: 「刚刚」, 「5 分钟前」, 「3 小时前」, 「2 天前」, and further back the day. */
        fun whenRan(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
            val minute = 60L
            val hour = 60 * minute
            val day = 24 * hour
            // A host whose clock runs ahead says its commands ran in the future.
            val ago = now - at
            return when {
                ago < minute -> Words.get(R.string.history_just_now)
                ago < hour -> Words.count(R.plurals.history_minutes_ago, (ago / minute).toInt())
                ago < day -> Words.count(R.plurals.history_hours_ago, (ago / hour).toInt())
                ago <= 30 * day -> Words.count(R.plurals.history_days_ago, (ago / day).toInt())
                else -> DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochSecond(at).atZone(zone))
            }
        }

        /** A command of several lines on one, its line breaks as 「↵」, as the desktop lists it. */
        fun oneLine(command: String): String = command.replace("\n", " ↵ ")
    }
}
