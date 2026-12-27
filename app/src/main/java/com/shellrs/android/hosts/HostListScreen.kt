package com.shellrs.android.hosts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.ads.AdPlacement
import com.shellrs.android.ads.LoadsAd
import com.shellrs.android.ads.adItem
import com.shellrs.android.app.AppLayout
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.AppTab
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.deletingGroup
import com.shellrs.android.describe.deletingHost
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.FloatingMenu
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.PageHeader
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.SearchField
import com.shellrs.android.design.SectionTitle
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.core.Dependents
import com.shellrs.core.Group
import com.shellrs.core.Host
import com.shellrs.core.TreeNode
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** What is about to be deleted, and what goes with it. */
private sealed interface Deletion {
    val dependents: Dependents

    data class OfHost(val host: Host, override val dependents: Dependents) : Deletion

    data class OfGroup(val group: Group, override val dependents: Dependents) : Deletion
}

/** How many of the latest connected go above the tree. */
private const val RECENT_SHOWN = 6

/**
 * The 主机 page: the saved hosts as a tree of groups, the latest connected in a row above it, a
 * search over both. On a phone a tap connects. A wide window has what the host is beside the list,
 * or in its place where the two do not fit: a tap shows it there, and the button at a row's end
 * connects. Swipe or hold a row for the rest, 排序 to drag.
 */
