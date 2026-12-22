package com.shellrs.android.status

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.core.LoadAverage
import com.shellrs.core.LoadLevel
import com.shellrs.core.loadLevel
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How full or busy something is, as the desktop's 系统监控 colours it: green, orange from 70%, red from 90%. */
enum class Severity {
    NORMAL,
    HIGH,
    CRITICAL,
    ;

    companion object {
        /** By the core's levels, as the desktop colours them. */
        fun of(percent: Double?): Severity = when (loadLevel(percent ?: 0.0)) {
            LoadLevel.NORMAL -> NORMAL
            LoadLevel.HIGH -> HIGH
            LoadLevel.CRITICAL -> CRITICAL
        }
    }
}

/**
 * 状态's colours, in one place: iOS's system green, orange and red, and the network chart's two,
 * each stepped for the dark. Not the scheme's error colour, which the wallpaper may make anything.
 */
object StatusColors {
    @Composable
    fun of(severity: Severity): Color {
        val dark = isSystemInDarkTheme()
        return when (severity) {
            Severity.NORMAL -> if (dark) Color(0xFF30D158) else Color(0xFF34C759)
            Severity.HIGH -> if (dark) Color(0xFFFF9F0A) else Color(0xFFFF9500)
            Severity.CRITICAL -> if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30)
        }
    }

    @Composable
    fun good(): Color = of(Severity.NORMAL)

    @Composable
    fun warning(): Color = of(Severity.HIGH)

    @Composable
    fun bad(): Color = of(Severity.CRITICAL)

    @Composable
    fun received(): Color = if (isSystemInDarkTheme()) Color(0xFF3987E5) else Color(0xFF2A78D6)

    @Composable
    fun transmitted(): Color = if (isSystemInDarkTheme()) Color(0xFFD95926) else Color(0xFFEB6834)

    /** The track a share fills, the same under every meter, ring and core. */
    @Composable
    fun track(): Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)
}

/** Tabular figures, so that a changing number moves nothing beside it. */
val Figures = TextStyle(fontFeatureSettings = "tnum")

