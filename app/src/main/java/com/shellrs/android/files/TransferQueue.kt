package com.shellrs.android.files

import androidx.compose.runtime.mutableStateListOf
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.core.TransferDetail
import com.shellrs.core.TransferDirection
import com.shellrs.core.TransferOutcome
import com.shellrs.core.TransferPhase
import com.shellrs.core.TransferProgress
import java.io.File

/** What a batch copies, as the user asked for it. */
sealed interface TransferJob {
    /**
     * Local files into a remote folder. [staging] holds the copies the app made of what the user
     * picked, and goes once the batch is over.
     */
    data class Upload(val sources: List<File>, val destination: String, val staging: File) : TransferJob

    /**
     * Remote files and folders into a local folder. A [preview] brings one file down into
     * 已下载的文件 to look at, and shows it once there.
     */
    data class Download(val sources: List<String>, val destination: File, val preview: Boolean) : TransferJob

    val direction: TransferDirection
        get() = when (this) {
            is Upload -> TransferDirection.UPLOAD
            is Download -> TransferDirection.DOWNLOAD
        }

    /** Bringing a file down to look at: given up rather than stopped, as it is wanted now or not at all. */
    val isPreview: Boolean
        get() = this is Download && preview

    /** The one item by name, or how many there are. */
    val title: String
        get() {
            val names = when (this) {
                is Upload -> sources.map { it.name }
                is Download -> sources.map(RemotePath::name)
            }
            return names.singleOrNull() ?: Words.count(R.plurals.transfer_items, names.size)
        }

    /** Where the items go, in words. */
    val target: String
        get() = when (this) {
            is Upload -> destination
            is Download -> Words.get(R.string.downloads_title)
        }
}

/** Why a batch left the queue before it was done. */
sealed interface Removal {
    /** 移出队列 after it stopped. */
    data object TakenOff : Removal

    /** 丢弃续传进度. */
    data object Discarded : Removal

    /** It could not be handed to the engine. */
    data class NotStarted(val reason: String) : Removal
}

/** A batch in the queue. */
data class TransferEntry(
    val id: Int,
    val job: TransferJob,
    val started: Boolean = false,
    val removal: Removal? = null,
    /** The engine's last word on this batch. */
    val progress: TransferProgress? = null,
) {
    /** Where a batch stands. */
    enum class State {
        /** Waiting its turn. */
        PENDING,

        /** Handed to the engine: scanning, transferring, waiting on a question or reconnecting. */
        ACTIVE,

        /**
         * Stopped with its progress kept. It holds the head of the queue until the user resumes
         * it, discards it or takes it off.
         */
        STOPPED,

        /** Done, some items perhaps skipped or failed. */
        DONE,

        /** Taken off after it stopped, its progress discarded, or never started. */
        REMOVED,
        ;

        val isFinished: Boolean
            get() = this == DONE || this == REMOVED
    }

    val state: State
        get() = when {
            removal != null -> State.REMOVED
            progress == null && !started -> State.PENDING
            progress?.phase == TransferPhase.STOPPED -> State.STOPPED
            progress?.phase == TransferPhase.COMPLETED -> State.DONE
            else -> State.ACTIVE
        }

    /** Where it stands in words, for everything but a running transfer's bar, which shows the percentage beside it. */
    val status: String
        get() = when (state) {
            State.PENDING -> Words.get(R.string.transfer_pending)
            State.ACTIVE -> when (progress?.phase) {
                null, TransferPhase.SCANNING -> Words.get(R.string.transfer_scanning)
                TransferPhase.WAITING -> Words.get(R.string.transfer_waiting)
                TransferPhase.RECONNECTING ->
                    progress.note?.let(Describe::firstLink) ?: Words.get(R.string.transfer_reconnecting)
                else -> percent(progress.fraction)
            }
            State.STOPPED -> Words.get(R.string.transfer_stopped)
            State.DONE -> {
                val failed = progress?.failed?.toInt() ?: 0
                if (failed == 0) Words.get(R.string.transfer_done) else Words.count(R.plurals.transfer_partly_failed, failed)
            }
            State.REMOVED -> when (removal) {
                Removal.Discarded -> Words.get(R.string.transfer_discarded)
                is Removal.NotStarted -> Words.get(R.string.transfer_not_started, removal.reason)
                Removal.TakenOff, null -> Words.get(R.string.transfer_taken_off)
            }
        }

    /** How each item of several ended, those that failed first, once the batch is not under way: of a single one, the batch says it all. */
    val items: List<TransferDetail> by lazy {
        val details = progress?.details.orEmpty()
        if (state == State.ACTIVE || details.size < 2) emptyList() else details.sortedByDescending { it.outcome }
    }

    /** Why nothing of it was copied: what its first item failed for, or why it could not start. */
    val failure: String?
        get() {
            if (removal is Removal.NotStarted) {
                return status
            }
            val ended = progress?.takeIf { state == State.DONE } ?: return null
            if (ended.failed == 0uL || ended.succeeded + ended.skipped > 0uL) {
                return null
            }
            return ended.details.firstOrNull { it.outcome == TransferOutcome.FAILED }?.reason?.let(Describe::failure) ?: status
        }

    companion object {
        /** `0.294` as 「29%」. */
        fun percent(fraction: Float): String = "${(fraction.coerceIn(0f, 1f) * 100).toInt()}%"
    }
}

