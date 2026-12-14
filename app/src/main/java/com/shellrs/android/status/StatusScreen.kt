package com.shellrs.android.status

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.android.gms.ads.nativead.NativeAd
import com.shellrs.android.R
import com.shellrs.android.ads.AdGridCard
import com.shellrs.android.ads.AdPlacement
import com.shellrs.android.ads.LoadsAd
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.DialogBars
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.Footer
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SidebarButton
import com.shellrs.android.describe.Describe
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.HostRow
import com.shellrs.android.hosts.matches
import com.shellrs.android.hosts.title
import com.shellrs.android.terminal.PromptDialog
import com.shellrs.core.DiskUsage
import com.shellrs.core.Host
import com.shellrs.core.HostSnapshot
import com.shellrs.core.Prompt
import com.shellrs.core.PromptKind

/**
 * 状态, the first tab: the hosts chosen for it, each with its load, a host's details over them when
 * one is tapped. As iOS's `StatusTab`.
 */
@Composable
fun StatusScreen(model: AppModel) {
    val status = model.status
    val id = model.statusHost
    if (id != null) {
        BackHandler { model.statusHost = null }
        val host = status.shownHosts.firstOrNull { it.publicId == id }
        if (host != null) {
            HostStatusScreen(model, status.monitor(host)) { model.statusHost = null }
        } else {
            HostGone { model.statusHost = null }
        }
        return
    }
    StatusList(model)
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

/**
 * The hosts chosen for 状态, each with its load: tap one for its details. A card each, as many
 * side by side as fit (one on a phone), each at least 320 wide.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusList(model: AppModel) {
    val status = model.status
    val hosts = status.shownHosts
    var choosing by rememberSaveable { mutableStateOf(false) }
    var answering by remember { mutableStateOf<HostMonitor?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    StatusPage(model)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_status)) },
                navigationIcon = { SidebarButton(model) },
                actions = {
                    if (status.candidates.isNotEmpty()) {
                        IconButton(onClick = { choosing = true }) {
                            Icon(Icons.Outlined.Checklist, contentDescription = stringResource(R.string.status_choose_hosts))
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (hosts.isEmpty()) {
            EmptyState(
                Icons.Outlined.Speed,
                stringResource(R.string.status_empty_title),
                Modifier.padding(padding),
                body = stringResource(if (status.candidates.isEmpty()) R.string.status_no_ssh_hosts else R.string.status_empty_body),
                action = if (status.candidates.isEmpty()) {
                    null
                } else {
                    { Button(onClick = { choosing = true }) { Text(stringResource(R.string.status_choose_hosts)) } }
                },
            )
        } else {
            // A wide window's grid has an ad after the first host, as iOS's; a phone's column has none.
            val showsAd = model.isWide
            LoadsAd(model.ads, AdPlacement.WIDE_STATUS, showsAd)
            val card: @Composable (Host) -> Unit = { host ->
                val monitor = status.monitor(host)
                StatusCard(model, host, monitor, onFailure = { failure = it }) {
                    if (monitor.isAsking) {
                        // The login waits: answer before anything else.
                        answering = monitor
                    } else {
                        model.statusHost = monitor.id
                    }
                }
            }
            LazyVerticalGrid(
                GridCells.Adaptive(CARD_MINIMUM),
                Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(hosts.take(1), key = { it.publicId }) { card(it) }
                // Only an ad that is there takes a cell: none yet, none to be had or none built in leaves no gap.
                if (showsAd && model.ads.ad(AdPlacement.WIDE_STATUS)?.content is NativeAd) {
                    item(key = "ad", contentType = "ad") { AdGridCard(model.ads, AdPlacement.WIDE_STATUS) }
                }
                items(hosts.drop(1), key = { it.publicId }) { card(it) }
            }
        }
    }
    if (choosing) {
        StatusHostPicker(model) { choosing = false }
    }
    answering?.let { monitor ->
        (monitor.state as? HostMonitor.State.Asking)?.prompt?.let { prompt ->
            key(prompt.id) {
                PromptDialog(prompt) { reply ->
                    monitor.answer(reply)
                    answering = null
                }
            }
        }
    }
    ProblemDialog(failure) { failure = null }
}

/**
 * A host's card in the list: a tap opens it, holding it offers to connect, read again or take it
 * off 状态, and so does swiping it away (gray, not red, and not asked: the host stays).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun StatusCard(model: AppModel, host: Host, monitor: HostMonitor, onFailure: (String) -> Unit, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val swipe = rememberSwipeToDismissBoxState()
    val shape = RoundedCornerShape(16.dp)
    SwipeToDismissBox(
        state = swipe,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(Color.Gray)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(stringResource(R.string.remove), color = Color.White)
            }
        },
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                model.status.setShown(false, host)
            }
        },
    ) {
        Box {
            Card(
                shape = shape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .combinedClickable(onClick = onOpen, onLongClick = { menu = true }),
            ) {
                // Its rings a little bigger where there is room: a wide window's grid.
                HostStatusCard(model, monitor, Modifier.padding(16.dp), ring = if (model.isWide) 56.dp else 48.dp, onFailure = onFailure)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuItem(R.string.hosts_connect, Icons.Outlined.Terminal) {
                    menu = false
                    model.openTerminal(host, onFailure)
                }
                MenuItem(R.string.status_read_again, Icons.Default.Refresh) {
                    menu = false
                    monitor.reconnect()
                }
                HorizontalDivider()
                MenuItem(R.string.status_remove_from_status, Icons.Outlined.VisibilityOff) {
                    menu = false
                    model.status.setShown(false, host)
                }
            }
        }
    }
}

/** How a card lays out its figures, the first that fits: the network beside the rings or under them, the rings as far apart as fits. */
private sealed interface CardLayout {
    val gap: Dp

    data class Beside(override val gap: Dp) : CardLayout

    data class Under(override val gap: Dp) : CardLayout
}

private val arrangements: List<CardLayout> =
    listOf(22.dp, 14.dp, 8.dp).map(CardLayout::Beside) + listOf(22.dp, 14.dp, 10.dp, 6.dp, 2.dp).map(CardLayout::Under)

/**
 * A host on 状态: its mark and name, how it is doing, its processes and a terminal a tap away, its
 * CPU (or its load), memory and main disk as rings, and beside them its network. The figures of a
 * host not connected now are faint: they are what was read last.
 */
@Composable
fun HostStatusCard(model: AppModel, monitor: HostMonitor, modifier: Modifier = Modifier, ring: Dp = 48.dp, onFailure: (String) -> Unit) {
    var showsProcesses by remember { mutableStateOf(false) }
    val dimmed = monitor.state != HostMonitor.State.Live
    val snapshot = monitor.snapshot?.takeIf { monitor.state !is HostMonitor.State.Unsupported }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val rateStyle = MaterialTheme.typography.bodyMedium.merge(Figures).copy(fontWeight = FontWeight.Medium)
    val unitStyle = MaterialTheme.typography.labelSmall
    val loadStyle = MaterialTheme.typography.bodySmall.merge(Figures)
    val loadText = snapshot?.load?.let { stringResource(R.string.status_load_value, StatusFormat.load(it.one)) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Too narrow for the buttons beside the name, as in a narrow column: they go at the bottom, with the load.
        val room = maxWidth
        val narrow = room < NARROW_CARD
        val actions: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Nothing to read on a host not connected, or not Linux.
                CardButton(stringResource(R.string.status_view_processes), Icons.AutoMirrored.Outlined.ListAlt, enabled = monitor.state == HostMonitor.State.Live) {
                    showsProcesses = true
                }
                CardButton(stringResource(R.string.status_open_terminal), Icons.Outlined.Terminal) {
                    model.openTerminal(monitor.host, onFailure)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HostMark(monitor.host, dimmed = dimmed)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(monitor.host.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    StatusLine(monitor, MaterialTheme.typography.bodySmall)
                }
                if (!narrow) {
                    actions()
                }
            }
            if (snapshot != null) {
                // As wide as the widest rate and its unit, or the load under them.
                val rateWidth = with(density) {
                    val number = measurer.measure("00.0", rateStyle).size.width.toDp()
                    val unit = StatusFormat.RATE_UNITS.maxOf { measurer.measure(it, unitStyle).size.width }.toDp()
                    12.dp + 3.dp + number + 2.dp + unit
                }
                val loadWidth = with(density) { loadText?.let { measurer.measure(it, loadStyle).size.width.toDp() } ?: 0.dp }
                val side = maxOf(rateWidth, loadWidth)
                val rings = { gap: Dp -> ring * 3 + gap * 2 }
                val chosen = arrangements.firstOrNull { arrangement ->
                    when (arrangement) {
                        is CardLayout.Beside -> rings(arrangement.gap) + 12.dp + side <= room
                        is CardLayout.Under -> maxOf(rings(arrangement.gap), rateWidth * 2 + 12.dp) <= room
                    }
                } ?: arrangements.last()
                Box(Modifier.alpha(if (dimmed) 0.5f else 1f)) {
                    when (chosen) {
                        is CardLayout.Beside -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Rings(model.status, monitor, snapshot, ring, chosen.gap)
                            Spacer(Modifier.weight(1f))
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Network(snapshot, vertical = true)
                                loadText?.let { LoadLine(it, loadStyle) }
                            }
                        }
                        is CardLayout.Under -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Rings(model.status, monitor, snapshot, ring, chosen.gap)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Network(snapshot, vertical = false)
                                if (!narrow) {
                                    loadText?.let { LoadLine(it, loadStyle) }
                                }
                            }
                        }
                    }
                }
            }
            if (narrow) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (snapshot != null) {
                        loadText?.let { Box(Modifier.alpha(if (dimmed) 0.5f else 1f)) { LoadLine(it, loadStyle) } }
                    }
                    Spacer(Modifier.weight(1f))
                    actions()
                }
            }
        }
    }
    if (showsProcesses) {
        ProcessSheet(model, monitor, asDialog = model.isWide) { showsProcesses = false }
    }
}

