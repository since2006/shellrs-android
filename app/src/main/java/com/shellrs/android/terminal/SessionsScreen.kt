package com.shellrs.android.terminal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.ads.AdCard
import com.shellrs.android.ads.AdPlacement
import com.shellrs.android.ads.LoadsAd
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.OnTabAgain
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyWords
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.PageHeader
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.SectionTitle
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import com.shellrs.android.hosts.HostLine
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.RecentCard
import com.shellrs.android.hosts.title
import com.shellrs.core.Host

/** How many of the hosts connected lately it shows, on a phone and in a wide window. */
private const val RECENT_SHOWN = 3
private const val RECENT_SHOWN_WIDE = 6

/**
 * The terminals open: a tap shows one, its × ends it, and holding it offers the same. The hosts
 * connected lately under them, to connect to again: on a phone only while none is open, as the
 * hosts are a tab away; in a wide window, which opens on this page, always.
 */
@Composable
fun SessionsScreen(model: AppModel) {
    val wide = model.isWide
    val none = model.sessions.isEmpty()
    val recent = when {
        wide -> model.hosts.recent.take(RECENT_SHOWN_WIDE)
        none -> model.hosts.recent.take(RECENT_SHOWN)
        else -> emptyList()
    }
    val placement = if (wide && none) AdPlacement.START else AdPlacement.SESSIONS
    var failure by remember { mutableStateOf<String?>(null) }
    val connect = { host: Host -> model.openTerminal(host) { failure = it } }
    LoadsAd(model.ads, placement)

    val list = rememberLazyGridState()
    val scrolled by remember { derivedStateOf { list.canScrollBackward } }
    OnTabAgain(model) { list.animateScrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.tab_terminals), pane = wide)
        ScrollEdge(scrolled)
        LazyVerticalGrid(
            // The hosts' cards in columns; all else across them all.
            GridCells.Adaptive(if (wide) 200.dp else 2000.dp),
            Modifier.weight(1f).fillMaxWidth(),
            state = list,
            contentPadding = PaddingValues(horizontal = Space.x16),
            horizontalArrangement = Arrangement.spacedBy(Space.x8),
        ) {
            if (none) {
                across("none") {
                    EmptyWords(
                        stringResource(R.string.sessions_empty_title),
                        Modifier.fillMaxWidth(),
                        icon = Lucide.TERMINAL,
                        text = stringResource(R.string.sessions_empty_body),
                    ) {
                        ActionButton(stringResource(R.string.sessions_go_to_hosts), model::showHosts, kind = ButtonKind.SECONDARY)
                    }
                }
            } else {
                items(model.sessions, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.wider(Space.x12)) { SessionItem(model, it) }
                }
            }
            if (!wide) {
                ad(model, placement)
            }
            if (recent.isNotEmpty()) {
                across("recent") { SectionTitle(stringResource(R.string.hosts_recent), Modifier.padding(top = Space.x24)) }
                items(recent, key = { "h${it.id}" }) { host ->
                    if (wide) {
                        RecentCard(host, Modifier.fillMaxWidth().padding(bottom = Space.x8)) { connect(host) }
                    } else {
                        HostLine(host, Modifier.wider(Space.x12).pressable(onClick = { connect(host) }))
                    }
                }
            }
            if (wide) {
                ad(model, placement)
            }
            across("foot") { PageFoot() }
        }
    }
    ProblemDialog(failure) { failure = null }
}

/** [by] wider than its place at either side: a row's words line up with what is around it, and its press is seen past them. */
private fun Modifier.wider(by: Dp) = layout { measurable, constraints ->
    val out = by.roundToPx()
    val width = constraints.maxWidth + 2 * out
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-out, 0) }
}

private fun LazyGridScope.across(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

private fun LazyGridScope.ad(model: AppModel, placement: AdPlacement) {
    item(key = "ad", span = { GridItemSpan(maxLineSpan) }, contentType = "ad") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            AdCard(model.ads, placement, Modifier.padding(top = Space.x16).widthIn(max = 440.dp).fillMaxWidth())
        }
    }
}

/** A terminal in the list: a tap shows it, × ends it, and holding it offers what the terminal's menu does. */
@Composable
private fun SessionItem(model: AppModel, session: TerminalSession) {
    var menu by remember { mutableStateOf(false) }
    val colors = Theme.colors
    val name = session.host.title
    HoldBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .pressable(
                        resting = if (menu) colors.selected else Color.Unspecified,
                        onHold = { menu = true },
                        onClick = { model.show(session) },
                    )
                    .heightIn(min = Dimens.row)
                    .padding(horizontal = Space.x12, vertical = Space.x6),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                HostMark(session.host, os = session.os(model), size = 32.dp, dimmed = session.isClosed)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                    Text(name, style = Type.item, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    SessionState(session)
                }
            }
            if (session.isClosed) {
                IconAction(
                    Lucide.REFRESH_CW,
                    stringResource(R.string.sessions_reconnect_to, name),
                    session::start,
                    size = Dimens.icon,
                )
            }
            IconAction(
                Lucide.X,
                stringResource(if (session.isClosed) R.string.sessions_close_to else R.string.sessions_disconnect_from, name),
                { model.close(session) },
                size = Dimens.icon,
            )
        }
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (session.isClosed) {
                MenuAction(stringResource(R.string.terminal_reconnect), Lucide.REFRESH_CW) {
                    menu = false
                    session.start()
                }
            }
            // Takes it off the list too: one that ended by itself stays, to read or reconnect.
            MenuAction(
                stringResource(if (session.isClosed) R.string.close else R.string.terminal_disconnect),
                if (session.isClosed) Lucide.X else Lucide.UNPLUG,
                danger = !session.isClosed,
            ) {
                menu = false
                model.close(session)
            }
        }
    }
}

/** How a terminal does, under its name: a mark and a line. */
@Composable
private fun SessionState(session: TerminalSession) {
    val colors = Theme.colors
    val waits = session.prompt != null && !session.isClosed
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
        when {
            session.isClosed -> LucideIcon(Lucide.UNPLUG, null, size = 14.dp, tint = colors.warn, weight = Weight.STRONG)
            waits -> LucideIcon(Lucide.LOCK, null, size = 14.dp, tint = colors.warn, weight = Weight.STRONG)
            else -> Box(
                Modifier.size(8.dp).background(
                    if (session.state == TerminalSession.State.Connected) colors.okMark else colors.warnMark,
                    CircleShape,
                ),
            )
        }
        Text(
            if (waits) stringResource(R.string.sessions_waiting) else sessionStatus(session),
            style = Type.note,
            color = if (waits || session.isClosed) colors.warn else colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How a terminal is doing, in a line. */
@Composable
fun sessionStatus(session: TerminalSession): String = when (val state = session.state) {
    TerminalSession.State.Connecting -> stringResource(R.string.sessions_connecting)
    TerminalSession.State.Connected -> session.latency?.let {
        stringResource(R.string.sessions_connected_latency, it.toString())
    } ?: stringResource(R.string.sessions_connected)
    is TerminalSession.State.Closed -> state.reason ?: stringResource(R.string.terminal_disconnected)
}
