package com.shellrs.android.hosts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ChoiceField
import com.shellrs.android.design.FieldKind
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.FormSection
import com.shellrs.android.app.LabeledField
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SegmentedChoice
import com.shellrs.android.app.goodColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.terminal.PromptDialog
import com.shellrs.core.CredentialKind
import com.shellrs.core.Host
import com.shellrs.core.HostAuth
import com.shellrs.core.HostDraft
import com.shellrs.core.HostProtocol
import com.shellrs.core.HostProxy
import com.shellrs.core.HostRoute
import com.shellrs.core.ProxyKind
import com.shellrs.core.SavedSecret
import com.shellrs.core.SecretChange
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** What the host form is for. */
sealed interface HostSubject {
    /** In the group given, or at the top. */
    data class New(val group: ULong?) : HostSubject

    data class Edit(val host: Host) : HostSubject
}

private enum class Kind { SSH, TELNET }

/** How the host logs in. A Telnet host's automatic login is off with [NO_PASSWORD]. */
private enum class Auth { PASSWORD, NO_PASSWORD, CREDENTIAL }

/** A proxy command is the desktop's: a phone keeps one a host has, and offers none to a host without. */
private enum class RouteKind { DIRECT, JUMP, PROXY, PROXY_COMMAND }

/** The host form's fields, as typed so far. */
private class HostForm(host: Host?, group: ULong?) {
    var name by mutableStateOf(host?.name ?: "")
    var kind by mutableStateOf(if (host?.protocol is HostProtocol.Telnet) Kind.TELNET else Kind.SSH)
    var address by mutableStateOf(host?.address ?: "")
    var port by mutableStateOf(host?.port?.toString() ?: "22")
    var user by mutableStateOf(host?.user ?: "")
    var auth by mutableStateOf(
        when (host?.auth) {
            null, is HostAuth.Password -> Auth.PASSWORD
            is HostAuth.NoPassword -> Auth.NO_PASSWORD
            is HostAuth.Credential -> Auth.CREDENTIAL
        },
    )
    var credential by mutableStateOf((host?.auth as? HostAuth.Credential)?.id)
    var password by mutableStateOf("")

    /** The password as saved, to tell whether it was changed. */
    var savedPassword by mutableStateOf<String?>(null)
    var userPrompt by mutableStateOf((host?.protocol as? HostProtocol.Telnet)?.userPrompt ?: "")
    var passwordPrompt by mutableStateOf((host?.protocol as? HostProtocol.Telnet)?.passwordPrompt ?: "")
    var routeKind by mutableStateOf(
        when (host?.route) {
            null, is HostRoute.Direct -> RouteKind.DIRECT
            is HostRoute.Jump -> RouteKind.JUMP
            is HostRoute.Proxy -> RouteKind.PROXY
            is HostRoute.ProxyCommand -> RouteKind.PROXY_COMMAND
        },
    )

    /** Whether the host had a proxy command when the form opened: only then is it offered. */
    val hadProxyCommand = host?.route is HostRoute.ProxyCommand
    var proxyCommand by mutableStateOf((host?.route as? HostRoute.ProxyCommand)?.command ?: "")
    val jumps = mutableStateListOf<ULong?>().apply { (host?.route as? HostRoute.Jump)?.let { addAll(it.hosts) } }
    private val proxy = (host?.route as? HostRoute.Proxy)?.proxy
    var proxyKind by mutableStateOf(proxy?.kind ?: ProxyKind.SOCKS5)
    var proxyAddress by mutableStateOf(proxy?.host ?: "")
    var proxyPort by mutableStateOf(proxy?.port?.toString() ?: "")
    var proxyUser by mutableStateOf(proxy?.user ?: "")
    var proxyPassword by mutableStateOf("")
    var savedProxyPassword by mutableStateOf<String?>(null)
    var group by mutableStateOf(host?.group ?: group)
    var notes by mutableStateOf(host?.notes ?: "")

    val hostAuth: HostAuth
        get() = when (auth) {
            Auth.PASSWORD -> HostAuth.Password
            Auth.NO_PASSWORD -> HostAuth.NoPassword
            Auth.CREDENTIAL -> credential?.let { HostAuth.Credential(it) } ?: HostAuth.Password
        }

