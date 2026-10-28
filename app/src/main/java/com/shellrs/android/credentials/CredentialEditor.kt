package com.shellrs.android.credentials

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ChoiceField
import com.shellrs.android.app.FieldKind
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.FormSection
import com.shellrs.android.app.LabeledField
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SegmentedChoice
import com.shellrs.android.describe.Describe
import com.shellrs.android.hosts.label
import com.shellrs.core.Credential
import com.shellrs.core.CredentialDraft
import com.shellrs.core.CredentialKind
import com.shellrs.core.KeyAlgorithm
import com.shellrs.core.KeyChange
import com.shellrs.core.KeyProblem
import com.shellrs.core.NewKey
import com.shellrs.core.PrivateKeyInfo
import com.shellrs.core.SavedSecret
import com.shellrs.core.SecretChange
import com.shellrs.core.checkPrivateKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** What the credential form edits: a new one, with [New.generate] a key made here, or a saved one. */
sealed interface CredentialSubject {
    data class New(val generate: Boolean) : CredentialSubject

    data class Edit(val credential: Credential) : CredentialSubject
}

/** Where a key credential's private key comes from. */
private enum class KeySource {
    /** The one it has. */
    KEPT,
    PASTE,
    GENERATE,
}

/** What the pasted text is, once there is some. */
private sealed interface Pasted {
    data class Key(val info: PrivateKeyInfo) : Pasted

    data class Problem(val problem: KeyProblem) : Pasted
}

/** The form's fields. */
private class CredentialForm(credential: Credential?, generate: Boolean) {
    var name by mutableStateOf(credential?.name ?: "")
    var kind by mutableStateOf(credential?.kind ?: if (generate) CredentialKind.KEY else CredentialKind.PASSWORD)
    var user by mutableStateOf(credential?.user ?: "")
    var password by mutableStateOf("")

    /** The password as saved, to tell whether it was changed. */
    var savedPassword: String? = null
    var source by mutableStateOf(
        when {
            credential?.kind == CredentialKind.KEY -> KeySource.KEPT
            generate -> KeySource.GENERATE
            else -> KeySource.PASTE
        },
    )
    var keyText by mutableStateOf("")
    var algorithm by mutableStateOf(KeyAlgorithm.ED25519)
    var newKey by mutableStateOf<NewKey?>(null)
    var passphrase by mutableStateOf("")
    var savedPassphrase: String? = null

    /** The kept key's, when it can be told without the passphrase. */
    var publicKey by mutableStateOf<String?>(null)

    /** What a generated key's public key ends in: the credential's name, as the desktop puts it. */
    val comment: String
        get() = name.trim()

    companion object {
        /** What saving does to a secret the form showed as [saved]. */
        fun change(typed: String, saved: String?): SecretChange = when {
            typed == (saved ?: "") -> SecretChange.Keep
            typed.isEmpty() -> SecretChange.Clear
            else -> SecretChange.Set(typed)
        }
    }
}

