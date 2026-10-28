package com.shellrs.android.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.EmptyState
import com.shellrs.android.hosts.HostMark
import com.shellrs.android.hosts.title

/** The terminals open: tap one to show it, swipe to close it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(model: AppModel) {
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_terminals)) }) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (model.sessions.isEmpty()) {
                EmptyState(
                    Icons.Outlined.Terminal,
                    stringResource(R.string.sessions_empty_title),
                    body = stringResource(R.string.sessions_empty_body),
                )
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
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                                }
                            },
                            onDismiss = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    model.close(session)
                                }
                            },
                        ) {
                            Surface {
                                SessionRow(session, Modifier.clickable { model.shownSession = session })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A terminal in the list: its host's mark, colored while it is online and gray otherwise. */
@Composable
private fun SessionRow(session: TerminalSession, modifier: Modifier = Modifier) {
    val state = session.state
    val status = when (state) {
        TerminalSession.State.Connecting -> stringResource(R.string.sessions_connecting)
        TerminalSession.State.Connected -> session.latency?.let {
            stringResource(R.string.sessions_connected_latency, it.toString())
        } ?: stringResource(R.string.sessions_connected)
        is TerminalSession.State.Closed -> state.reason ?: stringResource(R.string.terminal_disconnected)
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HostMark(session.host, dimmed = state != TerminalSession.State.Connected)
        Column(Modifier.weight(1f)) {
            Text(session.host.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
