package com.shellrs.android.credentials

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.DetailPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.ListAndDetail
import com.shellrs.android.app.OnTabAgain
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.app.Words
import com.shellrs.android.app.copyText
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.deletingCredential
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ActionRow
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.FactRow
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.Hint
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.IconMenu
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuActions
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.PageHeader
import com.shellrs.android.design.PressRow
import com.shellrs.android.design.Radius
import com.shellrs.android.design.RowAction
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.SearchField
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.pressable
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.label
import com.shellrs.android.hosts.login
import com.shellrs.android.hosts.summary
import com.shellrs.android.hosts.title
import com.shellrs.android.tools.NothingFound
import com.shellrs.core.Credential
import com.shellrs.core.CredentialKind
import com.shellrs.core.SavedSecret
import kotlinx.coroutines.launch

/** What 凭据 keeps while other pages show: the one a wide window has the details of, once one is chosen, and the form open. */
class CredentialsPage {
    var chosen by mutableStateOf<ULong?>(null)
    val forms = FormSlot()
}

/** What can be done with a credential. */
private class CredentialActions(
    /** A tap on the row: its form, or on a wide window its details. */
    val open: (Credential) -> Unit,
    val edit: (Credential) -> Unit,
    val copyPublicKey: (Credential) -> Unit,
    /** Asks first. */
    val delete: (Credential) -> Unit,
    val new: (generate: Boolean) -> Unit,
)

/**
 * 凭据: the saved credentials, a username with a password or a private key that several hosts
 * share. A tap edits one; a wide window shows what it is beside the list, or in its place where the
 * two do not fit. Over a narrow window's settings, it goes back to them with [onBack].
 */
