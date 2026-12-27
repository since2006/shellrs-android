package com.shellrs.android.status

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.focusRing
import com.shellrs.core.LoadAverage
import com.shellrs.core.LoadLevel
import com.shellrs.core.loadLevel
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How full or busy something is, by the core's levels, the desktop's: high from 70%, critical from 90%. */
enum class Severity {
    NORMAL,
    HIGH,
    CRITICAL,
    ;

    /** Of a ring, a bar or a line that shows it. */
    val mark: Color
        @Composable @ReadOnlyComposable
        get() = when (this) {
            NORMAL -> Theme.colors.okMark
            HIGH -> Theme.colors.warnMark
            CRITICAL -> Theme.colors.dangerMark
        }

    /** Of the words that say it, beside others as muted as a normal one's. */
    val words: Color
        @Composable @ReadOnlyComposable
        get() = when (this) {
            NORMAL -> Theme.colors.textMuted
            HIGH -> Theme.colors.warn
            CRITICAL -> Theme.colors.danger
        }

    companion object {
        fun of(percent: Double?): Severity = when (loadLevel(percent ?: 0.0)) {
            LoadLevel.NORMAL -> NORMAL
            LoadLevel.HIGH -> HIGH
            LoadLevel.CRITICAL -> CRITICAL
        }
    }
}

/** How big a ring is, everywhere. */
val RING = 56.dp