/** The credential form: a username with a password, or with a private key pasted, read from a file or made here. */
@Composable
fun CredentialEditor(model: AppModel, subject: CredentialSubject, onDone: () -> Unit) {
    val credential = (subject as? CredentialSubject.Edit)?.credential
    val form = remember { CredentialForm(credential, (subject as? CredentialSubject.New)?.generate == true) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    // What stopped a save, and what went wrong before one
    var problem by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val stillGenerating = stringResource(R.string.credential_still_generating)
    val unreadableFile = stringResource(R.string.credential_key_unreadable_file)
    val pasted = remember(form.keyText) { check(form.keyText) }

    LaunchedEffect(credential) {
        credential ?: return@LaunchedEffect
        when (credential.kind) {
            CredentialKind.PASSWORD -> {
                form.savedPassword = model.hosts.savedSecret(SavedSecret.CredentialPassword(credential.id))
                form.password = form.savedPassword ?: ""
            }
            CredentialKind.KEY -> {
                form.savedPassphrase = model.hosts.savedSecret(SavedSecret.Passphrase(credential.id))
                form.passphrase = form.savedPassphrase ?: ""
                form.publicKey = model.hosts.store.publicKey(credential.id)
            }
            CredentialKind.AGENT -> {}
        }
    }
    // Another kind of key is made anew, and one made for nothing goes with the form.
    LaunchedEffect(form.source, form.algorithm) {
        if (form.source != KeySource.GENERATE) {
            return@LaunchedEffect
        }
        form.newKey?.close()
        form.newKey = null
        try {
            form.newKey = model.hosts.store.generateKey(form.algorithm)
        } catch (e: Exception) {
            failure = Describe.store(e)
        }
    }
    DisposableEffect(Unit) {
        onDispose { form.newKey?.close() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { readKeyFile(context, uri) }
            if (text == null) {
                failure = unreadableFile
            } else {
                form.keyText = text
            }
        }
    }

    fun save() {
        val key = when {
            form.kind != CredentialKind.KEY -> KeyChange.Keep(SecretChange.Keep)
            form.source == KeySource.KEPT -> KeyChange.Keep(CredentialForm.change(form.passphrase, form.savedPassphrase))
            form.source == KeySource.PASTE -> KeyChange.Text(form.keyText, form.passphrase.ifEmpty { null })
            else -> {
                val newKey = form.newKey ?: run {
                    problem = stillGenerating
                    return
                }
                KeyChange.Generated(newKey, form.passphrase.ifEmpty { null })
            }
        }
        val draft = CredentialDraft(form.comment, form.kind, form.user.trim())
        val password = if (form.kind == CredentialKind.PASSWORD) {
            CredentialForm.change(form.password, form.savedPassword)
        } else {
            SecretChange.Keep
        }
        saving = true
        scope.launch {
            try {
                model.hosts.saveCredential(credential?.id, draft, key, password)
                onDone()
            } catch (e: Exception) {
                problem = Describe.store(e)
            } finally {
                saving = false
            }
        }
    }

    FormDialog(
        title = stringResource(if (credential == null) R.string.credentials_new else R.string.credential_edit),
        confirm = stringResource(if (credential == null) R.string.create else R.string.save),
        onCancel = onDone,
        onConfirm = ::save,
        confirmEnabled = !saving,
    ) {
        LabeledField(
            stringResource(R.string.field_name),
            form.name,
            { form.name = it },
            placeholder = stringResource(R.string.credential_name_placeholder),
        )
        val kinds = buildList {
            add(CredentialKind.PASSWORD to CredentialKind.PASSWORD.label)
            add(CredentialKind.KEY to CredentialKind.KEY.label)
            // Only from the desktop, kept as it is.
            if (credential?.kind == CredentialKind.AGENT) {
                add(CredentialKind.AGENT to CredentialKind.AGENT.label)
            }
        }
        SegmentedChoice(kinds, form.kind) { form.kind = it }
        LabeledField(
            stringResource(R.string.host_user),
            form.user,
            { form.user = it },
            placeholder = "root",
            kind = FieldKind.PLAIN,
        )
        when (form.kind) {
            CredentialKind.PASSWORD -> {
                LabeledField(stringResource(R.string.host_password), form.password, { form.password = it }, kind = FieldKind.SECRET)
                FormNote(stringResource(R.string.credential_secret_note))
            }
            CredentialKind.KEY -> {
                KeySection(form, credential, pasted, onPick = { picker.launch(arrayOf("*/*")) })
                if (form.source != KeySource.PASTE || (pasted as? Pasted.Key)?.info?.encrypted == true) {
                    LabeledField(
                        stringResource(R.string.credential_passphrase),
                        form.passphrase,
                        { form.passphrase = it },
                        placeholder = stringResource(
                            if (form.source == KeySource.GENERATE) {
                                R.string.credential_passphrase_unencrypted
                            } else {
                                R.string.credential_passphrase_ask
                            },
                        ),
                        kind = FieldKind.SECRET,
                    )
                    FormNote(stringResource(R.string.credential_secret_note))
                }
            }
            CredentialKind.AGENT -> FormNote(stringResource(R.string.credential_no_agent))
        }
        if (credential != null) {
            val hosts = model.hosts.hostsUsing(credential).size
            if (hosts > 0) {
                val used = pluralStringResource(R.plurals.credential_used, hosts, hosts)
                val newKey = form.kind == CredentialKind.KEY && form.source != KeySource.KEPT
                FormNote(if (newKey) used + stringResource(R.string.credential_new_key_note) else used)
            }
        }
    }
    ProblemDialog(problem, title = stringResource(R.string.cannot_save)) { problem = null }
    ProblemDialog(failure) { failure = null }
}

@Composable
private fun KeySection(form: CredentialForm, credential: Credential?, pasted: Pasted?, onPick: () -> Unit) {
    FormSection(stringResource(R.string.credential_key))
    val sources = buildList {
        if (credential?.kind == CredentialKind.KEY) {
            add(KeySource.KEPT to stringResource(R.string.credential_key_kept))
        }
        add(KeySource.PASTE to stringResource(R.string.credential_key_paste))
        add(KeySource.GENERATE to stringResource(R.string.credential_key_generate))
    }
    SegmentedChoice(sources, form.source) { form.source = it }
    when (form.source) {
        KeySource.KEPT -> {
            form.publicKey?.let { PublicKey(it) }
            FormNote(stringResource(R.string.credential_key_kept_note))
        }
        KeySource.PASTE -> {
            OutlinedTextField(
                value = form.keyText,
                onValueChange = { form.keyText = it },
                placeholder = { Text(stringResource(R.string.credential_key_placeholder), style = MaterialTheme.typography.bodySmall) },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                minLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = onPick) {
                Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.credential_key_from_file), modifier = Modifier.padding(start = 8.dp))
            }
            when (pasted) {
                null -> {}
                is Pasted.Key -> if (pasted.info.encrypted) {
                    KeyNote(Icons.Outlined.Lock, stringResource(R.string.credential_key_encrypted), MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    KeyNote(Icons.Outlined.CheckCircle, stringResource(R.string.credential_key_usable), usableColor())
                }
                is Pasted.Problem -> KeyNote(Icons.Outlined.Warning, Describe.key(pasted.problem), MaterialTheme.colorScheme.error)
            }
        }
        KeySource.GENERATE -> {
            ChoiceField(
                stringResource(R.string.credential_algorithm),
                listOf(KeyAlgorithm.ED25519 to "Ed25519", KeyAlgorithm.RSA to "RSA"),
                form.algorithm,
                { form.algorithm = it },
            )
            val newKey = form.newKey
            if (newKey != null) {
                PublicKey(newKey.publicKey(form.comment))
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.credential_generating), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FormNote(
                stringResource(
                    if (form.algorithm == KeyAlgorithm.RSA) R.string.credential_rsa_note else R.string.credential_ed25519_note,
                ),
            )
        }
    }
}

