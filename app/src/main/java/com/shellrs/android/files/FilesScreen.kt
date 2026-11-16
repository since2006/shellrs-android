package com.shellrs.android.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material.icons.outlined.ArrowCircleUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.DialogBars
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.core.DirectoryEntry
import com.shellrs.core.TransferChoice
import com.shellrs.core.TransferDirection
import com.shellrs.core.TransferPhase
import com.shellrs.core.TransferProgress
import com.shellrs.core.TransferQuestionKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A page over the folders: the queue, what came down, or a file looked at here. */
sealed interface FilesPage {
    data object Transfers : FilesPage

    /** A folder in 已下载的文件, with its name as the title, or the host's own. */
    data class Downloads(val folder: File, val title: String?) : FilesPage

    data class Preview(val file: File, val viewing: Viewing) : FilesPage
}

/**
 * The terminal host's files over SFTP, over the terminal: its folders from `/` down, the user's
 * home open first, and the running transfer along the bottom. The system's back goes up a
 * folder, or back from a page over them, and closes the files from `/`.
 */
@Composable
fun FilesScreen(model: AppModel, files: FilesModel, onClose: () -> Unit) {
    Files(model, files, onClose, beside = false)
}

/**
 * The same beside the terminal, as a wide window shows them: the system's back goes up a folder or
 * back from a page, and is the window's once at `/`.
 */
@Composable
fun FilesPane(model: AppModel, files: FilesModel, onClose: () -> Unit) {
    Files(model, files, onClose, beside = true)
}

