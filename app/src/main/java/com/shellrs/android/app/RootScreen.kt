package com.shellrs.android.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.credentials.CredentialListScreen
import com.shellrs.android.hosts.HostListScreen
import com.shellrs.android.terminal.SessionsScreen
import com.shellrs.android.terminal.TerminalScreen

/** The app's tabs, with the terminal shown over them. */
@Composable
fun RootScreen(model: AppModel, settings: LocalSettings) {
    val tabs = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    TabItem(model, AppTab.HOSTS, R.string.tab_hosts, Icons.Outlined.Dns)
                    TabItem(model, AppTab.TERMINALS, R.string.tab_terminals, Icons.Outlined.Terminal, model.sessions.size)
                    TabItem(model, AppTab.CREDENTIALS, R.string.tab_credentials, Icons.Outlined.Key)
                    TabItem(model, AppTab.SETTINGS, R.string.tab_settings, Icons.Outlined.Settings)
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                // Each tab keeps what it showed while another is in front, as iOS's tabs do.
                tabs.SaveableStateProvider(model.tab) {
                    when (model.tab) {
                        AppTab.HOSTS -> HostListScreen(model)
                        AppTab.TERMINALS -> SessionsScreen(model)
                        AppTab.CREDENTIALS -> CredentialListScreen(model)
                        AppTab.SETTINGS -> SettingsScreen(model)
                    }
                }
            }
        }
        model.shownSession?.let { session ->
            BackHandler { model.shownSession = null }
            TerminalScreen(model, session)
        }
    }
    AskForNotifications(model, settings)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(
    model: AppModel,
    tab: AppTab,
    label: Int,
    icon: ImageVector,
    badge: Int = 0,
) {
    NavigationBarItem(
        selected = model.tab == tab,
        onClick = { model.tab = tab },
        label = { Text(stringResource(label)) },
        icon = {
            BadgedBox(badge = { if (badge > 0) Badge { Text("$badge") } }) {
                Icon(icon, contentDescription = null)
            }
        },
    )
}

/**
 * Asks once, when the first terminal connects, to show the notification that keeps the app
 * connected in the background; declined, the terminals connect all the same.
 */
@Composable
private fun AskForNotifications(model: AppModel, settings: LocalSettings) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val connecting = model.sessions.isNotEmpty()
    LaunchedEffect(connecting) {
        if (connecting && !settings.askedForNotifications) {
            settings.askedForNotifications = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
