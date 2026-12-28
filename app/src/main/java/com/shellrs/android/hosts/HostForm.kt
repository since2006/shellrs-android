package com.shellrs.android.hosts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.FormChecks
import com.shellrs.android.app.OpenForm
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.core.Credential
import com.shellrs.core.CredentialKind
import com.shellrs.core.Group
import com.shellrs.core.GroupDraft
import com.shellrs.core.Host
import com.shellrs.core.HostAuth
import com.shellrs.core.HostDraft
import com.shellrs.core.HostProblem
import com.shellrs.core.HostProtocol
import com.shellrs.core.HostProxy
import com.shellrs.core.HostRoute
import com.shellrs.core.ProxyKind
import com.shellrs.core.SavedSecret
import com.shellrs.core.SecretChange
import com.shellrs.core.StoreException
import kotlinx.coroutines.launch

/** What the host form is for. */
sealed interface HostSubject {
    /** In the group given, or at the top. */
    data class New(val group: ULong?) : HostSubject

    data class Edit(val host: Host) : HostSubject
}

/** The host form: a new host, or a saved one's changes, as typed so far. */
class HostForm(private val model: AppModel, subject: HostSubject) : OpenForm() {
    enum class Kind { SSH, TELNET }

    /** How the host logs in. A Telnet host's automatic login is off with [NO_PASSWORD]. */
    enum class Auth { PASSWORD, NO_PASSWORD, CREDENTIAL }

    /** A proxy command is the desktop's: a phone keeps one a host has, and offers none to a host without. */
    enum class RouteKind { DIRECT, JUMP, PROXY, PROXY_COMMAND }

    /** What can be wrong, in the order of the page. */
    enum class Field { ADDRESS, PORT, CREDENTIAL, JUMPS, PROXY_ADDRESS, PROXY_PORT, PROXY_USER, PROXY_COMMAND }

    /** The one edited; null for a new one. */
    val host = (subject as? HostSubject.Edit)?.host

    var name by mutableStateOf(host?.name ?: "")
    var kind by mutableStateOf(if (host?.protocol is HostProtocol.Telnet) Kind.TELNET else Kind.SSH)
        private set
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
    private var savedPassword by mutableStateOf<String?>(null)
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

    /** The routes offered: a proxy command only where the host had one when the form opened. */
    val routes = RouteKind.entries.filter { it != RouteKind.PROXY_COMMAND || host?.route is HostRoute.ProxyCommand }
    var proxyCommand by mutableStateOf((host?.route as? HostRoute.ProxyCommand)?.command ?: "")
    val jumps = mutableStateListOf<ULong?>().apply { (host?.route as? HostRoute.Jump)?.let { addAll(it.hosts) } }
    private val proxy = (host?.route as? HostRoute.Proxy)?.proxy
    var proxyKind by mutableStateOf(proxy?.kind ?: ProxyKind.SOCKS5)
    var proxyAddress by mutableStateOf(proxy?.host ?: "")
    var proxyPort by mutableStateOf(proxy?.port?.toString() ?: "")
    var proxyUser by mutableStateOf(proxy?.user ?: "")
    var proxyPassword by mutableStateOf("")
    private var savedProxyPassword by mutableStateOf<String?>(null)
    var group by mutableStateOf(host?.group ?: (subject as? HostSubject.New)?.group)
    var notes by mutableStateOf(host?.notes ?: "")

    private val wasOnStatus = host?.let(model.status::isShown) ?: false

    /** Whether 状态 shows the host: this device's own, changed once the host is saved. */
    var onStatus by mutableStateOf(wasOnStatus)

    /** 测试连接: logs in with what the form holds, saving nothing. */
    val test = ConnectionTest(model.scope)

    val checks = FormChecks(Field.entries, { it == Field.ADDRESS && address.isBlank() }, ::problem)

    private val opened = holds()

    init {
        host?.let { host ->
            model.scope.launch {
                if (host.auth is HostAuth.Password) {
                    savedPassword = model.hosts.savedSecret(SavedSecret.HostPassword(host.id))
                    // Unless something is typed by then.
                    if (password.isEmpty()) password = savedPassword ?: ""
                }
                if (host.route is HostRoute.Proxy) {
                    savedProxyPassword = model.hosts.savedSecret(SavedSecret.ProxyPassword(host.id))
                    if (proxyPassword.isEmpty()) proxyPassword = savedProxyPassword ?: ""
                }
            }
        }
    }

    private fun holds(): List<Any?> = listOf(draft(), auth, onStatus)

    override val changed: Boolean
        get() = holds() != opened || password != (savedPassword ?: "") || proxyPassword != (savedProxyPassword ?: "")

    override fun end() = test.stop()

    /** The other protocol: its usual port follows, and a credential it cannot log in with goes. */
    fun switch(to: Kind) {
        if (port == usualPort(kind)) {
            port = usualPort(to)
        }
        kind = to
        if (credential?.let(model.hosts::credential)?.let { it !in credentials } == true) {
            credential = null
        }
    }

    /** The credentials the host can log in with: a Telnet host types only a password. */
    val credentials: List<Credential>
        get() = model.hosts.credentials.filter { kind == Kind.SSH || it.kind == CredentialKind.PASSWORD }