/**
 * The transfers of an SFTP session, as WinSCP and the desktop keep them: batches waiting their
 * turn, the one being transferred, and the ones that have ended. The engine runs one batch at a
 * time and knows nothing of what waits behind it.
 */
class TransferQueue {
    private val list = mutableStateListOf<TransferEntry>()
    private var nextId = 0

    val entries: List<TransferEntry>
        get() = list

    fun push(job: TransferJob): Int {
        nextId += 1
        list += TransferEntry(nextId, job)
        return nextId
    }

    /** The batch the engine has: running, or stopped and kept for 继续. */
    val head: TransferEntry?
        get() = headIndex?.let { list[it] }

    private val headIndex: Int?
        get() = list.indexOfFirst { it.state == TransferEntry.State.ACTIVE || it.state == TransferEntry.State.STOPPED }
            .takeIf { it >= 0 }

    /** The next batch to hand the engine, now marked as started: the first one waiting, unless another still holds the head. */
    fun startNext(): TransferEntry? {
        if (headIndex != null) {
            return null
        }
        val index = list.indexOfFirst { it.state == TransferEntry.State.PENDING }.takeIf { it >= 0 } ?: return null
        list[index] = list[index].copy(started = true)
        return list[index]
    }

    /** The engine reports on the batch it has, which is the head. A report with no head, such as the empty one after 丢弃续传进度, is dropped. */
    fun onProgress(progress: TransferProgress) {
        headIndex?.let { list[it] = list[it].copy(progress = progress) }
    }

    /** The head leaves the queue: it could not be handed over, or its progress is being discarded. */
    fun abandonHead(why: Removal) {
        headIndex?.let { list[it] = list[it].copy(removal = why) }
    }

    /** A running head the engine went away under stops, as the engine would have stopped it. */
    fun stopHead() {
        val index = headIndex ?: return
        val entry = list[index]
        if (entry.state != TransferEntry.State.ACTIVE) {
            return
        }
        val progress = entry.progress ?: TransferProgress(
            direction = entry.job.direction, phase = TransferPhase.STOPPED, current = "",
            completedBytes = 0u, totalBytes = 0u, total = 0u, succeeded = 0u, skipped = 0u, failed = 0u,
            deleted = 0u, bytesPerSecond = 0u, fraction = 0f, remainingSeconds = null,
            elapsedSeconds = 0u, note = null, details = emptyList(),
        )
        list[index] = entry.copy(
            progress = progress.copy(phase = TransferPhase.STOPPED, bytesPerSecond = 0u, remainingSeconds = null),
        )
    }

    /** A stopped head handed to an engine that does not have it starts over: the engine finds what it had done and asks to resume it. */
    fun restartHead() {
        val index = headIndex ?: return
        if (list[index].state == TransferEntry.State.STOPPED) {
            list[index] = list[index].copy(progress = null)
        }
    }

    /**
     * Take a batch off the queue. One waiting or ended goes; a stopped head stays listed as taken
     * off, and the queue moves on past it. A running batch has to stop first. Returns what went,
     * if anything.
     */
    fun remove(id: Int): TransferEntry? {
        val index = list.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return null
        return when (list[index].state) {
            TransferEntry.State.ACTIVE -> null
            TransferEntry.State.STOPPED -> {
                list[index] = list[index].copy(removal = Removal.TakenOff)
                list[index]
            }
            else -> list.removeAt(index)
        }
    }

    val hasFinished: Boolean
        get() = list.any { it.state.isFinished }

    /** 清除已完成: returns what went. */
    fun clearFinished(): List<TransferEntry> {
        val finished = list.filter { it.state.isFinished }
        list.removeAll { it.state.isFinished }
        return finished
    }

    /** Batches not yet ended: waiting, running or stopped. */
    val unfinishedCount: Int
        get() = list.count { !it.state.isFinished }
}
