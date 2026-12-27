package com.shellrs.android.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.CountBadge
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.app.copyText
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.FloatingMenu
import com.shellrs.android.design.FolderIcon
import com.shellrs.android.design.FormField
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuRow
import com.shellrs.android.design.MenuRule
import com.shellrs.android.design.Opacity
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.PullToRead
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.Radius
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.WaitingPage
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import com.shellrs.android.tools.ToolBar
import com.shellrs.core.DirectoryEntry
import kotlinx.coroutines.launch
import java.io.FileNotFoundException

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
 * A remote folder: tap a folder to go in, a file for its details; swipe or hold for the rest, or
 * select several to download or delete. The batch under way stays at the foot, whatever folder shows.
 *
 * [listings] keeps what each folder last listed, shown at once on coming back to it, at the
 * place it was scrolled to, while it is read again.
 */
@Composable
fun FolderPage(model: AppModel, files: FilesModel, folder: String, listings: MutableMap<String, List<DirectoryEntry>>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var listing by remember(folder) { mutableStateOf(listings[folder]?.let(Listing::Loaded) ?: Listing.Loading) }
    var selection by remember(folder) { mutableStateOf<Set<String>?>(null) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var deleting by remember { mutableStateOf<List<String>>(emptyList()) }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    val connected = files.state == FilesModel.State.Connected
    val createFailed = stringResource(R.string.file_create_failed)
    val renameFailed = stringResource(R.string.file_rename_failed)
    val deleteFailed = stringResource(R.string.file_delete_failed)
    val uploadFailed = stringResource(R.string.file_upload_failed)
    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.canScrollBackward } }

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
            // What went from the folder is no longer selected.
            selection = selection?.intersect(loaded.entries.map { it.name }.toSet())
        }
    }

    LaunchedEffect(folder, files.revision(folder), connected) { load() }
    // Nothing can be done with what is selected until it is back.
    LaunchedEffect(connected) {
        if (!connected) {
            selection = null
        }
    }
    BackHandler(selection != null && files.pages.isEmpty()) { selection = null }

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
        model.scope.launch {
            try {
                if (original != null) {
                    files.rename(original, name, folder)
                } else {
                    files.createFolder(name, folder)
                }
            } catch (e: Exception) {
                trouble = Trouble(if (original == null) createFailed else renameFailed, Describe.ssh(e))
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

    Column(Modifier.fillMaxSize()) {
        val selected = selection
        if (selected != null) {
            ToolBar(pluralStringResource(R.plurals.folder_selected, selected.size, selected.size)) {
                ActionButton(stringResource(R.string.done), { selection = null }, kind = ButtonKind.PLAIN)
            }
        } else {
            ToolBar(
                title = if (folder == "/") "/" else RemotePath.name(folder),
                subtitle = if (folder == "/") null else {
                    { Text(folder, style = Type.dataSm, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.StartEllipsis) }
                },
                lead = if (folder == "/") null else {
                    { IconAction(Lucide.ARROW_LEFT, stringResource(R.string.folder_up), files::back) }
                },
                menu = { dismiss -> PathMenu(files, folder, dismiss) },
                opens = stringResource(R.string.folder_path_menu),
            ) {
                QueueAction(files)
                MoreAction(
                    model, files, connected,
                    canSelect = visible.isNotEmpty(),
                    onSelect = { selection = emptySet() },
                    onNewFolder = { naming = Naming.NewFolder },
                    onUpload = { picker.launch(arrayOf("*/*")) },
                )
            }
        }
        ScrollEdge(scrolled)
        val underWay = files.queue.head?.takeIf { selected == null && it.state == TransferEntry.State.ACTIVE }
        PullToRead(::load, Modifier.weight(1f)) {
            // A folder not reachable now shows why, not what it had.
            val rows = if (connected || files.state == FilesModel.State.Reconnecting) visible else emptyList()
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = Space.x8)) {
                items(rows, key = { it.name }) { entry ->
                    if (selected != null) {
                        val picked = entry.name in selected
                        FileRow(
                            entry.name, entry.isFolder, entry.details(),
                            onClick = { selection = if (picked) selected - entry.name else selected + entry.name },
                            picked = picked,
                        )
                    } else {
                        EntryButton(
                            entry, RemotePath.join(folder, entry.name), files,
                            onRename = { naming = Naming.Rename(entry.name) },
                            onDelete = { deleting = listOf(entry.name) },
                        )
                    }
                }
                item {
                    // With a bar under the list, that is what keeps clear of the system's.
                    if (selected != null || underWay != null) Spacer(Modifier.height(Space.x16)) else PageFoot(Space.x16)
                }
            }
            FolderOverlay(files, listing, entries.isEmpty(), visible.isEmpty()) { scope.launch { load() } }
        }
        if (selected != null) {
            FootBar {
                Row(Modifier.padding(horizontal = Space.x8, vertical = Space.x4)) {
                    BarAction(R.string.file_download, Lucide.DOWNLOAD, selected.isNotEmpty(), Modifier.weight(1f)) {
                        files.download(selected.map { RemotePath.join(folder, it) })
                        selection = null
                    }
                    BarAction(R.string.delete, Lucide.TRASH, selected.isNotEmpty(), Modifier.weight(1f), danger = true) {
                        deleting = selected.toList()
                    }
                }
            }
        } else if (underWay != null) {
            FootBar {
                Box(Modifier.padding(horizontal = Space.x8)) {
                    TransferRow(underWay, files, onOpen = { files.show(FilesPage.Transfers) })
                }
            }
        }
    }

    naming?.let { current ->
        NameDialog(current, entries.map { it.name }, onDismiss = { naming = null }) { name ->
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
}

/** What the folder's name opens: its path to copy, home, and the folders above it. */
@Composable
private fun PathMenu(files: FilesModel, folder: String, dismiss: () -> Unit) {
    val context = LocalContext.current
    MenuAction(stringResource(R.string.file_copy_path), Lucide.COPY) {
        dismiss()
        copyText(context, folder)
    }
    MenuAction(stringResource(R.string.folder_home), Lucide.HOUSE) {
        dismiss()
        files.path = RemotePath.ancestors(files.home)
    }
    if (folder != "/") {
        MenuRule()
        val above = listOf("/") + RemotePath.ancestors(folder).dropLast(1)
        for (parent in above.reversed()) {
            MenuRow(
                onClick = {
                    dismiss()
                    files.path = RemotePath.ancestors(parent)
                },
            ) {
                FolderIcon(size = Dimens.icon)
                Text(
                    if (parent == "/") "/" else RemotePath.name(parent),
                    style = Type.body,
                    color = Theme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
        }
    }
}

/** 传输队列, with how many batches have not ended over its corner. */
@Composable
private fun QueueAction(files: FilesModel) {
    val count = files.queue.unfinishedCount
    val title = stringResource(R.string.transfers_title)
    val label = if (count == 0) title else "$title · ${pluralStringResource(R.plurals.transfers_unfinished, count, count)}"
    Box {
        IconAction(Lucide.ARROW_UP_DOWN, label, { files.show(FilesPage.Transfers) }, size = Dimens.icon)
        if (count > 0) {
            CountBadge(count, Modifier.align(Alignment.TopEnd).offset(y = 2.dp))
        }
    }
}

/** 更多: select, a new folder, upload, the queue and what came down, and hidden files. */
@Composable
private fun MoreAction(
    model: AppModel,
    files: FilesModel,
    connected: Boolean,
    canSelect: Boolean,
    onSelect: () -> Unit,
    onNewFolder: () -> Unit,
    onUpload: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }

    @Composable
    fun ColumnScope.choice(label: Int, icon: Lucide, enabled: Boolean = true, action: () -> Unit) {
        MenuAction(stringResource(label), icon, enabled = enabled) {
            open = false
            action()
        }
    }
    Box {
        IconAction(Lucide.ELLIPSIS, stringResource(R.string.folder_more), { open = true }, on = open, size = Dimens.icon)
        FloatingMenu(open, { open = false }) {
            choice(R.string.folder_select, Lucide.LIST_CHECKS, connected && canSelect, onSelect)
            choice(R.string.folder_new, Lucide.FOLDER_PLUS, connected, onNewFolder)
            choice(R.string.folder_upload, Lucide.UPLOAD, connected, onUpload)
            MenuRule()
            choice(R.string.transfers_title, Lucide.ARROW_UP_DOWN) { files.show(FilesPage.Transfers) }
            choice(R.string.downloads_title, Lucide.DOWNLOAD) { files.show(FilesPage.Downloads(files.downloadsFolder, null)) }
            MenuRule()
            MenuRow(
                Modifier.semantics { toggleableState = ToggleableState(model.showHidden) },
                onClick = {
                    open = false
                    model.showHidden = !model.showHidden
                },
            ) {
                LucideIcon(Lucide.EYE, null, tint = Theme.colors.text)
                Text(stringResource(R.string.folder_show_hidden), Modifier.weight(1f), style = Type.body, color = Theme.colors.text)
                if (model.showHidden) {
                    LucideIcon(Lucide.CHECK, null, size = 18.dp, tint = Theme.colors.accent, weight = Weight.STRONG)
                }
            }
        }
    }
}

/** What stays under the list, clear of the system's bar. */
@Composable
private fun FootBar(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        ScrollEdge(true)
        Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) { content() }
    }
}

