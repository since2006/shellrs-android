package com.shellrs.android.credentials

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.FormChecks
import com.shellrs.android.app.OpenForm
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.core.Credential
import com.shellrs.core.CredentialDraft
import com.shellrs.core.CredentialKind
import com.shellrs.core.CredentialProblem
import com.shellrs.core.KeyAlgorithm
import com.shellrs.core.KeyChange
import com.shellrs.core.KeyProblem
import com.shellrs.core.NewKey
import com.shellrs.core.PrivateKeyInfo
import com.shellrs.core.SavedSecret
import com.shellrs.core.SecretChange
import com.shellrs.core.StoreException
import com.shellrs.core.checkPrivateKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the credential form edits: a new one, with [New.generate] a key made here, or a saved one. */
sealed interface CredentialSubject {
    data class New(val generate: Boolean) : CredentialSubject

    data class Edit(val credential: Credential) : CredentialSubject
}

/** The credential form: a username with a password, or with a private key pasted, read from a file or made here. */
class CredentialForm(private val model: AppModel, subject: CredentialSubject) : OpenForm() {
    /** Where a key credential's private key comes from. */
    enum class KeySource {
        /** The one it has. */
        KEPT,
        PASTE,
        GENERATE,
    }

    /** What the pasted text is, once there is some. */
    sealed interface Pasted {
        data class Key(val info: PrivateKeyInfo) : Pasted

        data class Problem(val problem: KeyProblem) : Pasted
    }

    enum class Field { NAME, KEY }

    /** The one edited; null for a new one. */
    val credential = (subject as? CredentialSubject.Edit)?.credential
    private val generates = (subject as? CredentialSubject.New)?.generate == true

    var name by mutableStateOf(credential?.name ?: "")
    var kind by mutableStateOf(credential?.kind ?: if (generates) CredentialKind.KEY else CredentialKind.PASSWORD)
    var user by mutableStateOf(credential?.user ?: "")
    var password by mutableStateOf("")

    /** The password as saved, to tell whether it was changed. */
    private var savedPassword by mutableStateOf<String?>(null)
    var source by mutableStateOf(
        when {
            credential?.kind == CredentialKind.KEY -> KeySource.KEPT
            generates -> KeySource.GENERATE
            else -> KeySource.PASTE
        },
    )
        private set
    var keyText by mutableStateOf("")
    val pasted: Pasted? by derivedStateOf { check(keyText) }
    var algorithm by mutableStateOf(KeyAlgorithm.ED25519)
        private set

    /** The key made here; null while it is being made. */
    var newKey by mutableStateOf<NewKey?>(null)
        private set
    private var making: Job? = null
    var passphrase by mutableStateOf("")
    private var savedPassphrase by mutableStateOf<String?>(null)

    /** The kept key's, when it can be told without the passphrase. */
    var publicKey by mutableStateOf<String?>(null)
        private set

    val checks = FormChecks(Field.entries, { it == Field.KEY || name.isBlank() }, ::problem)
    private val opened = holds()

    init {
        credential?.let { credential ->
            model.scope.launch {
                when (credential.kind) {
                    CredentialKind.PASSWORD -> {
                        savedPassword = model.hosts.savedSecret(SavedSecret.CredentialPassword(credential.id))
                        // Unless something is typed by then.
                        if (password.isEmpty()) password = savedPassword ?: ""
                    }
                    CredentialKind.KEY -> {
                        savedPassphrase = model.hosts.savedSecret(SavedSecret.Passphrase(credential.id))
                        if (passphrase.isEmpty()) passphrase = savedPassphrase ?: ""
                        publicKey = model.hosts.store.publicKey(credential.id)
                    }
                    CredentialKind.AGENT -> {}
                }
            }
        }
        makeKey()
    }

    private fun holds(): List<Any?> = listOf(name.trim(), kind, user.trim(), source, keyText)

    override val changed: Boolean
        get() = holds() != opened || password != (savedPassword ?: "") || passphrase != (savedPassphrase ?: "")

    /** What a generated key's public key ends in: the credential's name, as the desktop puts it. */
    val comment: String
        get() = name.trim()

    fun choose(source: KeySource) {
        this.source = source
        makeKey()
    }

    fun choose(algorithm: KeyAlgorithm) {
        this.algorithm = algorithm
        makeKey()
    }

    /** Another kind of key is made anew, and one made for nothing goes. */
    private fun makeKey() {
        making?.cancel()
        newKey?.close()
        newKey = null
        if (source != KeySource.GENERATE) {
            return
        }
        making = model.scope.launch {
            try {
                val made = model.hosts.store.generateKey(algorithm)
                if (isActive) newKey = made else made.close()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                trouble = Trouble(Words.get(R.string.problem_title), Describe.store(e))
            }
        }
    }

    /** The key in the file read, or why there is none. */
    fun took(text: String?) {
        if (text != null) {
            keyText = text
        } else {
            trouble = Trouble(Words.get(R.string.problem_title), Words.get(R.string.credential_key_unreadable_file))
        }
    }

    override fun end() {
        making?.cancel()
        newKey?.close()
        newKey = null
    }

    private fun problem(field: Field): String? = when (field) {
        Field.NAME -> Describe.store(StoreException.Credential(CredentialProblem.NAME)).takeIf { name.isBlank() }
        Field.KEY -> when {
            kind != CredentialKind.KEY -> null
            source == KeySource.PASTE -> when (val pasted = pasted) {
                null -> Describe.key(KeyProblem.Empty())
                is Pasted.Problem -> Describe.key(pasted.problem)
                is Pasted.Key -> null
            }
            source == KeySource.GENERATE && newKey == null -> Words.get(R.string.credential_still_generating)
            else -> null
        }
    }

    /** Saves the credential, and then tells [done] which it is. */
    fun save(done: (ULong) -> Unit) {
        if (!checks.pass()) {
            return
        }
        val newKey = newKey
        val key = when {
            kind != CredentialKind.KEY -> KeyChange.Keep(SecretChange.Keep)
            source == KeySource.PASTE -> KeyChange.Text(keyText, passphrase.ifEmpty { null })
            source == KeySource.GENERATE && newKey != null -> KeyChange.Generated(newKey, passphrase.ifEmpty { null })
            else -> KeyChange.Keep(change(passphrase, savedPassphrase))
        }
        val password = if (kind == CredentialKind.PASSWORD) change(password, savedPassword) else SecretChange.Keep
        attempt(model.scope, Words.get(R.string.cannot_save), Describe::store) {
            done(model.hosts.saveCredential(credential?.id, CredentialDraft(comment, kind, user.trim()), key, password))
        }
    }

    private companion object {
        /** What saving does to a secret the form showed as [saved]. */
        fun change(typed: String, saved: String?): SecretChange = when {
            typed == (saved ?: "") -> SecretChange.Keep
            typed.isEmpty() -> SecretChange.Clear
            else -> SecretChange.Set(typed)
        }

        fun check(text: String): Pasted? {
            if (text.isBlank()) {
                return null
            }
            return try {
                Pasted.Key(checkPrivateKey(text))
            } catch (e: KeyProblem) {
                Pasted.Problem(e)
            }
        }
    }
}
