package com.shellrs.android.hosts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.deletingGroup
import com.shellrs.android.describe.deletingHost
import com.shellrs.core.Dependents
import com.shellrs.core.Group
import com.shellrs.core.Host
import com.shellrs.core.TreeNode
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** What is about to be deleted, and what goes with it. */
private sealed interface Deletion {
    val name: String
    val dependents: Dependents

    data class OfHost(val host: Host, override val dependents: Dependents) : Deletion {
        override val name get() = host.title
    }

    data class OfGroup(val group: Group, override val dependents: Dependents) : Deletion {
        override val name get() = group.name
    }
}

/** What the rows ask the list to do. */
private class HostActions(
    val connect: (Host) -> Unit,
    val edit: (Host) -> Unit,
    val duplicate: (Host) -> Unit,
    /** Asks first. */
    val delete: (TreeNode) -> Unit,
    /** A new host, in the group given. */
    val newHost: (ULong?) -> Unit,
    /** A new group, in the group given. */
    val newGroup: (ULong?) -> Unit,
    val editGroup: (Group) -> Unit,
)

/** A row of the tree as the list lays it out: a group or a host, at its depth. */
private sealed interface TreeRow {
    val key: String
    val parent: ULong?
    val depth: Int

    data class OfGroup(val group: Group, val expanded: Boolean, override val depth: Int) : TreeRow {
        override val key get() = "g${group.id}"
        override val parent get() = group.parent
    }

    data class OfHost(val host: Host, override val depth: Int) : TreeRow {
        override val key get() = "h${host.id}"
        override val parent get() = host.group
    }

    val node: TreeNode
        get() = when (this) {
            is OfGroup -> TreeNode.Group(group.id)
            is OfHost -> TreeNode.Host(host.id)
        }
}

/** The rows of [tree], each group's own under it while it is open. */
private fun rows(tree: HostTree, open: (Group) -> Boolean, depth: Int = 0): List<TreeRow> = buildList {
    for (branch in tree.branches) {
        val expanded = open(branch.group)
        add(TreeRow.OfGroup(branch.group, expanded, depth))
        if (expanded) {
            addAll(rows(branch.tree, open, depth + 1))
        }
    }
    tree.hosts.forEach { add(TreeRow.OfHost(it, depth)) }
}

/** How many of the latest connected go above the tree. */
private const val RECENT_SHOWN = 3

