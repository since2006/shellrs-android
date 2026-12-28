package com.shellrs.android.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FoldMark
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.Wheel
import com.shellrs.android.design.folds
import com.shellrs.android.design.pressable
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.core.AssistantCall
import com.shellrs.core.AssistantMessage
import com.shellrs.core.AssistantToolCall
import com.shellrs.core.AssistantToolResult
import com.shellrs.core.CallStatus
import com.shellrs.core.MessageRole
import com.shellrs.core.assistantCommandKinds
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * The messages, the answer streaming in, and how the turn stands; it follows the latest until
 * scrolled up. [onEntered] once a command went to the shell's line, or with why it did not.
 */
@Composable
internal fun ConversationView(model: AppModel, session: TerminalSession, chat: ChatModel, onEntered: (String?) -> Unit) {
    val shown = chat.messages.filter { it.role != MessageRole.TOOL_RESULTS }
    val results = chat.results()
    val insert = { code: String -> onEntered(session.enterCommand(code, run = false)) }
    val focus = LocalFocusManager.current
    // Opened at its end: the last item first, and the list fills in above it.
    val list = rememberLazyListState(initialFirstVisibleItemIndex = shown.size)
    var follow by remember { mutableStateOf(true) }
    // Only the user's own dragging stops following, never the scrolling done here to follow: dragged
    // up, the conversation stays where it is; back at the bottom, it follows again.
    LaunchedEffect(list) {
        launch {
            list.interactionSource.interactions.filterIsInstance<DragInteraction.Start>().collect { follow = false }
        }
        snapshotFlow { !list.canScrollForward && !list.isScrollInProgress }.filter { it }.collect { follow = true }
    }
    // What the user just asked, or another conversation, is shown at the bottom.
    val asked = shown.count { it.role == MessageRole.USER }
    LaunchedEffect(chat.conversation, asked) { follow = true }
    // Following, whatever made the list longer: streamed words, a call's card, a finished answer.
    // Each new layout that leaves more below is followed to the end.
    LaunchedEffect(list) {
        snapshotFlow { list.layoutInfo.takeIf { follow && list.canScrollForward } }
            .filterNotNull()
            .collect { list.scrollToEnd() }
    }
    Box(
        // A tap on the conversation hides the keyboard; its buttons go first.
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { focus.clearFocus() } },
    ) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = Space.x16, vertical = Space.x8),
            verticalArrangement = Arrangement.spacedBy(Space.x16),
        ) {
            items(shown, key = chat::key) { message ->
                when (message.role) {
                    MessageRole.USER -> UserBubble(message.text)
                    MessageRole.ASSISTANT -> Answer(session, chat, message, results, insert, onEntered)
                    MessageRole.TOOL_RESULTS -> {}
                }
            }
            // The answer as it streams, an item of its own: the answer it becomes takes its key and place.
            if (chat.busy && (chat.streaming.isNotEmpty() || chat.thinking.isNotEmpty())) {
                item(key = chat.streamKey) { Streaming(chat, insert) }
            }
            item(key = "now") { Now(model, chat) }
        }
        if (!follow && list.canScrollForward) {
            val shape = RoundedCornerShape(Radius.md)
            IconAction(
                Lucide.ARROW_DOWN,
                stringResource(R.string.assistant_jump),
                { follow = true },
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(Space.x12)
                    .shadow(8.dp, shape)
                    .background(Theme.colors.chrome, shape)
                    .border(1.dp, Theme.colors.line, shape),
                size = Dimens.icon,
            )
        }
    }
}

/** To the end of the list: its last item, then as far down it as it goes. */
private suspend fun LazyListState.scrollToEnd() {
    val last = layoutInfo.totalItemsCount - 1
    if (last >= 0) {
        scrollToItem(last)
        scrollBy(100_000f)
    }
}

/** What the user asked. */
@Composable
private fun UserBubble(text: String) {
    val shape = RoundedCornerShape(Radius.lg, Radius.lg, Space.x4, Radius.lg)
    Box(Modifier.fillMaxWidth().padding(start = 48.dp), contentAlignment = Alignment.CenterEnd) {
        SelectionContainer(Modifier.background(Theme.colors.selected, shape)) {
            Text(text, Modifier.padding(horizontal = 14.dp, vertical = Space.x8), style = Type.body, color = Theme.colors.text)
        }
    }
}

