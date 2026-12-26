package com.shellrs.android.credentials

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SearchBar
import com.shellrs.android.app.SidebarButton
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.app.copyText
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.deletingCredential
import com.shellrs.android.hosts.label
import com.shellrs.android.hosts.summary
import com.shellrs.core.Credential
import com.shellrs.core.CredentialKind
import kotlinx.coroutines.launch

/**
 * 凭据: the saved credentials, a username with a password or a private key that several hosts
 * share. Tap one to edit it. Over the settings, it goes back to them with [onBack].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CredentialListScreen(model: AppModel, onBack: (() -> Unit)? = null) {
    val hosts = model.hosts
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var searchShown by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CredentialSubject?>(null) }
    var deleting by remember { mutableStateOf<Credential?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val needsPassphrase = stringResource(R.string.credentials_needs_passphrase)
    val shown = hosts.credentials.filter { it.matches(query) }

    fun copyPublicKey(credential: Credential) {
        scope.launch {
            val key = hosts.store.publicKey(credential.id)
            if (key != null) {
                copyText(context, key)
            } else {
                failure = needsPassphrase
            }
        }
    }

    Scaffold(
        topBar = {
            if (searchShown) {
                SearchBar(query, stringResource(R.string.credentials_search), onQuery = { query = it }, onClose = {
                    query = ""
                    searchShown = false
                })
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.tab_credentials)) },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                            }
                        } else {
                            SidebarButton(model)
                        }
                    },
                    actions = {
                        IconButton(onClick = { searchShown = true }) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.credentials_search))
                        }
                        Box {
                            IconButton(onClick = { adding = true }) {
                                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.hosts_new))
                            }
                            DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                                MenuItem(R.string.credentials_new_menu, Icons.Outlined.Key) {
                                    adding = false
                                    editing = CredentialSubject.New(generate = false)
                                }
                                MenuItem(R.string.credentials_generate_menu, Icons.Outlined.AutoAwesome) {
                                    adding = false
                                    editing = CredentialSubject.New(generate = true)
                                }
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                hosts.credentials.isEmpty() -> EmptyState(
                    Icons.Outlined.Key,
                    stringResource(R.string.credentials_empty_title),
                    body = stringResource(R.string.credentials_empty_body),
                    action = {
                        Button(onClick = { editing = CredentialSubject.New(generate = false) }) {
                            Text(stringResource(R.string.credentials_new))
                        }
                    },
                )
                shown.isEmpty() -> EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.hosts_no_results, query.trim()))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.id.toLong() }) { credential ->
                        CredentialButton(
                            credential,
                            users = hosts.hostsUsing(credential).size,
                            onEdit = { editing = CredentialSubject.Edit(credential) },
                            onCopyPublicKey = { copyPublicKey(credential) },
                            onDelete = { deleting = credential },
                        )
                    }
                }
            }
        }
    }

    editing?.let { CredentialEditor(model, it) { editing = null } }
    deleting?.let { credential ->
        ConfirmDialog(
            title = stringResource(R.string.delete_named, credential.name),
            message = Describe.deletingCredential(credential, usedBy = hosts.hostsUsing(credential).size),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                try {
                    hosts.delete(credential)
                } catch (e: Exception) {
                    failure = Describe.store(e)
                }
            },
            onDismiss = { deleting = null },
        )
    }
    ProblemDialog(failure ?: hosts.problem) {
        failure = null
        hosts.problem = null
    }
}

/** A credential's row: tap to edit, swipe to delete, hold for the rest. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CredentialButton(
    credential: Credential,
    users: Int,
    onEdit: () -> Unit,
    onCopyPublicKey: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    SwipeRow(onDelete = onDelete) {
        HoldBox {
            CredentialRow(credential, users, Modifier.combinedClickable(onClick = onEdit, onLongClick = { menu = true }))
            HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuItem(R.string.credentials_edit_menu, Icons.Default.Edit) {
                    menu = false
                    onEdit()
                }
                if (credential.kind == CredentialKind.KEY) {
                    MenuItem(R.string.public_key_copy, Icons.Default.ContentCopy) {
                        menu = false
                        onCopyPublicKey()
                    }
                }
                HorizontalDivider()
                MenuItem(R.string.delete, Icons.Default.Delete, destructive = true) {
                    menu = false
                    onDelete()
                }
            }
        }
    }
}

@Composable
private fun CredentialRow(credential: Credential, users: Int, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(credential.kind.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(credential.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (users == 0) credential.summary else pluralStringResource(R.plurals.credentials_used_by, users, credential.summary, users),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val CredentialKind.icon: ImageVector
    get() = when (this) {
        CredentialKind.PASSWORD -> Icons.Outlined.Password
        CredentialKind.KEY -> Icons.Outlined.Key
        CredentialKind.AGENT -> Icons.Outlined.Badge
    }

/**
 * Whether what was typed in the search field finds the credential: in its name, user or kind,
 * ignoring case, as on the desktop.
 */
fun Credential.matches(query: String): Boolean {
    val query = query.trim().lowercase()
    return query.isEmpty() || listOf(name, user, kind.label).any { it.lowercase().contains(query) }
}
