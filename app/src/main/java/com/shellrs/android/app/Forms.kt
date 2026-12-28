package com.shellrs.android.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.Hint
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.PageHeader
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.tools.ToolBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * A form as it stands: what its fields hold, and what it is doing. The page it is on keeps it, so
 * that it is as it was once another page has shown or the window has changed.
 */
abstract class OpenForm {
    /** Whether something typed is lost when it goes. */
    abstract val changed: Boolean

    /** The step before it, which its way back goes to. */
    open val before: OpenForm? = null

    /** What it began is under way: it takes nothing else until that ends. */
    var busy by mutableStateOf(false)

    /** What went wrong, until the user has seen it. */
    var trouble by mutableStateOf<Trouble?>(null)

    /** What follows once the user agrees to lose what they typed; null while they are not asked. */
    var leaving by mutableStateOf<(() -> Unit)?>(null)
        internal set

    /** It goes, and what it began or made for itself with it. */
    open fun end() {}

    class Trouble(val title: String, val reason: String)

    /** Runs [work] while the form is [busy]; what it throws is said, [words] putting it. */
    protected fun attempt(scope: CoroutineScope, title: String, words: (Exception) -> String, work: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                trouble = Trouble(title, words(e))
            } finally {
                busy = false
            }
        }
    }
}

/** The form open over a page, or in its details: one at a time. */
class FormSlot {
    var form by mutableStateOf<OpenForm?>(null)
        private set

    /** Shows [next] in place of the one open, once that is left. */
    fun open(next: OpenForm) = leave { form = next }

    /** The next step of the form open, which has that as its [OpenForm.before]. */
    fun step(next: OpenForm) {
        form = next
    }

    /** From a step to the one before it; from the first, leaves. */
    fun back() {
        val open = form ?: return
        val before = open.before
        when {
            before == null -> leave()
            !open.busy -> {
                open.end()
                form = before
            }
        }
    }

    /** Leaves the form open, if one is, and then does [then]; asks first where something typed would be lost. One at work stays. */
    fun leave(then: () -> Unit = {}) {
        val open = form
        val go = {
            close()
            then()
        }
        when {
            open == null -> then()
            open.busy -> {}
            generateSequence(open) { it.before }.any { it.changed } -> open.leaving = go
            else -> go()
        }
    }

    /** It is done with, saved or given up; [only] if it is the one open still. */
    fun close(only: OpenForm? = form) {
        if (form !== only) {
            return
        }
        generateSequence(form) { it.before }.forEach { it.end() }
        form = null
    }
}

/**
 * What is wrong with a form's fields, each said once it has been left with something in it or the
 * form is to be saved, and gone as soon as it is right.
 */
class FormChecks<F : Any>(private val fields: List<F>, private val blank: (F) -> Boolean = { false }, private val problem: (F) -> String?) {
    private var said by mutableStateOf(emptySet<F>())

    /** The first that is wrong, for its field to come into sight. */
    var wanted by mutableStateOf<F?>(null)

    fun of(field: F): String? = if (field in said) problem(field) else null

    /** The user goes on from [field]. One left empty may be come back to: it is said when saving. */
    fun left(field: F) {
        if (!blank(field)) {
            said = said + field
        }
    }

    /** Whether nothing is wrong, all that is being said from now on. */
    fun pass(): Boolean {
        said = fields.toSet()
        wanted = fields.firstOrNull { problem(it) != null }
        return wanted == null
    }
}

/** A field that [checks] hears of: it is said once left, and comes into sight when it is the first that is wrong. */
@Composable
fun <F : Any> Modifier.checked(checks: FormChecks<F>, field: F): Modifier {
    val focus = remember { FocusRequester() }
    var here by remember { mutableStateOf(false) }
    LaunchedEffect(checks.wanted) {
        if (checks.wanted == field) {
            checks.wanted = null
            focus.requestFocus()
        }
    }
    return focusRequester(focus).onFocusChanged {
        if (here && !it.isFocused) {
            checks.left(field)
        }
        here = it.isFocused
    }
}

/** [checked] for what is chosen, not typed: it only comes into sight. */
@Composable
fun <F : Any> Modifier.wanted(checks: FormChecks<F>, field: F): Modifier {
    val place = remember { BringIntoViewRequester() }
    LaunchedEffect(checks.wanted) {
        if (checks.wanted == field) {
            checks.wanted = null
            place.bringIntoView()
        }
    }
    return bringIntoViewRequester(place)
}

/** Where a form shows. */
enum class FormPlace {
    /** The whole of a narrow window. */
    PAGE,

    /** Beside a wide window's list, in the place of the details. */
    PANE,

    /** In a terminal's tool. */
    TOOL,
}

/**
 * The page of the form open in [slot]: its [title], the way back, and what saves it, [save], at the
 * top; what is in it under that. One whose own button does it, at its foot, has no [save]. The
 * system's back is the way back too. Both ask before something typed is lost.
 */
