package com.shellrs.android.assistant

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Radius
import com.shellrs.android.design.RowAction
import com.shellrs.android.design.Toasts
import com.shellrs.android.files.BackAction
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.Asked
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolForms
import com.shellrs.android.tools.ToolList
import com.shellrs.android.tools.ToolPrompts
import com.shellrs.android.tools.ToolRow
import com.shellrs.android.tools.ToolStack
import com.shellrs.android.tools.rememberToolSteps
import com.shellrs.core.ConversationInfo

/**
 * The conversation beside a terminal or under it, as the desktop's right sidebar has it: the
 * messages, the calls the model made and the ones it waits for the user on, and the box to ask in,
 * with the conversation's 批准方式, its model and what it took. Its tools act on [session]'s host.
 * [onTyped] once a tap left a command on the shell's line.
 */
@Composable
fun AssistantPane(model: AppModel, session: TerminalSession, onTyped: () -> Unit) {
    val chat = session.openAssistant(model.assistant) { model.hosts.host(session.host.id) }
    // The one page over the conversation: the ones before it.
    val steps = rememberToolSteps<Unit>()
    var asked by remember { mutableStateOf<Asked?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    // Why the terminal would not take a command.
    var refused by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    // A link in an answer asks first: the model wrote it, maybe from what is on the server.
    val links = remember {
        object : UriHandler {
            override fun openUri(uri: String) {
                val link = uri.toUri()
                if (link.scheme?.lowercase() !in listOf("http", "https")) {
                    return
                }
                asked = Asked(Words.get(R.string.assistant_link_title), uri, Words.get(R.string.assistant_link_open)) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, link)) }
                }
            }
        }
    }

    val forms = model.assistantForms
    ToolForms(forms, page = { if (it is ProviderForm) ProviderEditor(forms, it, FormPlace.TOOL) }) {
        ToolStack(steps, first = {
            val ready = model.assistant.enabled && model.assistant.providers.isNotEmpty()
            Column(Modifier.fillMaxSize()) {
                ToolBar(
                    when {
                        !ready -> stringResource(R.string.assistant_title)
                        else -> chat.title.ifEmpty { stringResource(R.string.assistant_new_title) }
                    },
                ) {
                    if (ready) {
                        IconAction(Lucide.ROTATE_CCW_CLOCK, stringResource(R.string.assistant_history), { steps.open(Unit) }, size = Dimens.icon)
                        IconAction(
                            Lucide.MESSAGE_SQUARE_PLUS,
                            stringResource(R.string.assistant_new),
                            chat::newConversation,
                            enabled = !chat.busy,
                            size = Dimens.icon,
                        )
                    }
                }
                when {
                    !model.assistant.enabled -> EmptyPage(
                        stringResource(R.string.assistant_off),
                        icon = Lucide.BOT_MESSAGE_SQUARE,
                        text = stringResource(R.string.assistant_disabled),
                    ) { ActionButton(stringResource(R.string.assistant_open_settings), model::openAssistantSettings) }
                    model.assistant.providers.isEmpty() -> EmptyPage(
                        stringResource(R.string.assistant_without_provider),
                        icon = Lucide.BOT_MESSAGE_SQUARE,
                        text = stringResource(R.string.assistant_no_provider_note),
                    ) { ActionButton(stringResource(R.string.assistant_add_provider), { forms.open(ProviderForm(null, model.assistant, model.scope)) }) }
                    else -> {
                        Box(Modifier.weight(1f)) {
                            Toasts(refused, { refused = null }, NoticeKind.WARN) {
                                CompositionLocalProvider(LocalUriHandler provides links) {
                                    ConversationView(model, session, chat) { why ->
                                        refused = why
                                        if (why == null) onTyped()
                                    }
                                }
                            }
                        }
                        Composer(chat, session, onAsk = { asked = it }, onSay = { problem = it })
                    }
                }
            }
        }) {
            HistoryPage(chat, steps::back, onAsk = { asked = it }, onProblem = { problem = it })
        }
    }
    ToolPrompts(asked, { asked = it }, problem) { problem = null }
}

/** This host's saved conversations: a tap goes on with one. */
@Composable
private fun HistoryPage(chat: ChatModel, onBack: () -> Unit, onAsk: (Asked) -> Unit, onProblem: (String) -> Unit) {
    var conversations by remember { mutableStateOf(chat.history()) }

    fun delete(info: ConversationInfo) {
        onAsk(
            Asked(
                Words.get(R.string.assistant_delete_conversation_title, info.title.ifEmpty { Words.get(R.string.assistant_untitled) }),
                Words.get(R.string.assistant_delete_conversation_message),
                Words.get(R.string.delete),
                danger = true,
            ) {
                runCatching { chat.delete(info) }.onFailure { onProblem(Describe.store(it)) }
                conversations = chat.history()
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.assistant_history), lead = { BackAction(onBack) })
        if (conversations.isEmpty()) {
            EmptyPage(stringResource(R.string.assistant_history_empty), icon = Lucide.MESSAGE_SQUARE)
        } else {
            ToolList {
                items(conversations, key = { it.publicId }) { info ->
                    SwipeRow({ delete(info) }, modifier = Modifier.clip(RoundedCornerShape(Radius.md))) {
                        ToolRow(
                            info.title.ifEmpty { stringResource(R.string.assistant_untitled) },
                            onClick = {
                                chat.open(info)
                                onBack()
                            },
                            details = "${info.model} · ${Format.date(info.updatedMs / 1000)}",
                            here = info.publicId == chat.conversation,
                            enabled = !chat.busy,
                            actions = listOf(RowAction(stringResource(R.string.delete), Lucide.TRASH, danger = true) { delete(info) }),
                        )
                    }
                }
            }
        }
    }
}
