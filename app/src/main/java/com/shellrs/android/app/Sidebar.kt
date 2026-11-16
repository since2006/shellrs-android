package com.shellrs.android.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.attention
import com.shellrs.core.Attention

/**
 * The sidebar of a wide window: its pages, as an admin console's menu, each the narrow window's
 * tab of the same name (and the credentials, which a narrow one keeps in its settings); what sync
 * waits for below them. As iOS's `Sidebar`.
 */
@Composable
fun Sidebar(model: AppModel) {
    Column(
        Modifier
            .width(AppLayout.SIDEBAR.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
            .padding(horizontal = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ShellRS", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = { model.setSidebarVisible(false) }) {
                Icon(Icons.AutoMirrored.Filled.MenuOpen, contentDescription = stringResource(R.string.sidebar_hide))
            }
        }
        Page(model, AppTab.STATUS, R.string.tab_status, Icons.Outlined.Speed)
        Page(model, AppTab.HOSTS, R.string.tab_hosts, Icons.Outlined.Dns)
        Page(model, AppTab.TERMINALS, R.string.tab_terminals, Icons.Outlined.Terminal, count = model.sessions.size)
        Page(model, AppTab.CREDENTIALS, R.string.tab_credentials, Icons.Outlined.Key)
        Page(model, AppTab.SETTINGS, R.string.tab_settings, Icons.Outlined.Settings, alert = model.sync.attention != null)
        Spacer(Modifier.weight(1f))
        // Where a narrow window would ask: a wide one usually has a terminal open, typed into.
        model.sync.attention?.let { SyncBanner(model, it) }
    }
}

@Composable
private fun Page(model: AppModel, tab: AppTab, label: Int, icon: ImageVector, count: Int = 0, alert: Boolean = false) {
    NavigationDrawerItem(
        label = { Text(stringResource(label)) },
        selected = model.tab == tab,
        onClick = { model.tab = tab },
        icon = { Icon(icon, contentDescription = null) },
        badge = {
            when {
                count > 0 -> Text("$count")
                alert -> Badge()
            }
        },
    )
}

/** What sync waits for the user to settle, at the sidebar's foot: 处理… opens the sync page on it. */
@Composable
private fun SyncBanner(model: AppModel, attention: Attention) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Error, contentDescription = null, tint = warningColor())
            Text(Describe.attention(attention), style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedButton(onClick = model::reviewSync) { Text(stringResource(R.string.sync_notice_review)) }
    }
}

/** On a wide window's page whose sidebar is put away: a button to show it again, in the bar's corner. Elsewhere nothing. */
@Composable
fun SidebarButton(model: AppModel) {
    if (model.isWide && !model.sidebarVisible) {
        IconButton(onClick = { model.setSidebarVisible(true) }) {
            Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.sidebar_show))
        }
    }
}