/** A share's track and the arc of it filled, from the top, in the colour of how full it is. */
@Composable
private fun RingArc(percent: Double?, lineWidth: Dp, modifier: Modifier = Modifier) {
    val share by animateFloatAsState(
        ((percent ?: 0.0) / 100).coerceIn(0.0, 1.0).toFloat(),
        tween(500, easing = FastOutSlowInEasing),
        label = "ring",
    )
    val track = Theme.colors.track
    val color = Severity.of(percent).mark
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

/** A share as a ring, the figure in it. */
@Composable
private fun RingGauge(percent: Double?) {
    Box(Modifier.size(RING), contentAlignment = Alignment.Center) {
        RingArc(percent, RING * 6 / 56, Modifier.fillMaxSize())
        // Never past the ring, however large the system's text is.
        val scale = LocalDensity.current.fontScale
        val size = 14.sp * (scale.coerceAtMost(1.25f) / scale)
        val unit = SpanStyle(color = Theme.colors.textMuted, fontSize = size * 0.65f)
        Text(
            buildAnnotatedString {
                append(StatusFormat.ring(percent))
                if (percent != null) {
                    withStyle(unit) { append("%") }
                }
            },
            style = Type.dataLg.copy(fontSize = size, fontWeight = FontWeight.Bold),
            color = Theme.colors.text,
            maxLines = 1,
        )
    }
}

/**
 * A ring with its name under it; a critical one is marked as well, not by its colour alone. As wide
 * as its ring, so that the rings of every card line up; its name may take [room], centred under it.
 */
@Composable
fun RingTile(title: String, percent: Double?, room: Dp) {
    Tile(title, percent?.let(StatusFormat::percent) ?: "—", Severity.of(percent), room) { RingGauge(percent) }
}

/**
 * The load over the last one, five and fifteen minutes as three rings one inside the other, the
 * last minute outermost, each the load's share of the cores: as big as a [RingTile]'s ring, the
 * figures only for TalkBack.
 */
@Composable
fun LoadTile(load: LoadAverage?, cores: Int, room: Dp) {
    val values = load?.let { listOf(it.one, it.five, it.fifteen) }
    fun share(value: Double): Double? = if (cores > 0) value / cores * 100 else null
    val lineWidth = RING * 5 / 56
    val described = values?.let {
        stringResource(R.string.status_load_detail, StatusFormat.load(it[0]), StatusFormat.load(it[1]), StatusFormat.load(it[2]))
    } ?: "—"
    Tile(stringResource(R.string.status_load), described, Severity.of(values?.let { share(it[0]) }), room) {
        Box(Modifier.size(RING), contentAlignment = Alignment.Center) {
            for (index in 0 until 3) {
                val size = RING - (lineWidth + 2.dp) * (2 * index)
                RingArc(values?.let { share(it[index]) }, lineWidth, Modifier.size(size))
            }
        }
    }
}

@Composable
private fun Tile(title: String, value: String, severity: Severity, room: Dp, ring: @Composable () -> Unit) {
    Column(
        Modifier
            .width(RING)
            .clearAndSetSemantics {
                contentDescription = title
                stateDescription = value
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.x6),
    ) {
        ring()
        // Wider than its ring, the rings beside it giving room: centred under the ring all the same.
        Layout(
            content = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (severity == Severity.CRITICAL) {
                        LucideIcon(Lucide.TRIANGLE_ALERT, null, size = 12.dp, tint = Theme.colors.danger, weight = Weight.STRONG)
                    }
                    // 「Memory」 and the like: a little smaller rather than cut.
                    ShrinkingText(title, Type.note.copy(color = Theme.colors.textMuted), Modifier.weight(1f, fill = false))
                }
            },
        ) { measurables, constraints ->
            val placeable = measurables.single().measure(constraints.copy(minWidth = 0, maxWidth = room.roundToPx()))
            val own = constraints.constrainWidth(placeable.width)
            layout(own, placeable.height) {
                placeable.place((own - placeable.width) / 2, 0)
            }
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
private fun Flip(turned: Boolean, front: @Composable () -> Unit, back: @Composable () -> Unit) {
    val angle by animateFloatAsState(if (turned) 180f else 0f, tween(500, easing = FastOutSlowInEasing), label = "flip")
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
 * A tile that a tap turns over, with all the others: dimmed and a little smaller while pressed, a
 * tick of the haptics as it turns. One with no [back] stays as it is and turns the others.
 */
@Composable
fun TurningTile(turned: Boolean, onTurn: () -> Unit, back: (@Composable () -> Unit)?, front: @Composable () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val focused by touches.collectIsFocusedAsState()
    Box(
        Modifier
            .graphicsLayer {
                alpha = if (pressed) 0.55f else 1f
                scaleX = if (pressed) 0.96f else 1f
                scaleY = if (pressed) 0.96f else 1f
            }
            .focusRing(focused, Radius.sm)
            .clickable(touches, indication = null, onClickLabel = stringResource(if (turned) R.string.status_turn_back else R.string.status_turn)) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onTurn()
            },
    ) {
        if (back != null) {
            Flip(turned, front, back)
        } else {
            front()
        }
    }
}

/** A share as a thin bar, filled in the colour of how full it is, or in [fill] where being full is no worry. */
@Composable
fun ThinMeter(percent: Double?, modifier: Modifier = Modifier, fill: Color? = null) {
    val share by animateFloatAsState(
        ((percent ?: 0.0) / 100).coerceIn(0.0, 1.0).toFloat(),
        tween(500, easing = FastOutSlowInEasing),
        label = "meter",
    )
    val track = Theme.colors.track
    val color = fill ?: Severity.of(percent).mark
    Canvas(modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics {}) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        if (share > 0) {
            // A sliver still shows as a dot.
            drawRoundRect(color, size = Size(max(size.height, size.width * share), size.height), cornerRadius = radius)
        }
    }
}

/**
 * A share as a row of a list of them: its name, how much of what and the percentage at its end, or
 * under it where a long one leaves no room, and a bar coloured by how full it is.
 */
@Composable
fun MeterRow(title: String, percent: Double?, detail: String) {
    val severity = Severity.of(percent)
    val share = percent?.let(StatusFormat::percent) ?: "—"
    Column(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = title
                stateDescription = "$share $detail"
            },
        verticalArrangement = Arrangement.spacedBy(Space.x8),
    ) {
        BesideOrUnder(
            title = {
                Text(title, style = Type.dataLg, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            },
            end = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x4)) {
                    if (severity == Severity.CRITICAL) {
                        LucideIcon(Lucide.TRIANGLE_ALERT, null, size = 14.dp, tint = Theme.colors.danger, weight = Weight.STRONG)
                    }
                    Text("$detail · $share", style = Type.data, color = Theme.colors.textMuted, maxLines = 1)
                }
            },
        )
        ThinMeter(percent)
    }
}

