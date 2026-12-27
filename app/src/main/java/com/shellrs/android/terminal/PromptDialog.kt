package com.shellrs.android.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.shellrs.android.R
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.FieldKind
import com.shellrs.android.design.FormField
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.core.Prompt
import com.shellrs.core.PromptKind
import com.shellrs.core.PromptReply

/**
 * What a login asks, [login] being who logs in where: whether to trust the server's key, or a password, passphrase or
 * the server's own questions. Back or 取消 cancels the login.
 */
@Composable
fun PromptDialog(login: String, prompt: Prompt, answer: (PromptReply) -> Unit) {
    val kind = prompt.kind
    val count = when (kind) {
        is PromptKind.Password, is PromptKind.Passphrase -> 1
        is PromptKind.KeyboardInteractive -> kind.fields.size
        is PromptKind.UnknownHost, is PromptKind.HostKeyChanged -> 0
    }
    val answers = remember { mutableStateListOf(*Array(count) { "" }) }
    val first = remember { FocusRequester() }

    val title = when (kind) {
        is PromptKind.UnknownHost -> stringResource(R.string.prompt_unknown_host)
        is PromptKind.HostKeyChanged -> stringResource(R.string.prompt_host_key_changed)
        is PromptKind.Password -> stringResource(R.string.prompt_ssh_login)
        is PromptKind.Passphrase -> stringResource(R.string.prompt_passphrase)
        is PromptKind.KeyboardInteractive -> kind.name.ifEmpty { stringResource(R.string.prompt_ssh_login) }
    }
    val text = when (kind) {
        is PromptKind.UnknownHost -> stringResource(R.string.prompt_unknown_host_note)
        is PromptKind.HostKeyChanged -> stringResource(R.string.prompt_host_key_changed_note)
        is PromptKind.Password -> prompt.jumpHost ?: login
        is PromptKind.Passphrase -> stringResource(R.string.prompt_passphrase_for, kind.keyPath)
        is PromptKind.KeyboardInteractive -> kind.instructions.ifEmpty { prompt.jumpHost ?: login }
    }
    val confirm = when (kind) {
        is PromptKind.UnknownHost -> stringResource(R.string.prompt_trust)
        is PromptKind.HostKeyChanged -> stringResource(R.string.prompt_update)
        else -> stringResource(R.string.prompt_log_in)
    }
    val submit = {
        when (kind) {
            is PromptKind.UnknownHost, is PromptKind.HostKeyChanged -> answer(PromptReply.TrustAndSave)
            else -> answer(PromptReply.Answers(answers.toList()))
        }
    }
    val cancel = { answer(PromptReply.Cancel) }

    QuestionDialog(
        title,
        text,
        listOf(
            DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY, cancel),
            DialogAnswer(confirm, ButtonKind.PRIMARY, submit),
        ),
        cancel,
    ) {
        /** The [index]th answer: what the keyboard's own button does, the last sends them. */
        @Composable
        fun Answer(index: Int, label: String, kind: FieldKind, error: String? = null) {
            FormField(
                label,
                answers[index],
                { answers[index] = it },
                if (index == 0) Modifier.focusRequester(first) else Modifier,
                kind = kind,
                error = error,
                onDone = submit.takeIf { index == count - 1 },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.x12)) {
            if (count == 0) {
                prompt.jumpHost?.let { Fact(stringResource(R.string.prompt_jump_host), it) }
            }
            when (kind) {
                is PromptKind.UnknownHost -> {
                    Fact(stringResource(R.string.prompt_address), "${kind.host}:${kind.port}")
                    Fact(stringResource(R.string.prompt_algorithm), kind.algorithm)
                    Fingerprint(kind.fingerprint)
                }
                is PromptKind.HostKeyChanged -> {
                    Fact(stringResource(R.string.prompt_address), "${kind.host}:${kind.port}")
                    Fact(stringResource(R.string.prompt_algorithm), kind.algorithm)
                    Said(stringResource(R.string.prompt_saved_fingerprints))
                    kind.oldFingerprints.forEach { Fingerprint(it) }
                    Said(stringResource(R.string.prompt_current_fingerprint))
                    Fingerprint(kind.fingerprint)
                }
                is PromptKind.Password -> Answer(
                    0,
                    stringResource(R.string.host_password),
                    FieldKind.SECRET,
                    if (kind.savedRejected) stringResource(R.string.prompt_password_rejected) else null,
                )
                is PromptKind.Passphrase -> Answer(
                    0,
                    stringResource(R.string.prompt_passphrase_field),
                    FieldKind.SECRET,
                    if (kind.savedRejected) stringResource(R.string.prompt_passphrase_rejected, kind.keyPath) else null,
                )
                is PromptKind.KeyboardInteractive -> {
                    kind.fields.forEachIndexed { index, field ->
                        Answer(index, field.label, if (field.echo) FieldKind.PLAIN else FieldKind.SECRET)
                    }
                    if (kind.savedPasswordRejected) {
                        Notice(stringResource(R.string.prompt_password_rejected), NoticeKind.BAD)
                    }
                }
            }
        }
    }
    if (count > 0) {
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
        Said(label)
        Text(value, style = Type.code, color = Theme.colors.text, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Said(text: String) {
    Text(text, style = Type.note, color = Theme.colors.textMuted)
}

@Composable
private fun Fingerprint(fingerprint: String) {
    SelectionContainer {
        Text(
            fingerprint,
            style = Type.code,
            color = Theme.colors.textSoft,
            modifier = Modifier
                .fillMaxWidth()
                .background(Theme.colors.bg, RoundedCornerShape(Radius.sm))
                .padding(horizontal = Space.x12, vertical = Space.x8),
        )
    }
}