/** A share's track and the arc of it filled, from the top, in the colour of how full it is. */
@Composable
fun RingArc(percent: Double?, lineWidth: Dp, modifier: Modifier = Modifier) {
    val share by animateFloatAsState(
        ((percent ?: 0.0) / 100).coerceIn(0.0, 1.0).toFloat(),
        tween(500, easing = FastOutSlowInEasing),
        label = "ring",
    )
    val track = StatusColors.track()
    val color = StatusColors.of(Severity.of(percent))
    Canvas(modifier) {
        val stroke = lineWidth.toPx()
        val inset = stroke / 2
        val arc = Size(size.width - stroke, size.height - stroke)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
        if (share > 0) {
            drawArc(color, -90f, 360f * share, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

/** A share as a ring, as the desktop's 系统监控 leads with the CPU and the memory: the arc coloured by how full it is, the figure inside. */
@Composable
fun RingGauge(percent: Double?, diameter: Dp = 56.dp, lineWidth: Dp = 6.dp) {
    Box(Modifier.size(diameter).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        RingArc(percent, lineWidth, Modifier.size(diameter))
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(horizontal = lineWidth + 3.dp)) {
            Text(
                StatusFormat.ring(percent),
                style = Figures,
                fontSize = (diameter.value * 0.3f).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (percent != null) {
                Text(
                    "%",
                    style = Figures,
                    fontSize = (diameter.value * 0.15f).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 1.dp, bottom = (diameter.value * 0.03f).dp),
                )
            }
        }
    }
}

/**
 * A ring with its name under it, one of the figures a host's card leads with; a red one is marked
 * as well, not by its colour alone. Always as wide as its ring, so the rings of every card line up.
 */
@Composable
fun RingTile(title: String, percent: Double?, diameter: Dp = 56.dp, swaps: Boolean = false) {
    Column(
        Modifier
            .width(diameter)
            .semantics(mergeDescendants = true) {
                contentDescription = title
                stateDescription = percent?.let(StatusFormat::percent) ?: "—"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // The ring as thick for its size as at 56.
        RingGauge(percent, diameter, diameter * 6 / 56)
        TileLabel(title, critical = Severity.of(percent) == Severity.CRITICAL, swaps = swaps, width = diameter + 8.dp)
    }
}

/**
 * The load over the last one, five and fifteen minutes as three rings one inside the other, the
 * last minute outermost, each the load's share of the cores: as big as a [RingTile]'s ring, the
 * figures only for TalkBack.
 */
@Composable
fun LoadTile(load: LoadAverage?, cores: Int, diameter: Dp = 56.dp, swaps: Boolean = false) {
    val values = load?.let { listOf(it.one, it.five, it.fifteen) }
    fun share(value: Double): Double? = if (cores > 0) value / cores * 100 else null
    val lineWidth = diameter * 5 / 56
    val title = stringResource(R.string.status_load)
    val described = values?.let {
        stringResource(R.string.status_load_detail, StatusFormat.load(it[0]), StatusFormat.load(it[1]), StatusFormat.load(it[2]))
    } ?: "—"
    Column(
        Modifier
            .width(diameter)
            .semantics(mergeDescendants = true) {
                contentDescription = title
                stateDescription = described
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(diameter).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            for (index in 0 until 3) {
                val size = diameter - (lineWidth + 2.dp) * (2 * index)
                RingArc(values?.let { share(it[index]) }, lineWidth, Modifier.size(size))
            }
        }
        TileLabel(
            title,
            critical = Severity.of(values?.let { share(it[0]) }) == Severity.CRITICAL,
            swaps = swaps,
            width = diameter + 8.dp,
        )
    }
}

/** The name under a tile: a red one marked, and one that swaps for another on a tap with a mark of that. */
@Composable
private fun TileLabel(title: String, critical: Boolean, swaps: Boolean, width: Dp) {
    // Wider than its ring, the rings beside it giving room: centred over the ring all the same.
    Layout(
        content = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (critical) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(11.dp), tint = StatusColors.bad())
                }
                // 「Memory」 and the like: a little smaller rather than cut.
                ShrinkingText(
                    title,
                    MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    Modifier.weight(1f, fill = false),
                )
                if (swaps) {
                    Icon(
                        Icons.AutoMirrored.Filled.CompareArrows,
                        null,
                        Modifier.size(9.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints.copy(minWidth = 0, maxWidth = width.roundToPx()))
        val own = constraints.constrainWidth(placeable.width)
        layout(own, placeable.height) {
            placeable.place((own - placeable.width) / 2, 0)
        }
    }
}

/** One line of [text], its font a little smaller (to 80%) where it would not fit, then cut. */
@Composable
fun ShrinkingText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        var scale = 1f
        if (constraints.hasBoundedWidth) {
            val width = measurer.measure(text, style, maxLines = 1).size.width
            if (width > room) {
                scale = max(0.8f, room.toFloat() / width)
            }
        }
        Text(
            text,
            style = style.copy(fontSize = style.fontSize * scale),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Two faces of a tile, the back's turned to like a card's: it turns about its upright in half a
 * second. The system's animations off, it changes at once (Compose follows the animator scale).
 */
@Composable
fun Flip(showsBack: Boolean, front: @Composable () -> Unit, back: @Composable () -> Unit) {
    val angle by animateFloatAsState(if (showsBack) 180f else 0f, tween(500, easing = FastOutSlowInEasing), label = "flip")
    val density = LocalDensity.current.density
    // Past the edge, the back faces us.
    val backShows = angle >= 90f
    Box(
        Modifier.graphicsLayer {
            rotationY = angle
            cameraDistance = 12f * density
        },
    ) {
        Box(Modifier.alpha(if (backShows) 0f else 1f).then(if (backShows) Modifier.clearAndSetSemantics {} else Modifier)) {
            front()
        }
        Box(
            Modifier
                .graphicsLayer { rotationY = 180f }
                .alpha(if (backShows) 1f else 0f)
                .then(if (backShows) Modifier else Modifier.clearAndSetSemantics {}),
        ) {
            back()
        }
    }
}

/**
 * A tile that is a button, turning over on a tap, all the cards' together: dimmed and a little
 * smaller while pressed, a tick of the haptics as it turns, and [hint] for what a tap shows.
 */
@Composable
fun FlipButton(showsBack: Boolean, onToggle: () -> Unit, hint: String, front: @Composable () -> Unit, back: @Composable () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier
            .graphicsLayer {
                alpha = if (pressed) 0.55f else 1f
                scaleX = if (pressed) 0.96f else 1f
                scaleY = if (pressed) 0.96f else 1f
            }
            .clickable(interaction, indication = null, onClickLabel = hint) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onToggle()
            },
    ) {
        Flip(showsBack, front, back)
    }
}

/** A share as a thin bar, filled in the colour of how full it is, or in [fill] where being full is no worry. */
@Composable
fun ThinMeter(percent: Double?, modifier: Modifier = Modifier, height: Dp = 6.dp, fill: Color? = null) {
    val share by animateFloatAsState(
        ((percent ?: 0.0) / 100).coerceIn(0.0, 1.0).toFloat(),
        tween(500, easing = FastOutSlowInEasing),
        label = "meter",
    )
    val track = StatusColors.track()
    val color = fill ?: StatusColors.of(Severity.of(percent))
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        if (share > 0) {
            // A sliver still shows as a dot.
            drawRoundRect(color, size = Size(max(size.height, size.width * share), size.height), cornerRadius = radius)
        }
    }
}

/** A figure as a tile: its name small above, the value below, and a mark when it is worth a second look. */
@Composable
fun StatTile(title: String, value: String, modifier: Modifier = Modifier, note: Boolean = false) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ShrinkingText(
                value,
                MaterialTheme.typography.bodyLarge.merge(Figures).copy(fontWeight = FontWeight.SemiBold),
                Modifier.weight(1f, fill = false),
            )
            if (note) {
                Icon(Icons.Filled.Warning, null, Modifier.size(14.dp), tint = StatusColors.warning())
            }
        }
    }
}

