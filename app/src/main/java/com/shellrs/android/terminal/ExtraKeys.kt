package com.shellrs.android.terminal

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.termux.terminal.KeyHandler
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.termux.terminal.TerminalSession as Screen

/** The extra keys' state: ctrl stays down for the next key once tapped, as SwiftTerm's does. */
class ExtraKeysState {
    var ctrl by mutableStateOf(false)

    /** Whether ctrl applies to this key; it lets go once read. */
    fun takeCtrl(): Boolean = ctrl.also { ctrl = false }
}

/** A key of the row: what it says and what it sends. */
private sealed interface ExtraKey {
    val label: String

    /** Sent as typed. */
    data class Text(override val label: String, val text: String) : ExtraKey

    /** Sent as the terminal sends that key, which depends on the program's modes. */
    data class Code(override val label: String, val keyCode: Int, val repeats: Boolean = false) : ExtraKey

    data object Ctrl : ExtraKey {
        override val label = "ctrl"
    }
}

private val keys: List<ExtraKey> = listOf(
    ExtraKey.Code("esc", KeyEvent.KEYCODE_ESCAPE),
    ExtraKey.Ctrl,
    ExtraKey.Code("tab", KeyEvent.KEYCODE_TAB),
    ExtraKey.Text("~", "~"),
    ExtraKey.Text("|", "|"),
    ExtraKey.Text("/", "/"),
    ExtraKey.Text("-", "-"),
    ExtraKey.Code("←", KeyEvent.KEYCODE_DPAD_LEFT, repeats = true),
    ExtraKey.Code("↓", KeyEvent.KEYCODE_DPAD_DOWN, repeats = true),
    ExtraKey.Code("↑", KeyEvent.KEYCODE_DPAD_UP, repeats = true),
    ExtraKey.Code("→", KeyEvent.KEYCODE_DPAD_RIGHT, repeats = true),
) + (1..10).map { ExtraKey.Code("F$it", KeyEvent.KEYCODE_F1 + it - 1) }

/**
 * The keys a phone's keyboard lacks, in a row above it: esc, ctrl, tab, a few symbols, the arrows
 * (repeating while held) and F1–F10. A hardware keyboard has them all, and the view takes those
 * itself. First, with [onSnippets], a key for 命令片段, what is typed most after the keys.
 */
@Composable
fun ExtraKeys(screen: Screen, state: ExtraKeysState, modifier: Modifier = Modifier, onSnippets: (() -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Color(0xFF1C1C1E))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        if (onSnippets != null) {
            Box(
                Modifier
                    .padding(horizontal = 2.dp)
                    .height(36.dp)
                    .widthIn(min = 44.dp)
                    .background(Color(0xFF3A3A3C), RoundedCornerShape(6.dp))
                    .clickable(onClick = onSnippets)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Code, contentDescription = stringResource(R.string.tool_snippets), tint = Color.White)
            }
        }
        for (key in keys) {
            KeyCap(key, highlighted = key == ExtraKey.Ctrl && state.ctrl) { send(key, screen, state) }
        }
    }
}

private fun send(key: ExtraKey, screen: Screen, state: ExtraKeysState) {
    when (key) {
        ExtraKey.Ctrl -> state.ctrl = !state.ctrl
        is ExtraKey.Text -> {
            state.takeCtrl()
            screen.write(key.text)
        }
        is ExtraKey.Code -> {
            val emulator = screen.emulator
            val mod = if (state.takeCtrl()) KeyHandler.KEYMOD_CTRL else 0
            KeyHandler.getCode(key.keyCode, mod, emulator.isCursorKeysApplicationMode, emulator.isKeypadApplicationMode)
                ?.let(screen::write)
        }
    }
}

@Composable
private fun KeyCap(key: ExtraKey, highlighted: Boolean, onPress: () -> Unit) {
    val scope = rememberCoroutineScope()
    val repeats = key is ExtraKey.Code && key.repeats
    Box(
        Modifier
            .padding(horizontal = 2.dp)
            .height(36.dp)
            .widthIn(min = 44.dp)
            .background(
                if (highlighted) MaterialTheme.colorScheme.primary else Color(0xFF3A3A3C),
                RoundedCornerShape(6.dp),
            )
            .pointerInput(key) {
                detectTapGestures(onPress = {
                    onPress()
                    val repeat = if (repeats) {
                        scope.launch {
                            delay(600)
                            while (true) {
                                onPress()
                                delay(100)
                            }
                        }
                    } else {
                        null
                    }
                    tryAwaitRelease()
                    repeat?.cancel()
                })
            }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            key.label,
            color = if (highlighted) MaterialTheme.colorScheme.onPrimary else Color.White,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * What Termux's view asks of the app: the sticky ctrl, the keyboard on a tap, and pinching for the
 * text size. [onTap] hears of the tap too.
 */
class ViewClient(
    private val view: () -> TerminalView?,
    private val keys: ExtraKeysState,
    private val model: AppModel,
    private val onTap: () -> Unit = {},
) : TerminalViewClient {
    override fun onScale(scale: Float): Float {
        // A step a point at a time, as Termux does: the factor starts over after each.
        return when {
            scale > 1.1f -> {
                model.biggerText()
                1f
            }
            scale < 0.9f -> {
                model.smallerText()
                1f
            }
            else -> scale
        }
    }

    override fun onSingleTapUp(e: MotionEvent) {
        onTap()
        val view = view() ?: return
        // Typed into AI 助手 beside it a moment ago, the keys come back here.
        view.requestFocus()
        view.context.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0)
    }

    override fun shouldBackButtonBeMappedToEscape() = false

    /** The view's own input, so a CJK keyboard can compose. */
    override fun shouldEnforceCharBasedInput() = false

    override fun shouldUseCtrlSpaceWorkaround() = false

    override fun isTerminalViewSelected() = true

    override fun copyModeChanged(copyMode: Boolean) {}

    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: Screen) = false

    override fun onKeyUp(keyCode: Int, e: KeyEvent) = false

    override fun onLongPress(event: MotionEvent) = false

    override fun readControlKey() = keys.takeCtrl()

    override fun readAltKey() = false

    override fun readShiftKey() = false

    override fun readFnKey() = false

    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: Screen) = false

    override fun onEmulatorSet() {}

    override fun logError(tag: String, message: String) {}

    override fun logWarn(tag: String, message: String) {}

    override fun logInfo(tag: String, message: String) {}

    override fun logDebug(tag: String, message: String) {}

    override fun logVerbose(tag: String, message: String) {}

    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {}

    override fun logStackTrace(tag: String, e: Exception) {}
}
