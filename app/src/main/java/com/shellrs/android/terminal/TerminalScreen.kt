package com.shellrs.android.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.util.TypedValue
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnAttach
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.SideTool
import com.shellrs.android.assistant.AssistantScreen
import com.shellrs.android.files.FilesScreen
import com.shellrs.android.tools.DockedShape
import com.shellrs.android.tools.ToolPage
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.icon
import com.shellrs.android.tools.label
import com.shellrs.android.tools.toolEnabled
import com.shellrs.android.hosts.title
import com.termux.view.TerminalView

/**
 * A terminal over the whole screen of a narrow window, with its bar; its tools from the bar's 工具
 * menu: 命令片段, 历史命令 and tmux under it, half the screen, so what a tap types in shows above
 * them; the others over it.
 */
@Composable
fun TerminalScreen(model: AppModel, session: TerminalSession) {
    var showing by remember(session) { mutableStateOf<SideTool?>(null) }
    val close = { showing = null }
    TerminalPane(
        model,
        session,
        shown = showing,
        onTool = { tool -> showing = if (showing == tool) null else tool },
        docked = showing?.takeIf { it.docked }?.let { tool -> { ToolPage(model, session, tool, ToolPlace.DOCKED, close) } },
    )
    // In the app's own appearance, not the terminal's.
    when (val tool = showing) {
        null -> {}
        SideTool.FILES -> FilesScreen(model, session.openFiles(model.folders), close)
        SideTool.ASSISTANT -> AssistantScreen(model, session, close)
        else -> if (!tool.docked) ToolPage(model, session, tool, ToolPlace.OVER, close)
    }
}

/**
 * A terminal with its bar: 收起 puts it away, back to the list; the tools ([shown] is the one open)
 * from a 工具 menu, or with [onSideTools] from one 侧栏 button that shows or puts away the sidebar
 * beside it. [docked] is a tool under the terminal, half the screen, in the app's appearance: the
 * terminal is dark whatever the system's.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TerminalPane(
    model: AppModel,
    session: TerminalSession,
    shown: SideTool?,
    onTool: (SideTool) -> Unit,
    onSideTools: (() -> Unit)? = null,
    docked: (@Composable () -> Unit)? = null,
) {
    val keys = remember(session) { ExtraKeysState() }
    // The keyboard may be up for AI 助手 beside it: the terminal's own keys only while it takes the typing.
    var focused by remember(session) { mutableStateOf(true) }
    val appColors = MaterialTheme.colorScheme
    val view = LocalView.current
    val keyboardUp = WindowInsets.isImeVisible
    // A tool docked under the terminal wants the room the keyboard took; a tap on the terminal, to
    // type into it again, wants it back.
    LaunchedEffect(docked != null) {
        if (docked != null) {
            view.context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }
    val onTerminalTap = {
        if (docked != null) {
            shown?.let(onTool)
        }
    }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(
            containerColor = Color.Black,
            // Black is none of the scheme's colours, so its content colour has to be said.
            contentColor = MaterialTheme.colorScheme.onSurface,
            contentWindowInsets = WindowInsets(0),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
                    navigationIcon = {
                        IconButton(onClick = model::hideTerminal) {
                            Icon(Icons.Default.ExpandMore, contentDescription = stringResource(R.string.terminal_hide))
                        }
                    },
                    title = { TerminalTitle(session) },
                    actions = {
                        if (onSideTools != null) {
                            IconButton(onClick = onSideTools, enabled = model.sideToolsShown.isNotEmpty()) {
                                Icon(
                                    if (shown != null) Icons.AutoMirrored.Filled.ViewSidebar else Icons.AutoMirrored.Outlined.ViewSidebar,
                                    contentDescription = stringResource(R.string.tools_side_panel),
                                )
                            }
                        } else {
                            ToolsMenu(model.sideToolsShown, shown, { toolEnabled(session, it) }, onTool)
                        }
                        TerminalMenu(model, session)
                    },
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    key(session.id) { TerminalSurfaceView(model, session, keys, onTerminalTap) { focused = it } }
                    if (session.state == TerminalSession.State.Connecting && session.prompt == null) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                    }
                }
                if (session.isClosed) {
                    ClosedBar(model, session)
                }
                if (docked != null) {
                    MaterialTheme(colorScheme = appColors) {
                        Surface(Modifier.weight(1f).fillMaxWidth(), shape = DockedShape, color = appColors.surface) {
                            docked()
                        }
                    }
                } else if (!session.isClosed && keyboardUp && focused) {
                    val snippets = SideTool.SNIPPETS.takeIf { it in model.sideToolsShown }
                    ExtraKeys(session.surface.screen, keys, onSnippets = snippets?.let { { onTool(it) } })
                }
            }
        }
        session.prompt?.let { prompt ->
            key(prompt.id) {
                PromptDialog(prompt, session::answer)
            }
        }
    }
}

/**
 * Termux's view on the session's screen. The view is made again when the screen comes back, and
 * attaches to the same screen, so what was on it stays.
 */
