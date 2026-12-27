package com.shellrs.android.status

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.gms.ads.nativead.NativeAd
import com.shellrs.android.R
import com.shellrs.android.ads.AdGridCard
import com.shellrs.android.ads.AdPlacement
import com.shellrs.android.ads.LoadsAd
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.OnTabAgain
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.CheckMark
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuRule
import com.shellrs.android.design.Opacity
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.PageHeader
import com.shellrs.android.design.Radius
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.SearchField
import com.shellrs.android.design.SectionTitle
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.HostTree
import com.shellrs.android.hosts.login
import com.shellrs.android.hosts.subtitle
import com.shellrs.android.hosts.title
import com.shellrs.android.terminal.PromptDialog
import com.shellrs.core.DiskUsage
import com.shellrs.core.Host
import com.shellrs.core.HostSnapshot
import com.shellrs.core.Prompt
import com.shellrs.core.PromptKind

/** What 状态 shows over its list; a host by its public id. */
sealed interface StatusRoute {
    /** A host's details. */
    data class Host(val id: String) : StatusRoute

    data class Processes(val id: String) : StatusRoute

    /** Which hosts it shows. */
    data object Choice : StatusRoute
}

/** What a page of 状态 has the others and the dialogs over them do. */
class StatusActions(
    val open: (StatusRoute) -> Unit,
    val back: () -> Unit,
    /** Answers what a host's login asks. */
    val answer: (HostMonitor) -> Unit,
    val connect: (Host) -> Unit,
)

/**
 * 状态: the hosts chosen for it, each with its load; over them a host's details once one is tapped,
 * its processes, or which hosts to show. As iOS's `StatusTab`.
 */
@Composable
fun StatusScreen(model: AppModel) {
    val status = model.status
    val path = model.statusPath
    var answering by remember { mutableStateOf<HostMonitor?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    // Each page is as it was once the one over it goes.
    val pages = rememberSaveableStateHolder()
    val actions = StatusActions(
        open = { path += it },
        back = {
            pages.removeState(path.size)
            path.removeAt(path.lastIndex)
        },
        answer = { answering = it },
        connect = { host -> model.openTerminal(host) { failure = it } },
    )
    BackHandler(path.isNotEmpty()) { actions.back() }
    Box(Modifier.fillMaxSize().background(Theme.colors.bg)) {
        pages.SaveableStateProvider(path.size) {
            val host = { id: String -> status.shownHosts.firstOrNull { it.publicId == id }?.let(status::monitor) }
            when (val route = path.lastOrNull()) {
                null -> StatusList(model, actions)
                is StatusRoute.Host -> host(route.id)?.let { HostStatusScreen(model, it, actions) } ?: HostGone(actions.back)
                is StatusRoute.Processes -> host(route.id)?.let { ProcessesPage(model, it, actions.back) } ?: HostGone(actions.back)
                StatusRoute.Choice -> HostChoice(model, actions.back)
            }
        }
    }
    answering?.let { monitor ->
        (monitor.state as? HostMonitor.State.Asking)?.prompt?.let { prompt ->
            key(prompt.id) {
                PromptDialog(monitor.host.subtitle, prompt) { reply ->
                    monitor.answer(reply)
                    answering = null
                }
            }
        }
    }
    ProblemDialog(failure) { failure = null }
}

/**
 * One of 状态's pages while it is here and no terminal covers it: the connections are made while
 * any is, and [monitor]'s details are read while it shows them.
 */
@Composable
fun StatusPage(model: AppModel, monitor: HostMonitor? = null) {
    val covered = model.terminalCoversTabs
    DisposableEffect(covered, monitor) {
        if (!covered) {
            model.status.pageAppeared()
            monitor?.showDetails()
        }
        onDispose {
            if (!covered) {
                monitor?.hideDetails()
                model.status.pageDisappeared()
            }
        }
    }
}

/** The narrowest a card in the grid, and a column of a host's details. */
internal val CARD_MINIMUM = 320.dp

/** The widest a page of rows. */
internal val ROWS_MAXIMUM = 640.dp

/**
 * The hosts chosen for 状态, each with its load: tap one for its details. A card each, as many
 * side by side as fit, one on a phone.
 */
@Composable
private fun StatusList(model: AppModel, actions: StatusActions) {
    val status = model.status
    val hosts = status.shownHosts
    val wide = model.isWide
    val choose = { actions.open(StatusRoute.Choice) }
    StatusPage(model)
    val grid = rememberLazyGridState()
    val scrolled by remember { derivedStateOf { grid.canScrollBackward } }
    OnTabAgain(model) { grid.animateScrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.tab_status), pane = wide) {
            if (status.candidates.isNotEmpty()) {
                IconAction(
                    Lucide.LIST_CHECKS,
                    stringResource(R.string.status_choose_hosts),
                    choose,
                    size = if (wide) Dimens.icon else Dimens.iconLg,
                )
            }
        }
        if (hosts.isEmpty()) {
            val none = status.candidates.isEmpty()
            EmptyPage(
                stringResource(R.string.status_empty_title),
                icon = Lucide.GAUGE,
                text = stringResource(if (none) R.string.status_no_ssh_hosts else R.string.status_empty_body),
            ) {
                if (none) {
                    ActionButton(stringResource(R.string.sessions_go_to_hosts), model::showHosts, kind = ButtonKind.SECONDARY)
                } else {
                    ActionButton(stringResource(R.string.status_choose_hosts), choose)
                }
            }
            return@Column
        }
        ScrollEdge(scrolled)
        // A wide window's grid has an ad after the first host, as iOS's; a phone's column has none.
        LoadsAd(model.ads, AdPlacement.WIDE_STATUS, wide)
        val card: @Composable (Host) -> Unit = { StatusCard(model, it, status.monitor(it), actions) }
        LazyVerticalGrid(
            GridCells.Adaptive(CARD_MINIMUM),
            Modifier.fillMaxSize(),
            state = grid,
            contentPadding = PaddingValues(start = Space.x16, end = Space.x16, top = Space.x4),
            horizontalArrangement = Arrangement.spacedBy(Space.x12),
            verticalArrangement = Arrangement.spacedBy(Space.x12),
        ) {
            items(hosts.take(1), key = { it.publicId }) { card(it) }
            // Only an ad that is there takes a cell: none yet, none to be had or none built in leaves no gap.
            if (wide && model.ads.ad(AdPlacement.WIDE_STATUS)?.content is NativeAd) {
                item(key = "ad", contentType = "ad") { AdGridCard(model.ads, AdPlacement.WIDE_STATUS) }
            }
            items(hosts.drop(1), key = { it.publicId }) { card(it) }
            item(key = "foot", span = { GridItemSpan(maxLineSpan) }) { PageFoot(Space.x8) }
        }
    }
}