/** What to do with all that is selected. */
@Composable
private fun BarAction(label: Int, icon: Lucide, enabled: Boolean, modifier: Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) Theme.colors.danger else Theme.colors.text
    Row(
        modifier
            .alpha(if (enabled) 1f else Opacity.disabled)
            .pressable(enabled = enabled, onClick = onClick)
            .heightIn(min = Dimens.rowSetting)
            .padding(horizontal = Space.x12),
        horizontalArrangement = Arrangement.spacedBy(Space.x8, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LucideIcon(icon, null, tint = color)
        Text(stringResource(label), style = Type.button, color = color, maxLines = 1)
    }
}

/** A file or folder as a button: tap a folder to go in, a file for its details; swipe to delete or download, hold for the rest. */
@Composable
private fun EntryButton(entry: DirectoryEntry, path: String, files: FilesModel, onRename: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }

    @Composable
    fun choice(label: Int, icon: Lucide, danger: Boolean = false, action: () -> Unit) {
        MenuAction(stringResource(label), icon, danger = danger) {
            menu = false
            action()
        }
    }
    SwipeRow(
        onDelete = onDelete,
        onStart = { files.download(listOf(path)) },
        startIcon = Lucide.DOWNLOAD,
        startLabel = R.string.file_download,
        modifier = Modifier.clip(RoundedCornerShape(Radius.md)),
    ) {
        HoldBox {
            FileRow(
                entry.name,
                entry.isFolder,
                entry.details(),
                onClick = {
                    if (entry.isFolder) {
                        files.path = RemotePath.ancestors(path)
                    } else {
                        // Not brought down on a tap: a large one would come down by mistake.
                        files.show(FilesPage.Details(path, entry))
                    }
                },
                held = menu,
                onHold = { menu = true },
            )
            HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (entry.isFile) {
                    choice(R.string.file_preview, Lucide.EYE) {
                        val details = FilesPage.Details(path, entry)
                        files.show(details)
                        files.askToPreview(details)
                    }
                }
                choice(R.string.file_download, Lucide.DOWNLOAD) { files.download(listOf(path)) }
                choice(R.string.file_rename, Lucide.PENCIL, action = onRename)
                choice(R.string.file_copy_path, Lucide.COPY) { copyText(context, path) }
                MenuRule()
                choice(R.string.delete, Lucide.TRASH, danger = true, action = onDelete)
            }
        }
    }
}

