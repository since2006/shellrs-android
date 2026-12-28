package com.shellrs.android.hosts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.PANE_CONTENT
import com.shellrs.android.app.Words
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ActionRow
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.FactRow
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.PageHeader
import com.shellrs.android.design.PressRow
import com.shellrs.android.design.SectionTitle
import com.shellrs.android.design.Space
import com.shellrs.android.design.SwitchRow
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.largeText
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.terminal.sessionStatus
import com.shellrs.core.Host
import com.shellrs.core.HostAuth
import com.shellrs.core.HostRoute
import com.shellrs.core.ProxyKind
import com.shellrs.core.TreeNode

/**
 * What a host is, beside the list on a wide window: the terminals open on it, how it is reached and
 * logged in to, and what can be done with it. In place of the list where the two do not fit, with
 * [onBack] to it.
 */
@Composable
internal fun HostDetail(model: AppModel, host: Host, actions: HostActions, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) {
    Column(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
        if (onBack != null) {
            PageHeader("", under = true, lead = { IconAction(Lucide.ARROW_LEFT, stringResource(R.string.back), onBack) })
        }
        // Another host's is read from its top.
        key(host.id) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = PANE_CONTENT)
                        .padding(start = Space.x32, end = Space.x32, top = if (onBack != null) Space.x4 else Space.x12),
                    verticalArrangement = Arrangement.spacedBy(Space.x20),
                ) {
                    Facts(model, host, actions)
                    PageFoot(Space.x12)
                }
            }
        }
    }
}

@Composable
private fun Facts(model: AppModel, host: Host, actions: HostActions) {
    Heading(host, actions)
    val sessions = model.sessionsOn(host)
    if (sessions.isNotEmpty()) {
        Section(R.string.hosts_open) {
            sessions.forEachIndexed { index, session ->
                if (index > 0) {
                    CardLine()
                }
                OpenTerminal(if (sessions.size == 1) host.title else "${host.title} ${index + 1}", session) { model.show(session) }
            }
        }
    }
    Section(R.string.hosts_connection) {
        FactRow(stringResource(R.string.host_address), host.address, mono = true)
        CardLine()
        FactRow(stringResource(R.string.host_port), host.port.toString(), mono = true)
        if (host.user.isNotEmpty()) {
            CardLine()
            FactRow(stringResource(R.string.host_user), host.user, mono = true)
        }
        CardLine()
        FactRow(stringResource(R.string.host_auth), authSummary(host.auth) { model.hosts.credential(it)?.name })
        CardLine()
        FactRow(stringResource(R.string.host_route), routeSummary(host.route) { model.hosts.host(it)?.title })
    }
    Section(R.string.hosts_other) {
        val group = host.group?.let { id -> HostTree.groupOptions(model.hosts.groups).firstOrNull { it.id == id }?.path }
        FactRow(stringResource(R.string.host_group), group ?: stringResource(R.string.host_no_group))
        if (host.isSsh) {
            CardLine()
            SwitchRow(stringResource(R.string.host_show_on_status), model.status.isShown(host)) { model.status.setShown(it, host) }
        }
        CardLine()
        FactRow(stringResource(R.string.host_notes), host.notes.ifEmpty { "—" })
    }
    CardColumn {
        ActionRow(stringResource(R.string.hosts_duplicate)) { actions.duplicate(host) }
        CardLine()
        ActionRow(stringResource(R.string.hosts_delete_host_menu), danger = true) { actions.delete(TreeNode.Host(host.id)) }
    }
}

/** The host's mark and name, and the two things most done with it. */
@Composable
private fun Heading(host: Host, actions: HostActions) {
    val name = @Composable { modifier: Modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x16)) {
            HostMark(host, size = 52.dp)
            Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                Text(
                    host.title,
                    style = Type.paneTitle,
                    color = Theme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(host.login, style = Type.code, color = Theme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val buttons = @Composable {
        ActionButton(stringResource(R.string.edit), { actions.edit(host) }, kind = ButtonKind.SECONDARY)
        ActionButton(stringResource(R.string.hosts_connect), { actions.connect(host) }, icon = Lucide.SQUARE_TERMINAL)
    }
    BoxWithConstraints {
        // Beside each other they would leave the name a few letters.
        if (largeText() || maxWidth < 440.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.x12)) {
                name(Modifier)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.x8), verticalArrangement = Arrangement.spacedBy(Space.x8)) { buttons() }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
                name(Modifier.weight(1f))
                buttons()
            }
        }
    }
}

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(stringResource(title))
        CardColumn { content() }
    }
}

/** A terminal open on the host: a tap goes to it. */
@Composable
private fun OpenTerminal(name: String, session: TerminalSession, onClick: () -> Unit) {
    val colors = Theme.colors
    PressRow(onClick) {
        LucideIcon(Lucide.TERMINAL, null, tint = if (session.isClosed) colors.textMuted else colors.accent, weight = Weight.STRONG)
        Text(name, style = Type.body, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        val latency = session.latency
        if (!session.isClosed && latency != null) {
            Text("$latency ms", style = Type.data, color = colors.accent)
        } else {
            Text(
                if (session.isClosed) stringResource(R.string.terminal_disconnected) else sessionStatus(session),
                style = Type.note,
                color = if (session.isClosed) colors.warn else colors.textMuted,
                maxLines = 1,
            )
        }
        LucideIcon(Lucide.CHEVRON_RIGHT, null, size = 18.dp, tint = colors.textMuted, weight = Weight.STRONG)
    }
}

/** How a host logs in, in a line: 使用凭据 · 部署密钥. [credential] names one. */
internal fun authSummary(auth: HostAuth, credential: (ULong) -> String?): String = when (auth) {
    is HostAuth.Password -> Words.get(R.string.host_auth_password)
    is HostAuth.NoPassword -> Words.get(R.string.host_auth_no_password)
    is HostAuth.Credential -> listOfNotNull(Words.get(R.string.host_auth_credential), credential(auth.id)).joinToString(" · ")
}

/** How a host is reached, in a line: SSH 跳板 · 网关. [host] names a jump host. */
internal fun routeSummary(route: HostRoute, host: (ULong) -> String?): String = when (route) {
    is HostRoute.Direct -> Words.get(R.string.host_route_direct)
    is HostRoute.Jump -> Words.get(R.string.host_route_jump) + " · " +
        route.hosts.joinToString(" → ") { id -> id?.let(host) ?: Words.get(R.string.host_jump_deleted) }
    is HostRoute.Proxy -> {
        val kind = when (route.proxy.kind) {
            ProxyKind.HTTP -> R.string.host_proxy_http
            ProxyKind.SOCKS5 -> R.string.host_proxy_socks5
        }
        "${Words.get(kind)} · ${route.proxy.host}:${route.proxy.port}"
    }
    is HostRoute.ProxyCommand -> "${Words.get(R.string.host_route_proxy_command)} · ${route.command}"
}
