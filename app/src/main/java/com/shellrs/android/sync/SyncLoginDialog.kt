package com.shellrs.android.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.design.FieldKind
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.LabeledField
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.goodColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.login
import com.shellrs.android.describe.sync
import com.shellrs.core.CheckedLogin
import com.shellrs.core.S3Login
import com.shellrs.core.SyncLocation
import com.shellrs.core.checkS3Login
import com.shellrs.core.checkWebdavLogin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A WebDAV server or an S3 bucket. */
enum class RemoteKind {
    WEBDAV,
    S3,
    ;

    companion object {
        /** The kind [location] is; a folder signs in to nothing, and is taken for WebDAV. */
        fun of(location: SyncLocation): RemoteKind = if (location is SyncLocation.S3) S3 else WEBDAV
    }
}

/** How 测试连接 went. */
private sealed interface Tested {
    data object Connected : Tested

    data class Failed(val reason: String) : Tested
}

/** The folder in the bucket a new sync goes in, as on the desktop: left as it is, both find the same one. */
private const val S3_FOLDER = "ShellRS"

/**
 * A WebDAV server's or an S3 bucket's login: to set sync up there, then the sync password; or to
 * sign in anew where sync goes, [signingIn]. What it starts runs on [scope], the app's.
 */
@Composable
fun SyncLoginDialog(sync: SyncModel, scope: CoroutineScope, kind: RemoteKind, signingIn: SyncLocation?, close: () -> Unit) {
    val webDav = signingIn as? SyncLocation.WebDav
    val s3 = signingIn as? SyncLocation.S3
    var url by remember { mutableStateOf(webDav?.url.orEmpty()) }
    var username by remember { mutableStateOf(webDav?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf(s3?.endpoint.orEmpty()) }
    var region by remember { mutableStateOf(s3?.region.orEmpty()) }
    var bucket by remember { mutableStateOf(s3?.bucket.orEmpty()) }
    var prefix by remember { mutableStateOf(s3?.prefix ?: if (signingIn == null && kind == RemoteKind.S3) S3_FOLDER else "") }
    var pathStyle by remember { mutableStateOf(s3?.pathStyle ?: false) }
    var accessKey by remember { mutableStateOf(s3?.accessKey.orEmpty()) }
    var secretKey by remember { mutableStateOf("") }
    // What is wrong with the fields as typed.
    var issue by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var tested by remember { mutableStateOf<Tested?>(null) }
    var working by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var next by remember { mutableStateOf<PasswordStep?>(null) }
    val fixed = signingIn != null

    /** The fields as typed, checked; null after saying what is wrong. */
    fun checked(): CheckedLogin? = try {
        when (kind) {
            RemoteKind.WEBDAV -> checkWebdavLogin(url, username, password)
            RemoteKind.S3 -> checkS3Login(S3Login(endpoint, region, bucket, prefix, pathStyle, accessKey, secretKey))
        }.also { issue = null }
    } catch (e: Exception) {
        issue = Describe.login(e)
        null
    }

    fun test() {
        tested = null
        val login = checked() ?: return
        testing = true
        scope.launch {
            tested = try {
                sync.testConnection(login.location, login.login)
                Tested.Connected
            } catch (e: Exception) {
                Tested.Failed(Describe.sync(e))
            } finally {
                testing = false
            }
        }
    }

    fun commit() {
        val login = checked() ?: return
        working = true
        scope.launch {
            try {
                if (signingIn != null) {
                    sync.changeLogin(login.location, login.login)
                    close()
                } else {
                    // Setting up: whether sync is there already.
                    val present = sync.inspect(login.location, login.login)
                    next = PasswordStep(
                        if (present) PasswordStep.Purpose.Join(JoinReason.FIRST) else PasswordStep.Purpose.Create,
                        login.location,
                        login.login,
                    )
                }
            } catch (e: Exception) {
                failure = Describe.sync(e)
            } finally {
                working = false
            }
        }
    }

    FormDialog(
        title = stringResource(
            when (kind) {
                RemoteKind.WEBDAV -> if (fixed) R.string.login_title_webdav_again else R.string.login_title_webdav
                RemoteKind.S3 -> if (fixed) R.string.login_title_s3_again else R.string.login_title_s3
            },
        ),
        confirm = stringResource(if (fixed) R.string.save else R.string.login_next),
        onCancel = close,
        onConfirm = ::commit,
        confirmEnabled = !testing,
        dismissOnBack = !working,
        busy = working,
    ) {
        val enabled = !working
        when (kind) {
            RemoteKind.WEBDAV -> {
                LabeledField(
                    stringResource(R.string.login_address), url, { url = it },
                    placeholder = "https://dav.example.com/ShellRS", kind = FieldKind.ADDRESS, enabled = enabled && !fixed,
                )
                LabeledField(stringResource(R.string.login_username), username, { username = it }, kind = FieldKind.PLAIN, enabled = enabled)
                LabeledField(
                    stringResource(R.string.login_password), password, { password = it },
                    placeholder = stringResource(R.string.login_required), kind = FieldKind.SECRET, enabled = enabled,
                )
            }
            RemoteKind.S3 -> {
                val place = enabled && !fixed
                LabeledField(
                    stringResource(R.string.login_endpoint), endpoint, { endpoint = it },
                    placeholder = "https://s3.us-east-1.amazonaws.com", kind = FieldKind.ADDRESS, enabled = place,
                )
                LabeledField(stringResource(R.string.login_region), region, { region = it }, placeholder = "us-east-1", kind = FieldKind.PLAIN, enabled = place)
                LabeledField(stringResource(R.string.login_bucket), bucket, { bucket = it }, kind = FieldKind.PLAIN, enabled = place)
                LabeledField(stringResource(R.string.login_prefix), prefix, { prefix = it }, kind = FieldKind.PLAIN, enabled = place)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.login_path_style), Modifier.weight(1f).padding(end = 12.dp))
                    Switch(checked = pathStyle, onCheckedChange = { pathStyle = it }, enabled = place)
                }
                LabeledField(stringResource(R.string.login_access_key), accessKey, { accessKey = it }, kind = FieldKind.PLAIN, enabled = enabled)
                LabeledField(
                    stringResource(R.string.login_secret_key), secretKey, { secretKey = it },
                    placeholder = stringResource(R.string.login_required), kind = FieldKind.SECRET, enabled = enabled,
                )
            }
        }
        issue?.let { FormNote(it, error = true) }
        FormNote(stringResource(if (kind == RemoteKind.WEBDAV) R.string.login_note_webdav else R.string.login_note_s3))
        OutlinedButton(onClick = ::test, enabled = !testing && !working) {
            Text(stringResource(R.string.login_test))
            if (testing) {
                CircularProgressIndicator(
                    Modifier
                        .padding(start = 8.dp)
                        .size(16.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
        tested?.let { TestResult(it) }
    }

    next?.let { step ->
        SyncPasswordForm(sync, scope, step, back = { next = null }, close = close)
    }
    ProblemDialog(failure, title = stringResource(R.string.login_failed)) { failure = null }
}

@Composable
private fun TestResult(tested: Tested) {
    val connected = tested is Tested.Connected
    val color = if (connected) goodColor() else MaterialTheme.colorScheme.error
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (connected) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, contentDescription = null, tint = color)
        Text(
            when (tested) {
                Tested.Connected -> stringResource(R.string.login_connected)
                is Tested.Failed -> stringResource(R.string.login_test_failed, tested.reason)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (connected) MaterialTheme.colorScheme.onSurface else color,
        )
    }
}
