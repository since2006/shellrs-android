package com.shellrs.android.credentials

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.FormPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.checked
import com.shellrs.android.app.shareText
import com.shellrs.android.app.wanted
import com.shellrs.android.credentials.CredentialForm.Field
import com.shellrs.android.credentials.CredentialForm.KeySource
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CopyAction
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FieldKind
import com.shellrs.android.design.FormField
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.Hint
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Segments
import com.shellrs.android.design.SelectField
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Wheel
import com.shellrs.android.hosts.label
import com.shellrs.core.CredentialKind
import com.shellrs.core.KeyAlgorithm
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The credential form's page; [saved] hears which it is. */
@Composable
fun CredentialEditor(model: AppModel, slot: FormSlot, form: CredentialForm, place: FormPlace, saved: (ULong) -> Unit) {
    val credential = form.credential
    FormPage(
        slot,
        form,
        place,
        stringResource(if (credential == null) R.string.credentials_new else R.string.credential_edit),
        save = {
            form.save { id ->
                slot.close(form)
                saved(id)
            }
        },
    ) {
        FormSection {
            FormField(
                stringResource(R.string.field_name),
                form.name,
                { form.name = it },
                Modifier.checked(form.checks, Field.NAME),
                placeholder = stringResource(R.string.credential_name_placeholder),
                error = form.checks.of(Field.NAME),
            )
            // An agent's only from the desktop, kept as it is.
            val kinds = CredentialKind.entries.filter { it != CredentialKind.AGENT || credential?.kind == CredentialKind.AGENT }
            Segments(kinds, form.kind, { form.kind = it }) { it.label }
            FormField(stringResource(R.string.host_user), form.user, { form.user = it }, placeholder = "root", kind = FieldKind.PLAIN)
            when (form.kind) {
                CredentialKind.PASSWORD -> FormField(
                    stringResource(R.string.host_password),
                    form.password,
                    { form.password = it },
                    kind = FieldKind.SECRET,
                    note = stringResource(R.string.credential_secret_note),
                )
                CredentialKind.KEY -> {}
                CredentialKind.AGENT -> Notice(stringResource(R.string.credential_no_agent), NoticeKind.WARN)
            }
        }
        val used = credential?.let { model.hosts.hostsUsing(it).size } ?: 0
        val usedNote = if (used > 0) {
            val anew = form.kind == CredentialKind.KEY && form.source != KeySource.KEPT
            pluralStringResource(R.plurals.credential_used, used, used) + if (anew) stringResource(R.string.credential_new_key_note) else ""
        } else {
            null
        }
        if (form.kind == CredentialKind.KEY) {
            FormSection(stringResource(R.string.credential_key), usedNote) { PrivateKey(form) }
        } else if (usedNote != null) {
            Hint(usedNote)
        }
    }
}

@Composable
private fun PrivateKey(form: CredentialForm) {
    val sources = KeySource.entries.filter { it != KeySource.KEPT || form.credential?.kind == CredentialKind.KEY }
    Segments(sources, form.source, form::choose) {
        stringResource(
            when (it) {
                KeySource.KEPT -> R.string.credential_key_kept
                KeySource.PASTE -> R.string.credential_key_paste
                KeySource.GENERATE -> R.string.credential_key_generate
            },
        )
    }
    when (form.source) {
        KeySource.KEPT -> {
            form.publicKey?.let { PublicKey(it) }
            Passphrase(form, R.string.credential_passphrase_ask)
            Hint(stringResource(R.string.credential_key_kept_note))
        }
        KeySource.PASTE -> Paste(form)
        KeySource.GENERATE -> {
            SelectField(
                stringResource(R.string.credential_algorithm),
                listOf(KeyAlgorithm.ED25519, KeyAlgorithm.RSA),
                form.algorithm,
                form::choose,
                Modifier.wanted(form.checks, Field.KEY),
                note = if (form.algorithm == KeyAlgorithm.RSA) stringResource(R.string.credential_rsa_note) else null,
            ) { if (it == KeyAlgorithm.RSA) "RSA" else "Ed25519" }
            Passphrase(form, R.string.credential_passphrase_unencrypted)
            val made = form.newKey
            if (made != null) {
                Notice(stringResource(R.string.credential_key_made), NoticeKind.GOOD)
                Column(verticalArrangement = Arrangement.spacedBy(Space.x6)) {
                    PublicKey(made.publicKey(form.comment))
                    Hint(stringResource(R.string.credential_public_key_made_note))
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                    Wheel(18.dp)
                    Text(stringResource(R.string.credential_generating), style = Type.body, color = Theme.colors.textSoft)
                }
            }
        }
    }
}

/** A private key's text, or a file's: what it is is said as it comes. */
@Composable
private fun Paste(form: CredentialForm) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { form.took(withContext(Dispatchers.IO) { readKeyFile(context, uri) }) }
        }
    }
    val pasted = form.pasted
    FormField(
        stringResource(R.string.credential_key_text),
        form.keyText,
        { form.keyText = it },
        Modifier.checked(form.checks, Field.KEY),
        placeholder = stringResource(R.string.credential_key_placeholder),
        kind = FieldKind.PLAIN,
        mono = true,
        lines = 5,
        error = (pasted as? CredentialForm.Pasted.Problem)?.let { Describe.key(it.problem) } ?: form.checks.of(Field.KEY),
    )
    if (pasted is CredentialForm.Pasted.Key) {
        if (pasted.info.encrypted) {
            Notice(stringResource(R.string.credential_key_encrypted), NoticeKind.PLAIN, icon = Lucide.LOCK)
            Passphrase(form, R.string.credential_passphrase_ask)
        } else {
            Notice(stringResource(R.string.credential_key_usable), NoticeKind.GOOD)
        }
    }
    ActionButton(
        stringResource(R.string.credential_key_from_file),
        { picker.launch(arrayOf("*/*")) },
        Modifier.fillMaxWidth(),
        ButtonKind.SECONDARY,
        Lucide.FILE_TEXT,
    )
}

@Composable
private fun Passphrase(form: CredentialForm, @StringRes placeholder: Int) {
    FormField(
        stringResource(R.string.credential_passphrase),
        form.passphrase,
        { form.passphrase = it },
        placeholder = stringResource(placeholder),
        kind = FieldKind.SECRET,
        note = stringResource(R.string.credential_secret_note),
    )
}

/** A public key, to copy or share and add to a server's authorized_keys. */
@Composable
fun PublicKey(key: String) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(Radius.lg)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Theme.colors.bg).border(1.dp, Theme.colors.line, shape).padding(start = Space.x12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(key, Modifier.weight(1f), style = Type.code, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconAction(Lucide.SHARE, stringResource(R.string.public_key_share), { shareText(context, key) }, size = Dimens.icon)
        CopyAction(stringResource(R.string.public_key_copy), key)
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
