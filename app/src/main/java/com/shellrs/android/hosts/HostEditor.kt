package com.shellrs.android.hosts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.FormPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.checked
import com.shellrs.android.app.wanted
import com.shellrs.android.design.ActionRow
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FieldKind
import com.shellrs.android.design.FieldPair
import com.shellrs.android.design.FloatingMenu
import com.shellrs.android.design.FormField
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.Hint
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.MenuRow
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.ReorderRows
import com.shellrs.android.design.Segments
import com.shellrs.android.design.SelectField
import com.shellrs.android.design.Space
import com.shellrs.android.design.SwitchRow
import com.shellrs.android.design.Theme
import com.shellrs.android.design.TryRow
import com.shellrs.android.design.Type
import com.shellrs.android.hosts.HostForm.Auth
import com.shellrs.android.hosts.HostForm.Field
import com.shellrs.android.hosts.HostForm.Kind
import com.shellrs.android.hosts.HostForm.RouteKind
import com.shellrs.android.terminal.PromptDialog
import com.shellrs.core.CredentialKind
import com.shellrs.core.Host
import com.shellrs.core.ProxyKind
import kotlinx.coroutines.flow.drop

/** The host form's page: a new host, or a saved one's changes; [saved] hears which it is. */
@Composable
fun HostEditor(model: AppModel, slot: FormSlot, form: HostForm, place: FormPlace, saved: (ULong) -> Unit) {
    // What was tried is not what the form holds any more.
    LaunchedEffect(form) {
        snapshotFlow { form.loginFields() }.drop(1).collect { form.test.reset() }
    }
    FormPage(
        slot,
        form,
        place,
        stringResource(if (form.host == null) R.string.host_new else R.string.host_edit),
        save = {
            form.save { id ->
                slot.close(form)
                saved(id)
            }
        },
    ) {
        Basics(model, form)
        if (form.kind == Kind.SSH) {
            FormSection(note = stringResource(R.string.host_show_on_status_note)) {
                CardColumn { SwitchRow(stringResource(R.string.host_show_on_status), form.onStatus) { form.onStatus = it } }
            }
        }
        FormSection(stringResource(R.string.host_login), named = form.kind == Kind.SSH && form.auth != Auth.CREDENTIAL) {
            when (form.kind) {
                Kind.SSH -> SshLogin(model, form)
                Kind.TELNET -> TelnetLogin(model, form)
            }
        }
        Route(model, form)
        FormSection(note = if (form.host != null) stringResource(R.string.host_open_unaffected) else null) {
            if (form.kind == Kind.SSH) {
                Test(form)
            }
        }
    }
    form.test.prompt?.let { prompt ->
        // Put away, the login is cancelled: the test with it.
        val login = listOf(form.user.trim(), form.address.trim()).filter { it.isNotEmpty() }.joinToString("@")
        key(prompt.id) { PromptDialog(login, prompt, form.test::answer) }
    }
}

@Composable
private fun Basics(model: AppModel, form: HostForm) {
    FormSection(stringResource(R.string.host_basics), named = true) {
        FormField(stringResource(R.string.field_name), form.name, { form.name = it }, placeholder = stringResource(R.string.host_name_placeholder))
        Segments(Kind.entries, form.kind, form::switch) { if (it == Kind.SSH) "SSH" else "Telnet" }
        AddressFields(
            form,
            stringResource(R.string.host_address),
            stringResource(R.string.host_address_placeholder),
            Field.ADDRESS,
            form.address,
            { form.address = it },
            Field.PORT,
            form.port,
        ) { form.port = it }
        if (form.kind == Kind.TELNET) {
            Notice(stringResource(R.string.host_telnet_desktop_only), NoticeKind.WARN)
        }
        val groups = HostTree.groupOptions(model.hosts.groups)
        SelectField(stringResource(R.string.host_group), listOf(null) + groups.map { it.id }, form.group, { form.group = it }) { id ->
            groups.firstOrNull { it.id == id }?.path ?: stringResource(R.string.host_no_group)
        }
        FormField(stringResource(R.string.host_notes), form.notes, { form.notes = it }, placeholder = stringResource(R.string.optional), lines = 2)
    }
}

