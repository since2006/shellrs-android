package com.shellrs.android.hosts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuRule
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.core.Group
import com.shellrs.core.Host
import com.shellrs.core.TreeNode

/** What the rows ask the page to do. */
internal class HostActions(
    /** A tap on the row: connects, or on a wide window shows what the host is. */
    val open: (Host) -> Unit,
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
internal sealed interface TreeRow {
    val key: String
    val parent: ULong?
    val depth: Int

    /** [name] has the group's own before it where the depth no longer shows whose it is. */
    data class OfGroup(
        val group: Group,
        val name: String,
        val expanded: Boolean,
        /** The hosts in it and in the groups in it. */
        val count: Int,
        override val depth: Int,
    ) : TreeRow {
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

    companion object {
        /** Deeper than this, a row goes no further in. */
        const val DEEPEST = 3

        /** The rows of [tree], each group's own under it while it is open. */
        fun of(tree: HostTree, open: (Group) -> Boolean, depth: Int = 0, above: Group? = null): List<TreeRow> = buildList {
            for (branch in tree.branches) {
                val expanded = open(branch.group)
                val name = if (depth > DEEPEST && above != null) "${above.name} / ${branch.group.name}" else branch.group.name
                add(OfGroup(branch.group, name, expanded, branch.tree.count, depth))
                if (expanded) {
                    addAll(of(branch.tree, open, depth + 1, branch.group))
                }
            }
            tree.hosts.forEach { add(OfHost(it, depth)) }
        }
    }
}

/** How far in a row at [depth] is, and the lines from the groups it is in to it. */
@Composable
internal fun Modifier.inTree(depth: Int): Modifier {
    val line = Theme.colors.line
    val steps = depth.coerceAtMost(TreeRow.DEEPEST)
    return drawBehind {
        repeat(steps) { step ->
            val x = (24.dp + INDENT * step).toPx() + 0.5.dp.toPx()
            drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
    }.padding(start = Space.x4 + INDENT * steps, end = Space.x8)
}

private val INDENT = 25.dp

/**
 * A host in the tree: its mark, its name and where it is, and at the end the terminals open on it.
 * A tap [HostActions.open]s it, and [connects] puts the button that connects at the end, where that
 * does something else. Swiped to the left it asks to delete, to the right it edits; held, a menu.
 */
@Composable
internal fun HostItem(
    host: Host,
    depth: Int,
    sessions: List<TerminalSession>,
    actions: HostActions,
    selected: Boolean = false,
    connects: Boolean = false,
) {
    var menu by remember { mutableStateOf(false) }
    val colors = Theme.colors
    Box(Modifier.inTree(depth)) {
        SwipeRow(
            onDelete = { actions.delete(TreeNode.Host(host.id)) },
            modifier = Modifier.clip(RoundedCornerShape(Radius.md)),
            onStart = { actions.edit(host) },
        ) {
            HoldBox {
                Row(
                    Modifier.then(if (selected) Modifier.background(colors.selected, RoundedCornerShape(Radius.md)) else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HostLine(
                        host,
                        Modifier
                            .weight(1f)
                            .semantics { this.selected = selected }
                            .pressable(
                                resting = if (menu) colors.selected else Color.Unspecified,
                                onHold = { menu = true },
                                onClick = { actions.open(host) },
                            ),
                        here = selected,
                    ) { OpenMark(sessions) }
                    if (connects) {
                        IconAction(
                            Lucide.SQUARE_TERMINAL,
                            stringResource(R.string.hosts_connect_to, host.title),
                            { actions.connect(host) },
                            size = Dimens.icon,
                        )
                    }
                }
                HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    HostMenu(host, actions) { menu = false }
                }
            }
        }
    }
}

/** A host's mark, name and login, with [end] after them; [here], it is the one shown. */
@Composable
internal fun HostLine(host: Host, modifier: Modifier = Modifier, here: Boolean = false, end: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.row)
            .padding(horizontal = Space.x12, vertical = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        HostMark(host, size = 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
                Text(
                    host.title,
                    style = Type.item,
                    color = Theme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (here) {
                    Cursor()
                }
            }
            Text(host.login, style = Type.data, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

/** `user@address`, a Telnet host's saying so. */
internal val Host.login: String
    @Composable get() = if (isSsh) subtitle else stringResource(R.string.hosts_telnet_subtitle, subtitle)

/** That a host has a terminal open, and how long its server takes to answer; or that the last one lost its connection. */
@Composable
internal fun OpenMark(sessions: List<TerminalSession>) {
    val session = sessions.lastOrNull { !it.isClosed } ?: sessions.lastOrNull() ?: return
    if (session.isClosed) {
        Text(stringResource(R.string.terminal_disconnected), style = Type.note, color = Theme.colors.warn, maxLines = 1)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
        LucideIcon(Lucide.TERMINAL, stringResource(R.string.hosts_open), size = 14.dp, tint = Theme.colors.accent, weight = Weight.STRONG)
        session.latency?.let { Text("$it ms", style = Type.data, color = Theme.colors.accent, maxLines = 1) }
    }
}

/** What a host held offers. */
@Composable
private fun HostMenu(host: Host, actions: HostActions, dismiss: () -> Unit) {
    MenuAction(stringResource(R.string.hosts_connect), Lucide.SQUARE_TERMINAL) {
        dismiss()
        actions.connect(host)
    }
    MenuAction(stringResource(R.string.hosts_edit_host_menu), Lucide.PENCIL) {
        dismiss()
        actions.edit(host)
    }
    MenuAction(stringResource(R.string.hosts_duplicate), Lucide.COPY) {
        dismiss()
        actions.duplicate(host)
    }
    MenuRule()
    MenuAction(stringResource(R.string.delete), Lucide.TRASH, danger = true) {
        dismiss()
        actions.delete(TreeNode.Host(host.id))
    }
}

/** A group in the tree: a tap folds or opens it; swiped or held as a host is. */
@Composable
internal fun GroupItem(row: TreeRow.OfGroup, actions: HostActions, onExpand: (Boolean) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val group = row.group
    Box(Modifier.inTree(row.depth)) {
        SwipeRow(
            onDelete = { actions.delete(TreeNode.Group(group.id)) },
            modifier = Modifier.clip(RoundedCornerShape(Radius.md)),
            onStart = { actions.editGroup(group) },
        ) {
            HoldBox {
                GroupLine(
                    row,
                    Modifier
                        .semantics {
                            if (row.expanded) {
                                collapse {
                                    onExpand(false)
                                    true
                                }
                            } else {
                                expand {
                                    onExpand(true)
                                    true
                                }
                            }
                        }
                        .pressable(onHold = { menu = true }, onClick = { onExpand(!row.expanded) }),
                )
                HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuAction(stringResource(R.string.hosts_new_host_menu), Lucide.SERVER) {
                        menu = false
                        actions.newHost(group.id)
                    }
                    MenuAction(stringResource(R.string.hosts_new_subgroup_menu), Lucide.FOLDER_PLUS) {
                        menu = false
                        actions.newGroup(group.id)
                    }
                    MenuAction(stringResource(R.string.hosts_rename_group_menu), Lucide.PENCIL) {
                        menu = false
                        actions.editGroup(group)
                    }
                    MenuRule()
                    MenuAction(stringResource(R.string.hosts_delete_group), Lucide.TRASH, danger = true) {
                        menu = false
                        actions.delete(TreeNode.Group(group.id))
                    }
                }
            }
        }
    }
}

@Composable
internal fun GroupLine(row: TreeRow.OfGroup, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit = {}) {
    val colors = Theme.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.rowCompact)
            .padding(horizontal = Space.x12, vertical = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x8),
    ) {
        LucideIcon(
            if (row.expanded) Lucide.CHEVRON_DOWN else Lucide.CHEVRON_RIGHT,
            null,
            size = 18.dp,
            tint = colors.textMuted,
            weight = Weight.STRONG,
        )
        Text(row.name, style = Type.button, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("${row.count}", style = Type.data, color = colors.textMuted)
        end()
    }
}

/** A host connected lately, over the tree: a tap connects to it again; held, the menu it has in the tree. */
@Composable
internal fun RecentTile(host: Host, actions: HostActions) {
    var menu by remember { mutableStateOf(false) }
    // Room for larger text without taking the next tile's place in the row away from normal ones.
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    HoldBox {
        RecentCard(host, Modifier.width(148.dp * scale), onHold = { menu = true }) { actions.connect(host) }
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            HostMenu(host, actions) { menu = false }
        }
    }
}

/** The card of a host connected lately. */
@Composable
internal fun RecentCard(host: Host, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val colors = Theme.colors
    Row(
        modifier
            .pressable(resting = colors.chrome, onHold = onHold, onClick = onClick)
            .border(1.dp, colors.line, RoundedCornerShape(Radius.md))
            .heightIn(min = 60.dp)
            .padding(horizontal = Space.x12, vertical = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        HostMark(host, size = 28.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(host.title, style = Type.body, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(host.address, style = Type.dataSm, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