    /** The SSH hosts the route can go through next: not this one, nor one it already goes through. */
    val jumpsToAdd: List<Host>
        get() = model.hosts.hosts.filter { it.isSsh && it.id != host?.id && it.id !in jumps }

    private val hostAuth: HostAuth
        get() = when (auth) {
            Auth.PASSWORD -> HostAuth.Password
            Auth.NO_PASSWORD -> HostAuth.NoPassword
            Auth.CREDENTIAL -> credential?.let { HostAuth.Credential(it) } ?: HostAuth.Password
        }

    private val hostRoute: HostRoute
        get() = when (routeKind) {
            RouteKind.DIRECT -> HostRoute.Direct
            RouteKind.JUMP -> HostRoute.Jump(jumps.toList())
            RouteKind.PROXY_COMMAND -> HostRoute.ProxyCommand(proxyCommand.trim())
            RouteKind.PROXY -> HostRoute.Proxy(
                HostProxy(
                    kind = proxyKind,
                    host = proxyAddress.trim(),
                    port = number(proxyPort),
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
        port = number(port),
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

    private fun problem(field: Field): String? {
        val proxied = routeKind == RouteKind.PROXY
        val problem = when (field) {
            Field.ADDRESS -> HostProblem.ADDRESS.takeIf { address.isBlank() }
            Field.PORT -> HostProblem.PORT.takeIf { number(port) == NO_PORT }
            Field.CREDENTIAL -> return Words.get(R.string.host_choose_credential).takeIf { auth == Auth.CREDENTIAL && credential == null }
            Field.JUMPS -> when {
                routeKind != RouteKind.JUMP -> null
                jumps.isEmpty() -> HostProblem.NO_JUMP_HOSTS
                jumps.any { it == null || model.hosts.host(it) == null } -> HostProblem.DELETED_JUMP_HOST
                else -> null
            }
            Field.PROXY_ADDRESS -> HostProblem.PROXY_ADDRESS.takeIf { proxied && proxyAddress.isBlank() }
            Field.PROXY_PORT -> HostProblem.PROXY_PORT.takeIf { proxied && number(proxyPort) == NO_PORT }
            Field.PROXY_USER -> return Words.get(R.string.host_proxy_user_needed).takeIf { proxied && proxyUser.isBlank() && proxyPassword.isNotEmpty() }
            Field.PROXY_COMMAND -> HostProblem.PROXY_COMMAND.takeIf { routeKind == RouteKind.PROXY_COMMAND && proxyCommand.isBlank() }
        }
        return problem?.let(Describe::host)
    }

    fun runTest() {
        if (checks.pass()) {
            test.run(model.core, host?.id, draft(), password.takeIf { auth == Auth.PASSWORD && it.isNotEmpty() })
        }
    }

    /** Saves the host, and then tells [done] which it is. */
    fun save(done: (ULong) -> Unit) {
        if (!checks.pass()) {
            return
        }
        attempt(model.scope, Words.get(R.string.cannot_save), Describe::store) {
            val id = model.hosts.save(
                host?.id,
                draft(),
                password = change(password, savedPassword, auth == Auth.PASSWORD),
                proxyPassword = change(proxyPassword, savedProxyPassword, routeKind == RouteKind.PROXY && proxyUser.isNotBlank()),
            )
            if (onStatus != wasOnStatus) {
                model.hosts.host(id)?.let { model.status.setShown(onStatus && it.isSsh, it) }
            }
            done(id)
        }
    }

    private companion object {
        val NO_PORT: UShort = 0u

        fun usualPort(kind: Kind): String = if (kind == Kind.SSH) "22" else "23"

        fun number(port: String): UShort = port.trim().toUShortOrNull() ?: NO_PORT

        /** What saving does to a password the form showed as [saved]: an empty one is asked for at each connection. */
        fun change(typed: String, saved: String?, applies: Boolean): SecretChange = when {
            !applies || typed == (saved ?: "") -> SecretChange.Keep
            typed.isEmpty() -> SecretChange.Clear
            else -> SecretChange.Set(typed)
        }
    }
}

/** What the group form is for. */
sealed interface GroupSubject {
    /** In the group given, or at the top. */
    data class New(val parent: ULong?) : GroupSubject

    data class Edit(val group: Group) : GroupSubject
}

/** The group form: a new group, or a group's name and place. */
class GroupForm(private val model: AppModel, subject: GroupSubject) : OpenForm() {
    enum class Field { NAME }

    val group = (subject as? GroupSubject.Edit)?.group
    var name by mutableStateOf(group?.name ?: "")
    var parent by mutableStateOf(group?.parent ?: (subject as? GroupSubject.New)?.parent)
    private val opened = draft()
    val checks = FormChecks(Field.entries, { name.isBlank() }) { Describe.store(StoreException.GroupName()).takeIf { name.isBlank() } }

    private fun draft() = GroupDraft(name.trim(), parent)

    override val changed: Boolean
        get() = draft() != opened

    fun save(done: () -> Unit) {
        if (!checks.pass()) {
            return
        }
        try {
            model.hosts.saveGroup(group?.id, draft())
            done()
        } catch (e: Exception) {
            trouble = Trouble(Words.get(R.string.cannot_save), Describe.store(e))
        }
    }
}
