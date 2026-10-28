package com.shellrs.android.hosts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.core.Credential
import com.shellrs.core.CredentialDraft
import com.shellrs.core.CredentialKind
import com.shellrs.core.Dependents
import com.shellrs.core.Group
import com.shellrs.core.GroupDraft
import com.shellrs.core.Host
import com.shellrs.core.HostDraft
import com.shellrs.core.HostProtocol
import com.shellrs.core.HostStore
import com.shellrs.core.KeyChange
import com.shellrs.core.SavedSecret
import com.shellrs.core.SecretChange
import com.shellrs.core.StoreEvent
import com.shellrs.core.TreeDrop
import com.shellrs.core.TreeNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * The saved hosts, groups and credentials as the screens show them: a copy of the store's, read
 * again whenever the store says it changed.
 *
 * The writes that wait on the keychain run in [scope], the app's, so leaving a form while one
 * runs does not cut it short: the core's work on its thread would go on, its ending here would
 * not.
 */
class HostsModel(val store: HostStore, private val scope: CoroutineScope) {
    var hosts by mutableStateOf(emptyList<Host>())
        private set
    var groups by mutableStateOf(emptyList<Group>())
        private set
    var credentials by mutableStateOf(emptyList<Credential>())
        private set

    /** The hosts connected to lately, the latest first. */
    var recent by mutableStateOf(emptyList<Host>())
        private set

    /** What the store could not keep, until the user has seen it. */
    var problem by mutableStateOf<String?>(null)

    /** Told when the store changed, by the user or by sync. */
    var onChange: () -> Unit = {}

    init {
        reload()
        scope.launch {
            while (true) {
                when (val event = store.nextEvent() ?: break) {
                    is StoreEvent.Changed -> {
                        reload()
                        onChange()
                    }
                    is StoreEvent.Failed -> problem = Describe.storeFailure(event.failure)
                }
            }
        }
    }

    fun reload() {
        hosts = store.hosts()
        groups = store.groups()
        credentials = store.credentials()
        recent = store.recentHosts()
    }

    fun host(id: ULong): Host? = hosts.firstOrNull { it.id == id }

    fun group(id: ULong): Group? = groups.firstOrNull { it.id == id }

    fun credential(id: ULong): Credential? = credentials.firstOrNull { it.id == id }

    // Hosts

    /** Saves a new host, or the changes to [id]; returns the host's id. */
    suspend fun save(
        id: ULong?,
        draft: HostDraft,
        password: SecretChange,
        proxyPassword: SecretChange = SecretChange.Keep,
    ): ULong = scope.async {
        val saved = if (id != null) {
            store.updateHost(id, draft, password, proxyPassword)
            id
        } else {
            store.addHost(draft, password, proxyPassword)
        }
        reload()
        saved
    }.await()

    fun delete(host: Host) {
        store.deleteHost(host.id)
        reload()
    }

    /** A copy of [host] just after it, named as the desktop names copies. */
    fun duplicate(host: Host): ULong {
        val id = store.duplicateHost(host.id, Words.get(R.string.host_copy_name, host.name))
        reload()
        return id
    }

    /** Moves a host or a group; whether it moved. */
    fun move(node: TreeNode, drop: TreeDrop): Boolean {
        val moved = store.moveNode(node, drop)
        reload()
        return moved
    }

    /** What deleting [node] takes with it. */
    fun dependents(node: TreeNode): Dependents = store.dependents(node)

    /** A saved password or passphrase, read from the keychain off the main thread. */
    suspend fun savedSecret(secret: SavedSecret): String? =
        runCatching { store.savedSecret(secret) }.getOrNull()

    // Groups

    fun saveGroup(id: ULong?, draft: GroupDraft): ULong {
        val saved = if (id != null) {
            store.updateGroup(id, draft)
            id
        } else {
            store.addGroup(draft)
        }
        reload()
        return saved
    }

    fun delete(group: Group) {
        store.deleteGroup(group.id)
        reload()
    }

    fun setExpanded(group: Group, expanded: Boolean) {
        if (group.expanded == expanded) {
            return
        }
        store.setGroupExpanded(group.id, expanded)
        reload()
    }

    // Credentials

    /** Saves a new credential, or the changes to [id]; returns its id. */
    suspend fun saveCredential(
        id: ULong?,
        draft: CredentialDraft,
        key: KeyChange,
        password: SecretChange,
    ): ULong = scope.async {
        val saved = if (id != null) {
            store.updateCredential(id, draft, key, password)
            id
        } else {
            store.addCredential(draft, key, password)
        }
        reload()
        saved
    }.await()

    fun delete(credential: Credential) {
        store.deleteCredential(credential.id)
        reload()
    }

    /** The hosts logging in with [credential]. */
    fun hostsUsing(credential: Credential): List<ULong> = store.hostsUsing(credential.id)
}

/** The name shown for the host: its own, or its address. */
val Host.title: String
    get() = name.ifEmpty { address }

/** user@address:port as the list shows it under the name. */
val Host.subtitle: String
    get() {
        var text = address
        if (user.isNotEmpty()) {
            text = "$user@$text"
        }
        if (port.toInt() != 22) {
            text += ":$port"
        }
        return text
    }

val Host.isSsh: Boolean
    get() = protocol is HostProtocol.Ssh

/**
 * Whether what was typed in the search field finds the host: in its name, address or user,
 * ignoring case, as on the desktop.
 */
fun Host.matches(query: String): Boolean {
    val query = query.trim().lowercase()
    return query.isEmpty() || listOf(name, address, user).any { it.lowercase().contains(query) }
}

/** `user · kind`, as the desktop sums a credential up. */
val Credential.summary: String
    get() = "$user · ${kind.label}"

val CredentialKind.label: String
    get() = when (this) {
        CredentialKind.PASSWORD -> Words.get(R.string.credential_kind_password)
        CredentialKind.KEY -> Words.get(R.string.credential_kind_key)
        CredentialKind.AGENT -> "SSH Agent"
    }
