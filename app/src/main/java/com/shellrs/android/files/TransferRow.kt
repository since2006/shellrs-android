package com.shellrs.android.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.HoldBox
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuRule
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import com.shellrs.android.status.StatusFormat
import com.shellrs.android.status.ThinMeter
import com.shellrs.core.TransferDetail
import com.shellrs.core.TransferDirection
import com.shellrs.core.TransferOutcome
import com.shellrs.core.TransferPhase
import com.shellrs.core.TransferProgress
import kotlinx.coroutines.delay

/**
 * A batch: what it copies which way, how far it got or how it ended, and what can be done with it
 * now; all of that when held. [opened] says whether how each of its items ended shows under it,
 * `null` when it has none to show.
 */
@Composable
fun TransferRow(entry: TransferEntry, files: FilesModel, opened: Boolean? = null, onOpen: () -> Unit = {}) {
    val colors = Theme.colors
    var menu by remember { mutableStateOf(false) }
    val transferring = entry.progress?.takeIf { entry.state == TransferEntry.State.ACTIVE && it.phase == TransferPhase.TRANSFERRING }
    val status = entry.status
    HoldBox {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (transferring != null) Modifier.semantics { stateDescription = status } else Modifier)
                .pressable(resting = if (menu) colors.selected else Color.Unspecified, onHold = { menu = true }, onClick = onOpen)
                .heightIn(min = 68.dp)
                .padding(start = Space.x12, top = Space.x8, bottom = Space.x8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x12),
        ) {
            val upload = entry.job.direction == TransferDirection.UPLOAD
            LucideIcon(if (upload) Lucide.UPLOAD else Lucide.DOWNLOAD, stringResource(if (upload) R.string.transfer_up else R.string.file_download))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(entry.job.title, style = Type.item, color = colors.text, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                if (transferring != null) {
                    ThinMeter(transferring.fraction * 100.0, fill = colors.accent)
                    Reading(transferring)
                } else {
                    Standing(entry, opened)
                }
            }
            Controls(entry, files)
        }
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Choices(entry, files) { menu = false }
        }
    }
}

/** How much has gone and how fast, and how long it still takes. */
@Composable
private fun Reading(progress: TransferProgress) {
    val shown = steady(progress)
    val colors = Theme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(Space.x8), verticalAlignment = Alignment.CenterVertically) {
        Text(shown.amount, Modifier.weight(1f), style = Type.data, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        shown.remainingSeconds?.takeIf { it > 0u }?.let {
            Text(stringResource(R.string.transfer_remaining, Format.duration(it)), style = Type.note, color = colors.textMuted, maxLines = 1)
        }
    }
}

/** [value] at most twice a second: what changes faster cannot be read. */
@Composable
private fun <T> steady(value: T): T {
    val now by rememberUpdatedState(value)
    var shown by remember { mutableStateOf(value) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            shown = now
        }
    }
    return shown
}

/** 「1.2 / 3.4 MB · 2 MB/s」. */
private val TransferProgress.amount: String
    get() {
        val copied = StatusFormat.outOf(Format.size(completedBytes), Format.size(totalBytes))
        return if (bytesPerSecond > 0u) "$copied · ${Format.size(bytesPerSecond)}/s" else copied
    }

/** Where a batch not under way stands, or how it ended; with items to show under it, an arrow. */
@Composable
private fun Standing(entry: TransferEntry, opened: Boolean?) {
    val colors = Theme.colors
    val failure = entry.failure
    val (icon, color) = when {
        failure != null -> Lucide.CIRCLE_ALERT to colors.danger
        entry.state == TransferEntry.State.STOPPED -> Lucide.CIRCLE_PAUSE to colors.textMuted
        entry.state == TransferEntry.State.DONE ->
            if ((entry.progress?.failed ?: 0u) > 0u) Lucide.TRIANGLE_ALERT to colors.warn else Lucide.CIRCLE_CHECK to colors.ok
        entry.progress?.phase == TransferPhase.RECONNECTING -> Lucide.TRIANGLE_ALERT to colors.warn
        else -> null to colors.textMuted
    }
    val upload = entry.job.direction == TransferDirection.UPLOAD
    val going = entry.state == TransferEntry.State.PENDING || entry.state == TransferEntry.State.ACTIVE
    val words = failure ?: listOfNotNull(
        entry.status,
        if (going) stringResource(if (upload) R.string.transfer_to_upload else R.string.transfer_to_download, entry.job.target) else null,
    ).joinToString(" · ")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
        if (icon != null) {
            LucideIcon(icon, null, size = 14.dp, tint = color, weight = Weight.STRONG)
        }
        Text(
            words,
            Modifier.weight(1f, fill = false),
            style = Type.note,
            color = color,
            maxLines = if (failure != null) 3 else 1,
            overflow = if (failure != null) TextOverflow.Ellipsis else TextOverflow.MiddleEllipsis,
        )
        if (opened != null) {
            LucideIcon(if (opened) Lucide.CHEVRON_UP else Lucide.CHEVRON_DOWN, null, size = 14.dp, tint = colors.textMuted, weight = Weight.STRONG)
        }
    }
}