    val hostRoute: HostRoute
        get() = when (routeKind) {
            RouteKind.DIRECT -> HostRoute.Direct
            RouteKind.JUMP -> HostRoute.Jump(jumps.toList())
            RouteKind.PROXY_COMMAND -> HostRoute.ProxyCommand(proxyCommand.trim())
            RouteKind.PROXY -> HostRoute.Proxy(
                HostProxy(
                    kind = proxyKind,
                    host = proxyAddress.trim(),
                    port = proxyPort.trim().toUShortOrNull() ?: 0u,
                    user = proxyUser.trim().ifEmpty { null },
                ),
            )
        }

    fun draft() = HostDraft(
        name = name.trim(),
        protocol = when (kind) {
            Kind.SSH -> HostProtocol.Ssh
            Kind.TELNET -> HostProtocol.Telnet(userPrompt.trim(), passwordPrompt.trim())
        },
        address = address.trim(),
        port = port.trim().toUShortOrNull() ?: 0u,
        user = user.trim(),
        auth = hostAuth,
        route = hostRoute,
        group = group,
        notes = notes.trim(),
    )

    /** What the form logs in with: a change to any of it makes the last test's outcome stale. */
    fun loginFields(): List<Any?> = listOf(
        kind, address, port, user, auth, credential, password, routeKind, jumps.toList(),
        proxyKind, proxyAddress, proxyPort, proxyUser, proxyPassword,
    )

    /** The other protocol's usual port follows the switch. */
    fun switch(to: Kind) {
        if (port == defaultPort(kind).toString()) {
            port = defaultPort(to).toString()
        }
        kind = to
    }

    companion object {
        fun defaultPort(kind: Kind): Int = if (kind == Kind.SSH) 22 else 23

        /** What saving does to a password the form showed as [saved]: an empty one is asked for at each connection. */
        fun change(typed: String, saved: String?, applies: Boolean): SecretChange = when {
            !applies || typed == (saved ?: "") -> SecretChange.Keep
            typed.isEmpty() -> SecretChange.Clear
            else -> SecretChange.Set(typed)
        }
    }
}