/**
 * A share as a row of a meter list: its name, a bar coloured by how full it is, and the figure.
 * [detail] goes beside the percentage where there is room, under the title where a long mount
 * point leaves none.
 */
@Composable
fun MeterRow(title: String, percent: Double?, detail: String? = null) {
    val severity = Severity.of(percent)
    val described = listOfNotNull(percent?.let(StatusFormat::percent) ?: "—", detail).joinToString(" ")
    Column(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = title
                stateDescription = described
            },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val value: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (severity == Severity.CRITICAL) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(12.dp), tint = StatusColors.of(severity))
                }
                Text(percent?.let(StatusFormat::percent) ?: "—", style = Figures, maxLines = 1)
            }
        }
        val detailText: @Composable () -> Unit = {
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium.merge(Figures),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        BesideOrUnder(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
            value = value,
            detail = detailText,
        )
        ThinMeter(percent)
    }
}

/**
 * The title, then at the end the value and the detail, on one line where they fit whole; else the
 * detail on a line of its own under them, smaller.
 */
@Composable
private fun BesideOrUnder(title: @Composable () -> Unit, value: @Composable () -> Unit, detail: @Composable () -> Unit) {
    Layout(contents = listOf(title, value, detail)) { (titles, values, details), constraints ->
        val gap = 8.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val valuePlaceable = values.firstOrNull()?.measure(loose)
        val detailPlaceable = details.firstOrNull()?.measure(loose)
        val valueWidth = valuePlaceable?.width ?: 0
        val detailWidth = detailPlaceable?.width ?: 0
        val titleWidth = titles.first().maxIntrinsicWidth(constraints.maxHeight)
        val fits = titleWidth + gap + valueWidth + (if (detailWidth > 0) gap + detailWidth else 0) <= constraints.maxWidth
        val end = valueWidth + if (fits && detailWidth > 0) gap + detailWidth else 0
        val titlePlaceable = titles.first().measure(loose.copy(maxWidth = max(0, constraints.maxWidth - end - gap)))
        val lineHeight = maxOf(titlePlaceable.height, valuePlaceable?.height ?: 0, if (fits) detailPlaceable?.height ?: 0 else 0)
        val height = if (fits || detailPlaceable == null) lineHeight else lineHeight + 2.dp.roundToPx() + detailPlaceable.height
        layout(constraints.maxWidth, height) {
            titlePlaceable.place(0, (lineHeight - titlePlaceable.height) / 2)
            if (fits) {
                detailPlaceable?.place(constraints.maxWidth - detailWidth, (lineHeight - detailPlaceable.height) / 2)
                valuePlaceable?.place(constraints.maxWidth - end, (lineHeight - valuePlaceable.height) / 2)
            } else {
                valuePlaceable?.place(constraints.maxWidth - valueWidth, (lineHeight - valuePlaceable.height) / 2)
                detailPlaceable?.place(0, lineHeight + 2.dp.roundToPx())
            }
        }
    }
}