/** The title and at the end [end] on one line where they fit whole, else one under the other. */
@Composable
private fun BesideOrUnder(title: @Composable () -> Unit, end: @Composable () -> Unit) {
    Layout(contents = listOf(title, end)) { (titles, ends), constraints ->
        val gap = Space.x12.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val last = ends.first().measure(loose)
        val fits = titles.first().maxIntrinsicWidth(constraints.maxHeight) + gap + last.width <= constraints.maxWidth
        val first = titles.first().measure(loose)
        val line = max(first.height, last.height)
        layout(constraints.maxWidth, if (fits) line else first.height + Space.x2.roundToPx() + last.height) {
            if (fits) {
                first.place(0, (line - first.height) / 2)
                last.place(constraints.maxWidth - last.width, (line - last.height) / 2)
            } else {
                first.place(0, 0)
                last.place(0, first.height + Space.x2.roundToPx())
            }
        }
    }
}

/**
 * Each core's load as a column filled from the bottom, as the desktop draws them: as many to a row
 * as fit, the rows evenly filled. A tap on one says which and how busy; again, the busiest.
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
    val track = Theme.colors.track
    Column(
        Modifier.clearAndSetSemantics {
            contentDescription = title
            stateDescription = summary
        },
        verticalArrangement = Arrangement.spacedBy(Space.x8),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
            Text(title, style = Type.note, color = Theme.colors.textMuted)
            Spacer(Modifier.weight(1f))
            Text(caption, style = Type.note.copy(fontFeatureSettings = "tnum"), color = Theme.colors.textMuted)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val geometry = CoreBarLayout.geometry(maxWidth.value, cores.size)
            val colors = cores.map { Severity.of(it).mark }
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
                val radius = CornerRadius(min(4.dp.toPx(), bar / 3))
                for ((index, load) in cores.withIndex()) {
                    val x = (index % geometry.perRow) * (geometry.bar + geometry.gap).dp.toPx()
                    val y = (index / geometry.perRow) * (CoreBarLayout.HEIGHT + CoreBarLayout.ROW_GAP).dp.toPx()
                    val alpha = if (selected != null && selected != index) 0.3f else 1f
                    drawRoundRect(track, Offset(x, y), Size(bar, height), radius, alpha = alpha)
                    val filled = height * (load / 100).coerceIn(0.0, 1.0).toFloat()
                    if (filled > 0) {
                        drawRoundRect(colors[index], Offset(x, y + height - filled), Size(bar, filled), radius, alpha = alpha)
                    }
                }
            }
        }
    }
}

/** A line of a [HistoryChart]: its name, its colour, and its value at each point. */
class ChartSeries(val name: String, val color: Color, val value: (HostMonitor.Point) -> Double?)

/** How long a [HistoryChart] is, as long as the core keeps the readings. */
private const val CHART_MILLIS = 180_000L

/**
 * The last three minutes as lines, now at the right, up to [top], which has its line with its
 * figure on it, as has the half. The area under a line alone is shaded. Dragged across, it says
 * what it was at a moment.
 */
