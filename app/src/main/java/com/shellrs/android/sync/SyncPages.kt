package com.shellrs.android.sync

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import com.shellrs.android.R
import com.shellrs.android.app.FormAction
import com.shellrs.android.app.FormPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.checked
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.FieldKind
import com.shellrs.android.design.FormField
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.Hint
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.SwitchRow
import com.shellrs.android.design.TryRow
import com.shellrs.android.sync.SyncLoginForm.Field
import kotlinx.coroutines.flow.drop

/** The page of a WebDAV server's or an S3 bucket's login. Signing in anew, where sync goes stays. */
@Composable
internal fun SyncLoginPage(slot: FormSlot, form: SyncLoginForm, place: FormPlace) {
    // What was tried is not what the form holds any more.
    LaunchedEffect(form) {
        snapshotFlow { form.login() }.drop(1).collect { form.forget() }
    }
    val fixed = form.signingIn != null
    val title = when (form.kind) {
        RemoteKind.WEBDAV -> if (fixed) R.string.login_title_webdav_again else R.string.login_title_webdav
        RemoteKind.S3 -> if (fixed) R.string.login_title_s3_again else R.string.login_title_s3
    }
    FormPage(slot, form, place, stringResource(title)) {
        FormSection(note = stringResource(if (form.kind == RemoteKind.WEBDAV) R.string.login_note_webdav else R.string.login_note_s3)) {
            when (form.kind) {
                RemoteKind.WEBDAV -> WebDavFields(form, fixed)
                RemoteKind.S3 -> S3Fields(form, fixed)
            }
        }
        TryRow(
            stringResource(R.string.login_test),
            icon = null,
            doing = if (form.testing != null) stringResource(R.string.login_testing) else null,
            stop = stringResource(R.string.host_test_stop),
            onStop = form::forget,
            onRun = form::test,
        ) {
            when (val tested = form.tested) {
                SyncLoginForm.Tested.Connected -> Notice(stringResource(R.string.login_connected), NoticeKind.GOOD)
                is SyncLoginForm.Tested.Failed -> Notice(stringResource(R.string.login_test_failed, tested.reason), NoticeKind.BAD, copies = true)
                null -> {}
            }
        }
        FormAction(stringResource(if (fixed) R.string.save else R.string.login_next), form) { form.commit(slot) }
    }
}

@Composable
private fun WebDavFields(form: SyncLoginForm, fixed: Boolean) {
    val enabled = !form.busy
    FormField(
        stringResource(R.string.login_address), form.url, { form.url = it }, Modifier.checked(form.checks, Field.URL),
        placeholder = "https://dav.example.com/ShellRS", kind = FieldKind.ADDRESS, enabled = enabled && !fixed, error = form.checks.of(Field.URL),
    )
    FormField(
        stringResource(R.string.login_username), form.username, { form.username = it }, Modifier.checked(form.checks, Field.USERNAME),
        kind = FieldKind.PLAIN, enabled = enabled, error = form.checks.of(Field.USERNAME),
    )
    FormField(
        stringResource(R.string.login_password), form.password, { form.password = it }, Modifier.checked(form.checks, Field.PASSWORD),
        placeholder = stringResource(R.string.login_required), kind = FieldKind.SECRET, enabled = enabled, error = form.checks.of(Field.PASSWORD),
    )
}

@Composable
private fun S3Fields(form: SyncLoginForm, fixed: Boolean) {
    val enabled = !form.busy
    val place = enabled && !fixed
    FormField(
        stringResource(R.string.login_endpoint), form.endpoint, { form.endpoint = it }, Modifier.checked(form.checks, Field.ENDPOINT),
        placeholder = "https://s3.us-east-1.amazonaws.com", kind = FieldKind.ADDRESS, enabled = place, error = form.checks.of(Field.ENDPOINT),
    )
    FormField(stringResource(R.string.login_region), form.region, { form.region = it }, placeholder = "us-east-1", kind = FieldKind.PLAIN, enabled = place)
    FormField(
        stringResource(R.string.login_bucket), form.bucket, { form.bucket = it }, Modifier.checked(form.checks, Field.BUCKET),
        kind = FieldKind.PLAIN, enabled = place, error = form.checks.of(Field.BUCKET),
    )
    FormField(stringResource(R.string.login_prefix), form.prefix, { form.prefix = it }, kind = FieldKind.PLAIN, enabled = place)
    CardColumn { SwitchRow(stringResource(R.string.login_path_style), form.pathStyle, place) { form.pathStyle = it } }
    FormField(
        stringResource(R.string.login_access_key), form.accessKey, { form.accessKey = it }, Modifier.checked(form.checks, Field.ACCESS_KEY),
        kind = FieldKind.PLAIN, enabled = enabled, error = form.checks.of(Field.ACCESS_KEY),
    )
    FormField(
        stringResource(R.string.login_secret_key), form.secretKey, { form.secretKey = it }, Modifier.checked(form.checks, Field.SECRET_KEY),
        placeholder = stringResource(R.string.login_required), kind = FieldKind.SECRET, enabled = enabled, error = form.checks.of(Field.SECRET_KEY),
    )
}