/**
 * A host's card in the list: a tap opens it, or answers what its login asks; holding it offers to
 * connect, read again or take it off 状态, and so does swiping it away (not red, and not asked: the
 * host stays).
 */
@Composable
private fun StatusCard(model: AppModel, host: Host, monitor: HostMonitor, actions: StatusActions) {
    var menu by remember { mutableStateOf(false) }
    val colors = Theme.colors
    val shape = RoundedCornerShape(Radius.lg)
    SwipeRow(
        onDelete = { model.status.setShown(false, host) },
        endIcon = Lucide.EYE_OFF,
        endLabel = R.string.status_remove_from_status,
        danger = false,
        modifier = Modifier.clip(shape),
    ) {
        HoldBox {
            Column(
                Modifier
                    .fillMaxWidth()
                    .pressable(
                        radius = Radius.lg,
                        resting = if (menu) colors.selected else colors.chrome,
                        onHold = { menu = true },
                    ) { if (monitor.isAsking) actions.answer(monitor) else actions.open(StatusRoute.Host(monitor.id)) }
                    .border(1.dp, colors.line, shape)
                    .padding(top = Space.x12, bottom = Space.x16),
                verticalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                CardHead(monitor, actions)
                monitor.snapshot?.takeIf { monitor.state !is HostMonitor.State.Unsupported }?.let {
                    CardFigures(model.status, monitor, it, Modifier.padding(horizontal = Space.x16))
                }
            }
            HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuAction(stringResource(R.string.hosts_connect), Lucide.SQUARE_TERMINAL) {
                    menu = false
                    actions.connect(host)
                }
                MenuAction(stringResource(R.string.status_read_again), Lucide.REFRESH_CW) {
                    menu = false
                    monitor.reconnect()
                }
                MenuRule()
                MenuAction(stringResource(R.string.status_remove_from_status), Lucide.EYE_OFF) {
                    menu = false
                    model.status.setShown(false, host)
                }
            }
        }
    }
}