@Composable
private fun Files(model: AppModel, files: FilesModel, onClose: () -> Unit, beside: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = remember { mutableStateListOf<FilesPage>() }
    var noApp by remember { mutableStateOf<File?>(null) }
    // Each folder's scroll position, kept while a folder in it is open.
    val folders = rememberSaveableStateHolder()
    val listings = remember { HashMap<String, List<DirectoryEntry>>() }

    /** Shows [file] here, or in the app the system has for it. */
    fun open(file: File) {
        scope.launch {
            val viewing = withContext(Dispatchers.IO) { Opening.viewing(file) }
            when {
                viewing != Viewing.ELSEWHERE -> pages += FilesPage.Preview(file, viewing)
                !Opening.openElsewhere(context, file) -> noApp = file
            }
        }
    }

    fun back() {
        when {
            pages.isNotEmpty() -> pages.removeAt(pages.lastIndex)
            files.path.isNotEmpty() -> files.path = files.path.dropLast(1)
            else -> onClose()
        }
    }

    LaunchedEffect(Unit) { files.open() }
    // What came down to look at, once it is here.
    LaunchedEffect(files.preview) {
        files.preview?.let {
            files.preview = null
            open(it)
        }
    }
    // The system's Files app lists them again.
    LaunchedEffect(files.downloads) { DownloadsProvider.changed(context) }

    val content: @Composable () -> Unit = {
        val actions = FilesActions(
            close = onClose,
            show = { pages += it },
            back = ::back,
            open = ::open,
        )
        val folder = files.path.lastOrNull() ?: "/"
        val page = pages.lastOrNull()
        Box(Modifier.fillMaxSize()) {
            // The folder stays under a page, as it was: what it lists, and where it was scrolled to.
            Box(if (page != null) Modifier.clearAndSetSemantics {} else Modifier) {
                folders.SaveableStateProvider(folder) {
                    FolderPage(model, files, folder, listings, covered = page != null, actions)
                }
            }
            if (page != null) {
                // A surface takes the touches, so none reach the folder under it.
                Surface(Modifier.fillMaxSize()) {
                    // A page of its own for each: one folder's list is not another's.
                    key(page) {
                        when (page) {
                            FilesPage.Transfers -> TransfersPage(files, actions)
                            is FilesPage.Downloads -> DownloadsPage(files, page.folder, page.title, actions)
                            is FilesPage.Preview -> PreviewPage(page.file, page.viewing, actions)
                        }
                    }
                }
            }
        }
        TransferPrompts(files)
        noApp?.let { file ->
            AlertDialog(
                onDismissRequest = { noApp = null },
                title = { Text(file.name) },
                text = { Text(stringResource(R.string.downloads_no_app)) },
                confirmButton = {
                    TextButton(onClick = {
                        noApp = null
                        Opening.share(context, file)
                    }) { Text(stringResource(R.string.downloads_share)) }
                },
                dismissButton = { TextButton(onClick = { noApp = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
    if (beside) {
        BackHandler(enabled = pages.isNotEmpty() || files.path.isNotEmpty(), onBack = ::back)
        content()
    } else {
        Dialog(
            onDismissRequest = ::back,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            DialogBars()
            content()
        }
    }
}

/** What the pages do beyond themselves. */
class FilesActions(
    val close: () -> Unit,
    val show: (FilesPage) -> Unit,
    val back: () -> Unit,
    /** Shows a file on this device. */
    val open: (File) -> Unit,
)

/** What a transfer asks of the user, and its notices. */
@Composable
private fun TransferPrompts(files: FilesModel) {
    files.question?.let { question ->
        val upload = files.queue.head?.job?.direction != TransferDirection.DOWNLOAD
        // Whether more of the batch may ask the same, to answer for them too.
        val several = (files.queue.head?.progress?.total ?: 0u) > 1u
        val title = when (question.kind) {
            TransferQuestionKind.CONFLICT -> R.string.question_conflict
            TransferQuestionKind.RESUME -> if (upload) R.string.question_resume_upload else R.string.question_resume_download
            TransferQuestionKind.INVALID_RESUME -> R.string.question_invalid_resume
            TransferQuestionKind.ERROR -> if (upload) R.string.question_error_upload else R.string.question_error_download
        }
        val restart = if (upload) R.string.answer_restart_upload else R.string.answer_restart_download
        val answers = buildList {
            when (question.kind) {
                TransferQuestionKind.CONFLICT -> {
                    add(R.string.answer_overwrite to { files.answer(TransferChoice.OVERWRITE) })
                    if (several) add(R.string.answer_overwrite_all to { files.answer(TransferChoice.OVERWRITE, toAll = true) })
                    add(R.string.answer_skip to { files.answer(TransferChoice.SKIP) })
                    if (several) add(R.string.answer_skip_all to { files.answer(TransferChoice.SKIP, toAll = true) })
                }
                TransferQuestionKind.RESUME -> {
                    add((if (upload) R.string.answer_resume_upload else R.string.answer_resume_download) to { files.answer(TransferChoice.RESUME) })
                    if (several) add(R.string.answer_resume_all to { files.answer(TransferChoice.RESUME, toAll = true) })
                    add(restart to { files.answer(TransferChoice.RESTART) })
                    add(R.string.answer_skip to { files.answer(TransferChoice.SKIP) })
                }
                TransferQuestionKind.INVALID_RESUME -> {
                    add(restart to { files.answer(TransferChoice.RESTART) })
                    add(R.string.answer_skip to { files.answer(TransferChoice.SKIP) })
                }
                TransferQuestionKind.ERROR -> {
                    add(R.string.answer_retry to { files.answer(TransferChoice.RETRY) })
                    add(R.string.answer_skip to { files.answer(TransferChoice.SKIP) })
                }
            }
        }
        val cancel = if (upload) R.string.transfer_cancel_upload else R.string.transfer_cancel_download
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(question.path, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        Describe.firstLink(question.message),
                        modifier = Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            // The answers one under another, as they are more than two.
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    for ((label, answer) in answers) {
                        TextButton(onClick = answer) { Text(stringResource(label)) }
                    }
                    TextButton(onClick = { files.answer(TransferChoice.CANCEL) }) {
                        Text(stringResource(cancel), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
        )
    }
    ProblemDialog(files.notice, title = stringResource(R.string.transfer_error)) { files.notice = null }
}

/** The batch at the head of the queue, along the bottom of the files: tap it for the whole queue, or stop or give it up from its buttons. */
@Composable
fun TransferBar(files: FilesModel, onOpen: () -> Unit) {
    val entry = files.queue.head ?: files.queue.entries.firstOrNull { it.state == TransferEntry.State.PENDING } ?: return
    // Batches waiting behind the head.
    val waiting = files.queue.entries.count { it.state == TransferEntry.State.PENDING } - (if (files.queue.head == null) 1 else 0)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f)
                        .clickable(onClick = onOpen)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DirectionIcon(entry)
                    Column(Modifier.weight(1f)) {
                        Text(entry.job.title, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        Text(
                            entry.status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (waiting > 0) {
                        Text(
                            pluralStringResource(R.plurals.transfer_more_batches, waiting, waiting),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.transfers_title))
                }
                TransferControls(entry, files)
            }
            val progress = entry.progress
            if (entry.state == TransferEntry.State.ACTIVE && progress?.phase == TransferPhase.TRANSFERRING) {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, end = 8.dp),
                )
            }
        }
    }
}

/** Which way a batch goes, in the accent colour unless it left the queue. */
@Composable
fun DirectionIcon(entry: TransferEntry) {
    Icon(
        if (entry.job.direction == TransferDirection.UPLOAD) Icons.Outlined.ArrowCircleUp else Icons.Outlined.ArrowCircleDown,
        contentDescription = null,
        tint = if (entry.state == TransferEntry.State.REMOVED) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.primary
        },
    )
}

/**
 * A batch's buttons wherever it shows, so a transfer started by mistake is not waited out: a
 * running one stops with its progress kept, to go on later, or is given up at once; a preview is
 * only given up.
 */
@Composable
fun TransferControls(entry: TransferEntry, files: FilesModel) {
    val cancel = if (entry.job.direction == TransferDirection.UPLOAD) R.string.transfer_cancel_upload else R.string.transfer_cancel_download
    Row {
        if (entry.job.isPreview) {
            if (!entry.state.isFinished) {
                IconButton(onClick = { files.abandon(entry.id) }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.transfer_cancel_preview))
                }
            }
        } else {
            when (entry.state) {
                TransferEntry.State.ACTIVE -> IconButton(onClick = files::cancel) {
                    Icon(Icons.Default.Pause, contentDescription = stringResource(R.string.transfer_stop))
                }
                TransferEntry.State.STOPPED -> IconButton(onClick = files::resume) {
                    Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.transfer_resume))
                }
                else -> {}
            }
            if (entry.state == TransferEntry.State.ACTIVE || entry.state == TransferEntry.State.STOPPED) {
                IconButton(onClick = { files.abandon(entry.id) }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(cancel))
                }
            }
        }
    }
}

/** 「1.2 MB / 3.4 MB · 2 MB/s · 剩余 12 秒」. */
@Composable
fun TransferProgress.amount(): String {
    val parts = mutableListOf("${Format.size(completedBytes)} / ${Format.size(totalBytes)}")
    if (bytesPerSecond > 0u) {
        parts += "${Format.size(bytesPerSecond)}/s"
    }
    remainingSeconds?.let { parts += stringResource(R.string.transfer_remaining, Format.duration(it)) }
    return parts.joinToString(" · ")
}