/**
 * Each core's load as a thin column filled from the bottom, as the desktop draws them: as many to
 * a row as fit, the rows evenly filled. A tap on one says which and how busy; again, the busiest.
 */
@Composable
fun CoreBars(cores: List<Double>) {
    var selected by remember { mutableStateOf<Int?>(null) }
    val summary = cores.indices.maxByOrNull { cores[it] }?.let {
        stringResource(R.string.status_busiest_core, it.toString(), StatusFormat.percent(cores[it]))
    } ?: ""
    val caption = selected?.takeIf { it in cores.indices }?.let {
        stringResource(R.string.status_core, it.toString(), StatusFormat.percent(cores[it]))
    } ?: summary
    val title = stringResource(R.string.status_each_core)
    Column(
        Modifier.clearAndSetSemantics {
            contentDescription = title
            stateDescription = summary
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f).widthIn(min = 8.dp))
            Text(caption, style = MaterialTheme.typography.bodyMedium.merge(Figures), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val geometry = CoreBarLayout.geometry(maxWidth.value, cores.size)
            val colors = cores.map { StatusColors.of(Severity.of(it)) }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(geometry.height.dp)
                    .pointerInput(geometry, cores.size) {
                        detectTapGestures { point ->
                            val index = CoreBarLayout.index(point.x.toDp().value, point.y.toDp().value, geometry, cores.size)
                            selected = if (index == selected) null else index
                        }
                    },
            ) {
                val bar = geometry.bar.dp.toPx()
                val height = CoreBarLayout.HEIGHT.dp.toPx()
                val radius = CornerRadius(min(2.dp.toPx(), bar / 2))
                for ((index, load) in cores.withIndex()) {
                    val column = index % geometry.perRow
                    val row = index / geometry.perRow
                    val x = column * (geometry.bar + CoreBarLayout.GAP).dp.toPx()
                    val y = row * (CoreBarLayout.HEIGHT + CoreBarLayout.ROW_GAP).dp.toPx()
                    val faded = selected?.let { it != index } ?: false
                    val alpha = if (faded) 0.3f else 1f
                    drawRoundRect(colors[index].copy(alpha = 0.2f * alpha), Offset(x, y), Size(bar, height), radius)
                    val filled = height * (load / 100).coerceIn(0.0, 1.0).toFloat()
                    if (filled > 0) {
                        drawRoundRect(colors[index].copy(alpha = alpha), Offset(x, y + height - filled), Size(bar, filled), radius)
                    }
                }
            }
        }
    }
}

/** A series of a [HistoryChart]: its name in the legend, its colour, and its value at each point. */
class ChartSeries(val name: String, val color: Color, val value: (HostMonitor.Point) -> Double?)

/**
 * A host's last minutes as lines over time, one per series on one axis: smooth, the area under a
 * line alone shaded, three lines across for scale. Drag across to read a moment.
 */
