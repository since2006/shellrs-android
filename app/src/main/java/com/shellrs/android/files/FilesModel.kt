package com.shellrs.android.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.disconnect
import com.shellrs.core.DirectoryEntry
import com.shellrs.core.EntryKind
import com.shellrs.core.SftpDisconnect
import com.shellrs.core.SftpEvent
import com.shellrs.core.SftpSession
import com.shellrs.core.SshException
import com.shellrs.core.TransferAnswer
import com.shellrs.core.TransferChoice
import com.shellrs.core.TransferPhase
import com.shellrs.core.TransferQuestion
import com.shellrs.core.TransferQuestionKind
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** From this size a preview asks first, as it brings the whole file down: the desktop's limit for previewing a picture. */
private const val LARGE_SIZE: ULong = 20_971_520uL // 20 MiB

/** A page over the folders: the queue, a file on the server, what came down, or a file looked at here. */
sealed interface FilesPage {
    data object Transfers : FilesPage

    /** A file on the server, as its folder listed it. */
    class Details(val path: String, val entry: DirectoryEntry) : FilesPage {
        /** The batch started here: the file brought down to look at, or into 已下载的文件. */
        var job by mutableStateOf<Int?>(null)
            internal set

        /** A large file's preview waits for the user to say yes. */
        var confirming by mutableStateOf(false)
    }

    /** A folder in 已下载的文件, with its name as the title, or the host's own. */
    data class Downloads(val folder: File, val title: String?) : FilesPage

    data class Preview(val file: File, val viewing: Viewing) : FilesPage
}

/**
 * Files on a terminal's host over SFTP, on the terminal's own connection: browsing, changing, and
 * a queue of transfers that run one batch at a time, as the desktop's SFTP tab does.
 *
 * Its state changes on [scope]'s thread, the main one in the app.
 */