/** An address and its port beside it, what is wrong with either under both: beside it a port's has no room. */
@Composable
private fun AddressFields(
    form: HostForm,
    label: String,
    placeholder: String,
    addressField: Field,
    address: String,
    onAddress: (String) -> Unit,
    portField: Field,
    port: String,
    onPort: (String) -> Unit,
) {
    val wrong = form.checks.of(addressField)
    val wrongPort = form.checks.of(portField)
    Column(verticalArrangement = Arrangement.spacedBy(Space.x6)) {
        FieldPair(first = {
            FormField(
                label, address, onAddress, Modifier.checked(form.checks, addressField),
                placeholder = placeholder, kind = FieldKind.ADDRESS, error = wrong, saysError = false,
            )
        }) {
            FormField(
                stringResource(R.string.host_port), port, onPort, Modifier.checked(form.checks, portField),
                kind = FieldKind.NUMBER, error = wrongPort, saysError = false,
            )
        }
        listOfNotNull(wrong, wrongPort).forEach { Notice(it, NoticeKind.BAD) }
    }
}

@Composable
private fun SshLogin(model: AppModel, form: HostForm) {
    if (form.auth != Auth.CREDENTIAL) {
        FormField(stringResource(R.string.host_user), form.user, { form.user = it }, placeholder = "root", kind = FieldKind.PLAIN)
    }
    Segments(listOf(Auth.PASSWORD, Auth.CREDENTIAL, Auth.NO_PASSWORD), form.auth, { form.auth = it }) {
        stringResource(
            when (it) {
                Auth.PASSWORD -> R.string.host_auth_password
                Auth.CREDENTIAL -> R.string.host_auth_credential
                Auth.NO_PASSWORD -> R.string.host_auth_no_password
            },
        )
    }
    when (form.auth) {
        Auth.PASSWORD -> FormField(
            stringResource(R.string.host_password),
            form.password,
            { form.password = it },
            placeholder = stringResource(R.string.host_password_ask),
            kind = FieldKind.SECRET,
            note = stringResource(R.string.host_password_note),
        )
        Auth.CREDENTIAL -> CredentialPicker(model, form)
        Auth.NO_PASSWORD -> Hint(stringResource(R.string.host_no_password_note))
    }
}

/**
 * A Telnet host's automatic login: the user and password, typed here or a credential's, and the
 * prompts it answers.
 */
@Composable
private fun TelnetLogin(model: AppModel, form: HostForm) {
    CardColumn {
        SwitchRow(stringResource(R.string.host_telnet_auto_login), form.auth != Auth.NO_PASSWORD) {
            form.auth = if (it) Auth.PASSWORD else Auth.NO_PASSWORD
        }
    }
    if (form.auth == Auth.NO_PASSWORD) {
        return
    }
    Segments(listOf(Auth.PASSWORD, Auth.CREDENTIAL), form.auth, { form.auth = it }) {
        stringResource(if (it == Auth.PASSWORD) R.string.host_auth_typed else R.string.host_auth_credential)
    }
    if (form.auth == Auth.PASSWORD) {
        FormField(stringResource(R.string.host_user), form.user, { form.user = it }, placeholder = stringResource(R.string.optional), kind = FieldKind.PLAIN)
        FormField(
            stringResource(R.string.host_password),
            form.password,
            { form.password = it },
            placeholder = stringResource(R.string.host_telnet_password_placeholder),
            kind = FieldKind.SECRET,
        )
    } else {
        CredentialPicker(model, form)
    }
    FormField(stringResource(R.string.host_telnet_user_prompt), form.userPrompt, { form.userPrompt = it }, placeholder = "login:", kind = FieldKind.PLAIN)
    FormField(
        stringResource(R.string.host_telnet_password_prompt),
        form.passwordPrompt,
        { form.passwordPrompt = it },
        placeholder = "Password:",
        kind = FieldKind.PLAIN,
        note = stringResource(R.string.host_telnet_prompts_note),
    )
}

