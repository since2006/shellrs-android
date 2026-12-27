package com.shellrs.android.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.design.Lucide
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.app.copyText
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.core.DirectoryEntry
import com.shellrs.core.EntryKind
import kotlinx.coroutines.launch
import java.io.FileNotFoundException

/** A remote file to show the details of, as its folder listed it; [previewing], brought down to look at straight away. */
data class FileShown(
    val path: String,
    val entry: DirectoryEntry,
    val previewing: Boolean = false,
    /** The batch its details started: the file brought down to look at, or into 已下载的文件. */
    val job: Int? = null,
)

private sealed interface Listing {
    data object Loading : Listing

    data class Loaded(val entries: List<DirectoryEntry>) : Listing

    data class Failed(val reason: String) : Listing
}

/** A name being typed. */
private sealed interface Naming {
    data object NewFolder : Naming

    data class Rename(val original: String) : Naming
}

/** What went wrong, under what title. */
private data class Trouble(val title: String, val message: String)

/**
 * A remote folder: tap a folder to go in, a file for its details and to look at it; swipe or
 * hold for the rest, or select several to download or delete.
 *
 * [listings] keeps what each folder last listed, shown at once on coming back to it, at the
 * place it was scrolled to, while it is read again. [covered] says a page is shown over it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPage(
    model: AppModel,
    files: FilesModel,
    folder: String,
    listings: MutableMap<String, List<DirectoryEntry>>,
    covered: Boolean,
    actions: FilesActions,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var listing by remember(folder) { mutableStateOf(listings[folder]?.let(Listing::Loaded) ?: Listing.Loading) }
    var refreshing by remember { mutableStateOf(false) }
    var selection by remember(folder) { mutableStateOf<Set<String>?>(null) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var deleting by remember { mutableStateOf<List<String>>(emptyList()) }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    var shown by remember { mutableStateOf<FileShown?>(null) }
    val connected = files.state == FilesModel.State.Connected
    val createFailed = stringResource(R.string.file_create_failed)
    val renameFailed = stringResource(R.string.file_rename_failed)
    val deleteFailed = stringResource(R.string.file_delete_failed)
    val uploadFailed = stringResource(R.string.file_upload_failed)

    val entries = remember(listing) {
        (listing as? Listing.Loaded)?.entries.orEmpty().filter { it.name != "." && it.name != ".." }
    }
    // Folders first, then files, by name as Finder sorts them.
    val visible = remember(entries, model.showHidden) {
        entries
            .filter { model.showHidden || !it.name.startsWith(".") }
            .sortedWith(compareBy<DirectoryEntry> { !it.isFolder }.thenBy(NaturalOrder) { it.name })
    }

    suspend fun load() {
        if (files.state != FilesModel.State.Connected) {
            return
        }
        val loaded = try {
            Listing.Loaded(files.list(folder))
        } catch (e: Exception) {
            Listing.Failed(Describe.ssh(e))
        }
        listing = loaded
        if (loaded is Listing.Loaded) {
            listings[folder] = loaded.entries
        }
        // What went from the folder is no longer selected.
        if (loaded is Listing.Loaded) {
            selection = selection?.intersect(loaded.entries.map { it.name }.toSet())
        }
    }

    LaunchedEffect(folder, files.revision(folder), connected) { load() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) {
            return@rememberLauncherForActivityResult
        }
        val picked = try {
            uris.map { picked(context, it) }
        } catch (e: Exception) {
            trouble = Trouble(uploadFailed, e.message ?: e.javaClass.simpleName)
            return@rememberLauncherForActivityResult
        }
        // On the app's scope: the copies go on while another page shows.
        model.scope.launch { files.upload(picked, folder) }
    }

    fun commit(naming: Naming, name: String) {
        val original = (naming as? Naming.Rename)?.original
        val failed = if (original == null) createFailed else renameFailed
        if (name == original) {
            return
        }
        FileName.problem(name, entries.map { it.name })?.let {
            trouble = Trouble(failed, it)
            return
        }
        model.scope.launch {
            try {
                if (original != null) {
                    files.rename(original, name, folder)
                } else {
                    files.createFolder(name, folder)
                }
            } catch (e: Exception) {
                trouble = Trouble(failed, Describe.ssh(e))
            }
        }
    }

    fun delete(names: List<String>) {
        selection = null
        model.scope.launch {
            try {
                files.delete(names, folder)
            } catch (e: Exception) {
                trouble = Trouble(deleteFailed, Describe.ssh(e))
            }
        }
    }

    Scaffold(
        topBar = {
            val selected = selection
            if (selected != null) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { selection = null }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.done))
                        }
                    },
                    title = { Text(pluralStringResource(R.plurals.folder_selected, selected.size, selected.size)) },
                    actions = {
                        IconButton(
                            onClick = {
                                files.download(selected.map { RemotePath.join(folder, it) })
                                selection = null
                            },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Icon(Icons.Default.Download, contentDescription = stringResource(R.string.file_download))
                        }
                        IconButton(onClick = { deleting = selected.toList() }, enabled = selected.isNotEmpty()) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    },
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = actions.close) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.done))
                        }
                    },
                    title = { FolderTitle(files, folder, context) },
                    actions = {
                        FolderMenu(
                            model, files, connected,
                            canSelect = visible.isNotEmpty(),
                            onSelect = { selection = emptySet() },
                            onNewFolder = { naming = Naming.NewFolder },
                            onUpload = { picker.launch(arrayOf("*/*")) },
                            actions = actions,
                        )
                    },
                )
            }
        },
        bottomBar = { TransferBar(files) { actions.show(FilesPage.Transfers) } },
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
            // A folder not reachable now shows why, not what it had.
            val rows = if (connected || files.state == FilesModel.State.Reconnecting) visible else emptyList()
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { it.name }) { entry ->
                    val path = RemotePath.join(folder, entry.name)
                    val selected = selection
                    if (selected != null) {
                        EntryRow(
                            entry,
                            checked = entry.name in selected,
                            onClick = {
                                selection = if (entry.name in selected) selected - entry.name else selected + entry.name
                            },
                        )
                    } else {
                        EntryButton(
                            entry, path, files, actions,
                            onShow = { shown = it },
                            onRename = { naming = Naming.Rename(entry.name) },
                            onDelete = { deleting = listOf(entry.name) },
                        )
                    }
                }
            }
            FolderOverlay(files, listing, entries.isEmpty(), visible.isEmpty()) { scope.launch { load() } }
        }
    }

    naming?.let { current ->
        NameDialog(current, onDismiss = { naming = null }) { name ->
            naming = null
            commit(current, name)
        }
    }
    if (deleting.isNotEmpty()) {
        val names = deleting
        ConfirmDialog(
            title = if (names.size == 1) {
                stringResource(R.string.file_delete_one, names[0])
            } else {
                pluralStringResource(R.plurals.file_delete_several, names.size, names.size)
            },
            message = stringResource(R.string.file_delete_note),
            confirm = stringResource(R.string.delete),
            onConfirm = { delete(names) },
            onDismiss = { deleting = emptyList() },
        )
    }
    trouble?.let { ProblemDialog(it.message, title = it.title) { trouble = null } }
    // Not over a page shown on top, such as the preview it started: back again once that closes.
    if (!covered) {
        shown?.let { FileInfoSheet(files, it, onChange = { changed -> shown = changed }) { shown = null } }
    }
}