@Composable
private fun TerminalSurfaceView(
    model: AppModel,
    session: TerminalSession,
    keys: ExtraKeysState,
    onTap: () -> Unit,
    onFocus: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var view by remember { mutableStateOf<TerminalView?>(null) }
    val tap by rememberUpdatedState(onTap)
    val surface = session.surface
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            TerminalView(context, null).apply {
                setTerminalViewClient(ViewClient({ view }, keys, model) { tap() })
                // Its renderer comes with the text size, in a monospaced face.
                setTextSize(pixels(model.fontSize))
                tag = model.fontSize
                setBackgroundColor(android.graphics.Color.BLACK)
                isFocusable = true
                isFocusableInTouchMode = true
                setOnFocusChangeListener { _, focused -> onFocus(focused) }
                attachSession(surface.screen)
                view = this
                // Once in the window it takes the keys, so a keyboard types straight into it rather
                // than into the top bar. The on-screen one stays down until the terminal is tapped.
                doOnAttach { it.requestFocus() }
            }
        },
        update = { terminal ->
            // A new size makes a new renderer and gives the remote a new size: only when it changed.
            if (terminal.tag != model.fontSize) {
                terminal.tag = model.fontSize
                terminal.setTextSize(terminal.pixels(model.fontSize))
            }
        },
    )
    DisposableEffect(surface) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        surface.onScreenChanged = { view?.onScreenUpdated() }
        surface.onCopy = { text -> clipboard.setPrimaryClip(ClipData.newPlainText("ShellRS", text)) }
        surface.onPasteRequested = { paste(context, session) }
        onDispose {
            surface.onScreenChanged = {}
            surface.onCopy = {}
            surface.onPasteRequested = {}
        }
    }
}

/** [points] of text as the view's pixels, following the system's text size. */
private fun android.view.View.pixels(points: Float): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, points, resources.displayMetrics).toInt()

/** Puts the clipboard's text into the terminal, as typed. */
private fun paste(context: android.content.Context, session: TerminalSession) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    if (!text.isNullOrEmpty()) {
        session.surface.paste(text)
    }
}

/** The host's name over the latency, in the bar. */
@Composable
private fun TerminalTitle(session: TerminalSession) {
    Column {
        Text(session.host.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val latency = session.latency
        if (latency != null && session.state == TerminalSession.State.Connected) {
            Text(
                stringResource(R.string.terminal_latency, latency.toString()),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The bar's 更多: paste and disconnect, which closes the terminal too; for one that ended by itself,
 * reconnect or close.
 */
@Composable
private fun TerminalMenu(model: AppModel, session: TerminalSession) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.terminal_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (session.isClosed) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.terminal_reconnect)) },
                    leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                    onClick = {
                        open = false
                        session.start()
                    },
                )
            } else {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.terminal_paste)) },
                    leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                    enabled = session.state == TerminalSession.State.Connected,
                    onClick = {
                        open = false
                        paste(context, session)
                    },
                )
            }
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(if (session.isClosed) R.string.close else R.string.terminal_disconnect),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                leadingIcon = {
                    Icon(
                        if (session.isClosed) Icons.Default.Close else Icons.Default.LinkOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    open = false
                    model.close(session)
                },
            )
        }
    }
}

/** Why the terminal closed, and what to do now. */
@Composable
private fun ClosedBar(model: AppModel, session: TerminalSession) {
    val reason = (session.state as? TerminalSession.State.Closed)?.reason
    Column(
        Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            reason ?: stringResource(R.string.terminal_disconnected),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = session::start) { Text(stringResource(R.string.terminal_reconnect)) }
            OutlinedButton(onClick = { model.close(session) }) { Text(stringResource(R.string.close)) }
        }
    }
}

/**
 * The bar's 工具: the terminal's tools in 设置 › 侧栏功能's order, as a phone has no room for the
 * desktop's sidebar. A tool that reads the host waits for the terminal to connect.
 */
@Composable
private fun ToolsMenu(tools: List<SideTool>, shown: SideTool?, enabled: (SideTool) -> Boolean, onTool: (SideTool) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = tools.isNotEmpty()) {
            Icon(Icons.Outlined.Handyman, contentDescription = stringResource(R.string.tools))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (tool in tools) {
                DropdownMenuItem(
                    text = { Text(stringResource(tool.label)) },
                    leadingIcon = { Icon(tool.icon(tool == shown), contentDescription = null) },
                    enabled = enabled(tool) || tool == shown,
                    onClick = {
                        open = false
                        onTool(tool)
                    },
                )
            }
        }
    }
}