@Composable
fun HostListScreen(model: AppModel) {
    val hosts = model.hosts
    var query by rememberSaveable { mutableStateOf("") }
    // The groups folded in the search's results, for this search only.
    val foldedInSearch = remember { mutableStateListOf<ULong>() }
    var sorting by rememberSaveable { mutableStateOf(false) }
    // The host a wide window shows, once one is chosen.
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingHost by remember { mutableStateOf<HostSubject?>(null) }
    var editingGroup by remember { mutableStateOf<GroupSubject?>(null) }
    var deleting by remember { mutableStateOf<Deletion?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    // Each search opens every group again, as the desktop's does.
    LaunchedEffect(query) { foldedInSearch.clear() }

    val connect = { host: Host -> model.openTerminal(host) { failure = it } }
    val actions = HostActions(
        open = { host -> if (model.isWide) chosen = host.id.toLong() else connect(host) },
        connect = connect,
        edit = { editingHost = HostSubject.Edit(it) },
        duplicate = { host ->
            try {
                val copy = hosts.duplicate(host)
                if (model.isWide) {
                    chosen = copy.toLong()
                }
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

    val picked = chosen?.let { hosts.host(it.toULong()) }
    // Beside the list there is always one, while there are any: the one connected to last.
    val beside = if (model.detailBeside) picked ?: hosts.recent.firstOrNull() ?: hosts.hosts.firstOrNull() else null
    val list = @Composable { modifier: Modifier ->
        HostColumn(
            model,
            actions,
            query,
            {
                query = it
                // What is found from its top, and the whole list from its own after.
                listState.requestScrollToItem(0)
            },
            sorting,
            { sorting = it },
            foldedInSearch,
            listState,
            shown = beside?.id,
            modifier,
        )
    }
    Row(Modifier.fillMaxSize().background(Theme.colors.bg)) {
        if (model.isWide && !model.detailBeside && picked != null) {
            BackHandler { chosen = null }
            HostDetail(model, picked, actions, onBack = { chosen = null })
        } else if (beside != null) {
            list(Modifier.width(AppLayout.LIST.dp))
            Box(Modifier.width(1.dp).fillMaxHeight().background(Theme.colors.line))
            HostDetail(model, beside, actions, Modifier.weight(1f))
        } else {
            list(Modifier.weight(1f))
        }
    }

    editingHost?.let { HostEditor(model, it) { editingHost = null } }
    editingGroup?.let { GroupEditor(model, it) { editingGroup = null } }
    deleting?.let { deletion ->
        DeleteDialog(deletion, onDismiss = { deleting = null }) {
            deleting = null
            try {
                when (deletion) {
                    is Deletion.OfHost -> hosts.delete(deletion.host)
                    is Deletion.OfGroup -> hosts.delete(deletion.group)
                }
            } catch (e: Exception) {
                failure = Describe.store(e)
            }
        }
    }
    ProblemDialog(failure ?: hosts.problem) {
        failure = null
        hosts.problem = null
    }
}

/** The list with its title, buttons and search. */
@Composable
private fun HostColumn(
    model: AppModel,
    actions: HostActions,
    query: String,
    onQuery: (String) -> Unit,
    sorting: Boolean,
    onSorting: (Boolean) -> Unit,
    foldedInSearch: MutableList<ULong>,
    listState: LazyListState,
    /** The host whose details are beside the list. */
    shown: ULong?,
    modifier: Modifier,
) {
    val hosts = model.hosts
    val wide = model.isWide
    val searching = query.isNotBlank()
    val tree = HostTree.of(hosts.groups, hosts.hosts, query)
    val isEmpty = hosts.hosts.isEmpty() && hosts.groups.isEmpty()
    val showsRecent = !searching && hosts.recent.isNotEmpty()
    // As on iOS: after 最近连接, or first without them; a banner on a phone, a native ad where there is room.
    val showsAd = !searching && !sorting && !isEmpty
    val adPlacement = if (wide) AdPlacement.WIDE_HOSTS else AdPlacement.HOSTS
    LoadsAd(model.ads, adPlacement, showsAd)
    val focus = LocalFocusManager.current

    Column(modifier.fillMaxHeight()) {
        PageHeader(
            stringResource(R.string.tab_hosts),
            pane = wide,
            // Where the sidebar is put away, the way back to it.
            lead = if (wide && !model.sidebarVisible) {
                { IconAction(Lucide.PANEL_LEFT_OPEN, stringResource(R.string.sidebar_show), { model.setSidebarVisible(true) }) }
            } else {
                null
            },
        ) {
            HeaderActions(model, actions, sorting, onSorting, canSort = !isEmpty && !searching)
        }
        if (isEmpty) {
            NoHosts(model, actions)
            return@Column
        }
        if (!sorting) {
            SearchField(
                query,
                stringResource(R.string.hosts_search),
                stringResource(R.string.hosts_clear_search),
                onQuery,
                Modifier.padding(horizontal = Space.x16, vertical = Space.x4),
            )
            BackHandler(searching) {
                onQuery("")
                focus.clearFocus()
            }
        }
        ScrollEdge(if (sorting) false else listState.canScrollBackward)
        when {
            sorting -> SortingList(model, tree)
            searching && tree.isEmpty -> EmptyPage(stringResource(R.string.hosts_no_results, query.trim()), Modifier.imePadding()) {
                ActionButton(stringResource(R.string.hosts_clear_search), { onQuery("") }, kind = ButtonKind.PLAIN)
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().imePadding(),
                state = listState,
                contentPadding = PaddingValues(top = if (searching) Space.x8 else Space.x12, bottom = Space.x24),
            ) {
                if (showsRecent) {
                    item(key = "recent") {
                        Column(Modifier.padding(bottom = Space.x16)) {
                            SectionTitle(stringResource(R.string.hosts_recent), Modifier.padding(horizontal = Space.x16))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = Space.x16),
                                horizontalArrangement = Arrangement.spacedBy(Space.x8),
                            ) {
                                // By place, not by host: the one just connected to comes first in sight, where
                                // keys would keep the row on the tile that was.
                                items(hosts.recent.take(RECENT_SHOWN)) { RecentTile(it, actions) }
                            }
                        }
                    }
                }
                if (showsAd) {
                    adItem(model.ads, adPlacement)
                }
                if (showsRecent) {
                    item(key = "all") { SectionTitle(stringResource(R.string.hosts_all), Modifier.padding(horizontal = Space.x16)) }
                }
                val open = { group: Group -> if (searching) group.id !in foldedInSearch else group.expanded }
                items(TreeRow.of(tree, open), key = { it.key }) { row ->
                    when (row) {
                        is TreeRow.OfGroup -> GroupItem(row, actions) { expanded ->
                            // Open or not as the core keeps it, so the desktop's choice comes along
                            // with sync. A search's results open every group, and fold one for the
                            // search only, as the desktop's.
                            when {
                                !searching -> hosts.setExpanded(row.group, expanded)
                                expanded -> foldedInSearch.remove(row.group.id)
                                else -> foldedInSearch.add(row.group.id)
                            }
                        }
                        is TreeRow.OfHost -> HostItem(
                            row.host,
                            row.depth,
                            model.sessionsOn(row.host),
                            actions,
                            selected = row.host.id == shown,
                            connects = wide,
                        )
                    }
                }
            }
        }
    }
}

/** 排序 and 新建 at the end of the title; 完成 alone while sorting. */
@Composable
private fun HeaderActions(model: AppModel, actions: HostActions, sorting: Boolean, onSorting: (Boolean) -> Unit, canSort: Boolean) {
    var adding by remember { mutableStateOf(false) }
    val size = if (model.isWide) Dimens.icon else Dimens.iconLg
    if (sorting) {
        ActionButton(stringResource(R.string.done), { onSorting(false) }, kind = ButtonKind.PLAIN)
        return
    }
    if (canSort) {
        IconAction(Lucide.ARROW_UP_DOWN, stringResource(R.string.hosts_sort), { onSorting(true) }, size = size)
    }
    Box {
        IconAction(Lucide.PLUS, stringResource(R.string.hosts_new), { adding = true })
        FloatingMenu(adding, { adding = false }) {
            MenuAction(stringResource(R.string.hosts_new_host_menu), Lucide.SERVER) {
                adding = false
                actions.newHost(null)
            }
            MenuAction(stringResource(R.string.hosts_new_group_menu), Lucide.FOLDER_PLUS) {
                adding = false
                actions.newGroup(null)
            }
        }
    }
}

@Composable
private fun NoHosts(model: AppModel, actions: HostActions) {
    EmptyPage(stringResource(R.string.hosts_empty_title), icon = Lucide.SERVER, text = stringResource(R.string.hosts_empty_body)) {
        ActionButton(
            stringResource(R.string.hosts_join_sync),
            {
                model.tab = AppTab.SETTINGS
                model.showingSync = true
            },
            kind = ButtonKind.SECONDARY,
        )
        ActionButton(stringResource(R.string.hosts_new_host), { actions.newHost(null) })
    }
}

/** Asks before a host or a group goes, saying what goes with it. */
@Composable
private fun DeleteDialog(deletion: Deletion, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val name = when (deletion) {
        is Deletion.OfHost -> deletion.host.title
        is Deletion.OfGroup -> deletion.group.name
    }
    val goes = when (deletion) {
        is Deletion.OfHost -> Describe.deletingHost(deletion.dependents)
        is Deletion.OfGroup -> Describe.deletingGroup(deletion.dependents)
    }
    val open = stringResource(R.string.hosts_delete_open_terminals)
    QuestionDialog(
        stringResource(R.string.delete_named, name),
        goes?.let { "$it\n$open" } ?: open,
        listOf(
            DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY, onDismiss),
            DialogAnswer(stringResource(R.string.delete), ButtonKind.DANGER, onDelete),
        ),
        onDismiss,
    )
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
    var order by remember { mutableStateOf(TreeRow.of(tree, open)) }
    var dragging by remember { mutableStateOf<TreeRow?>(null) }
    LaunchedEffect(tree, folded.toList()) {
        if (dragging == null) {
            order = TreeRow.of(tree, open)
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
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(vertical = Space.x8)) {
        items(order, key = { it.key }) { row ->
            ReorderableItem(reorder, key = row.key) { isDragging ->
                val colors = Theme.colors
                Box(Modifier.fillMaxWidth().background(if (isDragging) colors.selected else colors.bg).inTree(row.depth)) {
                    val handle = @Composable {
                        LucideIcon(
                            Lucide.GRIP_VERTICAL,
                            stringResource(R.string.hosts_drag),
                            tint = colors.textMuted,
                            modifier = Modifier.draggableHandle(
                                onDragStarted = {
                                    dragging = row
                                    if (row is TreeRow.OfGroup && row.expanded) {
                                        folded += row.group.id
                                        order = TreeRow.of(tree, open)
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
                        is TreeRow.OfGroup -> GroupLine(row) { handle() }
                        is TreeRow.OfHost -> HostLine(row.host) { handle() }
                    }
                }
            }
        }
    }
}

/** Has the store keep where [row] was dropped among its siblings in [order]. */
private fun commit(model: AppModel, tree: HostTree, row: TreeRow, order: List<TreeRow>) {
    val siblings = TreeRow.of(tree, { true }).filter { it.parent == row.parent && it::class == row::class }
    val nodes = siblings.map { it.node }
    val index = siblings.indexOfFirst { it.key == row.key }
    val destination = order.filter { it.parent == row.parent && it::class == row::class }.indexOfFirst { it.key == row.key }
    val drop = HostTree.drop(index, destination, nodes) ?: return
    model.hosts.move(row.node, drop)
}

/** A host in the lists of the pages still to be redrawn: its mark, name and where it is. */
@Composable
fun HostRow(host: Host, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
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
