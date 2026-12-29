package com.shellrs.android.terminal

import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.doOnAttach
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.SideTool
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.ChromeTheme
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Radius
import com.shellrs.android.design.ShellRSTheme
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.hardwareKeyboard
import com.shellrs.android.design.largeText
import com.shellrs.android.hosts.subtitle
import com.shellrs.android.tools.ToolPage
import com.shellrs.android.tools.ToolPanel
import com.shellrs.android.tools.ToolStrip
import com.shellrs.android.tools.halfPanel
import com.shellrs.android.tools.toolEnabled
import com.termux.view.TerminalView

/**
 * A terminal with its bar, over the whole of a narrow window or on a wide one's terminals' page: the
 * keys a phone lacks over its keyboard, and its tools in a panel drawn up from under it where they
 * have no room beside it. All of it dark whatever the system's appearance; [under] the status bar,
 * though, where a wide window's sidebar has the system's, a strip goes on in that.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalScreen(model: AppModel, session: TerminalSession, modifier: Modifier = Modifier, under: Boolean = false) {
    val keys = remember { TerminalKeys() }
    // The keyboard may be up for a tool beside it: the terminal's own keys only while it takes the typing.
    var focused by remember { mutableStateOf(true) }
    val keyboardUp = WindowInsets.isImeVisible
    val tool = model.sideTool.takeIf { model.sideToolInPanel }
    LaunchedEffect(session) { keys.ctrl = false }
    // The panel wants the room the keyboard took.
    LaunchedEffect(tool != null) {
        if (tool != null) {
            keys.hide()
        } else if (keys.covered) {
            keys.covered = false
        }
    }
    // Not under what is in front of it: once that is gone. Nor in the place of the panel, nor for
    // one with a hardware keyboard, which has the terminal's focus alone.
    val inFront = LocalWindowInfo.current.isWindowFocused
    val hardware by rememberUpdatedState(hardwareKeyboard())
    LaunchedEffect(session, session.wantsKeyboard, inFront) {
        if (session.wantsKeyboard && inFront) {
            session.wantsKeyboard = false
            if (session.state == TerminalSession.State.Connected && !model.sideToolInPanel) {
                if (hardware) keys.view?.requestFocus() else keys.show()
            }
        }
    }
    val typing = tool == null && keyboardUp && focused && !session.isClosed && session.prompt == null
    // Out of sight, the terminal takes its keyboard along, and has it again where it is only another
    // page that was gone to. The screen made again for another layout keeps it up.
    val window = LocalView.current
    val shown by rememberUpdatedState(session)
    val typed by rememberUpdatedState(typing)
    DisposableEffect(Unit) {
        onDispose {
            if (!model.terminalShown) {
                if (typed) {
                    shown.wantsKeyboard = true
                }
                window.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(window.windowToken, 0)
            }
        }
    }
    // A phone on its side, with its keyboard up, has room for what is typed into and the keys, not for the bars over them.
    val crowded = keyboardUp && (typing || tool != null) && model.layout.height < BAR_WHILE_TYPING
    val strip = if (under && !Theme.colors.isDark) Theme.colors.chrome else null
    ShellRSTheme(dark = true) {
        Column(modifier.fillMaxSize().background(Theme.colors.termBg)) {
            Spacer(Modifier.fillMaxWidth().background(strip ?: Theme.colors.bg).windowInsetsTopHeight(WindowInsets.safeDrawing))
            if (!crowded) {
                TerminalBar(model, session)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    if (tool != null) {
                        Modifier.fillMaxWidth().height(maxHeight - halfPanel(maxHeight))
                    } else {
                        // As one: taken apart and put back as a tool comes and goes, the two would add up.
                        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                    },
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        TerminalSurfaceView(
                            model,
                            session,
                            keys,
                            // Tapped to type into it again: the panel makes way for the keyboard.
                            onTap = { if (model.sideToolInPanel) model.sideTool = null },
                            onFocus = { focused = it },
                        )
                        if (session.state == TerminalSession.State.Connecting && session.prompt == null) {
                            Connecting(Modifier.align(Alignment.Center))
                        }
                    }
                    if (session.isClosed) {
                        ClosedBar(model, session)
                    } else if (typing) {
                        val snippets = SideTool.SNIPPETS.takeIf { it in model.sideToolsShown }
                        KeyBar(session.surface.screen, keys, onSnippets = snippets?.let { { model.sideTool = it } })
                    }
                }
                Tools(model, session, tool, crowded, onFull = { if (keys.covered != it) keys.covered = it }, onTyped = {
                    model.sideTool = null
                    keys.show()
                })
            }
        }
        session.prompt?.let { prompt ->
            key(prompt.id) {
                PromptDialog(session.host.subtitle, prompt, session::answer)
            }
        }
    }
}

private const val PANEL_MILLIS = 240

/** How high a window keeps the terminal's bar while its keyboard is up. */
private const val BAR_WHILE_TYPING = 480f

