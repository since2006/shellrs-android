package com.shellrs.android.files

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.MenuItem
import com.shellrs.android.describe.Describe
import com.shellrs.core.TransferDetail
import com.shellrs.core.TransferDirection
import com.shellrs.core.TransferOutcome
import com.shellrs.core.TransferPhase

/** The transfer queue: each batch as it stands, and what to do with it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransfersPage(files: FilesModel, actions: FilesActions) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = actions.back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.done))
                    }
                },
                title = { Text(stringResource(R.string.transfers_title)) },
                actions = {
                    IconButton(onClick = files::clearFinished, enabled = files.queue.hasFinished) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.transfers_clear))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            if (files.queue.entries.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.transfers_empty),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(files.queue.entries, key = { it.id }) { entry ->
                TransferRow(entry, files)
                HorizontalDivider()
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.downloads_title)) },
                    leadingContent = { Icon(Icons.Outlined.ArrowCircleDown, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .clickable { actions.show(FilesPage.Downloads(files.downloadsFolder, null)) },
                )
            }
        }
    }
}

/** A batch: what it copies where, how far it got, and, held, what can be done with it now. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TransferRow(entry: TransferEntry, files: FilesModel) {
    var menu by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val upload = entry.job.direction == TransferDirection.UPLOAD
    val failed = entry.state == TransferEntry.State.DONE && (entry.progress?.failed ?: 0u) > 0u
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = {}, onLongClick = { menu = true })
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DirectionIcon(entry)
                Column(Modifier.weight(1f)) {
                    Text(entry.job.title, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    Text(
                        stringResource(if (upload) R.string.transfer_to_upload else R.string.transfer_to_download, entry.job.target),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                }
                Text(
                    entry.status,
                    modifier = Modifier.weight(0.6f, fill = false),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (entry.state == TransferEntry.State.STOPPED || failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                TransferControls(entry, files)
            }
            val progress = entry.progress
            if (progress != null && entry.state == TransferEntry.State.ACTIVE && progress.phase == TransferPhase.TRANSFERRING) {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 12.dp),
                )
                Text(progress.amount(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val details = progress?.details.orEmpty()
            if (details.isNotEmpty() && entry.state != TransferEntry.State.ACTIVE) {
                Row(
                    Modifier.clickable { expanded = !expanded },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.transfer_details),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(
                        if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                if (expanded) {
                    Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (detail in details) {
                            DetailRow(detail)
                        }
                    }
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            fun act(action: () -> Unit): () -> Unit = {
                menu = false
                action()
            }
            when (entry.state) {
                TransferEntry.State.ACTIVE -> MenuItem(R.string.transfer_stop, Icons.Outlined.PauseCircle, onClick = act(files::cancel))
                TransferEntry.State.STOPPED -> {
                    MenuItem(R.string.transfer_resume, Icons.Outlined.PlayCircle, onClick = act(files::resume))
                    MenuItem(R.string.transfer_discard, Icons.Outlined.DeleteSweep, onClick = act(files::discard))
                    MenuItem(R.string.transfer_take_off, Icons.Outlined.Cancel, destructive = true, onClick = act { files.remove(entry) })
                }
                TransferEntry.State.PENDING, TransferEntry.State.DONE, TransferEntry.State.REMOVED ->
                    MenuItem(R.string.transfer_take_off, Icons.Outlined.Cancel, destructive = true, onClick = act { files.remove(entry) })
            }
        }
    }
}

/** How one item of a batch ended. */
@Composable
private fun DetailRow(detail: TransferDetail) {
    Column {
        Row {
            Text(
                if (detail.path.isEmpty()) stringResource(R.string.transfer_whole_batch) else RemotePath.name(detail.path),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                stringResource(
                    when (detail.outcome) {
                        TransferOutcome.DONE -> R.string.transfer_outcome_done
                        TransferOutcome.SKIPPED -> R.string.transfer_outcome_skipped
                        TransferOutcome.FAILED -> R.string.transfer_outcome_failed
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (detail.outcome == TransferOutcome.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        detail.reason?.let {
            Text(
                Describe.failure(it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
