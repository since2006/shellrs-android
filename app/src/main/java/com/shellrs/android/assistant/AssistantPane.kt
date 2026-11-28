package com.shellrs.android.assistant

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.model.rememberMarkdownState
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.DialogBars
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.copyText
import com.shellrs.android.app.warningColor
import com.shellrs.android.describe.Format
import com.shellrs.android.hosts.title
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.core.Approval
import com.shellrs.core.AssistantCall
import com.shellrs.core.AssistantMessage
import com.shellrs.core.AssistantToolCall
import com.shellrs.core.AssistantToolResult
import com.shellrs.core.CallStatus
import com.shellrs.core.ConversationInfo
import com.shellrs.core.MessageRole
import com.shellrs.core.assistantCommandKinds
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** AI 助手 over the whole screen, as a narrow window's files are: back closes it. */
@Composable
fun AssistantScreen(model: AppModel, session: TerminalSession, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        DialogBars()
        AssistantPane(model, session, onClose, beside = false)
    }
}

/**
 * The conversation beside a terminal, as the desktop's right sidebar has it: the messages, the
 * calls the model made and the ones it waits for the user on, and the box to ask in, with the
 * conversation's 批准方式, its model and what it took. Its tools act on [session]'s host.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantPane(model: AppModel, session: TerminalSession, onClose: () -> Unit, beside: Boolean = true) {
    val assistant = model.assistant
    val chat = session.openAssistant(assistant) { model.hosts.host(session.host.id) }
    var showingHistory by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val links = remember { object : UriHandler { override fun openUri(uri: String) { link = uri } } }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        if (beside) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                        } else {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            chat.title.ifEmpty { stringResource(R.string.assistant_new_title) },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            session.host.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    if (assistant.enabled && assistant.providers.isNotEmpty()) {
                        IconButton(onClick = { showingHistory = true }) {
                            Icon(Icons.Outlined.History, contentDescription = stringResource(R.string.assistant_history))
                        }
                        IconButton(onClick = chat::newConversation, enabled = !chat.busy) {
                            Icon(Icons.Outlined.AddComment, contentDescription = stringResource(R.string.assistant_new))
                        }
                    }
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
            when {
                !assistant.enabled -> EmptyState(
                    Icons.Outlined.AutoAwesome,
                    stringResource(R.string.assistant_title),
                    body = stringResource(R.string.assistant_disabled),
                    action = { Button(onClick = model::openAssistantSettings) { Text(stringResource(R.string.assistant_open_settings)) } },
                )
                assistant.providers.isEmpty() -> EmptyState(
                    Icons.Outlined.Hub,
                    stringResource(R.string.assistant_title),
                    body = stringResource(R.string.assistant_no_provider),
                    action = { Button(onClick = model::openAssistantSettings) { Text(stringResource(R.string.assistant_add_provider)) } },
                )
                else -> {
                    CompositionLocalProvider(LocalUriHandler provides links) {
                        Conversation(model, session, chat, Modifier.weight(1f)) { problem = it }
                    }
                    Composer(chat, connected = session.state == TerminalSession.State.Connected)
                }
            }
        }
    }

    if (beside) {
        // Back puts the history away first, as it does over the whole screen.
        BackHandler(enabled = showingHistory) { showingHistory = false }
    }
    if (showingHistory) {
        History(chat, onDismiss = { showingHistory = false })
    }
    link?.let { uri ->
        ConfirmDialog(
            title = stringResource(R.string.assistant_link_title),
            message = uri,
            confirm = stringResource(R.string.assistant_link_open),
            onConfirm = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri.toUri())) } },
            onDismiss = { link = null },
            destructive = false,
        )
    }
    ProblemDialog(problem) { problem = null }
}

/** The messages, the answer streaming in, and how the turn stands; it follows the latest until scrolled up. */
@Composable
private fun Conversation(model: AppModel, session: TerminalSession, chat: ChatModel, modifier: Modifier, onProblem: (String) -> Unit) {
    val shown = chat.messages.filter { it.role != MessageRole.TOOL_RESULTS }
    val results = chat.results()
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
    Box(modifier.fillMaxWidth()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(shown, key = chat::key) { message ->
                when (message.role) {
                    MessageRole.USER -> UserBubble(message.text)
                    MessageRole.ASSISTANT -> Answer(model, session, chat, message, results, onProblem)
                    MessageRole.TOOL_RESULTS -> {}
                }
            }
            // The answer as it streams, an item of its own: the answer it becomes takes its key and place.
            if (chat.busy && (chat.streaming.isNotEmpty() || chat.thinking.isNotEmpty())) {
                item(key = chat.streamKey) { Streaming(chat) }
            }
            item(key = "now") { Now(model, chat) }
        }
        if (!follow && list.canScrollForward) {
            SmallFloatingActionButton(
                onClick = { follow = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
            ) {
                Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.assistant_jump))
            }
        }
    }
}