/** The host form: a new host, or a saved one's changes. */
@Composable
fun HostEditor(model: AppModel, subject: HostSubject, onDone: () -> Unit) {
    val host = (subject as? HostSubject.Edit)?.host
    val form = remember { HostForm(host, (subject as? HostSubject.New)?.group) }
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val chooseCredential = stringResource(R.string.host_choose_credential)
    val proxyUserNeeded = stringResource(R.string.host_proxy_user_needed)
    val test = remember { ConnectionTest(model.scope) }

    /** Whether 状态 shows the host, once switched here; it says so as it did until then. */
    var showsStatus by remember { mutableStateOf<Boolean?>(null) }

    // What was tried is not what the form holds any more.
    LaunchedEffect(form) {
        snapshotFlow { form.loginFields() }.drop(1).collect { test.reset() }
    }
    DisposableEffect(test) {
        onDispose { test.stop() }
    }

    fun runTest() {
        if (form.auth == Auth.CREDENTIAL && form.credential == null) {
            test.fail(chooseCredential)
            return
        }
        test.run(
            model.core,
            host?.id,
            form.draft(),
            password = form.password.takeIf { form.auth == Auth.PASSWORD && it.isNotEmpty() },
        )
    }

    LaunchedEffect(host) {
        host ?: return@LaunchedEffect
        if (host.auth is HostAuth.Password) {
            form.savedPassword = model.hosts.savedSecret(SavedSecret.HostPassword(host.id))
            form.password = form.savedPassword ?: ""
        }
        if (host.route is HostRoute.Proxy) {
            form.savedProxyPassword = model.hosts.savedSecret(SavedSecret.ProxyPassword(host.id))
            form.proxyPassword = form.savedProxyPassword ?: ""
        }
    }

    fun save() {
        if (form.auth == Auth.CREDENTIAL && form.credential == null) {
            problem = chooseCredential
            return
        }
        if (form.routeKind == RouteKind.PROXY && form.proxyUser.isBlank() && form.proxyPassword.isNotEmpty()) {
            problem = proxyUserNeeded
            return
        }
        saving = true
        scope.launch {
            try {
                val id = model.hosts.save(
                    host?.id,
                    form.draft(),
                    password = HostForm.change(form.password, form.savedPassword, form.auth == Auth.PASSWORD),
                    proxyPassword = HostForm.change(
                        form.proxyPassword,
                        form.savedProxyPassword,
                        form.routeKind == RouteKind.PROXY && form.proxyUser.isNotBlank(),
                    ),
                )
                // This device's own, taken once the host is saved: cancelling the form changes nothing.
                showsStatus?.let { shows ->
                    model.hosts.host(id)?.let { model.status.setShown(shows && it.isSsh, it) }
                }
                onDone()
            } catch (e: Exception) {
                problem = Describe.store(e)
            } finally {
                saving = false
            }
        }
    }

    FormDialog(
        title = stringResource(if (host == null) R.string.host_new else R.string.host_edit),
        confirm = stringResource(if (host == null) R.string.create else R.string.save),
        onCancel = onDone,
        onConfirm = ::save,
        confirmEnabled = !saving,
    ) {
        LabeledField(
            stringResource(R.string.field_name),
            form.name,
            { form.name = it },
            placeholder = stringResource(R.string.host_name_placeholder),
        )
        SegmentedChoice(listOf(Kind.SSH to "SSH", Kind.TELNET to "Telnet"), form.kind) { kind ->
            form.switch(kind)
            val chosen = form.credential?.let(model.hosts::credential)
            if (kind == Kind.TELNET && chosen != null && chosen.kind != CredentialKind.PASSWORD) {
                form.credential = null
            }
        }
        LabeledField(
            stringResource(R.string.host_address),
            form.address,
            { form.address = it },
            placeholder = stringResource(R.string.host_address_placeholder),
            kind = FieldKind.ADDRESS,
        )
        LabeledField(stringResource(R.string.host_port), form.port, { form.port = it }, kind = FieldKind.NUMBER)
        if (form.kind == Kind.TELNET) {
            FormNote(stringResource(R.string.host_telnet_desktop_only))
        }
        when (form.kind) {
            Kind.SSH -> SshLogin(model, form)
            Kind.TELNET -> TelnetLogin(model, form)
        }
        Route(model, form, host)
        if (form.kind == Kind.SSH) {
            TestSection(test, ::runTest)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.host_show_on_status), modifier = Modifier.weight(1f))
                Switch(
                    checked = showsStatus ?: host?.let(model.status::isShown) ?: false,
                    onCheckedChange = { showsStatus = it },
                )
            }
            FormNote(stringResource(R.string.host_show_on_status_note))
        }
        val groups = listOf<Pair<ULong?, String>>(null to stringResource(R.string.host_no_group)) +
            HostTree.groupOptions(model.hosts.groups).map { it.id to it.path }
        ChoiceField(stringResource(R.string.host_group), groups, form.group, { form.group = it })
        LabeledField(
            stringResource(R.string.host_notes),
            form.notes,
            { form.notes = it },
            placeholder = stringResource(R.string.optional),
            singleLine = false,
            minLines = 2,
        )
        if (host != null) {
            FormNote(stringResource(R.string.host_open_unaffected))
        }
    }
    ProblemDialog(problem, title = stringResource(R.string.cannot_save)) { problem = null }
    test.prompt?.let { prompt ->
        // Put away, the login is cancelled: the test with it.
        val login = listOf(form.user.trim(), form.address.trim()).filter { it.isNotEmpty() }.joinToString("@")
        key(prompt.id) { PromptDialog(login, prompt, test::answer) }
    }
}

