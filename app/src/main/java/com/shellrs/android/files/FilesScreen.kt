package com.shellrs.android.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.Theme
import com.shellrs.core.DirectoryEntry
import com.shellrs.core.TransferChoice
import com.shellrs.core.TransferDirection
import com.shellrs.core.TransferQuestionKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The terminal host's files over SFTP, beside the terminal or in the panel under it: its folders
 * from `/` down, the user's home open first, and pages over them. The system's back goes back from
 * a page, or up a folder, and is the window's once at `/`.
 */
@Composable
fun FilesPane(model: AppModel, files: FilesModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var noApp by remember { mutableStateOf<File?>(null) }
    // Where each folder and page was scrolled to, kept while another is over it.
    val places = rememberSaveableStateHolder()
    val listings = remember { HashMap<String, List<DirectoryEntry>>() }

    /** Shows [file] here, or in the app the system has for it. */
    fun open(file: File) {
        scope.launch {
            val viewing = withContext(Dispatchers.IO) { Opening.viewing(file) }
            when {
                viewing != Viewing.ELSEWHERE -> files.show(FilesPage.Preview(file, viewing))
                !Opening.openElsewhere(context, file) -> noApp = file
            }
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

    val back = {
        places.removeState(files.pages.size)
        files.back()
    }
    BackHandler(files.canGoBack, back)
    val folder = files.path.lastOrNull() ?: "/"
    val page = files.pages.lastOrNull()
    Box(Modifier.fillMaxSize()) {
        // The folder stays under a page, as it was: what it lists, and where it was scrolled to.
        Box(if (page != null) Modifier.clearAndSetSemantics {} else Modifier) {
            places.SaveableStateProvider(folder) { FolderPage(model, files, folder, listings) }
        }
        if (page != null) {
            // It takes the touches, so none reach the folder under it.
            Box(Modifier.fillMaxSize().background(Theme.colors.chrome).pointerInput(Unit) {}) {
                places.SaveableStateProvider(files.pages.size) {
                    when (page) {
                        FilesPage.Transfers -> TransfersPage(files, back)
                        is FilesPage.Details -> FileDetailsPage(files, page, back)
                        is FilesPage.Downloads -> DownloadsPage(files, page.folder, page.title, back, ::open)
                        is FilesPage.Preview -> PreviewPage(page.file, page.viewing, back)
                    }
                }
            }
        }
    }
    TransferPrompts(files)
    noApp?.let { file ->
        QuestionDialog(
            file.name,
            stringResource(R.string.downloads_no_app),
            listOf(
                DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY) { noApp = null },
                DialogAnswer(stringResource(R.string.downloads_share), ButtonKind.PRIMARY) {
                    noApp = null
                    Opening.share(context, file)
                },
            ),
            onDismiss = { noApp = null },
        )
    }
}

/** The way back from a page over the folders. */
@Composable
fun BackAction(onBack: () -> Unit) {
    IconAction(Lucide.ARROW_LEFT, stringResource(R.string.back), onBack)
}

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
        val choices = when (question.kind) {
            TransferQuestionKind.CONFLICT -> listOfNotNull(
                Triple(R.string.answer_overwrite, TransferChoice.OVERWRITE, false),
                Triple(R.string.answer_overwrite_all, TransferChoice.OVERWRITE, true).takeIf { several },
                Triple(R.string.answer_skip, TransferChoice.SKIP, false),
                Triple(R.string.answer_skip_all, TransferChoice.SKIP, true).takeIf { several },
            )
            TransferQuestionKind.RESUME -> listOfNotNull(
                Triple(if (upload) R.string.answer_resume_upload else R.string.answer_resume_download, TransferChoice.RESUME, false),
                Triple(R.string.answer_resume_all, TransferChoice.RESUME, true).takeIf { several },
                Triple(restart, TransferChoice.RESTART, false),
                Triple(R.string.answer_skip, TransferChoice.SKIP, false),
            )
            TransferQuestionKind.INVALID_RESUME -> listOf(
                Triple(restart, TransferChoice.RESTART, false),
                Triple(R.string.answer_skip, TransferChoice.SKIP, false),
            )
            TransferQuestionKind.ERROR -> listOf(
                Triple(R.string.answer_retry, TransferChoice.RETRY, false),
                Triple(R.string.answer_skip, TransferChoice.SKIP, false),
            )
        }
        // Not where the app keeps them, but where the user finds them.
        val path = question.path.replaceFirst(files.downloadsFolder.path, stringResource(R.string.downloads_title))
        // The batch stops with its progress kept.
        val cancel = { files.answer(TransferChoice.CANCEL) }
        QuestionDialog(
            stringResource(title),
            "$path\n\n${Describe.firstLink(question.message)}",
            choices.mapIndexed { index, (label, choice, all) ->
                DialogAnswer(stringResource(label), if (index == 0) ButtonKind.PRIMARY else ButtonKind.SECONDARY) {
                    files.answer(choice, toAll = all)
                }
            } + DialogAnswer(stringResource(if (upload) R.string.transfer_cancel_upload else R.string.transfer_cancel_download), ButtonKind.PLAIN, cancel),
            onDismiss = cancel,
            stacked = true,
        )
    }
    ProblemDialog(files.notice, title = stringResource(R.string.transfer_error)) { files.notice = null }
}
