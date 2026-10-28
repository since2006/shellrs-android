package com.shellrs.android.files

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.describe.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What the user downloaded from a host, on this device: its folder in 已下载的文件, laid out as on
 * the server. Tap a file to look at it; hold it to share it, or swipe to delete it. The system's
 * Files app shows the same folders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsPage(files: FilesModel, folder: File, title: String?, actions: FilesActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<LocalItem>?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<LocalItem?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        items = withContext(Dispatchers.IO) { LocalFiles.list(folder) }
    }

    fun delete(item: LocalItem) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { LocalFiles.delete(item.file) }
            } catch (e: Exception) {
                failure = e.message ?: e.javaClass.simpleName
            }
            DownloadsProvider.changed(context)
            load()
        }
    }

    // Read again when a download finished.
    LaunchedEffect(folder, files.downloads) { load() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = actions.back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.done))
                    }
                },
                title = {
                    Text(title ?: stringResource(R.string.downloads_title), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    load()
                    refreshing = false
                }
            },
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(items.orEmpty(), key = { it.file.path }) { item ->
                    SwipeRow(onDelete = { deleting = item }) {
                        LocalRow(
                            item,
                            onClick = {
                                if (item.isFolder) {
                                    actions.show(FilesPage.Downloads(item.file, item.name))
                                } else {
                                    actions.open(item.file)
                                }
                            },
                            onDelete = { deleting = item },
                        )
                    }
                }
            }
            if (items?.isEmpty() == true) {
                EmptyState(
                    Icons.Outlined.ArrowCircleDown,
                    stringResource(R.string.downloads_empty),
                    body = stringResource(R.string.downloads_empty_body),
                )
            }
        }
    }

    deleting?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.downloads_delete, item.name),
            message = stringResource(if (item.isFolder) R.string.downloads_delete_folder_note else R.string.downloads_delete_note),
            confirm = stringResource(R.string.delete),
            onConfirm = { delete(item) },
            onDismiss = { deleting = null },
        )
    }
    ProblemDialog(failure, title = stringResource(R.string.file_delete_failed)) { failure = null }
}

/** A file or folder on this device, with its size and time; held, a file's menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalRow(item: LocalItem, onClick: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                if (item.isFolder) Icons.Filled.Folder else Opening.icon(item.name),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = if (item.isFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f)) {
                Text(item.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                val details = buildList {
                    if (!item.isFolder) {
                        add(Format.size(item.size.coerceAtLeast(0).toULong()))
                    }
                    if (item.modified > 0) {
                        add(Format.date(item.modified / 1000))
                    }
                }
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            // A folder is not handed to other apps: the system's Files app shows it.
            if (!item.isFolder) {
                MenuItem(R.string.downloads_share, Icons.Default.Share) {
                    menu = false
                    Opening.share(context, item.file)
                }
                HorizontalDivider()
            }
            MenuItem(R.string.delete, Icons.Default.Delete, destructive = true) {
                menu = false
                onDelete()
            }
        }
    }
}