/** 测试连接, as the desktop's host form has it: log in with what the form holds, saving nothing. */
@Composable
private fun TestSection(test: ConnectionTest, onRun: () -> Unit) {
    if (test.running) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.sessions_connecting), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton(onClick = test::stop) { Text(stringResource(R.string.host_test_stop)) }
        }
    } else {
        OutlinedButton(onClick = onRun) {
            Icon(Icons.Outlined.NetworkCheck, contentDescription = null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.host_test))
        }
    }
    when (val outcome = test.outcome) {
        is ConnectionTest.Outcome.Connected -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = goodColor())
            Text(
                outcome.latency?.let { stringResource(R.string.host_test_connected_latency, it.toString()) }
                    ?: stringResource(R.string.host_test_connected),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        is ConnectionTest.Outcome.Failed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            // A long press selects it, to copy.
            SelectionContainer {
                Text(outcome.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        null -> Unit
    }
    FormNote(stringResource(R.string.host_test_note))
}

@Composable
private fun SshLogin(model: AppModel, form: HostForm) {
    FormSection(stringResource(R.string.host_login))
    if (form.auth != Auth.CREDENTIAL) {
        LabeledField(
            stringResource(R.string.host_user),
            form.user,
            { form.user = it },
            placeholder = "root",
            kind = FieldKind.PLAIN,
        )
    }
    ChoiceField(
        stringResource(R.string.host_auth),
        listOf(
            Auth.PASSWORD to stringResource(R.string.host_auth_password),
            Auth.CREDENTIAL to stringResource(R.string.host_auth_credential),
            Auth.NO_PASSWORD to stringResource(R.string.host_auth_no_password),
        ),
        form.auth,
        { form.auth = it },
    )
    when (form.auth) {
        Auth.PASSWORD -> {
            LabeledField(
                stringResource(R.string.host_password),
                form.password,
                { form.password = it },
                placeholder = stringResource(R.string.host_password_ask),
                kind = FieldKind.SECRET,
            )
            FormNote(stringResource(R.string.host_password_note))
        }
        Auth.CREDENTIAL -> {
            CredentialPicker(model, form)
            CredentialNote(model, form)
        }
        Auth.NO_PASSWORD -> FormNote(stringResource(R.string.host_no_password_note))
    }
}

/**
 * A Telnet host's automatic login: the user and password, typed here or a credential's, and the
 * prompts it answers.
 */
@Composable
private fun TelnetLogin(model: AppModel, form: HostForm) {
    FormSection(stringResource(R.string.host_login))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.host_telnet_auto_login), modifier = Modifier.weight(1f))
        Switch(
            checked = form.auth != Auth.NO_PASSWORD,
            onCheckedChange = { form.auth = if (it) Auth.PASSWORD else Auth.NO_PASSWORD },
        )
    }
    if (form.auth == Auth.NO_PASSWORD) {
        return
    }
    ChoiceField(
        stringResource(R.string.host_auth),
        listOf(
            Auth.PASSWORD to stringResource(R.string.host_auth_typed),
            Auth.CREDENTIAL to stringResource(R.string.host_auth_credential),
        ),
        form.auth,
        { form.auth = it },
    )
    if (form.auth == Auth.PASSWORD) {
        LabeledField(
            stringResource(R.string.host_user),
            form.user,
            { form.user = it },
            placeholder = stringResource(R.string.optional),
            kind = FieldKind.PLAIN,
        )
        LabeledField(
            stringResource(R.string.host_password),
            form.password,
            { form.password = it },
            placeholder = stringResource(R.string.host_telnet_password_placeholder),
            kind = FieldKind.SECRET,
        )
    } else {
        CredentialPicker(model, form)
        CredentialNote(model, form)
    }
    LabeledField(
        stringResource(R.string.host_telnet_user_prompt),
        form.userPrompt,
        { form.userPrompt = it },
        placeholder = "login:",
        kind = FieldKind.PLAIN,
    )
    LabeledField(
        stringResource(R.string.host_telnet_password_prompt),
        form.passwordPrompt,
        { form.passwordPrompt = it },
        placeholder = "Password:",
        kind = FieldKind.PLAIN,
    )
    FormNote(stringResource(R.string.host_telnet_prompts_note))
}

/** The credentials the host can log in with: a Telnet host types only a password. */
private fun usableCredentials(model: AppModel, form: HostForm) =
    model.hosts.credentials.filter { form.kind == Kind.SSH || it.kind == CredentialKind.PASSWORD }

@Composable
private fun CredentialPicker(model: AppModel, form: HostForm) {
    val options = usableCredentials(model, form).map {
        it.id as ULong? to stringResource(R.string.host_credential_option, it.name, it.summary)
    }
    ChoiceField(
        stringResource(R.string.host_credential),
        options,
        form.credential,
        { form.credential = it },
        placeholder = stringResource(R.string.host_choose_credential),
    )
}

@Composable
private fun CredentialNote(model: AppModel, form: HostForm) {
    val credential = form.credential?.let(model.hosts::credential)
    when {
        credential != null -> FormNote(
            when (credential.kind) {
                CredentialKind.PASSWORD -> stringResource(R.string.host_credential_password_note, credential.user)
                CredentialKind.KEY -> stringResource(R.string.host_credential_key_note, credential.user)
                CredentialKind.AGENT -> stringResource(R.string.agent_unreachable)
            },
        )
        usableCredentials(model, form).isEmpty() -> FormNote(
            stringResource(if (form.kind == Kind.SSH) R.string.host_no_credentials else R.string.host_no_password_credentials),
        )
    }
}

