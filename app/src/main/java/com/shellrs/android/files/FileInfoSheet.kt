package com.shellrs.android.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.copyText
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.core.EntryKind
import com.shellrs.core.TransferOutcome
import com.shellrs.core.TransferPhase
import java.text.NumberFormat

/** From this size a preview asks first, as it brings the whole file down: the desktop's limit for previewing a picture. */
private const val LARGE_SIZE: ULong = 20_971_520uL // 20 MiB

/**
 * A remote file's details, and what can be done with it: looked at or downloaded, both into
 * 已下载的文件. A tap on a file shows this rather than bringing it down, which a large one would do
 * slowly and into the device's space.
 *
 * What it started is kept in [file] through [onChange], so it is still shown once a preview over
 * it closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileInfoSheet(files: FilesModel, file: FileShown, onChange: (FileShown) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val entry = file.entry
    var confirmingPreview by remember { mutableStateOf(false) }
    val started = file.job?.let { job -> files.queue.entries.firstOrNull { it.id == job } }
    // The batch started here while it has not ended.
    val running = started?.takeIf { !it.state.isFinished }

    fun preview() {
        onChange(file.copy(previewing = false, job = files.preview(file.path, entry)))
    }

    /** Previews at once, unless that brings a large file down: the copy in 已下载的文件 when the same is not. */
    fun askToPreview() {
        if (entry.kind == EntryKind.FILE && entry.size >= LARGE_SIZE && files.downloaded(file.path, entry) == null) {
            onChange(file.copy(previewing = false))
            confirmingPreview = true
        } else {
            preview()
        }
    }

    LaunchedEffect(Unit) {
        if (file.previewing) {
            askToPreview()
        }
    }
    // Closed while it still comes down: shown later, it would only be in the way.
    val current by rememberUpdatedState(running)
    DisposableEffect(Unit) {
        onDispose {
            current?.takeIf { it.job.isPreview }?.let { files.abandon(it.id) }
        }
    }

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Header(file)
            if (running != null) {
                TransferCard(running, files)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SheetButton(R.string.file_preview, Icons.Outlined.RemoveRedEye, entry.isFile, Modifier.weight(1f)) {
                        askToPreview()
                    }
                    SheetButton(R.string.file_download, Icons.Outlined.ArrowCircleDown, entry.isFile, Modifier.weight(1f)) {
                        onChange(file.copy(job = files.download(listOf(file.path))))
                    }
                }
                started?.let { failure(it) }?.let {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            TextButton(onClick = { copyText(context, file.path) }) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text(stringResource(R.string.file_copy_path))
            }
            HorizontalDivider()
            Details(file)
        }
    }

    if (confirmingPreview) {
        AlertDialog(
            onDismissRequest = { confirmingPreview = false },
            title = { Text(stringResource(R.string.file_large_title)) },
            text = { Text(stringResource(R.string.file_large_message, Format.size(entry.size))) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingPreview = false
                    preview()
                }) { Text(stringResource(R.string.file_preview)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingPreview = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun Header(file: FileShown) {
    val entry = file.entry
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            entry.icon,
            contentDescription = null,
            modifier = Modifier
                .size(48.dp)
                .padding(bottom = 4.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SelectionContainer {
            Text(entry.name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        // A link's own size is not the file's.
        val summary = buildList {
            if (entry.kind == EntryKind.SYMLINK) {
                add(stringResource(R.string.file_link))
            }
            if (entry.kind == EntryKind.FILE) {
                add(Format.size(entry.size))
            }
        }
        if (summary.isNotEmpty()) {
            Text(
                summary.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SheetButton(label: Int, icon: ImageVector, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text(stringResource(label))
    }
}

/** Its size, time, rights, owner and where it is. */
@Composable
private fun Details(file: FileShown) {
    val entry = file.entry
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (entry.kind == EntryKind.FILE) {
            // Under 1000 the size is in bytes already.
            val size = Format.size(entry.size)
            Detail(
                R.string.file_size,
                if (entry.size < 1000u) {
                    size
                } else {
                    stringResource(R.string.file_size_bytes, size, NumberFormat.getIntegerInstance().format(entry.size.toLong()))
                },
            )
        }
        entry.modified?.let { Detail(R.string.file_modified, Format.longDate(it.toLong())) }
        entry.permissions?.let {
            Detail(R.string.file_permissions, "${Format.rights(it)}  ${"%03o".format((it and 0xFFFu).toInt())}", monospace = true)
        }
        entry.owner?.let { Detail(R.string.file_owner, it) }
        entry.group?.let { Detail(R.string.file_group, it) }
        Detail(R.string.file_location, RemotePath.parent(file.path), selectable = true)
    }
}

@Composable
private fun Detail(label: Int, value: String, monospace: Boolean = false, selectable: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant)
        val text = @Composable {
            Text(
                value,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.End,
                fontFamily = if (monospace) FontFamily.Monospace else null,
            )
        }
        if (selectable) SelectionContainer(Modifier.weight(1f)) { text() } else Row(Modifier.weight(1f)) { text() }
    }
}

/** The batch started from a file's details: how far it got, and its buttons. */
@Composable
private fun TransferCard(entry: TransferEntry, files: FilesModel) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                if (entry.job.isPreview) Icons.Outlined.RemoveRedEye else Icons.Outlined.ArrowCircleDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(stringResource(if (entry.job.isPreview) R.string.file_preview else R.string.file_download), Modifier.weight(1f))
            Text(
                entry.status,
                style = MaterialTheme.typography.bodyMedium,
                color = if (entry.state == TransferEntry.State.STOPPED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            TransferControls(entry, files)
        }
        val progress = entry.progress
        if (progress != null && entry.state == TransferEntry.State.ACTIVE && progress.phase == TransferPhase.TRANSFERRING) {
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
            Text(progress.amount(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (entry.state == TransferEntry.State.PENDING && files.queue.head != null) {
            Text(
                stringResource(R.string.file_waiting_turn),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Why the batch started here ended without the file: its first failed item's reason, or why it could not start. */
private fun failure(entry: TransferEntry): String? = when (entry.state) {
    TransferEntry.State.DONE -> if ((entry.progress?.failed ?: 0u) > 0u) {
        entry.progress?.details?.firstOrNull { it.outcome == TransferOutcome.FAILED }?.reason?.let(Describe::failure) ?: entry.status
    } else {
        null
    }
    TransferEntry.State.REMOVED -> entry.status
    else -> null
}