/** The last minute's load: the five and fifteen are on the details. There with the load's rings too, so that turning them over moves nothing else. */
@Composable
private fun LoadLine(text: String, style: TextStyle) {
    Text(text, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

/**
 * The rings [gap] apart, taking the room of three so that every card in the list chooses the same
 * gap and its rings line up with the others'.
 */
@Composable
private fun Rings(status: StatusModel, monitor: HostMonitor, snapshot: HostSnapshot, ring: Dp, gap: Dp) {
    Row(Modifier.width(ring * 3 + gap * 2), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
        FlipButton(
            status.showsLoad,
            { status.showsLoad = !status.showsLoad },
            hint = stringResource(if (status.showsLoad) R.string.status_hint_cpu else R.string.status_hint_load),
            front = { RingTile("CPU", snapshot.cpu?.total, ring, swaps = true) },
            back = { LoadTile(snapshot.load, snapshot.cores, ring, swaps = true) },
        )
        val memory = snapshot.memory
        val memoryTitle = stringResource(R.string.status_memory)
        if (memory.swapTotal > 0uL) {
            FlipButton(
                status.showsSwap,
                { status.showsSwap = !status.showsSwap },
                hint = stringResource(if (status.showsSwap) R.string.status_hint_memory else R.string.status_hint_swap),
                front = { RingTile(memoryTitle, memory.percent, ring, swaps = true) },
                back = { RingTile(stringResource(R.string.status_swap), memory.swapPercent, ring, swaps = true) },
            )
        } else {
            // No swap to show: the memory alone, a tap on it the card's.
            RingTile(memoryTitle, memory.percent, ring)
        }
        mainDisk(monitor.disks)?.let { disk ->
            val title = stringResource(R.string.status_disk_named, disk.mount)
            if (snapshot.diskIo != null) {
                FlipButton(
                    status.showsDiskBusy,
                    { status.showsDiskBusy = !status.showsDiskBusy },
                    hint = stringResource(if (status.showsDiskBusy) R.string.status_hint_disk_space else R.string.status_hint_disk_busy),
                    front = { RingTile(title, disk.percent, ring, swaps = true) },
                    // The busiest disk's: on most hosts, the one there is.
                    back = { RingTile("I/O", snapshot.diskBusy, ring, swaps = true) },
                )
            } else {
                RingTile(title, disk.percent, ring)
            }
        }
    }
}

/** `/`, or the biggest disk where there is none. */
fun mainDisk(disks: List<DiskUsage>?): DiskUsage? =
    disks.orEmpty().let { all -> all.firstOrNull { it.mount == "/" } ?: all.maxByOrNull { it.total } }

/** The main interface's rates, down over up beside the rings, side by side under them. */
@Composable
private fun Network(snapshot: HostSnapshot, vertical: Boolean) {
    val main = snapshot.mainInterface ?: return
    val described = stringResource(R.string.status_rates, StatusFormat.rate(main.received), StatusFormat.rate(main.transmitted))
    val modifier = Modifier.clearAndSetSemantics { contentDescription = described }
    if (vertical) {
        Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Rate(main.received, Icons.Filled.ArrowDownward, StatusColors.received())
            Rate(main.transmitted, Icons.Filled.ArrowUpward, StatusColors.transmitted())
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Rate(main.received, Icons.Filled.ArrowDownward, StatusColors.received())
            Rate(main.transmitted, Icons.Filled.ArrowUpward, StatusColors.transmitted())
        }
    }
}

/**
 * 「↓ 10.7 M/s」, the unit smaller and fainter. As wide whatever the rate, its figure right-aligned
 * and its unit left: a rate going from 2 K/s to 900 B/s moves nothing, and never wraps.
 */
@Composable
private fun Rate(value: Double?, icon: ImageVector, color: Color) {
    val rate = StatusFormat.compactRate(value)
    val numberStyle = MaterialTheme.typography.bodyMedium.merge(Figures).copy(fontWeight = FontWeight.Medium)
    val unitStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(icon, contentDescription = null, Modifier.size(12.dp), tint = color)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(Modifier.alignByBaseline(), contentAlignment = Alignment.CenterEnd) {
                Text("00.0", style = numberStyle, maxLines = 1, modifier = Modifier.alpha(0f))
                Text(rate.number, style = numberStyle, maxLines = 1)
            }
            Box(Modifier.alignByBaseline(), contentAlignment = Alignment.CenterStart) {
                for (unit in StatusFormat.RATE_UNITS) {
                    Text(unit, style = unitStyle, maxLines = 1, modifier = Modifier.alpha(0f))
                }
                Text(rate.unit, style = unitStyle, maxLines = 1)
            }
        }
    }
}

