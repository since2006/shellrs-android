package com.shellrs.android.tools

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.SideTool

/** The tool's icon, filled while it is the one shown. */
fun SideTool.icon(shown: Boolean): ImageVector = when (this) {
    SideTool.SNIPPETS -> if (shown) Icons.Filled.Code else Icons.Outlined.Code
    SideTool.HISTORY -> if (shown) Icons.Filled.History else Icons.Outlined.History
    SideTool.FILES -> if (shown) Icons.Filled.Folder else Icons.Outlined.Folder
    SideTool.ASSISTANT -> if (shown) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
}

/** The tool's name, the desktop's. */
@get:StringRes
val SideTool.label: Int
    get() = when (this) {
        SideTool.SNIPPETS -> R.string.tool_snippets
        SideTool.HISTORY -> R.string.tool_history
        SideTool.FILES -> R.string.files_title
        SideTool.ASSISTANT -> R.string.assistant_title
    }

/** What 设置 › 侧栏功能 says the tool is for, the desktop's words. */
@get:StringRes
val SideTool.summary: Int
    get() = when (this) {
        SideTool.SNIPPETS -> R.string.side_tools_snippets
        SideTool.HISTORY -> R.string.side_tools_history
        SideTool.FILES -> R.string.side_tools_files
        SideTool.ASSISTANT -> R.string.side_tools_assistant
    }

/**
 * The row of tools at the top of the sidebar beside a terminal on a wide window, as the desktop's
 * right sidebar has it: a tap shows another tool in its place.
 */
@Composable
fun ToolStrip(tools: List<SideTool>, shown: SideTool, onSelect: (SideTool) -> Unit, enabled: (SideTool) -> Boolean) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (tool in tools) {
                val selected = tool == shown
                IconButton(
                    onClick = { onSelect(tool) },
                    enabled = enabled(tool) || selected,
                    colors = if (selected) {
                        IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    } else {
                        IconButtonDefaults.iconButtonColors()
                    },
                ) {
                    Icon(tool.icon(selected), contentDescription = stringResource(tool.label))
                }
            }
        }
        HorizontalDivider()
    }
}

/** Where a tool's page is: beside the terminal, under it half the screen, or over it. */
enum class ToolPlace { BESIDE, DOCKED, OVER }

/**
 * A tool's bar: its name and what it is on, what it does, and a way out. Over the terminal that
 * is back; beside it or under it, closing.
 */
@Composable
fun ToolBar(
    title: String,
    place: ToolPlace,
    onClose: () -> Unit,
    subtitle: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val tall = place == ToolPlace.OVER
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(if (tall) 64.dp else 52.dp)
                .padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                if (place == ToolPlace.OVER) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                } else {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                }
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    title,
                    style = if (tall) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle?.invoke()
            }
            actions()
        }
        if (place == ToolPlace.DOCKED) {
            HorizontalDivider()
        }
    }
}

/** The rounding at the top of a tool docked under the terminal. */
val DockedShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