class FilesModel(
    /**
     * Where 下载 puts what it brings down: the host's folder in 已下载的文件, in which each file goes
     * where it is on the server.
     */
    val downloadsFolder: File,
    /** Where the copies of what is picked to upload are made. */
    private val folders: FileFolders,
    private val scope: CoroutineScope,
    /** Opens a session on the terminal's connection. */
    private val opener: suspend () -> SftpSession,
) {
    sealed interface State {
        data object Connecting : State

        data object Connected : State

        /** A transfer's connection dropped; the engine reconnects on its own. */
        data object Reconnecting : State

        /** Why, if something went wrong. */
        data class Disconnected(val reason: String?) : State
    }

    var state by mutableStateOf<State>(State.Disconnected(null))
        private set

    /** The user's home folder, where browsing starts. */
    var home by mutableStateOf("/")
        private set

    /** The folders shown above `/`, deepest last. */
    var path by mutableStateOf(emptyList<String>())

    /** The pages over the folder, the last on top. */
    val pages = mutableStateListOf<FilesPage>()

    val queue = TransferQueue()

    /** What the running batch asks the user now. */
    var question by mutableStateOf<TransferQuestion?>(null)
        private set

    /** A transfer's trouble outside any one file, to show once. */
    var notice by mutableStateOf<String?>(null)

    /** A file brought down to look at. */
    var preview by mutableStateOf<File?>(null)

    /** Bumped when a folder's contents changed, so it is read again. */
    private val revisions = mutableStateMapOf<String, Int>()

    /** Bumped when a download into 已下载的文件 is done. */
    var downloads by mutableIntStateOf(0)
        private set

    /** Whether the engine runs a batch: it takes no other till idle, and the app stays alive for it. */
    var busy by mutableStateOf(false)
        private set

    private var session: SftpSession? = null
    private var ended = false

    /** Whether the engine has the stopped head, to resume it; one opened since does not, and is handed the batch again. */
    private var engineHasHead = false

    /** 继续 waits for a session free to take it: asked for while there was none or the engine was still busy, or a batch was cut short. */
    private var pendingResume = false

    /** The head was handed to an engine that did not have it: what it finds done goes on without asking, as 继续 already said. */
    private var resubmitted = false

    /** Why the last reconnect of a transfer failed. */
    private var reconnectFailure: String? = null

    /** The batch being given up: discarded once it has stopped. */
    private var abandoning: Int? = null

    fun revision(folder: String): Int = revisions[folder] ?: 0

    // The session

    /** Opens the session unless it is open or opening. */
    fun open() {
        if (ended || session != null || state == State.Connecting) {
            return
        }
        state = State.Connecting
        scope.launch { connect() }
    }

    /** The terminal's connection is up again: a session lost with the old one opens on it, and a batch cut short goes on. */
    fun terminalConnected() {
        if (state is State.Disconnected) {
            open()
        }
    }

    /**
     * The terminal's connection closed, and the session on it with it. A phone's connection does
     * not come back, so the engine's reconnecting would only wait: the session goes now.
     */
    fun terminalClosed() {
        if (session != null) {
            lost(Words.get(R.string.files_terminal_closed))
        }
    }

    /** Ends the session and the transfers for good: the terminal closed. */
    fun end() {
        ended = true
        session?.end()
        session = null
        state = State.Disconnected(null)
        question = null
        busy = false
        for (entry in queue.entries) {
            clean(entry.job)
        }
    }

    private suspend fun connect() {
        val session = try {
            opener()
        } catch (e: SshException.NotConnected) {
            state = State.Disconnected(Words.get(R.string.files_not_connected))
            return
        } catch (e: Exception) {
            state = State.Disconnected(Words.get(R.string.files_cannot_start, Describe.ssh(e)))
            return
        }
        if (ended) {
            session.end()
            return
        }
        this.session = session
        busy = false
        engineHasHead = false
        home = session.home()
        if (path.isEmpty()) {
            path = RemotePath.ancestors(home)
        }
        state = State.Connected
        pump(session)
        resumeIfReady()
        startNextIfIdle()
    }

    private fun pump(session: SftpSession) {
        scope.launch {
            while (true) {
                val event = session.nextEvent() ?: break
                if (this@FilesModel.session !== session) {
                    return@launch
                }
                handle(event)
            }
            if (this@FilesModel.session === session) {
                lost(Words.get(R.string.files_disconnected))
            }
        }
    }

    private fun handle(event: SftpEvent) {
        when (event) {
            is SftpEvent.Connected -> {
                state = State.Connected
                reconnectFailure = null
            }
            is SftpEvent.Disconnected -> when (val reason = event.reason) {
                SftpDisconnect.DroppedKept -> state = State.Reconnecting
                // The engine tries again, or stops the batch, which ends it.
                is SftpDisconnect.Failed -> reconnectFailure = Describe.firstLink(reason.failure)
                SftpDisconnect.ByUser, SftpDisconnect.Dropped, is SftpDisconnect.LoginFailed ->
                    lost(Describe.disconnect(reason))
            }
            is SftpEvent.Progress -> {
                val head = queue.head
                queue.onProgress(event.progress)
                if (queue.head?.state != TransferEntry.State.ACTIVE) {
                    question = null
                }
                head?.let { queue.entries.firstOrNull { it.id == head.id } }?.let(::finished)
                if (state == State.Reconnecting && event.progress.phase == TransferPhase.STOPPED) {
                    lost(reconnectFailure ?: Describe.disconnect(SftpDisconnect.DroppedKept))
                }
            }
            is SftpEvent.Question -> {
                val question = event.question
                if (resubmitted && question.kind == TransferQuestionKind.RESUME) {
                    runCatching { session?.answer(question.id, TransferAnswer(TransferChoice.RESUME, true)) }
                } else {
                    this.question = question
                }
            }
            is SftpEvent.Notice -> notice = Describe.firstLink(event.failure)
            SftpEvent.Idle -> {
                busy = false
                resubmitted = false
                if (abandonIfStopped()) {
                    return
                }
                resumeIfReady()
                startNextIfIdle()
            }
        }
    }

    /** The session is gone: the next browse or transfer opens another, and a batch it cut short goes on there. */
    private fun lost(reason: String?) {
        if (queue.head?.state == TransferEntry.State.ACTIVE || state == State.Reconnecting) {
            pendingResume = true
        }
        session?.end()
        session = null
        busy = false
        engineHasHead = false
        question = null
        queue.stopHead()
        state = State.Disconnected(reason)
        abandonIfStopped()
    }

    // Going about

    fun show(page: FilesPage) {
        pages += page
    }

    /** Whether there is a page or a folder to go back to: not at `/`. */
    val canGoBack: Boolean
        get() = pages.isNotEmpty() || path.isNotEmpty()

    /** Back to what is under the page shown, or up a folder. */
    fun back() {
        val page = pages.removeLastOrNull()
        if (page == null) {
            path = path.dropLast(1)
        } else if (page is FilesPage.Details) {
            // Shown later, what still comes down to look at would only be in the way.
            running(page)?.takeIf { it.job.isPreview }?.let { abandon(it.id) }
        }
    }

    /** The batch started from [file]'s details. */
    fun started(file: FilesPage.Details): TransferEntry? = file.job?.let { job -> queue.entries.firstOrNull { it.id == job } }

    /** That batch while it has not ended. */
    fun running(file: FilesPage.Details): TransferEntry? = started(file)?.takeIf { !it.state.isFinished }

    /**
     * Shows [file]'s content at once, unless that brings a large one down, which asks first; not when
     * the copy in 已下载的文件 is the same.
     */
    fun askToPreview(file: FilesPage.Details) {
        val entry = file.entry
        if (entry.kind == EntryKind.FILE && entry.size >= LARGE_SIZE && downloaded(file.path, entry) == null) {
            file.confirming = true
        } else {
            preview(file)
        }
    }

    fun preview(file: FilesPage.Details) {
        file.confirming = false
        file.job = preview(file.path, file.entry)
    }

    fun download(file: FilesPage.Details) {
        file.job = download(listOf(file.path))
    }

    // Browsing and changing

    suspend fun list(folder: String): List<DirectoryEntry> = connected().list(folder).entries

    suspend fun createFolder(name: String, folder: String) {
        connected().createDirectory(RemotePath.join(folder, name))
        touch(folder)
    }

    suspend fun rename(name: String, newName: String, folder: String) {
        connected().rename(RemotePath.join(folder, name), RemotePath.join(folder, newName))
        touch(folder)
    }

    suspend fun delete(names: List<String>, folder: String) {
        try {
            connected().delete(names.map { RemotePath.join(folder, it) })
        } finally {
            touch(folder)
        }
    }

    /** Reads [folder] again wherever it shows. */
    fun touch(folder: String) {
        revisions[folder] = revision(folder) + 1
    }

    private fun connected(): SftpSession {
        val session = session
        if (session == null || state != State.Connected) {
            throw SshException.NotConnected()
        }
        return session
    }

    // Transfers

    /**
     * Brings [paths] down into 已下载的文件, each where it is on the server, so two of a name in
     * different folders are two files there. A batch for each folder they are in: the one a
     * selection is in. Returns the last batch.
     */
    fun download(paths: List<String>): Int? {
        var batch: Int? = null
        for ((folder, sources) in RemotePath.byFolder(paths)) {
            val destination = localFolder(folder) ?: return batch
            batch = enqueue(TransferJob.Download(sources, destination, preview = false))
        }
        return batch
    }

    /**
     * Shows the file at [path], which the folder listed as [entry]: a download into 已下载的文件
     * that shows the file once there, or the copy there at once if it is the same. One there that
     * is not is asked about as a download asks. Returns the batch that brings it down.
     */
    fun preview(path: String, entry: DirectoryEntry): Int? {
        downloaded(path, entry)?.let {
            preview = it
            return null
        }
        val destination = localFolder(RemotePath.parent(path)) ?: return null
        return enqueue(TransferJob.Download(listOf(path), destination, preview = true))
    }

    /** The copy of the file at [path] in 已下载的文件, if it is the same as [entry] says the server's is: a download gives it the server's time. */
    fun downloaded(path: String, entry: DirectoryEntry): File? = local(path).takeIf { LocalFiles.same(it, entry) }

    /** Where [path] on the server goes in 已下载的文件. */
    fun local(path: String): File {
        val relative = path.trimStart('/')
        return if (relative.isEmpty()) downloadsFolder else File(downloadsFolder, relative)
    }

    /** The folder [folder] on the server goes to, made if need be. */
    private fun localFolder(folder: String): File? {
        val local = local(folder)
        if (local.isDirectory || local.mkdirs()) {
            return local
        }
        notice = Words.get(R.string.files_cannot_make_folder, local.path)
        return null
    }

    /** Uploads what the user picked into [folder]: copies of it, made first, as the files picked may be out of reach by the batch's turn. */
    suspend fun upload(picked: List<PickedFile>, folder: String) {
        val staging = folders.staging()
        try {
            val sources = withContext(Dispatchers.IO) { LocalFiles.copy(picked, staging) }
            enqueue(TransferJob.Upload(sources, folder, staging))
        } catch (e: Exception) {
            withContext(Dispatchers.IO) { staging.deleteRecursively() }
            notice = Words.get(R.string.files_cannot_read_picked, e.message ?: e.javaClass.simpleName)
        }
    }

    /** Stops the running batch, keeping what is done. */
    fun cancel() {
        runCatching { session?.cancel() }
    }

    /** Goes on with the stopped head, once there is a session free for it. */
    fun resume() {
        if (queue.head?.state != TransferEntry.State.STOPPED) {
            return
        }
        pendingResume = true
        if (session == null) {
            open()
        } else {
            resumeIfReady()
        }
    }

    private fun resumeIfReady() {
        val session = session ?: return
        val head = queue.head
        if (!pendingResume || state != State.Connected || busy || head == null || head.state != TransferEntry.State.STOPPED) {
            return
        }
        pendingResume = false
        busy = true
        try {
            if (engineHasHead) {
                session.resume()
            } else {
                queue.restartHead()
                resubmitted = true
                submit(head.job, session)
                engineHasHead = true
            }
        } catch (e: Exception) {
            busy = false
            notice = Describe.ssh(e)
        }
    }

    /** Gives up the stopped head, removing what it left half done when the engine still has it. */
    fun discard() {
        val head = queue.head
        if (head == null || head.state != TransferEntry.State.STOPPED || busy) {
            return
        }
        pendingResume = false
        queue.abandonHead(Removal.Discarded)
        clean(head.job)
        val session = session
        if (session != null && engineHasHead && state == State.Connected) {
            busy = true
            engineHasHead = false
            runCatching { session.discard() }
        } else {
            startNextIfIdle()
        }
    }

    /**
     * Gives up the batch [id], leaving nothing of it: one waiting leaves the queue; one running
     * stops, and goes with what it left half done once it has.
     */
    fun abandon(id: Int) {
        val entry = queue.entries.firstOrNull { it.id == id } ?: return
        when (entry.state) {
            TransferEntry.State.PENDING -> remove(entry)
            TransferEntry.State.ACTIVE -> {
                abandoning = id
                cancel()
            }
            TransferEntry.State.STOPPED -> {
                abandoning = id
                abandonIfStopped()
            }
            TransferEntry.State.DONE, TransferEntry.State.REMOVED -> {}
        }
    }

    /** Discards the batch being given up once it has stopped and the engine is free, and takes it off the list. Whether it did. */
    private fun abandonIfStopped(): Boolean {
        val abandoning = abandoning ?: return false
        val head = queue.head
        if (head == null || head.id != abandoning || head.state != TransferEntry.State.STOPPED || busy) {
            return false
        }
        this.abandoning = null
        discard()
        queue.remove(abandoning)
        return true
    }

    fun remove(entry: TransferEntry) {
        val head = queue.head?.id == entry.id
        val removed = queue.remove(entry.id) ?: return
        clean(removed.job)
        // The engine keeps a stopped head taken off till the next batch replaces it: there is nothing to resume now.
        if (head) {
            pendingResume = false
            engineHasHead = false
        }
        startNextIfIdle()
    }

    fun clearFinished() {
        for (entry in queue.clearFinished()) {
            clean(entry.job)
        }
    }

    fun answer(choice: TransferChoice, toAll: Boolean = false) {
        val question = question ?: return
        this.question = null
        runCatching { session?.answer(question.id, TransferAnswer(choice, toAll)) }
    }

    private fun enqueue(job: TransferJob): Int {
        val id = queue.push(job)
        if (session == null) {
            open()
        }
        startNextIfIdle()
        return id
    }

    /** Hands the engine the next batch if it is free for one. */
    private fun startNextIfIdle() {
        while (true) {
            val session = session ?: return
            if (state != State.Connected || busy) {
                return
            }
            val entry = queue.startNext() ?: return
            try {
                submit(entry.job, session)
                busy = true
                engineHasHead = true
            } catch (e: Exception) {
                queue.abandonHead(Removal.NotStarted(Describe.ssh(e)))
                clean(entry.job)
            }
        }
    }

    private fun submit(job: TransferJob, session: SftpSession) {
        when (job) {
            is TransferJob.Upload -> session.upload(job.sources.map { it.path }, job.destination)
            is TransferJob.Download -> session.download(job.sources, job.destination.path)
        }
    }

    /** What a batch that ended leaves to do. */
    private fun finished(entry: TransferEntry) {
        if (entry.state != TransferEntry.State.DONE) {
            return
        }
        when (val job = entry.job) {
            is TransferJob.Upload -> {
                job.staging.deleteRecursively()
                touch(job.destination)
            }
            is TransferJob.Download -> {
                downloads += 1
                // What came down, or the copy there the user chose to keep.
                val progress = entry.progress
                val source = job.sources.firstOrNull()
                if (job.preview && progress != null && progress.succeeded + progress.skipped > 0u && source != null) {
                    val copy = File(job.destination, RemotePath.name(source))
                    if (copy.exists()) {
                        preview = copy
                    }
                }
            }
        }
    }

    /** What a batch leaving the queue no longer needs: the copies made for an upload. */
    private fun clean(job: TransferJob) {
        if (job is TransferJob.Upload) {
            job.staging.deleteRecursively()
        }
    }
}

/** A folder, or a link to one: going in lists what it points at. */
val DirectoryEntry.isFolder: Boolean
    get() = kind == EntryKind.DIRECTORY || (kind == EntryKind.SYMLINK && targetKind == EntryKind.DIRECTORY)

/** A file, or a link to one: what can be looked at. */
val DirectoryEntry.isFile: Boolean
    get() = kind == EntryKind.FILE || (kind == EntryKind.SYMLINK && targetKind == EntryKind.FILE)