/** What the user asked. */
@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 520.dp).padding(start = 40.dp),
        ) {
            SelectionContainer {
                Text(text, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A model's answer: its words, then the calls it made, each with how it went. */
@Composable
private fun Answer(
    model: AppModel,
    session: TerminalSession,
    chat: ChatModel,
    message: AssistantMessage,
    results: Map<String, AssistantToolResult>,
    onProblem: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (message.text.isNotBlank()) {
            AnswerText(message.text)
        }
        for (call in message.calls) {
            CallRow(model, session, chat, call, results[call.id], onProblem)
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

/**
 * Markdown, as the desktop shows answers: no image is loaded, a link asks first, code can be copied.
 * A finished answer is parsed before it is first laid out, so it comes in at its full height: parsed
 * later, it would come in empty and grow, and the list would keep its place near the question.
 * Words still streaming are parsed in the background, the last parse shown until the next is ready.
 */
@Composable
private fun AnswerText(text: String, streaming: Boolean = false) {
    val state = rememberMarkdownState(text, retainState = streaming, immediate = !streaming)
    SelectionContainer {
        Markdown(
            markdownState = state,
            modifier = Modifier.fillMaxWidth(),
            components = markdownComponents(
                codeFence = { MarkdownCodeFence(it.content, it.node, block = { code, _, _ -> CodeBlock(code) }) },
                codeBlock = { MarkdownCodeBlock(it.content, it.node, block = { code, _, _ -> CodeBlock(code) }) },
            ),
        )
    }
}

/** A block of code, in the terminal's face, with 复制. */
@Composable
private fun CodeBlock(code: String) {
    val context = LocalContext.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Box {
            Text(
                code.trimEnd(),
                style = Mono,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 44.dp),
            )
            IconButton(onClick = { copyText(context, code.trimEnd()) }, modifier = Modifier.align(Alignment.TopEnd).size(36.dp)) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.assistant_copy), modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** A call the model made: what it does in a line, how it went; tapped, the command and what came back. Asked about, its card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CallRow(
    model: AppModel,
    session: TerminalSession,
    chat: ChatModel,
    tool: AssistantToolCall,
    result: AssistantToolResult?,
    onProblem: (String) -> Unit,
) {
    val live = chat.calls[tool.id]
    val call = live?.call ?: callOf(tool) ?: return
    var expanded by rememberSaveable(tool.id) { mutableStateOf(false) }
    val asking = live?.takeIf { it.phase == ChatModel.Phase.ASKING }
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = asking == null) { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                when (call) {
                    is AssistantCall.ReadTerminal -> Icons.Outlined.Terminal
                    is AssistantCall.RunCommand -> Icons.Outlined.Code
                    is AssistantCall.ReadFile -> Icons.Outlined.Description
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                when (call) {
                    is AssistantCall.ReadTerminal -> pluralStringResource(R.plurals.assistant_call_read_terminal, call.lines.toInt(), call.lines.toInt())
                    is AssistantCall.RunCommand -> "$ " + call.command.lineSequence().first()
                    is AssistantCall.ReadFile -> stringResource(R.string.assistant_call_read_file, call.path)
                },
                style = if (call is AssistantCall.RunCommand) Mono else MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CallState(live, result)
            if (asking == null) {
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (asking != null) {
            ApprovalCard(model, session, chat, tool.id, asking, onProblem)
        } else if (expanded) {
            HorizontalDivider()
            SelectionContainer {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (call) {
                        is AssistantCall.RunCommand -> Text(
                            "$ " + (call.cwd?.let { "cd -- '$it' && " } ?: "") + call.command,
                            style = Mono,
                        )
                        is AssistantCall.ReadFile -> Text(call.path, style = Mono)
                        is AssistantCall.ReadTerminal -> {}
                    }
                    result?.output?.takeIf { it.isNotBlank() }?.let { output ->
                        Text(
                            output.trimEnd(),
                            style = Mono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        }
    }
}

/** How a call stands, in a word or a spinner. */
@Composable
private fun CallState(live: ChatModel.LiveCall?, result: AssistantToolResult?) {
    val status = result?.status
    when {
        status != null -> {
            val (words, color) = when (status) {
                CallStatus.OK -> R.string.assistant_call_done to MaterialTheme.colorScheme.onSurfaceVariant
                CallStatus.ERROR -> R.string.assistant_call_failed to MaterialTheme.colorScheme.error
                CallStatus.DENIED -> R.string.assistant_call_denied to MaterialTheme.colorScheme.onSurfaceVariant
                CallStatus.CANCELLED -> R.string.assistant_call_cancelled to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(stringResource(words), style = MaterialTheme.typography.labelSmall, color = color)
        }
        live?.phase == ChatModel.Phase.ASKING ->
            Text(stringResource(R.string.assistant_call_asking), style = MaterialTheme.typography.labelSmall, color = warningColor())
        live?.phase == ChatModel.Phase.RUNNING -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        else -> {}
    }
}

/** What the model would run or read, asked about: where, what, whether it may do harm, and the user's answers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApprovalCard(
    model: AppModel,
    session: TerminalSession,
    chat: ChatModel,
    id: String,
    live: ChatModel.LiveCall,
    onProblem: (String) -> Unit,
) {
    val call = live.call
    Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.assistant_call_where, session.host.title),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        (call as? AssistantCall.RunCommand)?.cwd?.let {
            Text(stringResource(R.string.assistant_call_folder, it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
            SelectionContainer {
                Text(
                    when (call) {
                        is AssistantCall.RunCommand -> call.command
                        is AssistantCall.ReadFile -> call.path
                        is AssistantCall.ReadTerminal -> ""
                    },
                    style = Mono,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
        if (live.dangerous) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = warningColor(), modifier = Modifier.size(18.dp))
                Text(
                    stringResource(if (call is AssistantCall.ReadFile) R.string.assistant_call_sensitive else R.string.assistant_call_dangerous),
                    style = MaterialTheme.typography.bodySmall,
                    color = warningColor(),
                )
            }
        }
        val kinds = (call as? AssistantCall.RunCommand)?.let { remember(it.command) { assistantCommandKinds(it.command) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { chat.approve(id, remember = false) }) {
                Text(stringResource(if (call is AssistantCall.ReadFile) R.string.assistant_call_read else R.string.assistant_call_run))
            }
            OutlinedButton(onClick = { chat.approve(id, remember = true) }) {
                Text(
                    stringResource(
                        when {
                            call is AssistantCall.ReadFile -> R.string.assistant_call_run_always_file
                            kinds != null -> R.string.assistant_call_run_always_similar
                            else -> R.string.assistant_call_run_always_command
                        },
                    ),
                )
            }
            if (call is AssistantCall.RunCommand) {
                OutlinedButton(
                    onClick = { chat.insert(id, session.state == TerminalSession.State.Connected)?.let(onProblem) },
                    enabled = session.state == TerminalSession.State.Connected,
                ) {
                    Text(stringResource(R.string.assistant_call_insert))
                }
            }
            TextButton(onClick = { chat.deny(id) }) {
                Text(stringResource(R.string.assistant_call_deny), color = MaterialTheme.colorScheme.error)
            }
        }
        if (!kinds.isNullOrEmpty()) {
            Text(
                stringResource(R.string.assistant_call_run_always_similar_tip, kinds.joinToString(stringResource(R.string.list_separator))),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The answer streaming in, and its reasoning folded. */
@Composable
private fun Streaming(chat: ChatModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var reasoning by remember { mutableStateOf(false) }
        if (chat.thinking.isNotEmpty()) {
            Row(
                Modifier.clickable { reasoning = !reasoning },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(stringResource(R.string.assistant_reasoning), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(if (reasoning) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            if (reasoning) {
                Text(chat.thinking, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (chat.streaming.isNotEmpty()) {
            AnswerText(chat.streaming, streaming = true)
        }
    }
}

/** How the turn stands: waiting for words, retrying, ended or failed. */
@Composable
private fun Now(model: AppModel, chat: ChatModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (chat.busy) {
            if (chat.streaming.isEmpty() && chat.calls.values.none { it.phase == ChatModel.Phase.ASKING }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.assistant_thinking), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        when (val status = chat.status) {
            is ChatModel.Status.Retrying -> Text(
                stringResource(R.string.assistant_retrying, status.attempt, status.of),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            is ChatModel.Status.Ended -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(status.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (status.canContinue) {
                    OutlinedButton(onClick = chat::goOn, enabled = chat.canSend) { Text(stringResource(R.string.assistant_continue)) }
                }
            }
            is ChatModel.Status.Failed -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SelectionContainer {
                    Text(status.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (status.keyRejected) {
                    OutlinedButton(onClick = model::openAssistantSettings) { Text(stringResource(R.string.assistant_edit_provider)) }
                }
            }
            null -> {}
        }
    }
}

/** The box to ask in, as the desktop's (after Codex's): 批准方式 and the model under it, then what the conversation took. */
@Composable
private fun Composer(chat: ChatModel, connected: Boolean) {
    var text by rememberSaveable { mutableStateOf("") }
    var choosingApproval by remember { mutableStateOf(false) }
    var choosingModel by remember { mutableStateOf(false) }
    var askingFullAccess by remember { mutableStateOf(false) }
    var showingUsage by remember { mutableStateOf(false) }
    val model = chat.model
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 4.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.assistant_placeholder)) },
                    maxLines = 6,
                    enabled = connected,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.padding(start = 4.dp, end = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        TextButton(onClick = { choosingApproval = true }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(chat.approval.icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = chat.approval.tint())
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(chat.approval.labelRes), style = MaterialTheme.typography.labelMedium, color = chat.approval.tint())
                        }
                        ApprovalMenu(choosingApproval, { choosingApproval = false }, chat.approval) { approval ->
                            if (approval == Approval.FULL_ACCESS && chat.approval != Approval.FULL_ACCESS) {
                                askingFullAccess = true
                            } else {
                                chat.setApproval(approval)
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box {
                        TextButton(
                            onClick = { choosingModel = true },
                            enabled = !chat.busy,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.widthIn(max = 200.dp),
                        ) {
                            Text(model?.model ?: "", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        ModelMenu(choosingModel, { choosingModel = false }, chat.choices, model, chat::chooseModel)
                    }
                    if (chat.busy) {
                        FilledIconButton(onClick = chat::stop, shape = CircleShape, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.Stop, contentDescription = stringResource(R.string.assistant_stop), modifier = Modifier.size(20.dp))
                        }
                    } else {
                        FilledIconButton(
                            onClick = {
                                if (chat.send(text)) {
                                    text = ""
                                }
                            },
                            enabled = text.isNotBlank() && chat.canSend,
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = stringResource(R.string.assistant_send), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (connected) "" else stringResource(R.string.assistant_not_connected_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val total = chat.usage.input + chat.usage.output + chat.usage.cacheRead + chat.usage.cacheWrite
            if (total > 0u || chat.usageUnknown) {
                Text(
                    if (chat.usageUnknown && total == 0uL) stringResource(R.string.assistant_usage_unknown) else stringResource(R.string.assistant_usage, tokens(total)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { showingUsage = true },
                )
            }
        }
    }
    if (askingFullAccess) {
        ConfirmDialog(
            title = stringResource(R.string.assistant_full_access_title),
            message = stringResource(R.string.assistant_full_access_message),
            confirm = stringResource(R.string.assistant_full_access_confirm),
            onConfirm = { chat.setApproval(Approval.FULL_ACCESS) },
            onDismiss = { askingFullAccess = false },
        )
    }
    if (showingUsage) {
        val usage = chat.usage
        val lines = buildList {
            if (chat.usageUnknown) {
                add(stringResource(R.string.assistant_usage_unknown))
            }
            add(stringResource(R.string.assistant_usage_detail, tokens(usage.input), tokens(usage.output), tokens(usage.cacheRead), tokens(usage.cacheWrite)))
            chat.context?.let { (used, window) -> add(stringResource(R.string.assistant_usage_context, tokens(used), tokens(window))) }
        }
        AlertDialog(
            onDismissRequest = { showingUsage = false },
            title = { Text(stringResource(R.string.assistant_usage_title)) },
            text = { Text(lines.joinToString("\n")) },
            confirmButton = { TextButton(onClick = { showingUsage = false }) { Text(stringResource(R.string.ok)) } },
        )
    }
}

/** 批准方式's three, each with what it means, 完全访问权限 in the colour of harm. */
@Composable
private fun ApprovalMenu(expanded: Boolean, onDismiss: () -> Unit, chosen: Approval, onChoose: (Approval) -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.assistant_approval_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        for (approval in Approval.entries) {
            DropdownMenuItem(
                leadingIcon = { Icon(approval.icon, contentDescription = null, tint = approval.tint()) },
                text = {
                    Column(Modifier.widthIn(max = 280.dp)) {
                        Text(stringResource(approval.labelRes), color = approval.tint(), fontWeight = if (approval == chosen) androidx.compose.ui.text.font.FontWeight.Bold else null)
                        Text(stringResource(approval.noteRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                onClick = {
                    onDismiss()
                    onChoose(approval)
                },
            )
        }
    }
}

private val Approval.icon
    get() = when (this) {
        Approval.ASK -> Icons.Outlined.Shield
        Approval.APPROVE_FOR_ME -> Icons.Outlined.VerifiedUser
        Approval.FULL_ACCESS -> Icons.Outlined.GppMaybe
    }

@Composable
private fun Approval.tint(): Color =
    if (this == Approval.FULL_ACCESS) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

/** This host's saved conversations: tap one to go on with it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun History(chat: ChatModel, onDismiss: () -> Unit) {
    var conversations by remember { mutableStateOf(chat.history()) }
    var deleting by remember { mutableStateOf<ConversationInfo?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.assistant_history),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (conversations.isEmpty()) {
            Text(
                stringResource(R.string.assistant_history_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(conversations, key = { it.publicId }) { info ->
                ListItem(
                    headlineContent = { Text(info.title.ifEmpty { stringResource(R.string.assistant_untitled) }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${info.model} · ${Format.date(info.updatedMs / 1000)}", maxLines = 1) },
                    trailingContent = {
                        IconButton(onClick = { deleting = info }) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    },
                    modifier = Modifier.clickable(enabled = !chat.busy) {
                        chat.open(info)
                        onDismiss()
                    },
                )
            }
        }
    }
    deleting?.let { info ->
        ConfirmDialog(
            title = stringResource(R.string.assistant_delete_conversation_title, info.title.ifEmpty { stringResource(R.string.assistant_untitled) }),
            message = stringResource(R.string.assistant_delete_conversation_message),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                runCatching { chat.delete(info) }
                conversations = chat.history()
            },
            onDismiss = { deleting = null },
        )
    }
}

/** A call as the conversation saved it: its input is the model's JSON. */
private fun callOf(tool: AssistantToolCall): AssistantCall? {
    val input = runCatching { Json.parseToJsonElement(tool.input).jsonObject }.getOrNull() ?: return null
    fun text(key: String) = input[key]?.jsonPrimitive?.contentOrNull
    return when (tool.name) {
        "read_terminal" -> AssistantCall.ReadTerminal((input["lines"]?.jsonPrimitive?.intOrNull ?: 200).toUInt())
        "run_command" -> AssistantCall.RunCommand(
            text("command") ?: return null,
            text("cwd"),
            (input["timeout"]?.jsonPrimitive?.longOrNull ?: 60).toULong(),
        )
        "read_file" -> AssistantCall.ReadFile(text("path") ?: return null)
        else -> null
    }
}

/** Tokens as the desktop counts them: 950, 12.3K, 1.2M. */
fun tokens(count: ULong): String = when {
    count < 1_000uL -> count.toString()
    count < 1_000_000uL -> String.format(java.util.Locale.ROOT, "%.1fK", count.toDouble() / 1_000).replace(".0K", "K")
    else -> String.format(java.util.Locale.ROOT, "%.1fM", count.toDouble() / 1_000_000).replace(".0M", "M")
}

/** Code and commands, in a fixed face. */
private val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