/** One of a card's buttons: an icon in the accent, faint when it cannot be used, a finger's room around it. */
@Composable
private fun CardButton(label: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier
            .size(36.dp)
            .graphicsLayer {
                alpha = if (!enabled) 0.35f else if (pressed) 0.55f else 1f
                scaleX = if (pressed) 0.96f else 1f
                scaleY = if (pressed) 0.96f else 1f
            }
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

/** How a host on 状态 is doing, in a line or two: connected and how quickly, or why not. */
@Composable
fun StatusLine(monitor: HostMonitor, style: TextStyle) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    when (val state = monitor.state) {
        HostMonitor.State.Idle, HostMonitor.State.Connecting -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp, color = secondary)
            Text(stringResource(R.string.sessions_connecting), style = style, color = secondary, maxLines = 1)
        }
        is HostMonitor.State.Asking -> Labelled(Icons.Filled.Key, asking(state.prompt), StatusColors.warning(), style)
        HostMonitor.State.Live -> {
            val problem = monitor.readingProblem
            if (problem != null) {
                Labelled(Icons.Filled.Warning, problem, StatusColors.warning(), style)
            } else {
                LiveLine(monitor, style)
            }
        }
        is HostMonitor.State.Unsupported -> Text(Describe.unsupportedSystem(state.system), style = style, color = secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        is HostMonitor.State.Failed -> Labelled(Icons.Filled.Error, state.reason, StatusColors.bad(), style)
    }
}