@Composable
fun CredentialListScreen(model: AppModel, onBack: (() -> Unit)? = null) {
    val hosts = model.hosts
    val page = model.credentialsPage
    val forms = page.forms
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Credential?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val needsPassphrase = stringResource(R.string.credentials_needs_passphrase)

    val edit = { credential: Credential -> forms.open(CredentialForm(model, CredentialSubject.Edit(credential))) }
    val actions = CredentialActions(
        open = { if (model.isWide) forms.leave { page.chosen = it.id } else edit(it) },
        edit = edit,
        copyPublicKey = { credential ->
            scope.launch {
                val key = hosts.store.publicKey(credential.id)
                if (key != null) copyText(context, key) else failure = needsPassphrase
            }
        },
        delete = { deleting = it },
        new = { generate -> forms.open(CredentialForm(model, CredentialSubject.New(generate))) },
    )

    val form = forms.form as? CredentialForm
    val picked = page.chosen?.let(hosts::credential)
    val listWidth = model.listBesideDetail
    val beside = if (listWidth != null) picked ?: hosts.credentials.firstOrNull() else null
    val over = if (listWidth == null && model.isWide) picked else null
    val back = { page.chosen = null }
    val detail: (@Composable () -> Unit)? = when {
        form != null -> {
            {
                key(form) {
                    CredentialEditor(model, forms, form, if (model.isWide) FormPlace.PANE else FormPlace.PAGE) { page.chosen = it }
                }
            }
        }
        over != null -> {
            {
                BackHandler(onBack = back)
                CredentialDetail(model, over, actions, back)
            }
        }
        beside != null -> { { CredentialDetail(model, beside, actions, onBack = null) } }
        else -> null
    }
    ListAndDetail(listWidth, detail) {
        val shown = if (form != null) form.credential?.id else beside?.id
        CredentialColumn(model, actions, query, { query = it }, shown, onBack)
    }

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

/** The list with its title, 新建 and search. */
@Composable
private fun CredentialColumn(
    model: AppModel,
    actions: CredentialActions,
    query: String,
    onQuery: (String) -> Unit,
    /** The one whose details are beside the list. */
    shown: ULong?,
    onBack: (() -> Unit)?,
) {
    val all = model.hosts.credentials
    val found = all.filter { it.matches(query) }
    val list = rememberLazyListState()
    OnTabAgain(model) { list.animateScrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        PageHeader(
            stringResource(R.string.tab_credentials),
            pane = onBack == null,
            under = onBack != null,
            lead = onBack?.let { { IconAction(Lucide.ARROW_LEFT, stringResource(R.string.back), it) } },
        ) {
            IconMenu(Lucide.PLUS, stringResource(R.string.hosts_new), size = Dimens.iconLg) { dismiss ->
                MenuAction(stringResource(R.string.credentials_new_menu), Lucide.KEY_ROUND) {
                    dismiss()
                    actions.new(false)
                }
                MenuAction(stringResource(R.string.credentials_generate_menu), Lucide.DICES) {
                    dismiss()
                    actions.new(true)
                }
            }
        }
        if (all.isEmpty()) {
            EmptyPage(
                stringResource(R.string.credentials_empty_title),
                icon = Lucide.KEY_ROUND,
                text = stringResource(R.string.credentials_empty_body),
            ) { ActionButton(stringResource(R.string.credentials_new), { actions.new(false) }) }
            return@Column
        }
        SearchField(
            query,
            stringResource(R.string.credentials_search),
            stringResource(R.string.hosts_clear_search),
            onQuery,
            Modifier.padding(horizontal = Space.x16, vertical = Space.x4),
        )
        val focus = LocalFocusManager.current
        BackHandler(query.isNotEmpty()) {
            onQuery("")
            focus.clearFocus()
        }
        ScrollEdge(list.canScrollBackward)
        if (found.isEmpty()) {
            NothingFound(query) { onQuery("") }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize().imePadding(), state = list, contentPadding = PaddingValues(horizontal = Space.x8, vertical = Space.x8)) {
            items(found, key = { it.id.toLong() }) { credential ->
                CredentialRow(credential, model.hosts.hostsUsing(credential).size, credential.id == shown, actions)
            }
            item(key = "foot") {
                Hint(stringResource(R.string.settings_credentials_note), Modifier.padding(horizontal = Space.x12, vertical = Space.x12))
                PageFoot(0.dp)
            }
        }
    }
}

/** A credential: what it is, who logs in with it and on how many hosts. Held, or swept aside to delete, for the rest. */
@Composable
private fun CredentialRow(credential: Credential, users: Int, here: Boolean, actions: CredentialActions) {
    val colors = Theme.colors
    var menu by remember { mutableStateOf(false) }
    SwipeRow({ actions.delete(credential) }, onStart = { actions.edit(credential) }, modifier = Modifier.clip(RoundedCornerShape(Radius.md))) {
        HoldBox {
            Row(
                Modifier
                    .fillMaxWidth()
                    .semantics { selected = here }
                    .pressable(resting = if (here || menu) colors.selected else Color.Unspecified, onHold = { menu = true }) { actions.open(credential) }
                    .heightIn(min = Dimens.row)
                    .padding(horizontal = Space.x12, vertical = Space.x6),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                LucideIcon(credential.kind.icon, null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
                        Text(
                            credential.name,
                            Modifier.weight(1f, fill = false),
                            style = Type.item,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (here) {
                            Cursor()
                        }
                    }
                    Text(credential.summary, style = Type.note, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (users > 0) {
                    Text(pluralStringResource(R.plurals.credential_hosts, users, users), style = Type.note, color = colors.textMuted)
                }
            }
            HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuActions(
                    listOfNotNull(
                        RowAction(stringResource(R.string.credentials_edit_menu), Lucide.PENCIL) { actions.edit(credential) },
                        RowAction(stringResource(R.string.public_key_copy), Lucide.COPY) { actions.copyPublicKey(credential) }
                            .takeIf { credential.kind == CredentialKind.KEY },
                        RowAction(stringResource(R.string.delete), Lucide.TRASH, danger = true) { actions.delete(credential) },
                    ),
                ) { menu = false }
            }
        }
    }
}

/** What a credential is, beside the list on a wide window: the login, its public key, and the hosts that use it. */
@Composable
private fun CredentialDetail(model: AppModel, credential: Credential, actions: CredentialActions, onBack: (() -> Unit)?) {
    var secret by remember(credential) { mutableStateOf<String?>(null) }
    var publicKey by remember(credential) { mutableStateOf<String?>(null) }
    LaunchedEffect(credential) {
        // Only whether there is one: it is shown in the form.
        val kept = when (credential.kind) {
            CredentialKind.PASSWORD -> model.hosts.savedSecret(SavedSecret.CredentialPassword(credential.id))
            CredentialKind.KEY -> model.hosts.savedSecret(SavedSecret.Passphrase(credential.id))
            CredentialKind.AGENT -> null
        }
        secret = Words.get(if (kept.isNullOrEmpty()) R.string.credential_not_saved else R.string.credential_saved)
        if (credential.kind == CredentialKind.KEY) {
            publicKey = model.hosts.store.publicKey(credential.id)
        }
    }
    DetailPage(
        credential.name,
        note = stringResource(
            when (credential.kind) {
                CredentialKind.PASSWORD -> R.string.credential_about_password
                CredentialKind.KEY -> R.string.credential_about_key
                CredentialKind.AGENT -> R.string.credential_about_agent
            },
        ),
        of = credential.id,
        onBack = onBack,
        actions = { ActionButton(stringResource(R.string.edit), { actions.edit(credential) }, kind = ButtonKind.SECONDARY) },
    ) {
        FormSection(stringResource(R.string.host_login)) {
            CardColumn {
                FactRow(stringResource(R.string.host_user), credential.user, mono = true)
                algorithm(publicKey)?.let {
                    CardLine()
                    FactRow(stringResource(R.string.credential_algorithm), it)
                }
                secret?.takeIf { credential.kind != CredentialKind.AGENT }?.let {
                    CardLine()
                    FactRow(stringResource(if (credential.kind == CredentialKind.KEY) R.string.credential_passphrase else R.string.host_password), it)
                }
            }
        }
        publicKey?.let {
            FormSection(stringResource(R.string.credential_public_key), stringResource(R.string.credential_public_key_note)) { PublicKey(it) }
        }
        val users = model.hosts.hostsUsing(credential).mapNotNull(model.hosts::host)
        if (users.isNotEmpty()) {
            FormSection(stringResource(R.string.credential_users, users.size)) {
                CardColumn {
                    users.forEachIndexed { index, host ->
                        if (index > 0) {
                            CardLine()
                        }
                        PressRow({ model.showHost(host) }) {
                            HostMark(host, size = 28.dp)
                            Text(host.title, Modifier.weight(1f), style = Type.body, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(host.login, style = Type.data, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        CardColumn { ActionRow(stringResource(R.string.credential_delete), danger = true) { actions.delete(credential) } }
    }
}

/** What kind of key a line of authorized_keys is of, as people call it; null for one of no name here. */
private fun algorithm(publicKey: String?): String? = when (publicKey?.substringBefore(' ')) {
    "ssh-ed25519" -> "Ed25519"
    "ssh-rsa" -> "RSA"
    "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521" -> "ECDSA"
    else -> null
}

private val CredentialKind.icon: Lucide
    get() = when (this) {
        CredentialKind.PASSWORD -> Lucide.LOCK
        CredentialKind.KEY -> Lucide.KEY_ROUND
        CredentialKind.AGENT -> Lucide.ID_CARD
    }

/**
 * Whether what was typed in the search field finds the credential: in its name, user or kind,
 * ignoring case, as on the desktop.
 */
fun Credential.matches(query: String): Boolean {
    val query = query.trim().lowercase()
    return query.isEmpty() || listOf(name, user, kind.label).any { it.lowercase().contains(query) }
}
