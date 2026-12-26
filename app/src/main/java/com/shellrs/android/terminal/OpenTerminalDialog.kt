package com.shellrs.android.terminal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.hosts.title

/**
 * Asks, when a host tapped has terminals open already, whether to go to one of them or open
 * another. Over the whole window: the hosts, 状态 and a host's details all open terminals.
 */
@Composable
fun OpenTerminalDialog(model: AppModel) {
    val host = model.askingToOpen ?: return
    val open = model.sessionsOn(host)
    val dismiss = { model.askingToOpen = null }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.sessions_open_title, host.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.sessions_open_message))
                Spacer(Modifier.height(12.dp))
                open.forEachIndexed { index, session ->
                    val label = if (open.size == 1) {
                        stringResource(R.string.sessions_open_existing)
                    } else {
                        stringResource(R.string.sessions_open_numbered, "${index + 1}")
                    }
                    Choice(Icons.Outlined.Terminal, label, sessionStatus(session)) {
                        dismiss()
                        model.show(session)
                    }
                }
                Choice(Icons.Default.Add, stringResource(R.string.sessions_open_new)) {
                    dismiss()
                    model.connect(host)
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Choice(icon: ImageVector, label: String, detail: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
