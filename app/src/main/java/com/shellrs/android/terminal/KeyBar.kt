package com.shellrs.android.terminal

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.termux.terminal.KeyHandler
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.termux.terminal.TerminalSession as Screen

/** What types into the terminal shown: its view, which has the on-screen keyboard, and ctrl, which stays down for the next key once tapped. */
class TerminalKeys {
    var ctrl by mutableStateOf(false)

    /** The view that takes the typing, while it is in the window. */
    var view: TerminalView? = null

    /** Whether ctrl applies to this key; it lets go once read. */
    fun takeCtrl(): Boolean = ctrl.also { ctrl = false }

    /** Out of sight under its tools, the terminal takes no keys: a hardware keyboard's would go to it unseen. */
    var covered: Boolean = false
        set(covered) {
            field = covered
            val view = view ?: return
            view.isFocusable = !covered
            view.isFocusableInTouchMode = !covered
            if (!covered) {
                view.requestFocus()
            }
        }

    /**
     * The cursor blinks while the terminal takes the keys, as on the desktop, and stays lit while
     * something else does. It starts lit, so called for each key it stays in sight while typing.
     */
    fun blink() {
        val view = view ?: return
        view.setTerminalCursorBlinkerState(view.hasFocus() && view.hasWindowFocus(), false)
        view.invalidate()
    }

    /** The keyboard up, for the terminal. */
    fun show() {
        covered = false
        val view = view ?: return
        view.requestFocus()
        view.context.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0)
    }

    fun hide() {
        val view = view ?: return
        view.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken, 0)
    }
}

/** A key of the bar: what it says and what it sends. */
private sealed interface BarKey {
    val label: String

    /** Sent as typed. */
    data class Typed(override val label: String) : BarKey

    /** Sent as the terminal sends that key, which depends on the program's modes. */
    data class Code(override val label: String, val keyCode: Int) : BarKey

    /** An arrow, repeating while held. */
    data class Arrow(val icon: Lucide, @StringRes val name: Int, val keyCode: Int) : BarKey {
        override val label = ""
    }

    data object Ctrl : BarKey {
        override val label = "ctrl"
    }
}

private val keys: List<BarKey> = listOf(
    BarKey.Code("esc", KeyEvent.KEYCODE_ESCAPE),
    BarKey.Ctrl,
    BarKey.Code("tab", KeyEvent.KEYCODE_TAB),
    BarKey.Arrow(Lucide.ARROW_LEFT, R.string.key_left, KeyEvent.KEYCODE_DPAD_LEFT),
    BarKey.Arrow(Lucide.ARROW_DOWN, R.string.key_down, KeyEvent.KEYCODE_DPAD_DOWN),
    BarKey.Arrow(Lucide.ARROW_UP, R.string.key_up, KeyEvent.KEYCODE_DPAD_UP),
    BarKey.Arrow(Lucide.ARROW_RIGHT, R.string.key_right, KeyEvent.KEYCODE_DPAD_RIGHT),
    BarKey.Typed("|"),
    BarKey.Typed("/"),
    BarKey.Typed("~"),
    BarKey.Typed("-"),
) + (1..10).map { BarKey.Code("F$it", KeyEvent.KEYCODE_F1 + it - 1) }

/**
 * The keys a phone's keyboard lacks, in a row over it: esc, ctrl, tab, the arrows, a few symbols and
 * F1–F10, sliding where they do not all fit. At its start, staying there, 命令片段 if [onSnippets];
 * at its end what puts the keyboard away. A hardware keyboard has them all, and shows none of this.
 */
@Composable
fun KeyBar(screen: Screen, state: TerminalKeys, onSnippets: (() -> Unit)?, modifier: Modifier = Modifier) {
    val colors = Theme.colors
    Column(modifier.fillMaxWidth().background(colors.chrome)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        Row(Modifier.height(Dimens.keyBar), verticalAlignment = Alignment.CenterVertically) {
            if (onSnippets != null) {
                IconAction(Lucide.CODE_XML, stringResource(R.string.tool_snippets), onSnippets, on = true, size = Dimens.icon)
            }
            Row(
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = if (onSnippets == null) Space.x6 else Space.x2),
            ) {
                keys.forEach { key -> KeyCap(key, held = key == BarKey.Ctrl && state.ctrl) { send(key, screen, state) } }
            }
            IconAction(Lucide.KEYBOARD_OFF, stringResource(R.string.terminal_hide_keyboard), state::hide, size = Dimens.icon)
        }
    }
}