@Composable
private fun KeyNote(icon: ImageVector, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

/** A public key, to copy or share and add to a server's authorized_keys. */
@Composable
fun PublicKey(key: String) {
    val context = LocalContext.current
    var copied by remember(key) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SelectionContainer {
            Text(
                key,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                copy(context, key)
                copied = true
            }) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(if (copied) R.string.public_key_copied else R.string.public_key_copy),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            TextButton(onClick = { share(context, key) }) {
                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.public_key_share), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** A public key on the clipboard: nothing secret, so shown as the system shows what is copied. */
fun copy(context: Context, publicKey: String) {
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("ShellRS", publicKey))
}

private fun share(context: Context, publicKey: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, publicKey)
    context.startActivity(Intent.createChooser(send, null))
}

private fun check(text: String): Pasted? {
    if (text.isBlank()) {
        return null
    }
    return try {
        Pasted.Key(checkPrivateKey(text))
    } catch (e: KeyProblem) {
        Pasted.Problem(e)
    }
}

/** The text of a key file the user picked, read this once: the file itself is never changed. */
private fun readKeyFile(context: Context, uri: Uri): String? = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        // Up to one byte past the limit, to tell a file too large for a key.
        val bytes = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (bytes.size() <= KEY_FILE_LIMIT) {
            val read = input.read(chunk)
            if (read < 0) {
                break
            }
            bytes.write(chunk, 0, read)
        }
        if (bytes.size() > KEY_FILE_LIMIT) {
            null
        } else {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes.toByteArray()))
                .toString()
        }
    }
} catch (e: CharacterCodingException) {
    null
} catch (e: IOException) {
    null
} catch (e: SecurityException) {
    null
}

/** Larger than any private key. */
private const val KEY_FILE_LIMIT = 64 * 1024

/** The green iOS shows a usable key in, dark on a light form and light on a dark one. */
@Composable
private fun usableColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color(0xFF2E7D32) else Color(0xFF81C784)