/** The panel with [tool] in it, leaving as it came once there is none. */
@Composable
private fun Tools(
    model: AppModel,
    session: TerminalSession,
    tool: SideTool?,
    crowded: Boolean,
    onFull: (Boolean) -> Unit,
    onTyped: () -> Unit,
) {
    var last by remember { mutableStateOf(tool) }
    if (tool != null && last != tool) {
        last = tool
    }
    val close = { model.sideTool = null }
    AnimatedVisibility(
        tool != null,
        // It comes up by itself.
        enter = EnterTransition.None,
        exit = slideOutVertically(tween(PANEL_MILLIS)) { it },
    ) {
        val shown = last ?: return@AnimatedVisibility
        ToolPanel(
            half = shown.types,
            leaving = tool == null,
            crowded = crowded,
            onClose = close,
            onFull = onFull,
            head = {
                ToolStrip(model.sideToolsShown, shown, onSelect = { model.sideTool = it }) { toolEnabled(session, it) }
            },
        ) {
            ChromeTheme(dark = true) {
                // Another terminal's are other files and another conversation: opened afresh, not these updated.
                key(session.id) { ToolPage(model, session, shown, onTyped) }
            }
        }
    }
}

@Composable
private fun Connecting(modifier: Modifier = Modifier) {
    val colors = Theme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
        CircularProgressIndicator(Modifier.height(20.dp), color = colors.accent, trackColor = colors.track, strokeWidth = 2.dp)
        Text(stringResource(R.string.sessions_connecting), style = Type.body, color = colors.textSoft)
    }
}

/** The cursor is lit this long, then dark as long, as on the desktop. */
private const val BLINK_MILLIS = 500

/**
 * Termux's view on the session's screen. The view is made again when the screen comes back, and
 * attaches to the same screen, so what was on it stays; another terminal gone to takes the view
 * over, and with it the keyboard.
 */
@Composable
private fun TerminalSurfaceView(
    model: AppModel,
    session: TerminalSession,
    keys: TerminalKeys,
    onTap: () -> Unit,
    onFocus: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val tap by rememberUpdatedState(onTap)
    val focus by rememberUpdatedState(onFocus)
    val surface = session.surface
    val background = Theme.colors.termBg.toArgb()
    // Following the system's text size, also as it changes.
    val size = with(LocalDensity.current) { model.fontSize.sp.toPx() }.toInt()
    val inFront = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(inFront) { keys.blink() }
    AndroidView(
        modifier = Modifier.fillMaxSize().padding(start = Space.x8, top = Space.x4, end = Space.x4),
        factory = { context ->
            TerminalView(context, null).apply {
                setTerminalViewClient(ViewClient(keys, model) { tap() })
                // Its renderer comes with the text size.
                setTextSize(size)
                ResourcesCompat.getFont(context, R.font.jetbrains_mono_regular)?.let(::setTypeface)
                tag = size
                setBackgroundColor(background)
                isFocusable = true
                isFocusableInTouchMode = true
                setTerminalCursorBlinkerRate(BLINK_MILLIS)
                setOnFocusChangeListener { _, focused ->
                    keys.blink()
                    focus(focused)
                }
                attachSession(surface.screen)
                keys.view = this
                // Once in the window it takes the keys, so a keyboard types straight into it rather
                // than into the bar. The on-screen one comes up where the terminal wants it, or is tapped.
                doOnAttach { it.requestFocus() }
            }
        },
        update = { terminal ->
            if (terminal.currentSession !== surface.screen) {
                terminal.stopTextSelectionMode()
                terminal.attachSession(surface.screen)
                terminal.onScreenUpdated()
            }
            // A new size makes a new renderer and gives the remote a new size: only when it changed.
            if (terminal.tag != size) {
                terminal.tag = size
                terminal.setTextSize(size)
            }
        },
        onRelease = {
            it.setTerminalCursorBlinkerState(false, false)
            if (keys.view === it) keys.view = null
        },
    )
    DisposableEffect(surface) {
        surface.onScreenChanged = { keys.view?.takeIf { it.currentSession === surface.screen }?.onScreenUpdated() }
        surface.onTyping = { keys.takeIf { it.view?.currentSession === surface.screen }?.blink() }
        surface.onCopy = { text -> copy(context, text) }
        surface.onPasteRequested = { paste(context, session) }
        onDispose {
            surface.onScreenChanged = {}
            surface.onTyping = {}
            surface.onCopy = {}
            surface.onPasteRequested = {}
        }
    }
}

/** Why the terminal closed, and what to do now. */
@Composable
private fun ClosedBar(model: AppModel, session: TerminalSession) {
    val colors = Theme.colors
    val shape = RoundedCornerShape(Radius.lg)
    val reason = (session.state as? TerminalSession.State.Closed)?.reason ?: stringResource(R.string.terminal_disconnected)
    // A long reason, or large words, over the buttons.
    val stacked = largeText() || reason.length > 24
    val said = @Composable { modifier: Modifier ->
        Row(
            modifier.padding(vertical = Space.x8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x12),
        ) {
            LucideIcon(Lucide.UNPLUG, null, tint = colors.warn, weight = Weight.STRONG)
            Text(reason, style = Type.body, color = colors.text, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
    val buttons = @Composable {
        ActionButton(stringResource(R.string.close), { model.close(session) }, kind = ButtonKind.PLAIN)
        ActionButton(stringResource(R.string.terminal_reconnect), session::start, kind = ButtonKind.PLAIN)
    }
    val frame = Modifier
        .padding(Space.x16)
        .fillMaxWidth()
        .background(colors.chrome, shape)
        .border(1.dp, colors.line, shape)
        .heightIn(min = 48.dp)
        .padding(start = Space.x16, end = Space.x8)
    if (stacked) {
        Column(frame.padding(top = Space.x4)) {
            said(Modifier)
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(Space.x8)) { buttons() }
        }
    } else {
        Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
            said(Modifier.weight(1f))
            buttons()
        }
    }
}