@Composable
private fun Labelled(icon: ImageVector, text: String, color: Color, style: TextStyle) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = null, Modifier.padding(top = 1.dp).size(with(LocalDensity.current) { style.fontSize.toDp() }), tint = color)
        Text(text, style = style, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** 「在线 · 6 ms · 运行 87d 5h」 on one line where it fits, else the uptime on a line of its own: never broken in the middle of it. */
@Composable
private fun LiveLine(monitor: HostMonitor, style: TextStyle) {
    val connection = listOfNotNull(
        stringResource(R.string.status_online),
        monitor.latency?.let { stringResource(R.string.status_latency, it.toString()) },
    ).joinToString(" · ")
    val uptime = monitor.snapshot?.uptime?.let { stringResource(R.string.status_uptime_short, StatusFormat.shortUptime(it)) }
    val measurer = rememberTextMeasurer()
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // Until the CPU is in, which takes a second reading (the network's speeds too): what the card has is half of it.
        LiveDot(reading = monitor.snapshot?.cpu == null, Modifier.padding(top = with(LocalDensity.current) { (style.lineHeight.toDp() - 7.dp) / 2 }))
        BoxWithConstraints {
            val whole = listOfNotNull(connection, uptime).joinToString(" · ")
            val fits = measurer.measure(whole, style, maxLines = 1).size.width <= constraints.maxWidth
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            if (fits || uptime == null) {
                Text(whole, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Column {
                    Text(connection, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(uptime, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The dot before 「在线」: green once the readings are in, orange and breathing while they are on their way. */
@Composable
private fun LiveDot(reading: Boolean, modifier: Modifier = Modifier) {
    if (reading) {
        val transition = rememberInfiniteTransition(label = "dot")
        val faint by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "faint")
        val described = stringResource(R.string.status_reading)
        Box(
            modifier
                .size(7.dp)
                .graphicsLayer { alpha = 1f - 0.75f * faint }
                .scale(1f - 0.3f * faint)
                .background(StatusColors.warning(), CircleShape)
                .clearAndSetSemantics { contentDescription = described },
        )
    } else {
        Box(modifier.size(7.dp).background(StatusColors.good(), CircleShape).clearAndSetSemantics {})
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

/** Which hosts 状态 shows: this device's own choice, each a tap on or off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusHostPicker(model: AppModel, onDone: () -> Unit) {
    val status = model.status
    var query by rememberSaveable { mutableStateOf("") }
    val hosts = status.candidates.filter { it.matches(query) }
    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.status_choose_hosts)) },
                    actions = { TextButton(onClick = onDone) { Text(stringResource(R.string.done)) } },
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.status_search_hosts)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                if (hosts.isEmpty() && query.isNotEmpty()) {
                    EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.hosts_no_results))
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(hosts, key = { it.id.toLong() }) { host ->
                            val shown = status.isShown(host)
                            HostRow(host, Modifier.clickable { status.setShown(!shown, host) }) {
                                if (shown) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        item {
                            Footer(stringResource(R.string.status_picker_note))
                        }
                    }
                }
            }
        }
    }
}

/** A host's details asked for once it is no longer on 状态: deleted, or taken off through sync. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HostGone(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        EmptyState(Icons.Outlined.Dns, stringResource(R.string.status_host_gone), Modifier.padding(padding))
    }
}

/** The narrowest a card in the grid: its rings with the network beside them, and its buttons beside its name. */
val CARD_MINIMUM = 320.dp

/** Narrower than this, a card's buttons go at its bottom. */
private val NARROW_CARD = 280.dp