/** The credential the host logs in with, and what that comes to. */
@Composable
private fun CredentialPicker(model: AppModel, form: HostForm) {
    val options = form.credentials
    val chosen = form.credential?.let(model.hosts::credential)
    SelectField(
        stringResource(R.string.host_credential),
        options.map { it.id },
        form.credential,
        { form.credential = it },
        Modifier.wanted(form.checks, Field.CREDENTIAL),
        placeholder = stringResource(R.string.host_choose_credential),
        enabled = options.isNotEmpty(),
        error = form.checks.of(Field.CREDENTIAL),
        note = when {
            chosen != null -> when (chosen.kind) {
                CredentialKind.PASSWORD -> stringResource(R.string.host_credential_password_note, chosen.user)
                CredentialKind.KEY -> stringResource(R.string.host_credential_key_note, chosen.user)
                CredentialKind.AGENT -> stringResource(R.string.agent_unreachable)
            }
            options.isEmpty() -> stringResource(if (form.kind == Kind.SSH) R.string.host_no_credentials else R.string.host_no_password_credentials)
            else -> null
        },
    ) { id -> options.firstOrNull { it.id == id }?.let { stringResource(R.string.host_credential_option, it.name, it.summary) } ?: "" }
}

@Composable
private fun Route(model: AppModel, form: HostForm) {
    FormSection(stringResource(R.string.host_route)) {
        Segments(form.routes, form.routeKind, { form.routeKind = it }) {
            stringResource(
                when (it) {
                    RouteKind.DIRECT -> R.string.host_route_direct
                    RouteKind.JUMP -> R.string.host_route_jump
                    RouteKind.PROXY -> R.string.host_route_proxy
                    RouteKind.PROXY_COMMAND -> R.string.host_route_proxy_command
                },
            )
        }
        when (form.routeKind) {
            RouteKind.DIRECT -> {}
            RouteKind.JUMP -> Jumps(model, form)
            RouteKind.PROXY_COMMAND -> FormField(
                stringResource(R.string.host_proxy_command),
                form.proxyCommand,
                { form.proxyCommand = it },
                Modifier.checked(form.checks, Field.PROXY_COMMAND),
                kind = FieldKind.PLAIN,
                mono = true,
                lines = 2,
                error = form.checks.of(Field.PROXY_COMMAND),
                note = stringResource(R.string.host_proxy_command_note),
            )
            RouteKind.PROXY -> Proxy(form)
        }
    }
}

@Composable
private fun Proxy(form: HostForm) {
    Segments(ProxyKind.entries, form.proxyKind, { form.proxyKind = it }) {
        stringResource(if (it == ProxyKind.HTTP) R.string.host_proxy_http else R.string.host_proxy_socks5)
    }
    AddressFields(
        form,
        stringResource(R.string.host_proxy_address),
        stringResource(R.string.host_proxy_address_placeholder),
        Field.PROXY_ADDRESS,
        form.proxyAddress,
        { form.proxyAddress = it },
        Field.PROXY_PORT,
        form.proxyPort,
    ) { form.proxyPort = it }
    FormField(
        stringResource(R.string.host_user),
        form.proxyUser,
        { form.proxyUser = it },
        Modifier.checked(form.checks, Field.PROXY_USER),
        placeholder = stringResource(R.string.optional),
        kind = FieldKind.PLAIN,
        error = form.checks.of(Field.PROXY_USER),
    )
    FormField(
        stringResource(R.string.host_password),
        form.proxyPassword,
        { form.proxyPassword = it },
        placeholder = stringResource(R.string.optional),
        kind = FieldKind.SECRET,
        note = stringResource(R.string.host_proxy_note),
    )
}

