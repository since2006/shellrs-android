package com.shellrs.android.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.shellrs.android.R
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.OpenForm
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.SearchField
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.WaitingPage
import com.shellrs.android.design.Wheel
import com.shellrs.android.terminal.TerminalSession
import kotlinx.coroutines.delay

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

/** The pages opened over a tool's first, the last one showing: the system's back goes back from each. */
class ToolSteps<T : Any> {
    var pages by mutableStateOf(emptyList<T>())
        private set

    fun open(page: T) {
        pages = pages + page
    }

    fun back() {
        pages = pages.dropLast(1)
    }

    fun clear() {
        pages = emptyList()
    }
}

@Composable
fun <T : Any> rememberToolSteps(): ToolSteps<T> = remember { ToolSteps() }

/** A tool of several pages: the [first], and those of [steps], each over the one it was opened from, which stays as it was. */
@Composable
fun <T : Any> ToolStack(steps: ToolSteps<T>, first: @Composable () -> Unit, page: @Composable (T) -> Unit) {
    val places = rememberSaveableStateHolder()
    BackHandler(steps.pages.isNotEmpty(), steps::back)
    Box(Modifier.fillMaxSize()) {
        Box(if (steps.pages.isNotEmpty()) Modifier.clearAndSetSemantics {} else Modifier) { first() }
        steps.pages.lastOrNull()?.let { shown ->
            // It takes the touches, so none reach what is under it.
            Box(Modifier.fillMaxSize().background(Theme.colors.chrome).pointerInput(Unit) {}) {
                places.SaveableStateProvider(steps.pages.size) { page(shown) }
            }
        }
        LaunchedEffect(steps.pages.size) { places.removeState(steps.pages.size + 1) }
    }
}

/** A tool with the form open over it, [page], while there is one: what is under it stays as it was. */
@Composable
fun ToolForms(slot: FormSlot, page: @Composable (OpenForm) -> Unit, tool: @Composable () -> Unit) {
    val form = slot.form
    Box(Modifier.fillMaxSize()) {
        Box(if (form != null) Modifier.clearAndSetSemantics {} else Modifier) { tool() }
        if (form != null) {
            Box(Modifier.fillMaxSize().background(Theme.colors.chrome).pointerInput(Unit) {}) {
                key(form) { page(form) }
            }
        }
    }
}

// What a tool does.

/** A tool's 刷新, turning while it reads, once that takes a moment. */
@Composable
fun RefreshButton(reading: Boolean, onClick: () -> Unit) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(reading) {
        late = false
        if (reading) {
            delay(300)
            late = true
        }
    }
    if (reading && late) {
        BusyMark(stringResource(R.string.tools_reading))
    } else {
        IconAction(Lucide.REFRESH_CW, stringResource(R.string.tools_refresh), onClick, size = Dimens.icon)
    }
}

/** In place of the button that began it; [label] says what is under way. */
@Composable
fun BusyMark(label: String? = null, modifier: Modifier = Modifier) {
    Box(
        modifier.size(Dimens.touch).semantics { if (label != null) contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Wheel() }
}

/** The bar's 搜索, which shows or puts away the box under the bar; put away, it searches for nothing. */
@Composable
fun SearchAction(searching: Boolean, onSearching: (Boolean) -> Unit, onQuery: (String) -> Unit) {
    IconAction(
        if (searching) Lucide.X else Lucide.SEARCH,
        stringResource(if (searching) R.string.tools_close_search else R.string.tools_search),
        {
            onSearching(!searching)
            if (searching) onQuery("")
        },
        size = Dimens.icon,
    )
}

/** The search box under a tool's bar, typed into as it opens. */
@Composable
fun ToolSearch(query: String, placeholder: String, onQuery: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    SearchField(
        query, placeholder, stringResource(R.string.hosts_clear_search), onQuery,
        Modifier.padding(start = Space.x16, end = Space.x16, top = Space.x2, bottom = Space.x8).focusRequester(focus),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

// What it shows.

/** What a tool says where it has nothing to show of its host. */
class ToolWords(
    /** Under 终端没有连接: what shows once it is. */
    val away: String,
    /** The program it is about is not there. */
    val missing: Said,
    /** Not a host it can read: `uname -s` when it said. */
    val unsupported: @Composable (String?) -> Said,
) {
    class Said(val title: String, val text: String? = null)
}

/**
 * What a tool shows of its host: [content] of what it [read], under why a later reading failed;
 * with nothing to show, why, or that it is reading. [again] reads it again; none for what does so by
 * itself.
 */
@Composable
fun <T : Any> ToolContent(
    read: T?,
    unread: ToolProblem?,
    words: ToolWords,
    again: (() -> Unit)?,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    when {
        // What was read before a failed reading still says something.
        read != null && (unread == null || unread is ToolProblem.Failed) -> Column(Modifier.fillMaxSize()) {
            if (unread is ToolProblem.Failed) {
                Notice(
                    stringResource(R.string.tools_read_failed, unread.reason),
                    NoticeKind.BAD,
                    Modifier.padding(start = Space.x20, end = Space.x20, bottom = Space.x12),
                )
            }
            content(read)
        }
        else -> when (unread) {
            null -> WaitingPage(stringResource(R.string.tools_reading))
            ToolProblem.NotConnected -> EmptyPage(stringResource(R.string.terminal_command_not_connected), icon = Lucide.UNPLUG, text = words.away)
            ToolProblem.Missing -> Without(words.missing)
            is ToolProblem.Unsupported -> Without(words.unsupported(unread.system))
            is ToolProblem.Failed -> UnreadPage(unread.reason, again)
        }
    }
}

@Composable
private fun Without(said: ToolWords.Said) {
    EmptyPage(said.title, icon = Lucide.BAN, text = said.text)
}

/** Why a page has nothing, and reading it again. */
@Composable
fun UnreadPage(why: String, again: (() -> Unit)?) {
    EmptyPage(stringResource(R.string.tools_unread), icon = Lucide.CIRCLE_ALERT, text = why) {
        if (again != null) {
            ActionButton(stringResource(R.string.tools_retry), again, kind = ButtonKind.SECONDARY)
        }
    }
}

/**
 * A tool's list, on its ground: rows without lines, a line over them while they are scrolled. Another
 * [of] is another list, from its top.
 */
@Composable
fun ToolList(of: Any? = null, sides: Dp = Space.x8, rows: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.canScrollBackward } }
    var shown by remember { mutableStateOf(of) }
    LaunchedEffect(of) {
        // Not as it comes back from under another page.
        if (of != shown) {
            shown = of
            list.scrollToItem(0)
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScrollEdge(scrolled)
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = sides)) {
            rows()
            item(key = "foot") { PageFoot(Space.x16) }
        }
    }
}

/** A tool's page of cards. */
@Composable
fun ToolCards(spacing: Dp = Space.x16, cards: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        ScrollEdge(scroll.canScrollBackward)
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(start = Space.x16, end = Space.x16, top = Space.x4),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            cards()
            PageFoot(Space.x24 - spacing)
        }
    }
}