/** The folder's name, with the way up to the folders above it, home, and its path to copy. */
@Composable
private fun FolderTitle(files: FilesModel, folder: String, context: Context) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clickable { open = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (folder == "/") "/" else RemotePath.name(folder),
                modifier = Modifier.widthIn(max = 220.dp),
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.folder_path_menu))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem(R.string.file_copy_path, Icons.Default.ContentCopy) {
                open = false
                copyText(context, folder)
            }
            MenuItem(R.string.folder_home, Icons.Outlined.Home) {
                open = false
                files.path = RemotePath.ancestors(files.home)
            }
            if (folder != "/") {
                HorizontalDivider()
                val above = listOf("/") + RemotePath.ancestors(folder).dropLast(1)
                for (parent in above.reversed()) {
                    DropdownMenuItem(
                        text = { Text(if (parent == "/") "/" else RemotePath.name(parent)) },
                        leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                        onClick = {
                            open = false
                            files.path = RemotePath.ancestors(parent)
                        },
                    )
                }
            }
        }
    }
}

/** The bar's 更多: select, a new folder, upload, hidden files, the queue and what came down. */
@Composable
private fun FolderMenu(
    model: AppModel,
    files: FilesModel,
    connected: Boolean,
    canSelect: Boolean,
    onSelect: () -> Unit,
    onNewFolder: () -> Unit,
    onUpload: () -> Unit,
    actions: FilesActions,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.folder_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuEntry(R.string.folder_select, Icons.Outlined.CheckCircle, enabled = connected && canSelect) {
                open = false
                onSelect()
            }
            MenuEntry(R.string.folder_new, Icons.Outlined.CreateNewFolder, enabled = connected) {
                open = false
                onNewFolder()
            }
            MenuEntry(R.string.folder_upload, Icons.Outlined.UploadFile, enabled = connected) {
                open = false
                onUpload()
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.folder_show_hidden)) },
                leadingIcon = {
                    Icon(if (model.showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, contentDescription = null)
                },
                trailingIcon = { Checkbox(checked = model.showHidden, onCheckedChange = null) },
                onClick = { model.showHidden = !model.showHidden },
            )
            HorizontalDivider()
            MenuEntry(R.string.transfers_title, Icons.Outlined.SwapVert) {
                open = false
                actions.show(FilesPage.Transfers)
            }
            MenuEntry(R.string.downloads_title, Icons.Outlined.Download) {
                open = false
                actions.show(FilesPage.Downloads(files.downloadsFolder, null))
            }
        }
    }
}

