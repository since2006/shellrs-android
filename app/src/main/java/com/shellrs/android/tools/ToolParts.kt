package com.shellrs.android.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.SideTool
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FloatingMenu
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Opacity
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Tooltip
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import kotlin.math.floor

/** The tool's icon. */
val SideTool.icon: Lucide
    get() = when (this) {
        SideTool.SNIPPETS -> Lucide.CODE_XML
        SideTool.HISTORY -> Lucide.ROTATE_CCW_CLOCK
        SideTool.FILES -> Lucide.FOLDER
        SideTool.ASSISTANT -> Lucide.BOT_MESSAGE_SQUARE
        SideTool.TMUX -> Lucide.LAYERS
        SideTool.DOCKER -> Lucide.DOCKER
        SideTool.SERVICES -> Lucide.SERVER_COG
        SideTool.PROCESSES -> Lucide.LIST_FILTER
        SideTool.CONNECTIONS -> Lucide.NETWORK
        SideTool.MONITOR -> Lucide.ACTIVITY
        SideTool.GPU -> Lucide.GPU
    }

/** The tool's name, the desktop's. */
@get:StringRes
val SideTool.label: Int
    get() = when (this) {
        SideTool.SNIPPETS -> R.string.tool_snippets
        SideTool.HISTORY -> R.string.tool_history
        SideTool.FILES -> R.string.files_title
        SideTool.ASSISTANT -> R.string.assistant_title
        SideTool.TMUX -> R.string.tool_tmux
        SideTool.DOCKER -> R.string.tool_docker
        SideTool.SERVICES -> R.string.tool_services
        SideTool.PROCESSES -> R.string.tool_processes
        SideTool.CONNECTIONS -> R.string.tool_connections
        SideTool.MONITOR -> R.string.tool_monitor
        SideTool.GPU -> R.string.tool_gpu
    }

/** What 设置 › 侧栏功能 says the tool is for, the desktop's words. */
@get:StringRes
val SideTool.summary: Int
    get() = when (this) {
        SideTool.SNIPPETS -> R.string.side_tools_snippets
        SideTool.HISTORY -> R.string.side_tools_history
        SideTool.FILES -> R.string.side_tools_files
        SideTool.ASSISTANT -> R.string.side_tools_assistant
        SideTool.TMUX -> R.string.side_tools_tmux
        SideTool.DOCKER -> R.string.side_tools_docker
        SideTool.SERVICES -> R.string.side_tools_services
        SideTool.PROCESSES -> R.string.side_tools_processes
        SideTool.CONNECTIONS -> R.string.side_tools_connections
        SideTool.MONITOR -> R.string.side_tools_monitor
        SideTool.GPU -> R.string.side_tools_gpu
    }

/**
 * The tools' icons in a row, at the top of the panel under a terminal or of the sidebar beside it, as
 * the desktop's right sidebar has it: a tap shows another in place of the one there. They share the
 * width; more than fit slide, with half of one at the edge to say so.
 */
@Composable
fun ToolStrip(tools: List<SideTool>, shown: SideTool, onSelect: (SideTool) -> Unit, enabled: (SideTool) -> Boolean) {
    val colors = Theme.colors
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = toolIconWidth(maxWidth.value - 2 * Space.x8.value, tools.size).dp
            val scroll = rememberScrollState()
            val step = with(LocalDensity.current) { width.roundToPx() }
            val index = tools.indexOf(shown)
            LaunchedEffect(index, step) {
                // One before it stays in sight too.
                val end = (index + 1) * step - scroll.viewportSize
                when {
                    index * step < scroll.value -> scroll.animateScrollTo(((index - 1) * step).coerceAtLeast(0))
                    end > scroll.value -> scroll.animateScrollTo(end + step)
                }
            }
            Row(Modifier.horizontalScroll(scroll).padding(horizontal = Space.x8).selectableGroup()) {
                for (tool in tools) {
                    val here = tool == shown
                    val offered = enabled(tool) || here
                    val name = stringResource(tool.label)
                    Tooltip(name) {
                        Box(
                            Modifier
                                .semantics { selected = here }
                                .pressable(radius = Radius.sm, role = Role.Tab, enabled = offered, onClick = { onSelect(tool) })
                                .size(width, Dimens.toolStrip),
                            contentAlignment = Alignment.Center,
                        ) {
                            LucideIcon(
                                tool.icon,
                                name,
                                Modifier.alpha(if (offered) 1f else Opacity.disabled),
                                tint = if (here) colors.text else colors.textMuted,
                                weight = if (here) Weight.STRONG else Weight.NORMAL,
                            )
                            if (here) {
                                Cursor(Modifier.offset(x = 14.5.dp), height = 14)
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    }
}

/**
 * How wide each of [count] tools' icons is in [room] (dp): their share of it, 56 at most and 32 at
 * least; where that is not enough, 44 or so, for the last in sight to be cut in half.
 */
internal fun toolIconWidth(room: Float, count: Int): Float {
    val even = room / count.coerceAtLeast(1)
    return if (even >= 32f) even.coerceAtMost(56f) else room / (floor(room / 44f - 0.5f) + 0.5f)
}

/**
 * The first line of a tool: its name, a line about what it is on, and what it does. A page under
 * another in it has the way back as its [lead]. With a [menu], the name opens it, called [opens].
 */
@Composable
fun ToolBar(
    title: String,
    subtitle: String? = null,
    /** The subtitle is a machine's: a path, a version. */
    mono: Boolean = false,
    /** The subtitle's colour, where it says something is not well. */
    subtitleColor: Color = Theme.colors.textMuted,
    lead: (@Composable () -> Unit)? = null,
    menu: (@Composable ColumnScope.(dismiss: () -> Unit) -> Unit)? = null,
    opens: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.header).padding(start = if (lead != null) Space.x4 else Space.x20, end = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead?.invoke()
        val name = @Composable { modifier: Modifier ->
            Text(
                title,
                style = Type.panelTitle,
                color = Theme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = modifier.semantics { heading() },
            )
        }
        val about = @Composable {
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = if (mono) Type.dataSm else Type.note,
                    color = subtitleColor,
                    maxLines = 1,
                    // A path says the most at its end.
                    overflow = if (!mono) TextOverflow.Ellipsis else if (menu == null) TextOverflow.MiddleEllipsis else TextOverflow.StartEllipsis,
                )
            }
        }
        Box(Modifier.weight(1f)) {
            if (menu == null) {
                Column(Modifier.padding(vertical = Space.x4)) {
                    name(Modifier)
                    about()
                }
            } else {
                var open by remember { mutableStateOf(false) }
                Column(
                    // The press goes a little past the words, which stay in line with those of the other tools.
                    Modifier
                        .offset(x = -Space.x8)
                        .pressable(resting = if (open) Theme.colors.selected else Color.Unspecified, clickLabel = opens) { open = true }
                        .heightIn(min = Dimens.touch)
                        .padding(horizontal = Space.x8, vertical = Space.x4),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
                        name(Modifier.weight(1f, fill = false))
                        LucideIcon(Lucide.CHEVRON_DOWN, null, size = 18.dp, tint = Theme.colors.textMuted, weight = Weight.STRONG)
                    }
                    about()
                }
                FloatingMenu(open, { open = false }) { menu { open = false } }
            }
        }
        actions()
    }
}