/** The sync password's page: a new one to set sync up or change it, or the one there is to join. */
@Composable
internal fun SyncPasswordPage(slot: FormSlot, form: SyncPasswordForm, place: FormPlace) {
    val purpose = form.purpose
    val join = (purpose as? PasswordStep.Purpose.Join)?.reason
    val title = when (purpose) {
        PasswordStep.Purpose.Create -> R.string.password_title_create
        is PasswordStep.Purpose.Join -> when (purpose.reason) {
            JoinReason.FIRST -> R.string.password_title_join
            JoinReason.NEW_PASSWORD -> R.string.password_title_new
            JoinReason.RESET -> R.string.password_title_reset
        }
        is PasswordStep.Purpose.Code -> R.string.password_title_join
        PasswordStep.Purpose.Change -> R.string.password_title_change
    }
    val about = when (purpose) {
        PasswordStep.Purpose.Create -> R.string.password_about_create
        is PasswordStep.Purpose.Join -> when (purpose.reason) {
            JoinReason.FIRST -> R.string.password_about_join
            JoinReason.NEW_PASSWORD -> R.string.password_about_new
            JoinReason.RESET -> R.string.password_about_reset
        }
        is PasswordStep.Purpose.Code -> R.string.password_about_code
        PasswordStep.Purpose.Change -> R.string.password_about_change
    }
    val commit = when (purpose) {
        PasswordStep.Purpose.Create -> R.string.password_commit_create
        is PasswordStep.Purpose.Join, is PasswordStep.Purpose.Code ->
            if (join == JoinReason.NEW_PASSWORD) R.string.password_commit_continue else R.string.password_commit_join
        PasswordStep.Purpose.Change -> R.string.password_commit_change
    }
    val working = when (purpose) {
        PasswordStep.Purpose.Create -> R.string.password_working_create
        is PasswordStep.Purpose.Join, is PasswordStep.Purpose.Code -> R.string.password_working_join
        PasswordStep.Purpose.Change -> R.string.password_working_change
    }
    FormPage(slot, form, place, stringResource(title)) {
        FormSection {
            Hint(stringResource(about))
            PasswordField(
                form,
                SyncPasswordForm.Field.PASSWORD,
                stringResource(if (form.isNew) R.string.password_new else R.string.sync_password),
                form.password,
            ) { form.password = it }
            if (form.isNew) {
                PasswordField(form, SyncPasswordForm.Field.REPEATED, stringResource(R.string.password_repeat), form.repeated) { form.repeated = it }
                ActionButton(
                    stringResource(R.string.password_random),
                    form::random,
                    Modifier.fillMaxWidth(),
                    ButtonKind.SECONDARY,
                    Lucide.DICES,
                    enabled = !form.busy,
                )
            }
            Notice(stringResource(R.string.password_warning), NoticeKind.PLAIN, icon = Lucide.LOCK)
            FormAction(stringResource(if (form.busy) working else commit), form) { form.commit(slot) }
        }
    }
}

/** A password as it is typed, shown when asked to, both at once. A new one is for the system's autofill to offer to keep. */
@Composable
private fun PasswordField(form: SyncPasswordForm, field: SyncPasswordForm.Field, label: String, value: String, onValue: (String) -> Unit) {
    FormField(
        label,
        value,
        onValue,
        Modifier.checked(form.checks, field).semantics { contentType = if (form.isNew) ContentType.NewPassword else ContentType.Password },
        kind = FieldKind.SECRET,
        enabled = !form.busy,
        error = form.checks.of(field),
        showing = form.showing,
    )
}
