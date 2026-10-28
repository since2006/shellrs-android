package com.shellrs.android.terminal

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.shellrs.android.R
import com.shellrs.android.app.FieldKind
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.FormSection
import com.shellrs.android.app.LabeledField
import com.shellrs.core.Prompt
import com.shellrs.core.PromptKind
import com.shellrs.core.PromptReply

/**
 * What a login asks: whether to trust the server's key, or a password, passphrase or the
 * server's own questions. Back or 取消 cancels the login.
 */
@Composable
fun PromptDialog(prompt: Prompt, answer: (PromptReply) -> Unit) {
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

    FormDialog(title, confirm, onCancel = { answer(PromptReply.Cancel) }, onConfirm = submit) {
        prompt.jumpHost?.let { Detail(stringResource(R.string.prompt_jump_host), it) }
        when (kind) {
            is PromptKind.UnknownHost -> {
                Detail(stringResource(R.string.prompt_address), "${kind.host}:${kind.port}")
                Detail(stringResource(R.string.prompt_algorithm), kind.algorithm)
                Fingerprint(kind.fingerprint)
                FormNote(stringResource(R.string.prompt_unknown_host_note))
            }
            is PromptKind.HostKeyChanged -> {
                Detail(stringResource(R.string.prompt_address), "${kind.host}:${kind.port}")
                Detail(stringResource(R.string.prompt_algorithm), kind.algorithm)
                FormSection(stringResource(R.string.prompt_saved_fingerprints))
                kind.oldFingerprints.forEach { Fingerprint(it) }
                FormSection(stringResource(R.string.prompt_current_fingerprint))
                Fingerprint(kind.fingerprint)
                FormNote(stringResource(R.string.prompt_host_key_changed_note), error = true)
            }
            is PromptKind.Password -> {
                Secret(answers, 0, stringResource(R.string.host_password), Modifier.focusRequester(first))
                FormNote(
                    stringResource(if (kind.savedRejected) R.string.prompt_password_rejected else R.string.prompt_password),
                )
            }
            is PromptKind.Passphrase -> {
                Secret(answers, 0, stringResource(R.string.prompt_passphrase_field), Modifier.focusRequester(first))
                FormNote(
                    if (kind.savedRejected) {
                        stringResource(R.string.prompt_passphrase_rejected, kind.keyPath)
                    } else {
                        stringResource(R.string.prompt_passphrase_for, kind.keyPath)
                    },
                )
            }
            is PromptKind.KeyboardInteractive -> {
                if (kind.instructions.isNotEmpty()) {
                    FormNote(kind.instructions)
                }
                kind.fields.forEachIndexed { index, field ->
                    val focus = if (index == 0) Modifier.focusRequester(first) else Modifier
                    if (field.echo) {
                        LabeledField(field.label, answers[index], { answers[index] = it }, focus, kind = FieldKind.PLAIN)
                    } else {
                        Secret(answers, index, field.label, focus)
                    }
                }
                if (kind.savedPasswordRejected) {
                    FormNote(stringResource(R.string.prompt_password_rejected))
                }
            }
        }
    }
    if (count > 0) {
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}

@Composable
private fun Secret(answers: MutableList<String>, index: Int, label: String, modifier: Modifier) {
    LabeledField(label, answers[index], { answers[index] = it }, modifier, kind = FieldKind.SECRET)
}

@Composable
private fun Detail(label: String, value: String) {
    FormSection(label)
    SelectionContainer { Text(value) }
}

@Composable
private fun Fingerprint(fingerprint: String) {
    SelectionContainer {
        Text(fingerprint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
    }
}
