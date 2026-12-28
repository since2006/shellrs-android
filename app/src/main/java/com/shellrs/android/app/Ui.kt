package com.shellrs.android.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.shellrs.android.R
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.FloatingMenu
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.Theme
import kotlinx.coroutines.launch

/** Something went wrong, said until the user has seen it. */
@Composable
fun ProblemDialog(message: String?, title: String = stringResource(R.string.problem_title), onDismiss: () -> Unit) {
    message ?: return
    QuestionDialog(title, message, listOf(DialogAnswer(stringResource(R.string.ok), ButtonKind.SECONDARY, onDismiss)), onDismiss)
}

/** Asks before something that cannot be undone. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String?,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    QuestionDialog(
        title,
        message,
        listOf(
            DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY, onDismiss),
            DialogAnswer(confirm, if (destructive) ButtonKind.DANGER else ButtonKind.PRIMARY) {
                onDismiss()
                onConfirm()
            },
        ),
        onDismiss,
    )
}

/**
 * A row with a menu, [HoldScope.HoldMenu], that opens where the row is held, as the system's own
 * context menus do. A `DropdownMenu` alone opens at the row's start, wherever the finger is.
 */
@Composable
fun HoldBox(content: @Composable HoldScope.() -> Unit) {
    val touched = remember { mutableStateOf<Offset?>(null) }
    Box(
        Modifier.pointerInput(Unit) {
            // Only watched, before the row takes it: the row still sees its taps and holds.
            awaitEachGesture {
                touched.value = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
            }
        },
    ) {
        HoldScope(this, touched).content()
    }
}

class HoldScope(box: BoxScope, private val touched: State<Offset?>) : BoxScope by box {
    @Composable
    fun HoldMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
        // Nothing touched, as from TalkBack or a keyboard: under the row.
        val at = touched.value
        Box(if (at == null) Modifier.align(Alignment.BottomStart) else Modifier.offset { at.round() }) {
            FloatingMenu(expanded, onDismissRequest, content)
        }
    }
}

/**
 * A row that swipes: toward the start to delete (asked first), or for what [endIcon] says and is not
 * [danger]; toward the end for [onStart] when there is one, editing unless [startIcon] says
 * otherwise. Either swipe springs back once it has asked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeRow(
    onDelete: () -> Unit,
    onStart: (() -> Unit)? = null,
    startIcon: Lucide = Lucide.PENCIL,
    @StringRes startLabel: Int = R.string.edit,
    endIcon: Lucide = Lucide.TRASH,
    @StringRes endLabel: Int = R.string.delete,
    danger: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    val delete by rememberUpdatedState(onDelete)
    val start by rememberUpdatedState(onStart)
    // The same one all along: the box tells another of a swipe already done, which would ask again.
    val dismissed = remember(state) {
        { value: SwipeToDismissBoxValue ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> delete()
                SwipeToDismissBoxValue.StartToEnd -> start?.invoke()
                SwipeToDismissBoxValue.Settled -> {}
            }
            scope.launch { state.reset() }
            Unit
        }
    }
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = onStart != null,
        backgroundContent = {
            val deleting = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            val editing = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        when {
                            deleting && danger -> Theme.colors.dangerFill
                            deleting -> Theme.colors.selected
                            editing -> Theme.colors.selected
                            else -> Color.Transparent
                        },
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = if (deleting) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                if (deleting) {
                    LucideIcon(endIcon, stringResource(endLabel), tint = if (danger) Theme.colors.onDanger else Theme.colors.text)
                } else if (editing) {
                    LucideIcon(startIcon, stringResource(startLabel), tint = Theme.colors.text)
                }
            }
        },
        onDismiss = dismissed,
    ) {
        Surface { content() }
    }
}

/**
 * Text on the clipboard, shown as the system shows what is copied: a public key or a path. A
 * [sensitive] one, such as a setup code, is marked so that the system does not show it (Android 13
 * on) in the preview of what was copied.
 */
fun copyText(context: Context, text: String, sensitive: Boolean = false) {
    val clip = ClipData.newPlainText("ShellRS", text)
    if (sensitive) {
        clip.description.extras = PersistableBundle().apply { putBoolean(IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** `ClipDescription.EXTRA_IS_SENSITIVE`, which older versions take as well and leave alone. */
private const val IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

/** Text handed to another app the system offers, to send or keep. */
fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}