@Composable
fun FormPage(
    slot: FormSlot,
    form: OpenForm,
    place: FormPlace,
    title: String,
    save: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = slot::back)
    val focus = LocalFocusManager.current
    val commit = save?.let {
        {
            // What is being typed is left, and with it the keyboard.
            focus.clearFocus()
            it()
        }
    }
    val scroll = rememberScrollState()
    val back = @Composable { IconAction(Lucide.ARROW_LEFT, stringResource(R.string.back), slot::back, enabled = !form.busy) }
    Column(Modifier.fillMaxSize()) {
        when {
            place == FormPlace.TOOL -> ToolBar(title, lead = back) { SaveAction(form, commit) }
            place == FormPlace.PANE && commit != null && form.before == null -> PaneHeader(title, form, slot::back, commit)
            else -> PageHeader(title, under = true, lead = back) { SaveAction(form, commit) }
        }
        ScrollEdge(scroll.canScrollBackward)
        val sides = if (place == FormPlace.PANE) Space.x32 else Space.x16
        Box(Modifier.fillMaxSize().imePadding().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = PANE_CONTENT).padding(start = sides, end = sides, top = Space.x8),
                verticalArrangement = Arrangement.spacedBy(Space.x24),
            ) {
                content()
                PageFoot(0.dp)
            }
        }
    }
    val leaving = form.leaving
    if (leaving != null) {
        val stay = { form.leaving = null }
        QuestionDialog(
            stringResource(R.string.form_discard_title),
            stringResource(R.string.form_discard_message),
            listOf(
                DialogAnswer(stringResource(R.string.form_keep_editing), ButtonKind.SECONDARY, stay),
                DialogAnswer(stringResource(R.string.form_discard), ButtonKind.DANGER) {
                    stay()
                    leaving()
                },
            ),
            stay,
        )
    } else {
        form.trouble?.let { ProblemDialog(it.reason, title = it.title) { form.trouble = null } }
    }
}

/** How wide a detail gets with its margins, in a window with more room than reads well. */
val PANE_CONTENT = 760.dp

/** What a form without 保存 at its top is for, at its foot: the next step, or what it does. */
@Composable
fun FormAction(text: String, form: OpenForm, onClick: () -> Unit) {
    val focus = LocalFocusManager.current
    ActionButton(
        text,
        {
            focus.clearFocus()
            onClick()
        },
        Modifier.fillMaxWidth(),
        busy = form.busy,
    )
}

/** 保存 in the first line of a page. */
@Composable
private fun SaveAction(form: OpenForm, save: (() -> Unit)?) {
    if (save != null) {
        ActionButton(stringResource(R.string.save), save, kind = ButtonKind.PLAIN, busy = form.busy)
    }
}

/** 取消 and 保存 at the end of the title, over a detail's. */
@Composable
private fun PaneHeader(title: String, form: OpenForm, cancel: () -> Unit, save: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            Modifier.widthIn(max = PANE_CONTENT).fillMaxWidth().padding(start = Space.x32, end = Space.x32, top = Space.x12, bottom = Space.x8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x8),
        ) {
            Text(
                title,
                style = Type.paneTitle,
                color = Theme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            ActionButton(stringResource(R.string.cancel), cancel, kind = ButtonKind.SECONDARY, enabled = !form.busy)
            ActionButton(stringResource(R.string.save), save, busy = form.busy)
        }
    }
}

/**
 * A page that is a list and what is chosen in it: side by side where a wide window has the room, the
 * list [beside] wide; else the [detail], while there is one, in the list's place.
 */
@Composable
fun ListAndDetail(beside: Float?, detail: (@Composable () -> Unit)?, list: @Composable () -> Unit) {
    Row(Modifier.fillMaxSize().background(Theme.colors.bg)) {
        if (detail == null) {
            Box(Modifier.weight(1f)) { list() }
        } else {
            if (beside != null) {
                Box(Modifier.width(beside.dp)) { list() }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Theme.colors.line))
            }
            Box(Modifier.weight(1f)) { detail() }
        }
    }
}

/**
 * A page of what is chosen in a list, over [content]: its [title], a line about it, [note], and what
 * can be done with it. On a [wide] window it is beside the list, or in its place with [onBack] to it;
 * on a narrow one a page over it. Another one, [of], is read from its top.
 */
@Composable
fun DetailPage(
    title: String,
    wide: Boolean = true,
    note: String? = null,
    of: Any? = title,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = key(of) { rememberScrollState() }
    DetailFrame(title, wide, onBack, scroll.canScrollBackward, actions) { sides ->
        Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = PANE_CONTENT).padding(start = sides, end = sides, top = Space.x4),
                verticalArrangement = Arrangement.spacedBy(Space.x20),
            ) {
                if (wide) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                            DetailTitle(title)
                            if (note != null) {
                                Hint(note)
                            }
                        }
                        actions()
                    }
                }
                content()
                PageFoot(Space.x4)
            }
        }
    }
}

/**
 * What is around a [DetailPage]'s content, for one that scrolls by itself: its title over it on a
 * narrow window, the way back where there is one, and the line under both once it is [scrolled]. The
 * content has [sides] as its margins, given to it, and on a [wide] window its [DetailTitle].
 */
@Composable
fun DetailFrame(
    title: String,
    wide: Boolean,
    onBack: (() -> Unit)?,
    scrolled: Boolean,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (sides: Dp) -> Unit,
) {
    val back: (@Composable () -> Unit)? = onBack?.let { { IconAction(Lucide.ARROW_LEFT, stringResource(R.string.back), it) } }
    Column(Modifier.fillMaxSize()) {
        when {
            !wide -> PageHeader(title, under = true, lead = back, actions = actions)
            back != null -> PageHeader("", under = true, lead = back)
            else -> Spacer(Modifier.padding(bottom = Space.x12).windowInsetsTopHeight(WindowInsets.safeDrawing))
        }
        ScrollEdge(scrolled)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            content(if (wide) Space.x32 else Space.x16)
        }
    }
}

/** The name of what a wide window's detail is of, over the rest of it. */
@Composable
fun DetailTitle(title: String) {
    Text(
        title,
        style = Type.paneTitle,
        color = Theme.colors.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.semantics { heading() },
    )
}