/** A model's answer: its words, then the calls it made, each with how it went. */
@Composable
private fun Answer(
    session: TerminalSession,
    chat: ChatModel,
    message: AssistantMessage,
    results: Map<String, AssistantToolResult>,
    onInsert: (String) -> Unit,
    onEntered: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.x8)) {
        if (message.text.isNotBlank()) {
            AnswerText(message.text, onInsert = onInsert)
        }
        for (call in message.calls) {
            CallRow(session, chat, call, results[call.id], onEntered)
        }
    }
}

/** More of an output than so many lines scrolls. */
private const val OUTPUT_LINES = 14

/**
 * A call the model made: what it does in a line, how it went; tapped, the command and what came
 * back. Asked about, its card.
 */
@Composable
private fun CallRow(session: TerminalSession, chat: ChatModel, tool: AssistantToolCall, result: AssistantToolResult?, onEntered: (String?) -> Unit) {
    val colors = Theme.colors
    val live = chat.calls[tool.id]
    val call = live?.call ?: callOf(tool) ?: return
    if (live?.phase == ChatModel.Phase.ASKING) {
        ApprovalCard(session, chat, tool.id, live, onEntered)
        return
    }
    var expanded by rememberSaveable(tool.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(Radius.md)
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, colors.line, shape)) {
        Row(
            Modifier
                .folds(expanded) { expanded = !expanded }
                .pressable(radius = 0.dp) { expanded = !expanded }
                .fillMaxWidth()
                .heightIn(min = Dimens.touch)
                .padding(horizontal = Space.x12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x8),
        ) {
            LucideIcon(call.icon, null, size = Dimens.iconSm, tint = colors.textSoft)
            Text(
                call.summary,
                Modifier.weight(1f),
                style = if (call is AssistantCall.RunCommand) Type.code else Type.note,
                color = colors.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CallState(live, result)
        }
        if (expanded) {
            CardLine()
            SelectionContainer {
                Column(Modifier.fillMaxWidth().background(colors.bg).padding(Space.x12), verticalArrangement = Arrangement.spacedBy(Space.x8)) {
                    when (call) {
                        is AssistantCall.RunCommand ->
                            Text("$ " + (call.cwd?.let { "cd -- '$it' && " } ?: "") + call.command, style = Type.code, color = colors.text)
                        is AssistantCall.ReadFile -> Text(call.path, style = Type.code, color = colors.text)
                        is AssistantCall.ReadTerminal -> {}
                    }
                    val output = result?.output?.trimEnd().orEmpty()
                    if (output.isNotEmpty()) {
                        val long = output.count { it == '\n' } >= OUTPUT_LINES
                        Text(
                            output,
                            Modifier
                                .then(if (long) Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()) else Modifier)
                                .horizontalScroll(rememberScrollState()),
                            style = Type.code,
                            color = colors.textMuted,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** How a call stands, in a word. */
@Composable
private fun CallState(live: ChatModel.LiveCall?, result: AssistantToolResult?) {
    val word = when (result?.status) {
        CallStatus.OK -> R.string.assistant_call_done
        CallStatus.ERROR -> R.string.assistant_call_failed
        CallStatus.DENIED -> R.string.assistant_call_denied
        CallStatus.CANCELLED -> R.string.assistant_call_cancelled
        null -> if (live?.phase == ChatModel.Phase.RUNNING) R.string.assistant_call_running else return
    }
    val color = if (result?.status == CallStatus.ERROR) Theme.colors.danger else Theme.colors.textMuted
    Text(stringResource(word), style = Type.note, color = color, maxLines = 1)
}

/** What the model would run or read, asked about: where, what, whether it may do harm, and the user's answers. */
@Composable
private fun ApprovalCard(session: TerminalSession, chat: ChatModel, id: String, live: ChatModel.LiveCall, onEntered: (String?) -> Unit) {
    val colors = Theme.colors
    val call = live.call
    val file = call is AssistantCall.ReadFile
    val kinds = (call as? AssistantCall.RunCommand)?.let { remember(it.command) { assistantCommandKinds(it.command) } }
    CardColumn {
        Column(Modifier.padding(Space.x16), verticalArrangement = Arrangement.spacedBy(Space.x12)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
                LucideIcon(
                    if (live.dangerous) Lucide.SHIELD_ALERT else Lucide.CIRCLE_QUESTION_MARK,
                    null,
                    size = 18.dp,
                    tint = if (live.dangerous) colors.warn else colors.textSoft,
                    weight = Weight.STRONG,
                )
                Text(
                    stringResource(
                        when {
                            live.dangerous && file -> R.string.assistant_call_sensitive
                            live.dangerous -> R.string.assistant_call_dangerous
                            file -> R.string.assistant_call_ask_file
                            else -> R.string.assistant_call_ask_command
                        },
                    ),
                    Modifier.weight(1f),
                    style = Type.note,
                    color = colors.text,
                )
            }
            SelectionContainer { Text(call.subject, style = Type.code, color = colors.text) }
            (call as? AssistantCall.RunCommand)?.cwd?.let {
                Text(stringResource(R.string.assistant_call_folder, it), style = Type.note, color = colors.textMuted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                ActionButton(stringResource(R.string.assistant_call_deny), { chat.deny(id) }, Modifier.weight(1f), ButtonKind.SECONDARY)
                ActionButton(
                    stringResource(if (file) R.string.assistant_call_read else R.string.assistant_call_run),
                    { chat.approve(id, remember = false) },
                    Modifier.weight(1f),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ActionButton(
                    stringResource(
                        when {
                            file -> R.string.assistant_call_run_always_file
                            kinds != null -> R.string.assistant_call_run_always_similar
                            else -> R.string.assistant_call_run_always_command
                        },
                    ),
                    { chat.approve(id, remember = true) },
                    Modifier.fillMaxWidth(),
                    ButtonKind.PLAIN,
                )
                if (call is AssistantCall.RunCommand) {
                    val connected = session.state == TerminalSession.State.Connected
                    ActionButton(
                        stringResource(R.string.assistant_call_insert),
                        { onEntered(chat.insert(id, connected)) },
                        Modifier.fillMaxWidth(),
                        ButtonKind.PLAIN,
                        enabled = connected,
                    )
                }
                if (!kinds.isNullOrEmpty()) {
                    Text(
                        stringResource(R.string.assistant_call_run_always_similar_tip, kinds.joinToString(stringResource(R.string.list_separator))),
                        Modifier.padding(top = Space.x4),
                        style = Type.note,
                        color = colors.textMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** The answer streaming in, and its reasoning folded. */
@Composable
private fun Streaming(chat: ChatModel, onInsert: (String) -> Unit) {
    val colors = Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Space.x8)) {
        var reasoning by remember { mutableStateOf(false) }
        if (chat.thinking.isNotEmpty()) {
            Row(
                Modifier
                    .folds(reasoning) { reasoning = !reasoning }
                    .pressable { reasoning = !reasoning }
                    .heightIn(min = Dimens.touch)
                    .padding(end = Space.x8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x4),
            ) {
                FoldMark(reasoning)
                Text(stringResource(R.string.assistant_reasoning), style = Type.note, color = colors.textMuted)
            }
            if (reasoning) {
                Text(chat.thinking, style = Type.note, color = colors.textMuted)
            }
        }
        if (chat.streaming.isNotEmpty()) {
            AnswerText(chat.streaming, streaming = true, onInsert = onInsert)
        }
    }
}

/** How the turn stands: waiting for words, retrying, ended or failed. */
@Composable
private fun Now(model: AppModel, chat: ChatModel) {
    val muted = Theme.colors.textMuted
    Column(verticalArrangement = Arrangement.spacedBy(Space.x8)) {
        if (chat.busy && chat.streaming.isEmpty() && chat.calls.values.none { it.phase == ChatModel.Phase.ASKING }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
                Wheel(16.dp)
                Text(stringResource(R.string.assistant_thinking), style = Type.note, color = muted)
            }
        }
        when (val status = chat.status) {
            is ChatModel.Status.Retrying ->
                Text(stringResource(R.string.assistant_retrying, status.attempt, status.of), style = Type.note, color = muted)
            is ChatModel.Status.Ended -> {
                Text(status.text, style = Type.note, color = muted)
                if (status.canContinue) {
                    ActionButton(stringResource(R.string.assistant_continue), chat::goOn, kind = ButtonKind.SECONDARY, enabled = chat.canSend)
                }
            }
            is ChatModel.Status.Failed -> {
                SelectionContainer { Notice(status.text, NoticeKind.BAD) }
                val provider = chat.model?.provider
                if (status.keyRejected && provider != null) {
                    ActionButton(
                        stringResource(R.string.assistant_edit_provider),
                        { model.assistantForms.open(ProviderForm(provider, model.assistant, model.scope)) },
                        kind = ButtonKind.SECONDARY,
                    )
                }
            }
            null -> {}
        }
    }
}