private fun send(key: BarKey, screen: Screen, state: TerminalKeys) {
    when (key) {
        BarKey.Ctrl -> state.ctrl = !state.ctrl
        is BarKey.Typed -> {
            state.takeCtrl()
            screen.write(key.label)
        }
        is BarKey.Code -> screen.press(key.keyCode, state)
        is BarKey.Arrow -> screen.press(key.keyCode, state)
    }
}

private fun Screen.press(keyCode: Int, state: TerminalKeys) {
    val mod = if (state.takeCtrl()) KeyHandler.KEYMOD_CTRL else 0
    KeyHandler.getCode(keyCode, mod, emulator.isCursorKeysApplicationMode, emulator.isKeypadApplicationMode)?.let(::write)
}

/** How long an arrow is held before it repeats, and how often it does then. */
private const val REPEAT_AFTER = 350L
private const val REPEAT_EVERY = 60L

/**
 * A key, as high as the bar to the touch. It types as the finger leaves it, so that sliding the row
 * types nothing; held, an arrow types until then.
 */
@Composable
private fun KeyCap(key: BarKey, held: Boolean, onPress: () -> Unit) {
    val colors = Theme.colors
    val scope = rememberCoroutineScope()
    val press by rememberUpdatedState(onPress)
    var down by remember { mutableStateOf(false) }
    val said = if (key is BarKey.Arrow) stringResource(key.name) else key.label
    val heldSaid = stringResource(R.string.key_held)
    val ink = if (held) colors.onAccent else colors.text
    Box(
        Modifier
            .fillMaxHeight()
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = said
                if (held) stateDescription = heldSaid
                onClick {
                    press()
                    true
                }
            }
            .pointerInput(key) {
                detectTapGestures(onPress = {
                    down = true
                    var repeated = false
                    val repeat = if (key is BarKey.Arrow) {
                        scope.launch {
                            delay(REPEAT_AFTER)
                            repeated = true
                            while (true) {
                                press()
                                delay(REPEAT_EVERY)
                            }
                        }
                    } else {
                        null
                    }
                    val released = tryAwaitRelease()
                    repeat?.cancel()
                    down = false
                    if (released && !repeated) {
                        press()
                    }
                })
            }
            .padding(horizontal = Space.x2),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(Dimens.key)
                .widthIn(min = 32.dp)
                .background(if (held) colors.accent else if (down) colors.control else colors.selected, RoundedCornerShape(Radius.sm))
                .padding(horizontal = Space.x6),
            contentAlignment = Alignment.Center,
        ) {
            if (key is BarKey.Arrow) {
                LucideIcon(key.icon, null, size = Dimens.iconSm, tint = ink, weight = Weight.STRONG)
            } else {
                Text(key.label, style = Type.key, color = ink, maxLines = 1)
            }
        }
    }
}

/**
 * What Termux's view asks of the app: the sticky ctrl, the keyboard on a tap, and pinching for the
 * text size. [onTap] hears of the tap too.
 */
class ViewClient(
    private val keys: TerminalKeys,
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
        // Typed into AI 助手 beside it a moment ago, the keys come back here.
        keys.show()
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

    /** Another terminal on the view, or another size. */
    override fun onEmulatorSet() = keys.blink()

    override fun logError(tag: String, message: String) {}

    override fun logWarn(tag: String, message: String) {}

    override fun logInfo(tag: String, message: String) {}

    override fun logDebug(tag: String, message: String) {}

    override fun logVerbose(tag: String, message: String) {}

    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {}

    override fun logStackTrace(tag: String, e: Exception) {}
}