@Composable
fun HistoryChart(points: List<HostMonitor.Point>, series: List<ChartSeries>, percent: Boolean = false, format: (Double) -> String) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val rule = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    var touch by remember { mutableStateOf<Float?>(null) }
    val values = points.flatMap { point -> series.mapNotNull { it.value(point) } }
    val top = if (percent) 100.0 else max((values.maxOrNull() ?: 0.0) * 1.15, 1.0)
    val time = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
    Column(
        Modifier
            .padding(vertical = 4.dp)
            .clearAndSetSemantics { contentDescription = series.joinToString(", ") { it.name } },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (series.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (one in series) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(8.dp).background(one.color, CircleShape))
                        Text(one.name, style = labelStyle)
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(120.dp)) {
            val density = LocalDensity.current
            val labels = listOf(0.0, top / 2, top).map { value ->
                measurer.measure(if (percent) "${value.roundToInt()}%" else format(value), labelStyle)
            }
            val axis = labels.maxOf { it.size.width }.toFloat() + with(density) { 6.dp.toPx() }
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            val first = points.firstOrNull()?.at ?: 0L
            val span = max((points.lastOrNull()?.at ?: 0L) - first, 1L).toFloat()
            fun xOf(at: Long) = if (points.size < 2) (axis + width) / 2 else axis + (width - axis) * (at - first) / span
            fun yOf(value: Double) = height - (height * (value / top)).toFloat().coerceIn(0f, height)
            val selected = touch?.let { x -> points.minByOrNull { abs(xOf(it.at) - x) } }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .pointerInput(points.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            touch = down.position.x
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    break
                                }
                                touch = change.position.x
                                change.consume()
                            }
                            touch = null
                        }
                    },
            ) {
                for ((index, label) in labels.withIndex()) {
                    val y = yOf(listOf(0.0, top / 2, top)[index])
                    drawLine(grid, Offset(axis, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    drawText(label, topLeft = Offset(0f, (y - label.size.height / 2).coerceIn(0f, size.height - label.size.height)))
                }
                for (one in series) {
                    val line = points.mapNotNull { point -> one.value(point)?.let { Offset(xOf(point.at), yOf(it)) } }
                    if (line.isEmpty()) {
                        continue
                    }
                    val path = smooth(line)
                    if (series.size == 1 && line.size > 1) {
                        val area = Path().apply {
                            addPath(path)
                            lineTo(line.last().x, size.height)
                            lineTo(line.first().x, size.height)
                            close()
                        }
                        drawPath(area, Brush.verticalGradient(listOf(one.color.copy(alpha = 0.28f), one.color.copy(alpha = 0.02f))))
                    }
                    if (line.size == 1) {
                        drawCircle(one.color, 2.dp.toPx(), line.first())
                    } else {
                        drawPath(path, one.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                selected?.let { point ->
                    val x = xOf(point.at)
                    drawLine(rule, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                }
            }
            selected?.let { point ->
                val x = xOf(point.at)
                val bubbleWidth = with(density) { 150.dp.toPx() }
                val left = (x - bubbleWidth / 2).coerceIn(axis, max(axis, width - bubbleWidth))
                Column(
                    Modifier
                        .offset { IntOffset(left.roundToInt(), 0) }
                        .widthIn(max = 150.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f), RoundedCornerShape(6.dp))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(time.format(Date(point.at)), style = labelStyle)
                    for (one in series) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (series.size > 1) {
                                Box(Modifier.size(8.dp).background(one.color, CircleShape))
                            }
                            Text(
                                "${one.name} ${one.value(point)?.let(format) ?: "—"}",
                                style = MaterialTheme.typography.labelSmall.merge(Figures),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A line through [points], smooth and never past a point's height between two (as a monotone curve). */
private fun smooth(points: List<Offset>): Path = Path().apply {
    moveTo(points.first().x, points.first().y)
    for (index in 1 until points.size) {
        val from = points[index - 1]
        val to = points[index]
        val middle = (from.x + to.x) / 2
        cubicTo(middle, from.y, middle, to.y, to.x, to.y)
    }
}

/** 「87 天 5 小时」: an uptime on the detail page, in its two biggest units. */
fun StatusFormat.uptime(seconds: Double): String {
    val minutes = max(seconds, 0.0).toLong() / 60
    val days = (minutes / (24 * 60)).toInt()
    val hours = (minutes / 60 % 24).toInt()
    val rest = (minutes % 60).toInt()
    return when {
        days > 0 && hours > 0 -> Words.get(R.string.status_uptime_days_hours, days, hours)
        days > 0 -> Words.get(R.string.status_uptime_days, days)
        hours > 0 && rest > 0 -> Words.get(R.string.status_uptime_hours_minutes, hours, rest)
        hours > 0 -> Words.get(R.string.status_uptime_hours, hours)
        else -> Words.get(R.string.status_uptime_minutes, rest)
    }
}

/** Disks as the files show them. */
fun StatusFormat.size(bytes: ULong): String = Format.size(bytes)

/** Why 状态 reads nothing of a host, in the desktop's words. */
fun Describe.unsupportedSystem(system: String?): String =
    if (system != null) Words.get(R.string.status_unsupported_named, system) else Words.get(R.string.status_unsupported)
