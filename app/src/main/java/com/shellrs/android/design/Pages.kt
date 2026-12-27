package com.shellrs.android.design

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The first line of a page: its title, and at its end two icons at most. A page of a wide window's
 * columns has a smaller one ([pane]); one [under] another, whose way back is its [lead], a smaller
 * one yet.
 */
@Composable
fun PageHeader(
    title: String,
    modifier: Modifier = Modifier,
    pane: Boolean = false,
    under: Boolean = false,
    lead: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .heightIn(min = Dimens.header)
            .padding(start = if (lead != null) Space.x4 else Space.x20, end = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead?.invoke()
        Text(
            title,
            style = if (under) Type.panelTitle else if (pane) Type.paneTitle else Type.pageTitle,
            color = Theme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions()
    }
}

/**
 * Finds in a list as one types: over the list, always there. [placeholder] says what it looks for;
 * [clearLabel] is what its clearing button is called.
 */
@Composable
fun SearchField(query: String, placeholder: String, clearLabel: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = Theme.colors
    val focus = LocalFocusManager.current
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        modifier = modifier.fillMaxWidth().focusRing(focused, Radius.md, gap = 0.dp).semantics { contentDescription = placeholder },
        textStyle = Type.body.copy(color = colors.text),
        singleLine = true,
        cursorBrush = SolidColor(colors.accent),
        interactionSource = touches,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        // Found already: only the keyboard is in the way.
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        decorationBox = { field ->
            Row(
                Modifier
                    .background(colors.surface, RoundedCornerShape(Radius.md))
                    .heightIn(min = Dimens.touch)
                    .padding(start = Space.x12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                LucideIcon(Lucide.SEARCH, null, size = 18.dp, tint = colors.textMuted)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(placeholder, style = Type.body, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    field()
                }
                if (query.isNotEmpty()) {
                    IconAction(Lucide.CIRCLE_X, clearLabel, { onQuery("") }, size = 18.dp)
                }
            }
        },
    )
}

/**
 * What a page or a list says when it has nothing: a title, a line about it, and what to do next. A
 * search that finds nothing has no [icon].
 */
@Composable
fun EmptyPage(
    title: String,
    modifier: Modifier = Modifier,
    icon: Lucide? = null,
    text: String? = null,
    actions: @Composable () -> Unit = {},
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyWords(title, Modifier.verticalScroll(rememberScrollState()), icon, text, actions)
    }
}

/** What an [EmptyPage] says, for a page that has more under it and scrolls by itself. */
@Composable
fun EmptyWords(
    title: String,
    modifier: Modifier = Modifier,
    icon: Lucide? = null,
    text: String? = null,
    actions: @Composable () -> Unit = {},
) {
    Column(
        modifier.padding(horizontal = Space.x24, vertical = Space.x32),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.x8),
    ) {
        if (icon != null) {
            LucideIcon(icon, null, size = 32.dp, tint = Theme.colors.textMuted, weight = Weight.THIN)
        }
        Text(title, style = Type.panelTitle, color = Theme.colors.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        if (text != null) {
            Text(text, style = Type.body, color = Theme.colors.textSoft, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 300.dp))
        }
        Row(
            Modifier.padding(top = Space.x8),
            horizontalArrangement = Arrangement.spacedBy(Space.x12),
        ) { actions() }
    }
}

/** That something is on its way, in the middle of its page: said once it takes a moment. */
@Composable
fun WaitingPage(text: String, modifier: Modifier = Modifier) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        late = true
    }
    if (!late) {
        return
    }
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.x12, Alignment.CenterVertically),
    ) {
        CircularProgressIndicator(Modifier.size(24.dp), color = Theme.colors.accent, trackColor = Theme.colors.track, strokeWidth = 2.dp)
        Text(text, style = Type.body, color = Theme.colors.textSoft, textAlign = TextAlign.Center)
    }
}

/** [content] that a pull at its top has [read] again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToRead(read: suspend () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val pull = rememberPullToRefreshState()
    var reading by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = reading,
        onRefresh = {
            scope.launch {
                reading = true
                read()
                reading = false
            }
        },
        modifier = modifier,
        state = pull,
        indicator = {
            PullToRefreshDefaults.Indicator(
                pull,
                reading,
                Modifier.align(Alignment.TopCenter),
                containerColor = Theme.colors.chrome,
                color = Theme.colors.accent,
            )
        },
        content = content,
    )
}

/** The line under what stays in place, while the list under it is scrolled. */
@Composable
fun ScrollEdge(shown: Boolean) {
    Box(Modifier.fillMaxWidth().height(1.dp).then(if (shown) Modifier.background(Theme.colors.line) else Modifier))
}

/** At the foot of what scrolls: [gap], and the room the system's bar takes from it there, which it scrolls under. */
@Composable
fun PageFoot(gap: Dp = Space.x24) {
    Spacer(Modifier.padding(top = gap).windowInsetsBottomHeight(WindowInsets.navigationBars))
}