@Composable
fun HistoryChart(points: List<HostMonitor.Point>, series: List<ChartSeries>, top: Double, height: Dp = 96.dp, axis: (Double) -> String, format: (Double) -> String) {
    val colors = Theme.colors
    val measurer = rememberTextMeasurer()
    val figure = Type.dataSm.copy(color = colors.textMuted)
    var touch by remember { mutableStateOf<Float?>(null) }
    val time = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
    val now = points.lastOrNull()?.at ?: 0L
    val names = series.joinToString(", ") { it.name }
    Column(
        Modifier.clearAndSetSemantics { contentDescription = names },
        verticalArrangement = Arrangement.spacedBy(Space.x6),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val labels = listOf(top, top / 2).map { measurer.measure(axis(it), figure) }
            // The highest line's figure is over it.
            val over = labels.first().size.height.toFloat()
            val width = constraints.maxWidth.toFloat()
            fun xOf(at: Long) = width * (1 - (now - at).toFloat() / CHART_MILLIS)
            val selected = touch?.let { x -> points.minByOrNull { abs(xOf(it.at) - x) } }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(with(density) { over.toDp() } + height)
                    .pointerInput(Unit) {
                        // Across only: up and down scrolls the page.
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            if (drag != null) {
                                touch = drag.position.x
                                horizontalDrag(drag.id) {
                                    touch = it.position.x
                                    it.consume()
                                }
                                touch = null
                            }
                        }
                    },
            ) {
                val room = size.height - over
                fun yOf(value: Double) = size.height - (room * (value / top)).toFloat().coerceIn(0f, room)
                for (value in listOf(top, top / 2, 0.0)) {
                    drawLine(colors.line, Offset(0f, yOf(value)), Offset(size.width, yOf(value)), strokeWidth = 1.dp.toPx())
                }
                for (one in series) {
                    val line = points.mapNotNull { point -> one.value(point)?.let { Offset(xOf(point.at), yOf(it)) } }
                    if (line.isEmpty()) {
                        continue
                    }
                    val path = Path().apply {
                        moveTo(line.first().x, line.first().y)
                        line.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    if (series.size == 1) {
                        val area = Path().apply {
                            addPath(path)
                            lineTo(line.last().x, size.height)
                            lineTo(line.first().x, size.height)
                            close()
                        }
                        drawPath(area, one.color, alpha = 0.1f)
                    }
                    drawPath(path, one.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(colors.chrome, 5.dp.toPx(), line.last())
                    drawCircle(one.color, 4.dp.toPx(), line.last())
                }
                labels.forEachIndexed { index, label ->
                    drawText(label, topLeft = Offset(0f, yOf(if (index == 0) top else top / 2) - label.size.height))
                }
                selected?.let { point ->
                    val x = xOf(point.at)
                    drawLine(colors.control, Offset(x, over), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                }
            }
            selected?.let { point ->
                Moment(point, series, time.format(Date(point.at)), format, xOf(point.at), width)
            }
        }
        Row {
            Text(stringResource(R.string.status_minutes_ago), style = Type.dataSm, color = colors.textMuted)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.status_now), style = Type.dataSm, color = colors.textMuted)
        }
    }
}

/** What each of [series] was at [point], over the chart about [x] of its [width]. */
@Composable
private fun Moment(point: HostMonitor.Point, series: List<ChartSeries>, time: String, format: (Double) -> String, x: Float, width: Float) {
    val colors = Theme.colors
    val shape = RoundedCornerShape(Radius.sm)
    Layout(
        content = {
            Column(
                Modifier
                    .background(colors.surface, shape)
                    .border(1.dp, colors.line, shape)
                    .padding(horizontal = Space.x8, vertical = Space.x6),
                verticalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                Text(time, style = Type.dataSm, color = colors.textMuted)
                for (one in series) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x4)) {
                        Box(Modifier.size(8.dp).background(one.color, CircleShape))
                        Text(one.name, style = Type.note, color = colors.textSoft)
                        Text(one.value(point)?.let(format) ?: "—", style = Type.data, color = colors.text)
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val bubble = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(bubble.width, 0) {
            bubble.place(IntOffset((x - bubble.width / 2).coerceIn(0f, max(0f, width - bubble.width)).roundToInt(), 0))
        }
    }
}

/** Which way bytes go and how fast, the figure of one width whatever it is, so that nothing beside it moves. */
@Composable
fun RateFigure(value: Double?, received: Boolean) {
    val colors = Theme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
        LucideIcon(
            if (received) Lucide.ARROW_DOWN else Lucide.ARROW_UP,
            null,
            size = 14.dp,
            tint = if (received) colors.chartIn else colors.chartOut,
            weight = 2.25f,
        )
        Text(StatusFormat.evenRate(value), style = Type.data, color = colors.text, maxLines = 1, softWrap = false)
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