@Composable
private fun MenuEntry(label: Int, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        enabled = enabled,
        onClick = onClick,
    )
}

/** A file or folder as a button: tap a folder to go in, a file for its details; swipe to delete or download, hold for the rest. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryButton(
    entry: DirectoryEntry,
    path: String,
    files: FilesModel,
    actions: FilesActions,
    onShow: (FileShown) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    SwipeRow(
        onDelete = onDelete,
        onStart = { files.download(listOf(path)) },
        startIcon = Lucide.DOWNLOAD,
        startLabel = R.string.file_download,
    ) {
        HoldBox {
            EntryRow(
                entry,
                onClick = {
                    if (entry.isFolder) {
                        files.path = RemotePath.ancestors(path)
                    } else {
                        // Not brought down on a tap: a large one would come down by mistake.
                        onShow(FileShown(path, entry))
                    }
                },
                onLongClick = { menu = true },
            )
            HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (entry.isFile) {
                    MenuItem(R.string.file_preview, Icons.Outlined.RemoveRedEye) {
                        menu = false
                        onShow(FileShown(path, entry, previewing = true))
                    }
                }
                MenuItem(R.string.file_download, Icons.Default.Download) {
                    menu = false
                    files.download(listOf(path))
                }
                MenuItem(R.string.file_rename, Icons.Default.Edit) {
                    menu = false
                    onRename()
                }
                MenuItem(R.string.file_copy_path, Icons.Default.ContentCopy) {
                    menu = false
                    copyText(context, path)
                }
                HorizontalDivider()
                MenuItem(R.string.delete, Icons.Default.Delete, destructive = true) {
                    menu = false
                    onDelete()
                }
            }
        }
    }
}

/** A file or folder in the list, with a box to tick while selecting. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(entry: DirectoryEntry, checked: Boolean? = null, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            entry.icon,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = if (entry.isFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f)) {
            Text(entry.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            val details = details(entry)
            if (details.isNotEmpty()) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        if (checked != null) {
            Checkbox(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun details(entry: DirectoryEntry): String {
    val parts = mutableListOf<String>()
    if (entry.kind == EntryKind.SYMLINK) {
        parts += stringResource(R.string.file_link)
    }
    if (entry.isFile) {
        parts += Format.size(entry.size)
    }
    entry.modified?.let { parts += Format.date(it.toLong()) }
    return parts.joinToString(" · ")
}

/** What the folder shows instead of its list: the session not up, the folder not read, or nothing in it to show. */
@Composable
private fun FolderOverlay(files: FilesModel, listing: Listing, empty: Boolean, noneShown: Boolean, onRetry: () -> Unit) {
    when (val state = files.state) {
        FilesModel.State.Connecting -> Waiting(stringResource(R.string.files_connecting))
        is FilesModel.State.Disconnected -> EmptyState(
            Icons.Outlined.LinkOff,
            stringResource(R.string.files_disconnected),
            body = state.reason,
            action = { Button(onClick = files::open) { Text(stringResource(R.string.files_reconnect)) } },
        )
        FilesModel.State.Connected, FilesModel.State.Reconnecting -> when {
            listing is Listing.Loading -> Waiting(stringResource(R.string.folder_loading))
            listing is Listing.Failed -> EmptyState(
                Icons.Outlined.Warning,
                stringResource(R.string.folder_unreadable),
                body = listing.reason,
                action = { TextButton(onClick = onRetry) { Text(stringResource(R.string.folder_retry)) } },
            )
            empty -> EmptyState(Icons.Outlined.Folder, stringResource(R.string.folder_empty))
            noneShown -> EmptyState(Icons.Outlined.FolderOff, stringResource(R.string.folder_only_hidden))
        }
    }
}

@Composable
private fun Waiting(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator()
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A new folder's name, or a new name for one already there, typed: the name is chosen to type over. */
@Composable
private fun NameDialog(naming: Naming, onDismiss: () -> Unit, onCommit: (String) -> Unit) {
    val initial = when (naming) {
        Naming.NewFolder -> stringResource(R.string.folder_new_name)
        is Naming.Rename -> naming.original
    }
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (naming) {
                    Naming.NewFolder -> stringResource(R.string.folder_new_title)
                    is Naming.Rename -> stringResource(R.string.file_rename_title, naming.original)
                },
            )
        },
        text = {
            OutlinedTextField(
                field,
                onValueChange = { field = it },
                modifier = Modifier.focusRequester(focus),
                label = { Text(stringResource(R.string.field_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onCommit(field.text) }),
            )
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        },
        confirmButton = {
            TextButton(onClick = { onCommit(field.text) }) {
                Text(stringResource(if (naming == Naming.NewFolder) R.string.create else R.string.file_rename_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A document picked from another app, by the name it gives it. */
private fun picked(context: Context, uri: Uri): PickedFile {
    val resolver = context.contentResolver
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: uri.lastPathSegment ?: "file"
    return PickedFile(name) { resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString()) }
}