/** The jump hosts in order, each dragged to its place and removed, and those that can be added. */
@Composable
private fun Jumps(model: AppModel, form: HostForm) {
    val candidates = form.jumpsToAdd
    val wrong = form.checks.of(Field.JUMPS)
    Column(Modifier.wanted(form.checks, Field.JUMPS), verticalArrangement = Arrangement.spacedBy(Space.x6)) {
        CardColumn {
            ReorderRows(form.jumps.toList(), onMove = { from, to -> form.jumps.add(to, form.jumps.removeAt(from)) }) { index, id, handle ->
                JumpRow(id?.let(model.hosts::host), handle) { form.jumps.removeAt(index) }
            }
            var adding by remember { mutableStateOf(false) }
            Box {
                ActionRow(stringResource(R.string.host_add_jump), icon = Lucide.PLUS, enabled = candidates.isNotEmpty()) { adding = true }
                FloatingMenu(adding, { adding = false }) {
                    for (candidate in candidates) {
                        MenuRow(height = Dimens.row, onClick = {
                            adding = false
                            form.jumps.add(candidate.id)
                        }) {
                            HostMark(candidate, size = 28.dp)
                            HostWords(candidate.title, candidate.login, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (wrong != null) {
            Notice(wrong, NoticeKind.BAD)
        } else {
            Hint(
                stringResource(
                    when {
                        candidates.isNotEmpty() -> R.string.host_jump_note
                        form.jumps.isEmpty() -> R.string.host_no_jump_candidates
                        else -> R.string.host_all_jumps_added
                    },
                ),
            )
        }
    }
}

/** One of the jump hosts; one no longer there says so. */
@Composable
private fun JumpRow(host: Host?, handle: @Composable () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.row).padding(start = Space.x12, end = Space.x4, top = Space.x6, bottom = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        handle()
        if (host != null) {
            HostMark(host, size = 28.dp)
            HostWords(host.title, host.login, Modifier.weight(1f))
        } else {
            Text(stringResource(R.string.host_jump_deleted), Modifier.weight(1f), style = Type.body, color = Theme.colors.danger)
        }
        IconAction(Lucide.X, stringResource(R.string.remove), onRemove, size = Dimens.icon)
    }
}

@Composable
private fun HostWords(name: String, login: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.x2)) {
        Text(name, style = Type.body, color = Theme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(login, style = Type.data, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 测试连接, as the desktop's host form has it: log in with what the form holds, saving nothing. */
@Composable
private fun Test(form: HostForm) {
    val test = form.test
    TryRow(
        stringResource(R.string.host_test),
        Lucide.SQUARE_TERMINAL,
        doing = if (test.running) stringResource(R.string.sessions_connecting) else null,
        stop = stringResource(R.string.host_test_stop),
        onStop = test::stop,
        onRun = form::runTest,
    ) {
        when (val outcome = test.outcome) {
            is ConnectionTest.Outcome.Connected -> Notice(
                outcome.latency?.let { stringResource(R.string.host_test_connected_latency, it.toString()) }
                    ?: stringResource(R.string.host_test_connected),
                NoticeKind.GOOD,
            )
            is ConnectionTest.Outcome.Failed -> Notice(outcome.reason, NoticeKind.BAD, copies = true)
            null -> {}
        }
        Hint(stringResource(R.string.host_test_note))
    }
}

/** The group form's page: a new group, or a group's name and place. */
@Composable
fun GroupEditor(model: AppModel, slot: FormSlot, form: GroupForm, place: FormPlace) {
    val save = { form.save { slot.close(form) } }
    FormPage(slot, form, place, stringResource(if (form.group == null) R.string.group_new else R.string.group_rename), save) {
        FormSection {
            FormField(
                stringResource(R.string.field_name),
                form.name,
                { form.name = it },
                Modifier.checked(form.checks, GroupForm.Field.NAME),
                placeholder = stringResource(R.string.group_name_placeholder),
                error = form.checks.of(GroupForm.Field.NAME),
                onDone = save,
            )
            val groups = HostTree.groupOptions(model.hosts.groups, excluded = form.group?.id)
            SelectField(stringResource(R.string.group_parent), listOf(null) + groups.map { it.id }, form.parent, { form.parent = it }) { id ->
                groups.firstOrNull { it.id == id }?.path ?: stringResource(R.string.group_top)
            }
        }
    }
}
