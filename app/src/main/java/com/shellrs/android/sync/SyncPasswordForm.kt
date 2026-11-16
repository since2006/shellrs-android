package com.shellrs.android.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.warningColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.password
import com.shellrs.android.describe.sync
import com.shellrs.core.SyncLocation
import com.shellrs.core.checkNewSyncPassword
import com.shellrs.core.checkSyncPassword
import com.shellrs.core.randomSyncPassword
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * What a sync password is asked for. Not a data class: [login] is the server's or the bucket's
 * secret, which a generated toString would print.
 */
class PasswordStep(
    val purpose: Purpose,
    /** Where sync is set up or joined; null to change the password, and for a setup code, which says where. */
    val location: SyncLocation?,
    /** The server's or the bucket's login, typed the step before; null for the one the keychain keeps. */
    val login: String?,
) {
    sealed interface Purpose {
        /** Set sync up with a new one. */
        data object Create : Purpose

        data class Join(val reason: JoinReason) : Purpose

        /**
         * Join the sync this setup code is of: the place and the login are in the code, which the
         * password opens. Not a data class: to one who knows the password the code is the login.
         */
        class Code(val code: String) : Purpose

        /** 更换同步密码. */
        data object Change : Purpose
    }
}

/** Why the sync password is asked for, to join. */
enum class JoinReason {
    /** This device joins the sync it found. */
    FIRST,

    /** The password was changed on another device. */
    NEW_PASSWORD,

    /** Sync was reset on another device. */
    RESET,
}

/**
 * The sync password: a new one typed twice to set sync up or change it, or the one there is to
 * join. After the login it is a step with a way [back] to it; alone it has 取消. What it starts
 * runs on [scope], the app's, so it finishes when the form is gone.
 */
@Composable
fun SyncPasswordForm(sync: SyncModel, scope: CoroutineScope, step: PasswordStep, back: (() -> Unit)?, close: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val purpose = step.purpose
    // It takes a new password, typed twice.
    val isNew = purpose is PasswordStep.Purpose.Create || purpose is PasswordStep.Purpose.Change

    fun commit() {
        val problem = if (isNew) checkNewSyncPassword(password, repeated) else checkSyncPassword(password)
        if (problem != null) {
            issue = Describe.password(problem)
            return
        }
        issue = null
        working = true
        scope.launch {
            try {
                when (purpose) {
                    PasswordStep.Purpose.Create -> sync.create(step.location ?: return@launch, step.login, password)
                    is PasswordStep.Purpose.Join -> sync.join(
                        step.location ?: return@launch,
                        step.login,
                        password,
                        fresh = purpose.reason != JoinReason.NEW_PASSWORD,
                    )
                    is PasswordStep.Purpose.Code -> sync.join(purpose.code, password)
                    PasswordStep.Purpose.Change -> sync.changePassword(password)
                }
                close()
            } catch (e: Exception) {
                failure = Describe.sync(e)
            } finally {
                working = false
            }
        }
    }

    FormDialog(
        title = stringResource(
            when (purpose) {
                PasswordStep.Purpose.Create -> R.string.password_title_create
                is PasswordStep.Purpose.Join -> when (purpose.reason) {
                    JoinReason.FIRST -> R.string.password_title_join
                    JoinReason.NEW_PASSWORD -> R.string.password_title_new
                    JoinReason.RESET -> R.string.password_title_reset
                }
                is PasswordStep.Purpose.Code -> R.string.password_title_join
                PasswordStep.Purpose.Change -> R.string.password_title_change
            },
        ),
        confirm = stringResource(
            when (purpose) {
                PasswordStep.Purpose.Create -> R.string.password_commit_create
                is PasswordStep.Purpose.Join ->
                    if (purpose.reason == JoinReason.NEW_PASSWORD) R.string.password_commit_continue else R.string.password_commit_join
                is PasswordStep.Purpose.Code -> R.string.password_commit_join
                PasswordStep.Purpose.Change -> R.string.password_commit_change
            },
        ),
        onCancel = back ?: close,
        onConfirm = ::commit,
        dismissOnBack = !working,
        back = back != null,
        busy = working,
    ) {
        FormNote(
            stringResource(
                when (purpose) {
                    PasswordStep.Purpose.Create -> R.string.password_about_create
                    is PasswordStep.Purpose.Join -> when (purpose.reason) {
                        JoinReason.FIRST -> R.string.password_about_join
                        JoinReason.NEW_PASSWORD -> R.string.password_about_new
                        JoinReason.RESET -> R.string.password_about_reset
                    }
                    is PasswordStep.Purpose.Code -> R.string.password_about_code
                    PasswordStep.Purpose.Change -> R.string.password_about_change
                },
            ),
        )
        PasswordField(
            stringResource(if (isNew) R.string.password_new else R.string.sync_password),
            password,
            { password = it },
            shown = shown,
            new = isNew,
            enabled = !working,
            toggle = { shown = !shown },
        )
        if (isNew) {
            PasswordField(
                stringResource(R.string.password_repeat),
                repeated,
                { repeated = it },
                shown = shown,
                new = true,
                enabled = !working,
            )
        }
        issue?.let { FormNote(it, error = true) }
        if (working) {
            FormNote(
                stringResource(
                    when (purpose) {
                        PasswordStep.Purpose.Create -> R.string.password_working_create
                        is PasswordStep.Purpose.Join, is PasswordStep.Purpose.Code -> R.string.password_working_join
                        PasswordStep.Purpose.Change -> R.string.password_working_change
                    },
                ),
            )
        }
        if (isNew) {
            OutlinedButton(
                onClick = {
                    val generated = randomSyncPassword()
                    password = generated
                    repeated = generated
                    shown = true
                },
                enabled = !working,
            ) {
                Icon(Icons.Outlined.Casino, contentDescription = null)
                Text(stringResource(R.string.password_random), Modifier.padding(start = 8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Warning, contentDescription = null, tint = warningColor())
                Text(stringResource(R.string.password_warning), style = MaterialTheme.typography.bodySmall, color = warningColor())
            }
        }
    }

    ProblemDialog(
        failure,
        title = stringResource(
            when (purpose) {
                PasswordStep.Purpose.Create -> R.string.password_failed_create
                is PasswordStep.Purpose.Join, is PasswordStep.Purpose.Code -> R.string.password_failed_join
                PasswordStep.Purpose.Change -> R.string.password_failed_change
            },
        ),
    ) { failure = null }
}

/**
 * A password field that shows what is typed when asked to, both fields at once; the first has
 * the button that does. A [new] one is for the system's autofill to offer to keep.
 */
@Composable
private fun PasswordField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    shown: Boolean,
    new: Boolean,
    enabled: Boolean,
    toggle: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentType = if (new) ContentType.NewPassword else ContentType.Password },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        textStyle = if (shown) MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        trailingIcon = toggle?.let {
            {
                IconButton(onClick = it) {
                    Icon(
                        if (shown) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = stringResource(if (shown) R.string.hide_password else R.string.show_password),
                    )
                }
            }
        },
    )
}
