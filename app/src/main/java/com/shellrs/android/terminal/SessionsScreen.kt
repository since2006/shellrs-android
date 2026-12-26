package com.shellrs.android.terminal

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.ads.AdCard
import com.shellrs.android.ads.AdPlacement
import com.shellrs.android.ads.LoadsAd
import com.shellrs.android.ads.adItem
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.SidebarButton
import com.shellrs.android.app.warningColor
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.title
import com.shellrs.core.HostOs

/** The terminals open: tap one to show it, swipe or hold it to close it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(model: AppModel) {
    LoadsAd(model.ads, AdPlacement.SESSIONS)
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_terminals)) }, navigationIcon = { SidebarButton(model) }) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (model.sessions.isEmpty()) {
                // The ad under what the page says, as on iOS.
                Column(Modifier.fillMaxSize()) {
                    EmptyState(
                        Icons.Outlined.Terminal,
                        stringResource(R.string.sessions_empty_title),
                        Modifier.weight(1f),
                        body = stringResource(R.string.sessions_empty_body),
                    )
                    AdCard(model.ads, AdPlacement.SESSIONS, Modifier.fillMaxWidth().padding(16.dp))
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(model.sessions, key = { it.id }) { session ->
                        val swipe = rememberSwipeToDismissBoxState()
                        SwipeToDismissBox(
                            state = swipe,
                            enableDismissFromStartToEnd = false,
                            backgroundContent = {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.errorContainer)
                                        .padding(horizontal = 24.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    if (session.isClosed) {
                                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                                    } else {
                                        Icon(Icons.Default.LinkOff, contentDescription = stringResource(R.string.terminal_disconnect))
                                    }
                                }
                            },
                            onDismiss = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    model.close(session)
                                }
                            },
                        ) {
                            Surface {
                                SessionButton(model, session)
                            }
                        }
                    }
                    adItem(model.ads, AdPlacement.SESSIONS)
                }
            }
        }
    }
}

/** A terminal in the list: a tap shows it, and holding it offers what the terminal's menu does. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionButton(model: AppModel, session: TerminalSession) {
    var menu by remember { mutableStateOf(false) }
    HoldBox {
        SessionRow(
            session,
            // Learned once connected, after the terminal took its copy of the host.
            model.hosts.host(session.host.id)?.os ?: session.host.os,
            Modifier.combinedClickable(onClick = { model.show(session) }, onLongClick = { menu = true }),
        )
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (session.isClosed) {
                MenuItem(R.string.terminal_reconnect, Icons.Default.Refresh) {
                    menu = false
                    session.start()
                }
                MenuItem(R.string.close, Icons.Default.Close, destructive = true) {
                    menu = false
                    model.close(session)
                }
            } else {
                // Takes it off the list too: one that ended by itself stays, to read or reconnect.
                MenuItem(R.string.terminal_disconnect, Icons.Default.LinkOff, destructive = true) {
                    menu = false
                    model.close(session)
                }
            }
        }
    }
}

/**
 * A terminal in the list: its host's mark, colored while it is online and gray otherwise, and a
 * key while its login waits for an answer.
 */
@Composable
private fun SessionRow(session: TerminalSession, os: HostOs?, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HostMark(session.host, os = os, dimmed = session.state != TerminalSession.State.Connected)
        Column(Modifier.weight(1f)) {
            Text(session.host.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                sessionStatus(session),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (session.prompt != null) {
            Icon(Icons.Filled.Key, contentDescription = stringResource(R.string.sessions_waiting), tint = warningColor())
        }
    }
}

/** How a terminal is doing, in a line. */
@Composable
fun sessionStatus(session: TerminalSession): String = when (val state = session.state) {
    TerminalSession.State.Connecting -> stringResource(R.string.sessions_connecting)
    TerminalSession.State.Connected -> session.latency?.let {
        stringResource(R.string.sessions_connected_latency, it.toString())
    } ?: stringResource(R.string.sessions_connected)
    is TerminalSession.State.Closed -> state.reason ?: stringResource(R.string.terminal_disconnected)
}