/**
 * The 主机 tab: the saved hosts as a tree of groups, the latest connected above it. Tap a host to
 * connect, swipe or hold a row for the rest, 排序 to drag.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostListScreen(model: AppModel) {
    val hosts = model.hosts
    var query by rememberSaveable { mutableStateOf("") }
    var searchShown by rememberSaveable { mutableStateOf(false) }
    // The groups folded in the search's results, for this search only.
    val foldedInSearch = remember { mutableStateListOf<ULong>() }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var editingHost by remember { mutableStateOf<HostSubject?>(null) }
    var editingGroup by remember { mutableStateOf<GroupSubject?>(null) }
    var deleting by remember { mutableStateOf<Deletion?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }

    val searching = query.isNotBlank()
    val tree = HostTree.of(hosts.groups, hosts.hosts, query)
    val showsRecent = !searching && !sorting && hosts.recent.isNotEmpty()
    val isEmpty = hosts.hosts.isEmpty() && hosts.groups.isEmpty()

    // Each search opens every group again, as the desktop's does.
    LaunchedEffect(query) { foldedInSearch.clear() }

    val actions = HostActions(
        connect = { host ->
            try {
                model.connect(host)
            } catch (e: Exception) {
                failure = Describe.store(e)
            }
        },
        edit = { editingHost = HostSubject.Edit(it) },
        duplicate = { host ->
            try {
                hosts.duplicate(host)
            } catch (e: Exception) {
                failure = Describe.store(e)
            }
        },
        delete = { node ->
            val dependents = hosts.dependents(node)
            deleting = when (node) {
                is TreeNode.Host -> hosts.host(node.id)?.let { Deletion.OfHost(it, dependents) }
                is TreeNode.Group -> hosts.group(node.id)?.let { Deletion.OfGroup(it, dependents) }
            }
        },
        newHost = { editingHost = HostSubject.New(it) },
        newGroup = { editingGroup = GroupSubject.New(it) },
        editGroup = { editingGroup = GroupSubject.Edit(it) },
    )

    Scaffold(
        topBar = {
            if (searchShown) {
                SearchBar(query, onQuery = { query = it }, onClose = {
                    query = ""
                    searchShown = false
                })
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.tab_hosts)) },
                    actions = {
                        if (!isEmpty) {
                            TextButton(onClick = { sorting = !sorting }) {
                                Text(stringResource(if (sorting) R.string.done else R.string.hosts_sort))
                            }
                        }
                        if (!sorting) {
                            IconButton(onClick = { searchShown = true }) {
                                Icon(Icons.Default.Search, contentDescription = stringResource(R.string.hosts_search))
                            }
                            Box {
                                IconButton(onClick = { adding = true }) {
                                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.hosts_new))
                                }
                                DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                                    MenuItem(R.string.hosts_new_host_menu, Icons.Outlined.Dns) {
                                        adding = false
                                        actions.newHost(null)
                                    }
                                    MenuItem(R.string.hosts_new_group_menu, Icons.Default.CreateNewFolder) {
                                        adding = false
                                        actions.newGroup(null)
                                    }
                                }
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                isEmpty -> EmptyState(
                    Icons.Outlined.Dns,
                    stringResource(R.string.hosts_empty_title),
                    body = stringResource(R.string.hosts_empty_body),
                    action = {
                        Button(onClick = { actions.newHost(null) }) { Text(stringResource(R.string.hosts_new_host)) }
                    },
                )
                searching && tree.isEmpty -> EmptyState(
                    Icons.Outlined.SearchOff,
                    stringResource(R.string.hosts_no_results, query.trim()),
                )
                sorting -> SortingList(model, tree)
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    if (showsRecent) {
                        header(R.string.hosts_recent)
                        items(hosts.recent.take(RECENT_SHOWN), key = { "r${it.id}" }) { host ->
                            HostButton(host, depth = 0, actions)
                        }
                        header(R.string.hosts_all)
                    }
                    val open = { group: Group ->
                        if (searching) group.id !in foldedInSearch else group.expanded
                    }
                    items(rows(tree, open), key = { it.key }) { row ->
                        when (row) {
                            is TreeRow.OfGroup -> GroupButton(row, actions) { expanded ->
                                // Open or not as the core keeps it, so the desktop's choice comes
                                // along with sync. A search's results open every group, and fold
                                // one for the search only, as the desktop's.
                                when {
                                    !searching -> hosts.setExpanded(row.group, expanded)
                                    expanded -> foldedInSearch.remove(row.group.id)
                                    else -> foldedInSearch.add(row.group.id)
                                }
                            }
                            is TreeRow.OfHost -> HostButton(row.host, row.depth, actions)
                        }
                    }
                }
            }
        }
    }

    editingHost?.let { HostEditor(model, it) { editingHost = null } }
    editingGroup?.let { GroupEditor(model, it) { editingGroup = null } }
    deleting?.let { deletion ->
        val goes = when (deletion) {
            is Deletion.OfHost -> Describe.deletingHost(deletion.dependents)
            is Deletion.OfGroup -> Describe.deletingGroup(deletion.dependents)
        }
        val open = stringResource(R.string.hosts_delete_open_terminals)
        ConfirmDialog(
            title = stringResource(R.string.delete_named, deletion.name),
            message = goes?.let { "$it\n$open" } ?: open,
            confirm = stringResource(R.string.delete),
            onConfirm = {
                try {
                    when (deletion) {
                        is Deletion.OfHost -> hosts.delete(deletion.host)
                        is Deletion.OfGroup -> hosts.delete(deletion.group)
                    }
                } catch (e: Exception) {
                    failure = Describe.store(e)
                }
            },
            onDismiss = { deleting = null },
        )
    }
    ProblemDialog(failure ?: hosts.problem) {
        failure = null
        hosts.problem = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cancel))
            }
        },
        title = {
            TextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text(stringResource(R.string.hosts_search)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        actions = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.hosts_clear_search))
                }
            }
        },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

private fun LazyListScope.header(title: Int) {
    item(key = "header-$title") {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun MenuItem(label: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(stringResource(label), color = color) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = color) },
        onClick = onClick,
    )
}

/**
 * A row that swipes: toward the start to delete (asked first), toward the end to edit. Either
 * swipe springs back once it has asked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeRow(onDelete: () -> Unit, onEdit: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val deleting = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            val editing = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        when {
                            deleting -> MaterialTheme.colorScheme.errorContainer
                            editing -> MaterialTheme.colorScheme.primaryContainer
                            else -> Color.Transparent
                        },
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = if (deleting) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                if (deleting) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                } else if (editing) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit))
                }
            }
        },
        onDismiss = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> onDelete()
                SwipeToDismissBoxValue.StartToEnd -> onEdit()
                SwipeToDismissBoxValue.Settled -> {}
            }
            scope.launch { state.reset() }
        },
    ) {
        Surface { content() }
    }
}

/** A host's row: tap to connect. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HostButton(host: Host, depth: Int, actions: HostActions) {
    var menu by remember { mutableStateOf(false) }
    SwipeRow(onDelete = { actions.delete(TreeNode.Host(host.id)) }, onEdit = { actions.edit(host) }) {
        Box {
            HostRow(
                host,
                Modifier.combinedClickable(onClick = { actions.connect(host) }, onLongClick = { menu = true }),
                depth,
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuItem(R.string.hosts_connect, Icons.Default.Terminal) {
                    menu = false
                    actions.connect(host)
                }
                MenuItem(R.string.hosts_edit_host_menu, Icons.Default.Edit) {
                    menu = false
                    actions.edit(host)
                }
                MenuItem(R.string.hosts_duplicate, Icons.Default.ContentCopy) {
                    menu = false
                    actions.duplicate(host)
                }
                HorizontalDivider()
                MenuItem(R.string.delete, Icons.Default.Delete, destructive = true) {
                    menu = false
                    actions.delete(TreeNode.Host(host.id))
                }
            }
        }
    }
}

/** A host in the list: its mark, name and where it is. */
@Composable
fun HostRow(host: Host, modifier: Modifier = Modifier, depth: Int = 0, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp + INDENT * depth, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HostMark(host)
        Column(Modifier.weight(1f)) {
            Text(host.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (host.isSsh) host.subtitle else stringResource(R.string.hosts_telnet_subtitle, host.subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupButton(row: TreeRow.OfGroup, actions: HostActions, onExpand: (Boolean) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val group = row.group
    SwipeRow(onDelete = { actions.delete(TreeNode.Group(group.id)) }, onEdit = { actions.editGroup(group) }) {
        Box {
            GroupRow(
                row,
                Modifier.combinedClickable(onClick = { onExpand(!row.expanded) }, onLongClick = { menu = true }),
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuItem(R.string.hosts_new_host_menu, Icons.Outlined.Dns) {
                    menu = false
                    actions.newHost(group.id)
                }
                MenuItem(R.string.hosts_new_subgroup_menu, Icons.Default.CreateNewFolder) {
                    menu = false
                    actions.newGroup(group.id)
                }
                MenuItem(R.string.hosts_rename_group_menu, Icons.Default.Edit) {
                    menu = false
                    actions.editGroup(group)
                }
                HorizontalDivider()
                MenuItem(R.string.hosts_delete_group, Icons.Default.Delete, destructive = true) {
                    menu = false
                    actions.delete(TreeNode.Group(group.id))
                }
            }
        }
    }
}

@Composable
private fun GroupRow(row: TreeRow.OfGroup, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    val turn by animateFloatAsState(if (row.expanded) 0f else -90f, label = "chevron")
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp + INDENT * row.depth, end = 16.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.width(36.dp))
        Text(row.group.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
        Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.rotate(turn))
    }
}

/**
 * The tree while 排序 is on: drag a row by its handle among its siblings, groups among groups and
 * hosts among hosts, as the core keeps them. A group being dragged folds first, so what is in it
 * goes along.
 */
@Composable
private fun SortingList(model: AppModel, tree: HostTree) {
    // Folded here only while dragging, not in the store.
    val folded = remember { mutableStateListOf<ULong>() }
    val open = { group: Group -> group.expanded && group.id !in folded }
    var order by remember { mutableStateOf(rows(tree, open)) }
    var dragging by remember { mutableStateOf<TreeRow?>(null) }
    LaunchedEffect(tree, folded.toList()) {
        if (dragging == null) {
            order = rows(tree, open)
        }
    }
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val moving = order.firstOrNull { it.key == from.key } ?: return@rememberReorderableLazyListState
        val over = order.firstOrNull { it.key == to.key } ?: return@rememberReorderableLazyListState
        if (moving.parent == over.parent && moving::class == over::class) {
            order = order.toMutableList().apply { add(to.index, removeAt(from.index)) }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        items(order, key = { it.key }) { row ->
            ReorderableItem(reorder, key = row.key) { isDragging ->
                Surface(tonalElevation = if (isDragging) 4.dp else 0.dp) {
                    val handle = @Composable {
                        Icon(
                            Icons.Default.DragHandle,
                            contentDescription = stringResource(R.string.hosts_drag),
                            modifier = Modifier.draggableHandle(
                                onDragStarted = {
                                    dragging = row
                                    if (row is TreeRow.OfGroup && row.expanded) {
                                        folded += row.group.id
                                        order = rows(tree, open)
                                    }
                                },
                                onDragStopped = {
                                    dragging = null
                                    commit(model, tree, row, order)
                                    folded.clear()
                                },
                            ),
                        )
                    }
                    when (row) {
                        is TreeRow.OfGroup -> GroupRow(row, trailing = handle)
                        is TreeRow.OfHost -> HostRow(row.host, depth = row.depth, trailing = handle)
                    }
                }
            }
        }
    }
}

/** Has the store keep where [row] was dropped among its siblings in [order]. */
private fun commit(model: AppModel, tree: HostTree, row: TreeRow, order: List<TreeRow>) {
    val siblings = all(tree).filter { it.parent == row.parent && it::class == row::class }
    val nodes = siblings.map { it.node }
    val index = siblings.indexOfFirst { it.key == row.key }
    val destination = order.filter { it.parent == row.parent && it::class == row::class }.indexOfFirst { it.key == row.key }
    val drop = HostTree.drop(index, destination, nodes) ?: return
    model.hosts.move(row.node, drop)
}

/** Every row of [tree], open or not. */
private fun all(tree: HostTree): List<TreeRow> = rows(tree, { true })

private val INDENT = 24.dp
