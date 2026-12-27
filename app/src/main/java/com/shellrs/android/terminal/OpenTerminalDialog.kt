package com.shellrs.android.terminal

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.hosts.title

/**
 * Asks, when a host tapped has terminals open already, whether to go to one of them or open
 * another. Over the whole window: the hosts, 状态 and a host's details all open terminals.
 */
@Composable
fun OpenTerminalDialog(model: AppModel) {
    val host = model.askingToOpen ?: return
    val open = model.sessionsOn(host)
    val dismiss = { model.askingToOpen = null }
    val existing = open.mapIndexed { index, session ->
        val name = if (open.size == 1) {
            stringResource(R.string.sessions_open_existing)
        } else {
            stringResource(R.string.sessions_open_numbered, "${index + 1}")
        }
        // Only one connected is what one expects of an open terminal; which of several is which has to be said.
        val said = if (open.size == 1 && session.state is TerminalSession.State.Connected) name else "$name · ${state(session)}"
        DialogAnswer(said, if (open.size == 1) ButtonKind.PRIMARY else ButtonKind.SECONDARY) {
            dismiss()
            model.show(session)
        }
    }
    QuestionDialog(
        stringResource(R.string.sessions_open_title, host.title),
        stringResource(R.string.sessions_open_message),
        existing + listOf(
            DialogAnswer(stringResource(R.string.sessions_open_new), ButtonKind.SECONDARY) {
                dismiss()
                model.connect(host)
            },
            DialogAnswer(stringResource(R.string.cancel), ButtonKind.PLAIN, dismiss),
        ),
        dismiss,
        stacked = true,
    )
}

/** In a word: why one ended is too long for a button. */
@Composable
private fun state(session: TerminalSession): String = when (session.state) {
    is TerminalSession.State.Connecting -> stringResource(R.string.sessions_connecting)
    is TerminalSession.State.Connected -> stringResource(R.string.sessions_connected)
    is TerminalSession.State.Closed -> stringResource(R.string.terminal_disconnected)
}
