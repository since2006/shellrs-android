package com.shellrs.android.files

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuRule
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.PullToRead
import com.shellrs.android.design.Radius
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.Space
import com.shellrs.android.tools.ToolBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What the user downloaded from a host, on this device: its folder in 已下载的文件, laid out as on
 * the server. Tap a file to look at it; hold it to share it, or swipe to delete it. The system's
 * Files app shows the same folders.
 */
@Composable
fun DownloadsPage(files: FilesModel, folder: File, title: String?, onBack: () -> Unit, onOpen: (File) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<LocalItem>?>(null) }
    var deleting by remember { mutableStateOf<LocalItem?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.canScrollBackward } }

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

    Column(Modifier.fillMaxSize()) {
        ToolBar(title ?: stringResource(R.string.downloads_title), lead = { BackAction(onBack) })
        ScrollEdge(scrolled)
        PullToRead(::load, Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = Space.x8)) {
                items(items.orEmpty(), key = { it.file.path }) { item ->
                    SwipeRow(onDelete = { deleting = item }, modifier = Modifier.clip(RoundedCornerShape(Radius.md))) {
                        LocalRow(
                            item,
                            onClick = {
                                if (item.isFolder) files.show(FilesPage.Downloads(item.file, item.name)) else onOpen(item.file)
                            },
                            onDelete = { deleting = item },
                        )
                    }
                }
                item { PageFoot(Space.x16) }
            }
            if (items?.isEmpty() == true) {
                EmptyPage(
                    stringResource(R.string.downloads_empty),
                    icon = Lucide.DOWNLOAD,
                    text = stringResource(R.string.downloads_empty_body),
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

@Composable
private fun LocalRow(item: LocalItem, onClick: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    HoldBox {
        FileRow(item.name, item.isFolder, item.details(), onClick, held = menu, onHold = { menu = true })
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            // A folder is not handed to other apps: the system's Files app shows it.
            if (!item.isFolder) {
                MenuAction(stringResource(R.string.downloads_share), Lucide.SHARE) {
                    menu = false
                    Opening.share(context, item.file)
                }
                MenuRule()
            }
            MenuAction(stringResource(R.string.delete), Lucide.TRASH, danger = true) {
                menu = false
                onDelete()
            }
        }
    }
}
