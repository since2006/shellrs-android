package com.shellrs.android.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.shellrs.android.R
import com.shellrs.android.app.copyText
import com.shellrs.android.describe.Format
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FactRow
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.largeText
import com.shellrs.android.tools.ToolBar
import com.shellrs.core.EntryKind
import java.text.NumberFormat

/**
 * A remote file's details, and what can be done with it: looked at or downloaded, both into
 * 已下载的文件. A tap on a file shows this rather than bringing it down, which a large one would do
 * slowly and into the device's space.
 */
@Composable
fun FileDetailsPage(files: FilesModel, file: FilesPage.Details, onBack: () -> Unit) {
    val context = LocalContext.current
    val entry = file.entry
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        ToolBar(entry.name, subtitle = summary(file)?.let { { Subtitle(it) } }, lead = { BackAction(onBack) }) {
            IconAction(Lucide.COPY, stringResource(R.string.file_copy_path), { copyText(context, file.path) }, size = Dimens.icon)
        }
        ScrollEdge(scroll.canScrollBackward)
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = Space.x16).padding(top = Space.x4),
            verticalArrangement = Arrangement.spacedBy(Space.x16),
        ) {
            val running = files.running(file)
            if (running != null) {
                CardColumn { TransferRow(running, files) }
            } else {
                val preview = @Composable { modifier: Modifier ->
                    ActionButton(
                        stringResource(R.string.file_preview), { files.askToPreview(file) }, modifier,
                        ButtonKind.SECONDARY, Lucide.EYE, enabled = entry.isFile,
                    )
                }
                val download = @Composable { modifier: Modifier ->
                    ActionButton(
                        stringResource(R.string.file_download), { files.download(file) }, modifier,
                        ButtonKind.SECONDARY, Lucide.DOWNLOAD, enabled = entry.isFile,
                    )
                }
                if (largeText()) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.x8)) {
                        preview(Modifier.fillMaxWidth())
                        download(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                        preview(Modifier.weight(1f))
                        download(Modifier.weight(1f))
                    }
                }
                files.started(file)?.let { ended ->
                    val failure = ended.failure
                    if (failure != null) {
                        Notice(failure, NoticeKind.BAD)
                    } else if (ended.state == TransferEntry.State.DONE && !ended.job.isPreview) {
                        Notice(stringResource(R.string.file_downloaded), NoticeKind.GOOD)
                    }
                }
            }
            Facts(file)
            PageFoot(Space.x8)
        }
    }

    if (file.confirming) {
        val cancel = { file.confirming = false }
        QuestionDialog(
            stringResource(R.string.file_large_title),
            stringResource(R.string.file_large_message, Format.size(entry.size)),
            listOf(
                DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY, cancel),
                DialogAnswer(stringResource(R.string.file_preview), ButtonKind.PRIMARY) { files.preview(file) },
            ),
            onDismiss = cancel,
        )
    }
}

@Composable
private fun Subtitle(text: String) {
    Text(text, style = Type.dataSm, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** 「链接」 or how big it is: a link's own size is not the file's. */
@Composable
private fun summary(file: FilesPage.Details): String? = when (file.entry.kind) {
    EntryKind.SYMLINK -> stringResource(R.string.file_link)
    EntryKind.FILE -> Format.size(file.entry.size)
    else -> null
}

/** Its name in full, size, time, rights, owner and where it is: what the server said of them. */
@Composable
private fun Facts(file: FilesPage.Details) {
    val entry = file.entry
    val facts = buildList<@Composable () -> Unit> {
        add { FactRow(stringResource(R.string.field_name), entry.name, mono = true, copies = true) }
        if (entry.kind == EntryKind.FILE) {
            add {
                // Under 1000 the size is in bytes already.
                val size = Format.size(entry.size)
                FactRow(
                    stringResource(R.string.file_size),
                    if (entry.size < 1000u) {
                        size
                    } else {
                        stringResource(R.string.file_size_bytes, size, NumberFormat.getIntegerInstance().format(entry.size.toLong()))
                    },
                )
            }
        }
        entry.modified?.let { add { FactRow(stringResource(R.string.file_modified), Format.longDate(it.toLong())) } }
        entry.permissions?.let {
            add {
                FactRow(
                    stringResource(R.string.file_permissions),
                    "${Format.rights(it)}  ${"%03o".format((it and 0xFFFu).toInt())}",
                    mono = true,
                )
            }
        }
        entry.owner?.let { add { FactRow(stringResource(R.string.file_owner), it, mono = true) } }
        entry.group?.let { add { FactRow(stringResource(R.string.file_group), it, mono = true) } }
        add { FactRow(stringResource(R.string.file_location), RemotePath.parent(file.path), mono = true, copies = true) }
    }
    CardColumn {
        facts.forEachIndexed { index, fact ->
            if (index > 0) {
                CardLine()
            }
            fact()
        }
    }
}