private fun cancelLabel(entry: TransferEntry): Int = when {
    entry.job.isPreview -> R.string.transfer_cancel_preview
    entry.job.direction == TransferDirection.UPLOAD -> R.string.transfer_cancel_upload
    else -> R.string.transfer_cancel_download
}

/**
 * What a batch's end has for it now: a running one stops with its progress kept, to go on later or be
 * given up; a preview is only given up.
 */
@Composable
private fun Controls(entry: TransferEntry, files: FilesModel) {
    val give = @Composable { IconAction(Lucide.X, stringResource(cancelLabel(entry)), { files.abandon(entry.id) }, size = Dimens.icon) }
    Row {
        when {
            entry.job.isPreview && !entry.state.isFinished -> give()
            entry.state == TransferEntry.State.ACTIVE ->
                IconAction(Lucide.CIRCLE_STOP, stringResource(R.string.transfer_stop), files::cancel, size = Dimens.icon)
            entry.state == TransferEntry.State.STOPPED -> {
                IconAction(Lucide.PLAY, stringResource(R.string.transfer_resume), files::resume, size = Dimens.icon)
                give()
            }
            else -> IconAction(Lucide.X, stringResource(R.string.transfer_take_off), { files.remove(entry) }, size = Dimens.icon)
        }
    }
}

/** All that can be done with a batch as it stands. */
@Composable
private fun Choices(entry: TransferEntry, files: FilesModel, dismiss: () -> Unit) {
    @Composable
    fun choice(label: Int, icon: Lucide, danger: Boolean = false, action: () -> Unit) {
        MenuAction(stringResource(label), icon, danger = danger) {
            dismiss()
            action()
        }
    }
    val job = entry.job
    when (entry.state) {
        TransferEntry.State.ACTIVE -> {
            if (!job.isPreview) {
                choice(R.string.transfer_stop, Lucide.CIRCLE_STOP, action = files::cancel)
            }
            choice(cancelLabel(entry), Lucide.TRASH, danger = true) { files.abandon(entry.id) }
        }
        TransferEntry.State.STOPPED -> {
            choice(R.string.transfer_resume, Lucide.PLAY, action = files::resume)
            choice(R.string.transfer_take_off, Lucide.X) { files.remove(entry) }
            MenuRule()
            choice(cancelLabel(entry), Lucide.TRASH, danger = true) { files.abandon(entry.id) }
        }
        TransferEntry.State.PENDING, TransferEntry.State.DONE, TransferEntry.State.REMOVED -> {
            if (entry.state == TransferEntry.State.DONE && job is TransferJob.Download) {
                choice(R.string.downloads_title, Lucide.DOWNLOAD) {
                    val own = job.destination == files.downloadsFolder
                    files.show(FilesPage.Downloads(job.destination, if (own) null else job.destination.name))
                }
            }
            choice(R.string.transfer_take_off, Lucide.X) { files.remove(entry) }
        }
    }
}

/** How one item of a batch ended, under its row. */
@Composable
fun TransferItem(item: TransferDetail) {
    val colors = Theme.colors
    Column(Modifier.padding(start = 44.dp, end = Space.x12, bottom = Space.x8).semantics(mergeDescendants = true) {}) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
            Text(
                if (item.path.isEmpty()) stringResource(R.string.transfer_whole_batch) else RemotePath.name(item.path),
                Modifier.weight(1f),
                style = Type.data,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                stringResource(
                    when (item.outcome) {
                        TransferOutcome.DONE -> R.string.transfer_outcome_done
                        TransferOutcome.SKIPPED -> R.string.transfer_outcome_skipped
                        TransferOutcome.FAILED -> R.string.transfer_outcome_failed
                    },
                ),
                style = Type.note,
                color = if (item.outcome == TransferOutcome.FAILED) colors.danger else colors.textMuted,
            )
        }
        item.reason?.let { Text(Describe.failure(it), style = Type.note, color = colors.textMuted) }
    }
}