@Composable
private fun Route(model: AppModel, form: HostForm, host: Host?) {
    ChoiceField(
        stringResource(R.string.host_route),
        listOfNotNull(
            RouteKind.DIRECT to stringResource(R.string.host_route_direct),
            RouteKind.JUMP to stringResource(R.string.host_route_jump),
            RouteKind.PROXY to stringResource(R.string.host_route_proxy),
            (RouteKind.PROXY_COMMAND to stringResource(R.string.host_route_proxy_command)).takeIf { form.hadProxyCommand },
        ),
        form.routeKind,
        { form.routeKind = it },
    )
    when (form.routeKind) {
        RouteKind.DIRECT -> {}
        RouteKind.JUMP -> Jumps(model, form, host)
        RouteKind.PROXY_COMMAND -> {
            LabeledField(
                stringResource(R.string.host_proxy_command),
                form.proxyCommand,
                { form.proxyCommand = it },
                kind = FieldKind.PLAIN,
                singleLine = false,
            )
            FormNote(stringResource(R.string.host_proxy_command_note))
        }
        RouteKind.PROXY -> {
            SegmentedChoice(
                listOf(
                    ProxyKind.HTTP to stringResource(R.string.host_proxy_http),
                    ProxyKind.SOCKS5 to stringResource(R.string.host_proxy_socks5),
                ),
                form.proxyKind,
            ) { form.proxyKind = it }
            LabeledField(
                stringResource(R.string.host_proxy_address),
                form.proxyAddress,
                { form.proxyAddress = it },
                placeholder = stringResource(R.string.host_proxy_address_placeholder),
                kind = FieldKind.ADDRESS,
            )
            LabeledField(stringResource(R.string.host_port), form.proxyPort, { form.proxyPort = it }, kind = FieldKind.NUMBER)
            LabeledField(
                stringResource(R.string.host_user),
                form.proxyUser,
                { form.proxyUser = it },
                placeholder = stringResource(R.string.optional),
                kind = FieldKind.PLAIN,
            )
            LabeledField(
                stringResource(R.string.host_password),
                form.proxyPassword,
                { form.proxyPassword = it },
                placeholder = stringResource(R.string.optional),
                kind = FieldKind.SECRET,
            )
            FormNote(stringResource(R.string.host_proxy_note))
        }
    }
}

/** The jump hosts in order, each movable and removable, and those that can be added. */
@Composable
private fun Jumps(model: AppModel, form: HostForm, host: Host?) {
    // The SSH hosts the route can go through next: not this one, nor one it already goes through.
    val candidates = model.hosts.hosts.filter { it.isSsh && it.id != host?.id && it.id !in form.jumps }
    form.jumps.forEachIndexed { index, id ->
        val jump = id?.let(model.hosts::host)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
            Text(
                jump?.let { stringResource(R.string.host_jump_title, it.title, it.address) }
                    ?: stringResource(R.string.host_jump_deleted),
                color = if (jump == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { form.jumps.add(index - 1, form.jumps.removeAt(index)) }, enabled = index > 0) {
                Icon(Icons.Default.ArrowUpward, contentDescription = stringResource(R.string.move_up))
            }
            IconButton(
                onClick = { form.jumps.add(index + 1, form.jumps.removeAt(index)) },
                enabled = index < form.jumps.lastIndex,
            ) {
                Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.move_down))
            }
            IconButton(onClick = { form.jumps.removeAt(index) }) {
                Icon(Icons.Default.RemoveCircleOutline, contentDescription = stringResource(R.string.remove))
            }
        }
    }
    var adding by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { adding = true }, enabled = candidates.isNotEmpty()) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(stringResource(R.string.host_add_jump))
        }
        DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
            for (candidate in candidates) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.host_jump_title, candidate.title, candidate.address)) },
                    onClick = {
                        form.jumps.add(candidate.id)
                        adding = false
                    },
                )
            }
        }
    }
    FormNote(
        when {
            candidates.isNotEmpty() -> stringResource(R.string.host_jump_note)
            form.jumps.isEmpty() -> stringResource(R.string.host_no_jump_candidates)
            else -> stringResource(R.string.host_all_jumps_added)
        },
    )
}
