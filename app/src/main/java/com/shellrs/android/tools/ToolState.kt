package com.shellrs.android.tools

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.shellrs.android.R
import com.shellrs.android.app.DialogBars
import com.shellrs.android.app.EmptyState
import com.shellrs.android.terminal.TerminalSession

/**
 * Runs [watch] while a tool shows, its [session] is connected and the app is in front: nothing
 * runs on the host for a list nobody looks at. [away] when the terminal is not connected.
 */
@Composable
fun WhileConnected(session: TerminalSession, away: () -> Unit, watch: suspend () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val connected = session.state == TerminalSession.State.Connected
    LaunchedEffect(session, connected) {
        if (connected) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { watch() }
        } else {
            away()
        }
    }
}

/** Says [notice] in a toast, once. */
@Composable
fun Said(notice: String?, onSaid: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(notice) {
        if (notice != null) {
            Toast.makeText(context, notice, Toast.LENGTH_SHORT).show()
            onSaid()
        }
    }
}

/** A tool's 刷新, turning while it reads. */
@Composable
fun RefreshButton(reading: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = !reading) {
        if (reading) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.tools_refresh))
        }
    }
}

/** A line under a tool's title: what it read. */
@Composable
fun ToolSummary(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/**
 * What a tool shows of its host: [content] of what it [read], under why a later reading failed;
 * with nothing to show, why ([words] says it for the tool), or that it is reading.
 */
@Composable
fun <T : Any> ToolContent(
    read: T?,
    unread: ToolProblem?,
    icon: ImageVector,
    words: @Composable (ToolProblem) -> String,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    when {
        // What was read before a failed reading still says something.
        read != null && (unread == null || unread is ToolProblem.Failed) -> Column(Modifier.fillMaxSize()) {
            if (unread != null) {
                Text(
                    words(unread),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            content(read)
        }
        unread != null -> EmptyState(if (unread == ToolProblem.NotConnected) Icons.Outlined.LinkOff else icon, words(unread))
        else -> Reading()
    }
}

/** Something on its way from the host. */
@Composable
fun Reading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** A line in the middle of an empty list: nothing the search or the tab lets through. */
@Composable
fun ToolNote(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(24.dp),
    )
}

/** A state in a soft tag of its [color]. */
@Composable
fun StateTag(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.14f), contentColor = color, shape = RoundedCornerShape(50)) {
        Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

/** A field of a thing's details: what it is, and its value, which a long press selects to copy. */
@Composable
fun DetailField(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.Start)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        SelectionContainer(Modifier.widthIn(max = 220.dp)) {
            Text(value, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
        }
    }
}

/** What a program printed, in its own face, to select from. */
@Composable
fun Printed(text: String, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium) {
        SelectionContainer {
            Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(12.dp))
        }
    }
}

/** A thing's details or its log, [read] in full, why it could not be, or that it is on its way. */
@Composable
fun <T> ReadDetails(read: Result<T>?, content: @Composable (T) -> Unit) {
    when {
        read == null -> Reading()
        else -> read.fold(onSuccess = { content(it) }, onFailure = { ToolNote(it.message.orEmpty()) })
    }
}

/** A log, shown from its newest lines, the last. */
@Composable
fun PrintedLog(text: String) {
    val scroll = rememberScrollState()
    LaunchedEffect(text) {
        // Once laid out: before that there is nowhere to scroll to.
        withFrameNanos {}
        scroll.scrollTo(scroll.maxValue)
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp)) { Printed(text) }
}

/** The details of one thing of a tool's list, over the whole window: what can be done to it along the bottom. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailsDialog(
    title: String,
    subtitle: String,
    onClose: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    commands: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                            ToolSummary(subtitle)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close)) }
                    },
                    actions = actions,
                )
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    FlowRow(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) { commands() }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize(), content = content)
        }
    }
}
