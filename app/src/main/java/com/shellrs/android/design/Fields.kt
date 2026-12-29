package com.shellrs.android.design

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import kotlinx.coroutines.delay

/** What a field takes from the keyboard. */
enum class FieldKind {
    TEXT,

    /** A host name or IP address: no capitals, no corrections. */
    ADDRESS,

    /** A user name or anything else typed as is. */
    PLAIN,
    NUMBER,

    /** A password or passphrase, hidden unless the user shows it. */
    SECRET,
}

/**
 * One of a form's: its label over the box, always there; under it [error], why what is in it will
 * not do, or [note] about it. [onDone] is the keyboard's own button, where the field is the last.
 */
@Composable
fun FormField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    /** Of the box itself, for what focuses it. */
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    kind: FieldKind = FieldKind.TEXT,
    /** What a machine reads, a command or a key, in its own face. */
    mono: Boolean = false,
    /** More than one: so many lines high at least. */
    lines: Int = 1,
    enabled: Boolean = true,
    error: String? = null,
    /** [error] is said by its caller, where it has the room to. */
    saysError: Boolean = true,
    note: String? = null,
    /** Whether a secret is shown, of several shown together; else its own. */
    showing: MutableState<Boolean>? = null,
    /** What of [value] is chosen as it comes up, to type over. */
    chosen: TextRange = TextRange(value.length),
    onDone: (() -> Unit)? = null,
) {
    val colors = Theme.colors
    var edited by remember { mutableStateOf(TextFieldValue(value, chosen)) }
    val own = rememberSaveable { mutableStateOf(false) }
    var shown by showing ?: own
    val secret = kind == FieldKind.SECRET
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val style = if (mono || (secret && shown)) Type.code else Type.body
    val typed = when (kind) {
        FieldKind.TEXT -> KeyboardOptions.Default
        FieldKind.ADDRESS -> KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri)
        FieldKind.PLAIN -> KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false)
        FieldKind.NUMBER -> KeyboardOptions(keyboardType = KeyboardType.Number)
        FieldKind.SECRET -> KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password)
    }
    // What is wrong comes into sight with its field, once the keyboard is up.
    val whole = remember { BringIntoViewRequester() }
    LaunchedEffect(focused, error) {
        if (focused && error != null) {
            delay(KEYBOARD_MILLIS)
            whole.bringIntoView()
        }
    }
    Column(
        Modifier.fillMaxWidth().bringIntoViewRequester(whole).alpha(if (enabled) 1f else Opacity.disabled),
        verticalArrangement = Arrangement.spacedBy(Space.x6),
    ) {
        // The box says its name itself.
        Text(label, style = Type.note, color = colors.textSoft, modifier = Modifier.semantics { contentDescription = "" })
        BasicTextField(
            value = edited.copy(text = value),
            onValueChange = {
                edited = it
                if (it.text != value) onValue(it.text)
            },
            modifier = modifier.fillMaxWidth().semantics {
                contentDescription = label
                if (error != null) error(error)
            },
            enabled = enabled,
            textStyle = style.copy(color = colors.text),
            singleLine = lines == 1,
            minLines = lines,
            maxLines = if (lines == 1) 1 else maxOf(lines, 12),
            visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
            cursorBrush = SolidColor(colors.accent),
            interactionSource = touches,
            keyboardOptions = if (onDone != null) typed.copy(imeAction = ImeAction.Done) else typed,
            keyboardActions = KeyboardActions(onDone = onDone?.let { { it() } }),
            decorationBox = { field ->
                val shape = RoundedCornerShape(Radius.md)
                Row(
                    Modifier
                        .background(colors.bg, shape)
                        .border(
                            if (focused) 2.dp else 1.dp,
                            if (error != null) colors.danger else if (focused) colors.accent else colors.control,
                            shape,
                        )
                        .heightIn(min = Dimens.touch)
                        .padding(start = Space.x12, end = if (secret) 0.dp else Space.x12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.weight(1f).padding(vertical = Space.x8),
                        contentAlignment = if (lines == 1) Alignment.CenterStart else Alignment.TopStart,
                    ) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = style, color = colors.textMuted, maxLines = lines, overflow = TextOverflow.Ellipsis)
                        }
                        field()
                    }
                    if (secret) {
                        IconAction(
                            if (shown) Lucide.EYE_OFF else Lucide.EYE,
                            stringResource(if (shown) R.string.hide_password else R.string.show_password),
                            { shown = !shown },
                            size = Dimens.icon,
                        )
                    }
                }
            },
        )
        if (error != null) {
            if (saysError) {
                Notice(error, NoticeKind.BAD)
            }
        } else if (note != null) {
            Hint(note)
        }
    }
}

/** What a [Notice] says something is: well, to be watched, or wrong. */
enum class NoticeKind(internal val icon: Lucide) {
    GOOD(Lucide.CIRCLE_CHECK),
    WARN(Lucide.TRIANGLE_ALERT),
    BAD(Lucide.CIRCLE_ALERT),

    /** Only said, as a hint with an icon. */
    PLAIN(Lucide.INFO),
    ;

    internal val color: Color
        @Composable get() = when (this) {
            GOOD -> Theme.colors.ok
            WARN -> Theme.colors.warn
            BAD -> Theme.colors.danger
            PLAIN -> Theme.colors.textSoft
        }
}

/** A line that stays on the page: how something is, or what is wrong and what to do; its icon has the colour. */
@Composable
fun Notice(
    text: String,
    kind: NoticeKind,
    modifier: Modifier = Modifier,
    /** Selected by holding it, as what a server said is. */
    copies: Boolean = false,
    /** What it is about, in place of the kind's own icon. */
    icon: Lucide = kind.icon,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
        LucideIcon(icon, null, size = 18.dp, tint = kind.color, weight = Weight.STRONG)
        val said = @Composable { own: Modifier -> Text(text, style = Type.note, color = Theme.colors.text, modifier = own) }
        if (copies) {
            SelectionContainer(Modifier.weight(1f)) { said(Modifier) }
        } else {
            said(Modifier.weight(1f))
        }
    }
}

/** How long the keyboard takes to come up. */
private const val KEYBOARD_MILLIS = 350L

/** Whether a hardware keyboard is there to type on, so that the on-screen one need not come up. */
@Composable
fun hardwareKeyboard(): Boolean = LocalConfiguration.current.run {
    keyboard == Configuration.KEYBOARD_QWERTY && hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
}