/** What the folder shows instead of its list: the session not up, the folder not read, or nothing in it to show. */
@Composable
private fun FolderOverlay(files: FilesModel, listing: Listing, empty: Boolean, noneShown: Boolean, onRetry: () -> Unit) {
    when (val state = files.state) {
        FilesModel.State.Connecting -> WaitingPage(stringResource(R.string.files_connecting))
        is FilesModel.State.Disconnected -> EmptyPage(stringResource(R.string.files_disconnected), icon = Lucide.UNPLUG, text = state.reason) {
            ActionButton(stringResource(R.string.files_reconnect), files::open)
        }
        FilesModel.State.Connected, FilesModel.State.Reconnecting -> when {
            listing is Listing.Loading -> WaitingPage(stringResource(R.string.folder_loading))
            listing is Listing.Failed -> EmptyPage(stringResource(R.string.folder_unreadable), icon = Lucide.FOLDER_X, text = listing.reason) {
                ActionButton(stringResource(R.string.folder_retry), onRetry, kind = ButtonKind.SECONDARY)
            }
            empty -> EmptyPage(stringResource(R.string.folder_empty), icon = Lucide.FOLDER)
            noneShown -> EmptyPage(stringResource(R.string.folder_only_hidden), icon = Lucide.EYE_OFF)
        }
    }
}

/**
 * A new folder's name, or a new name for one already there, typed: the name is chosen to type over.
 * One that will not do, as when it is among those [taken], says why and stays to be changed.
 */
@Composable
private fun NameDialog(naming: Naming, taken: List<String>, onDismiss: () -> Unit, onCommit: (String) -> Unit) {
    val original = (naming as? Naming.Rename)?.original
    val initial = original ?: stringResource(R.string.folder_new_name)
    var name by remember { mutableStateOf(initial) }
    var problem by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val commit = {
        problem = if (name == original) null else FileName.problem(name, taken)
        when {
            problem != null -> {}
            name == original -> onDismiss()
            else -> onCommit(name)
        }
    }
    QuestionDialog(
        title = if (original == null) stringResource(R.string.folder_new_title) else stringResource(R.string.file_rename_title, original),
        text = null,
        answers = listOf(
            DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY, onDismiss),
            DialogAnswer(stringResource(if (original == null) R.string.create else R.string.file_rename_confirm), ButtonKind.PRIMARY, commit),
        ),
        onDismiss = onDismiss,
    ) {
        FormField(
            stringResource(R.string.field_name),
            name,
            {
                name = it
                problem = null
            },
            Modifier.focusRequester(focus),
            error = problem,
            chosen = TextRange(0, initial.length),
            onDone = commit,
        )
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    }
}

/** A document picked from another app, by the name it gives it. */
private fun picked(context: Context, uri: Uri): PickedFile {
    val resolver = context.contentResolver
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: uri.lastPathSegment ?: "file"
    return PickedFile(name) { resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString()) }
}