/** A card's host and how it is doing, its processes and a terminal a tap away. */
@Composable
private fun CardHead(monitor: HostMonitor, actions: StatusActions) {
    val live = monitor.state == HostMonitor.State.Live
    Row(
        // The icons' own room goes into the card's edge.
        Modifier.heightIn(min = Dimens.touch).padding(start = Space.x16, end = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HostMark(monitor.host, dimmed = !live)
        Column(
            Modifier.weight(1f).padding(horizontal = Space.x12),
            verticalArrangement = Arrangement.spacedBy(Space.x2),
        ) {
            Text(monitor.host.title, style = Type.itemStrong, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            StatusLine(monitor)
        }
        if (monitor.isAsking) {
            LucideIcon(
                Lucide.CHEVRON_RIGHT,
                null,
                Modifier.padding(end = Space.x12),
                size = 18.dp,
                tint = Theme.colors.textMuted,
                weight = Weight.STRONG,
            )
        } else {
            // Nothing to read on a host not connected, or not Linux.
            IconAction(
                Lucide.LIST_FILTER,
                stringResource(R.string.status_view_processes),
                { actions.open(StatusRoute.Processes(monitor.id)) },
                enabled = live,
                size = Dimens.icon,
            )
            IconAction(
                Lucide.SQUARE_TERMINAL,
                stringResource(R.string.status_open_terminal),
                { actions.connect(monitor.host) },
                size = Dimens.icon,
            )
        }
    }
}

/**
 * A host's rings, and its network and load beside them, or under them where that does not fit: the
 * same on every card of a list, as none measures its own figures. Those of a host not connected now
 * are faint: they are what was read last.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardFigures(status: StatusModel, monitor: HostMonitor, snapshot: HostSnapshot, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val load = @Composable {
        snapshot.load?.let {
            // The five and fifteen minutes' are in the details.
            Text(
                stringResource(R.string.status_load_value, StatusFormat.load(it.one)),
                style = Type.note.copy(fontFeatureSettings = "tnum"),
                color = Theme.colors.textMuted,
                maxLines = 1,
            )
        }
    }
    val widest = listOf(
        measurer.measure(StatusFormat.evenRate(0.0), Type.data).size.width to 20.dp,
        measurer.measure(stringResource(R.string.status_load_value, "00.00"), Type.note).size.width to 0.dp,
    )
    val side = with(LocalDensity.current) { widest.maxOf { (text, icon) -> text.toDp() + icon } }
    val main = snapshot.mainInterface
    val described = main?.let { stringResource(R.string.status_rates, StatusFormat.rate(it.received), StatusFormat.rate(it.transmitted)) }
    BoxWithConstraints(modifier.fillMaxWidth().alpha(if (monitor.state == HostMonitor.State.Live) 1f else Opacity.stale)) {
        val gap = listOf(18.dp, 12.dp, 8.dp).firstOrNull { RING * 3 + it * 2 + Space.x12 + side <= maxWidth }
        if (gap != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                Rings(monitor, snapshot, gap, status.turned) { status.turned = !status.turned }
                Column(
                    Modifier.weight(1f).padding(top = Space.x2),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(Space.x6),
                ) {
                    if (main != null) {
                        Column(
                            Modifier.clearAndSetSemantics { contentDescription = described.orEmpty() },
                            verticalArrangement = Arrangement.spacedBy(Space.x6),
                        ) {
                            RateFigure(main.received, received = true)
                            RateFigure(main.transmitted, received = false)
                        }
                    }
                    load()
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Space.x12)) {
                Rings(monitor, snapshot, null, status.turned) { status.turned = !status.turned }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.x16), verticalArrangement = Arrangement.spacedBy(Space.x4)) {
                    if (main != null) {
                        Row(
                            Modifier.clearAndSetSemantics { contentDescription = described.orEmpty() },
                            horizontalArrangement = Arrangement.spacedBy(Space.x16),
                        ) {
                            RateFigure(main.received, received = true)
                            RateFigure(main.transmitted, received = false)
                        }
                    }
                    load()
                }
            }
        }
    }
}

/**
 * The CPU, the memory and the main disk as rings [gap] apart, or sharing the width when it is
 * `null`; [turned], the load, the swap and how busy the disks are. A tap turns every card's together,
 * unless there is no [onTurn].
 */
@Composable
internal fun Rings(monitor: HostReadings, snapshot: HostSnapshot, gap: Dp?, turned: Boolean = false, onTurn: (() -> Unit)? = null) {
    val memory = snapshot.memory
    val memoryTitle = stringResource(R.string.status_memory)
    val swapTitle = stringResource(R.string.status_swap)
    val disk = mainDisk(monitor.disks)
    val diskTitle = disk?.let { stringResource(R.string.status_disk_named, it.mount) }
    BoxWithConstraints(if (gap != null) Modifier.width(RING * 3 + gap * 2) else Modifier.fillMaxWidth()) {
        // What a name may take, not to meet the next.
        val room = if (gap != null) RING + gap - Space.x4 else maxWidth / 3 - Space.x4
        val tile = @Composable { front: @Composable () -> Unit, back: (@Composable () -> Unit)? ->
            if (onTurn != null) TurningTile(turned, onTurn, back, front) else front()
        }
        val tiles = listOf<@Composable () -> Unit>(
            {
                tile({ RingTile("CPU", snapshot.cpu?.total, room) }) { LoadTile(snapshot.load, snapshot.cores, room) }
            },
            {
                tile(
                    { RingTile(memoryTitle, memory.percent, room) },
                    if (memory.swapTotal > 0uL) {
                        { RingTile(swapTitle, memory.swapPercent, room) }
                    } else {
                        null
                    },
                )
            },
            {
                if (disk != null && diskTitle != null) {
                    tile(
                        { RingTile(diskTitle, disk.percent, room) },
                        // The busiest disk's: on most hosts, the one there is.
                        if (snapshot.diskIo != null) {
                            { RingTile("I/O", snapshot.diskBusy, room) }
                        } else {
                            null
                        },
                    )
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(gap ?: 0.dp)) {
            for (one in tiles) {
                Box(if (gap != null) Modifier.width(RING) else Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { one() }
            }
        }
    }
}

/** `/`, or the biggest disk where there is none. */
private fun mainDisk(disks: List<DiskUsage>?): DiskUsage? =
    disks.orEmpty().let { all -> all.firstOrNull { it.mount == "/" } ?: all.maxByOrNull { it.total } }

/** How a host on 状态 is doing, in a line or two: connected and how quickly, or why not. */
@Composable
fun StatusLine(monitor: HostMonitor) {
    val colors = Theme.colors
    when (val state = monitor.state) {
        HostMonitor.State.Idle, HostMonitor.State.Connecting -> Line({ Dot(waiting = true) }, stringResource(R.string.sessions_connecting), colors.textMuted)
        is HostMonitor.State.Asking -> Line({ Sign(Lucide.LOCK, colors.warn) }, asking(state.prompt), colors.warn)
        HostMonitor.State.Live -> {
            val problem = monitor.readingProblem
            if (problem != null) {
                Line({ Sign(Lucide.TRIANGLE_ALERT, colors.warn) }, problem, colors.warn)
            } else {
                LiveLine(monitor)
            }
        }
        is HostMonitor.State.Unsupported -> Text(
            Describe.unsupportedSystem(state.system),
            style = Type.note,
            color = colors.textMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        is HostMonitor.State.Failed -> Line({ Sign(Lucide.CIRCLE_ALERT, colors.danger) }, state.reason, colors.danger)
    }
}

@Composable
private fun Line(sign: @Composable () -> Unit, text: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
        // Level with the first line.
        Box(Modifier.heightIn(min = firstLine()), contentAlignment = Alignment.Center) { sign() }
        Text(text, style = Type.note, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun firstLine(): Dp = with(LocalDensity.current) { Type.note.lineHeight.toDp() }

@Composable
private fun Sign(icon: Lucide, color: Color) {
    LucideIcon(icon, null, size = 14.dp, tint = color, weight = Weight.STRONG)
}

/** 「在线 · 6 ms · 运行 87d 5h」 on one line where it fits, else the uptime on a line of its own: never broken in the middle of it. */
@Composable
private fun LiveLine(monitor: HostMonitor) {
    val connection = listOfNotNull(
        stringResource(R.string.status_online),
        monitor.latency?.let { stringResource(R.string.status_latency, it.toString()) },
    ).joinToString(" · ")
    val uptime = monitor.snapshot?.uptime?.let { stringResource(R.string.status_uptime_short, StatusFormat.shortUptime(it)) }
    val measurer = rememberTextMeasurer()
    Row(horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
        Box(Modifier.heightIn(min = firstLine()), contentAlignment = Alignment.Center) {
            // Until the CPU is in, which takes a second reading (the network's speeds too): what the card has is half of it.
            Dot(waiting = monitor.snapshot?.cpu == null)
        }
        BoxWithConstraints {
            val whole = listOfNotNull(connection, uptime).joinToString(" · ")
            val fits = uptime == null || measurer.measure(whole, Type.note, maxLines = 1).size.width <= constraints.maxWidth
            Column {
                for (line in if (fits) listOf(whole) else listOf(connection, uptime.orEmpty())) {
                    Text(line, style = Type.note, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The dot before how a host is: green once the readings are in, orange and breathing while they are on their way. */
@Composable
private fun Dot(waiting: Boolean) {
    if (waiting) {
        val transition = rememberInfiniteTransition(label = "dot")
        val faint by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "faint")
        val described = stringResource(R.string.status_reading)
        Box(
            Modifier
                .size(8.dp)
                .graphicsLayer { alpha = 1f - 0.7f * faint }
                .scale(1f - 0.25f * faint)
                .background(Theme.colors.warnMark, CircleShape)
                .clearAndSetSemantics { contentDescription = described },
        )
    } else {
        Box(Modifier.size(8.dp).background(Theme.colors.okMark, CircleShape).clearAndSetSemantics {})
    }
}

/** What the login asks, as a card says it: a tap answers. */
@Composable
fun asking(prompt: Prompt): String = stringResource(
    when (prompt.kind) {
        is PromptKind.UnknownHost -> R.string.status_asking_unknown_host
        is PromptKind.HostKeyChanged -> R.string.status_asking_key_changed
        is PromptKind.Password, is PromptKind.KeyboardInteractive -> R.string.status_asking_password
        is PromptKind.Passphrase -> R.string.status_asking_passphrase
    },
)

/** Which hosts 状态 shows: this device's own choice, each a tap on or off, by the groups they are in. */
@Composable
private fun HostChoice(model: AppModel, onBack: () -> Unit) {
    val status = model.status
    var query by rememberSaveable { mutableStateOf("") }
    val sections = HostTree.of(model.hosts.groups, status.candidates, query).sections
    val list = rememberLazyListState()
    // The connections stay while one chooses, and are made for each chosen.
    StatusPage(model)
    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.status_choose_hosts), onBack) {
            ActionButton(stringResource(R.string.done), onBack, kind = ButtonKind.PLAIN)
        }
        Column(Modifier.widthIn(max = ROWS_MAXIMUM).imePadding()) {
            SearchField(
                query,
                stringResource(R.string.status_search_hosts),
                stringResource(R.string.hosts_clear_search),
                {
                    query = it
                    list.requestScrollToItem(0)
                },
                Modifier.padding(horizontal = Space.x16, vertical = Space.x4),
            )
            if (sections.isEmpty()) {
                EmptyPage(stringResource(R.string.hosts_no_results, query.trim())) {
                    ActionButton(stringResource(R.string.hosts_clear_search), { query = "" }, kind = ButtonKind.PLAIN)
                }
                return@Column
            }
            ScrollEdge(list.canScrollBackward)
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(horizontal = Space.x16, vertical = Space.x8),
                verticalArrangement = Arrangement.spacedBy(Space.x16),
            ) {
                if (query.isBlank()) {
                    item(key = "note") {
                        Text(
                            stringResource(R.string.status_picker_note),
                            Modifier.padding(horizontal = Space.x4),
                            style = Type.note,
                            color = Theme.colors.textMuted,
                        )
                    }
                }
                items(sections, key = { (group, _) -> "in $group" }) { (group, hosts) ->
                    Column {
                        if (group != null) {
                            SectionTitle(group)
                        }
                        CardColumn {
                            hosts.forEachIndexed { index, host ->
                                if (index > 0) {
                                    CardLine()
                                }
                                ChoiceRow(host, status.isShown(host)) { status.setShown(it, host) }
                            }
                        }
                    }
                }
                item(key = "foot") { PageFoot(0.dp) }
            }
        }
    }
}

@Composable
private fun ChoiceRow(host: Host, shown: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(shown, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = Dimens.row)
            .padding(horizontal = Space.x16, vertical = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        HostMark(host, size = 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(host.title, style = Type.item, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(host.login, style = Type.data, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CheckMark(shown)
    }
}

/** The first line of a page over the list. */
@Composable
internal fun BackHeader(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    PageHeader(title, under = true, lead = { IconAction(Lucide.ARROW_LEFT, stringResource(R.string.back), onBack) }) {
        actions()
        Spacer(Modifier.width(Space.x4))
    }
}

/** A host's page asked for once it is no longer on 状态: deleted, or taken off through sync. */
@Composable
private fun HostGone(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BackHeader("", onBack)
        EmptyPage(stringResource(R.string.status_host_gone), icon = Lucide.SERVER)
    }
}
