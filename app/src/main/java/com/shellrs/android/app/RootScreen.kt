package com.shellrs.android.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import com.shellrs.android.R
import com.shellrs.android.credentials.CredentialListScreen
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.attention
import com.shellrs.android.hosts.HostListScreen
import com.shellrs.android.status.StatusScreen
import com.shellrs.android.terminal.OpenTerminalDialog
import com.shellrs.android.terminal.SessionsScreen
import com.shellrs.android.terminal.TerminalScreen
import com.shellrs.android.terminal.TerminalWorkspace

/**
 * The window: the phone's tabs with the terminal shown over them, or, on a wide window, a sidebar of
 * pages and the page chosen beside it, as an admin console. The layout follows the window's room,
 * never the device's kind, and changes as it folds, unfolds or is resized. The page is at the same
 * place in either, so what it holds stays: the terminals, the files, a form half filled.
 */
@Composable
fun RootScreen(model: AppModel, settings: LocalSettings) {
    val tabs = rememberSaveableStateHolder()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val measured = AppLayout(maxWidth.value, maxHeight.value)
        SideEffect {
            if (model.layout != measured) {
                model.updateLayout(measured)
            }
        }
        val wide = model.isWide
        Scaffold(
            bottomBar = {
                if (!wide) {
                    NavigationBar {
                        TabItem(model, AppTab.STATUS, R.string.tab_status, Icons.Outlined.Speed)
                        TabItem(model, AppTab.HOSTS, R.string.tab_hosts, Icons.Outlined.Dns)
                        TabItem(model, AppTab.TERMINALS, R.string.tab_terminals, Icons.Outlined.Terminal, model.sessions.size)
                        TabItem(model, AppTab.SETTINGS, R.string.tab_settings, Icons.Outlined.Settings, alert = model.settingsAttention)
                    }
                }
            },
        ) { padding ->
            Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
                if (wide && model.sidebarVisible) {
                    Sidebar(model)
                    VerticalDivider()
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // Each page keeps what it showed while another is in front, as iOS's tabs do.
                    tabs.SaveableStateProvider(model.tab) {
                        when (model.tab) {
                            AppTab.STATUS -> StatusScreen(model)
                            AppTab.HOSTS -> HostListScreen(model)
                            AppTab.TERMINALS -> if (wide) TerminalWorkspace(model) else SessionsScreen(model)
                            AppTab.CREDENTIALS -> CredentialListScreen(model)
                            AppTab.SETTINGS -> SettingsScreen(model)
                        }
                    }
                }
            }
        }
        // A wide window shows its terminal on the terminals' page.
        val session = model.shownSession
        val terminal = !wide && model.terminalShown && session != null
        if (terminal) {
            BackHandler { model.hideTerminal() }
            TerminalScreen(model, session)
        }
        BarIcons(dark = isSystemInDarkTheme() || terminal)
        // A phone's terminal over the tabs: their ads would be out of sight.
        SideEffect { model.ads.covered = terminal }
    }
    OpenTerminalDialog(model)
    AskForNotifications(model, settings)
    if (!model.isWide) {
        SyncNotice(model)
    }
    model.updates?.Notice()
}

/**
 * The status and navigation bars' icons, light over what is dark under them: the system's dark
 * appearance, or the terminal's black. Said again whenever it changes, since the window is not made
 * again when the appearance changes.
 */
@Composable
private fun BarIcons(dark: Boolean) {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    SideEffect {
        window?.let {
            WindowCompat.getInsetsController(it, view).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(
    model: AppModel,
    tab: AppTab,
    label: Int,
    icon: ImageVector,
    badge: Int = 0,
    /** Something there waits for the user: a dot rather than a count. */
    alert: Boolean = false,
) {
    NavigationBarItem(
        selected = model.tab == tab,
        onClick = { model.tab = tab },
        label = { Text(stringResource(label)) },
        icon = {
            BadgedBox(
                badge = {
                    when {
                        badge > 0 -> Badge { Text("$badge") }
                        alert -> Badge()
                    }
                },
            ) {
                Icon(icon, contentDescription = null)
            }
        },
    )
}

/**
 * What sync waits for the user to settle, told once it is found, unless the sync page or a
 * terminal is in front: 处理… opens the page on it.
 */
@Composable
private fun SyncNotice(model: AppModel) {
    val sync = model.sync
    val notice = sync.notice
    if (notice == null || sync.pageShown || model.terminalShown) {
        return
    }
    AlertDialog(
        onDismissRequest = { sync.notice = null },
        title = { Text(stringResource(R.string.sync_notice_title)) },
        text = { Text(Describe.attention(notice)) },
        confirmButton = {
            TextButton(onClick = {
                sync.notice = null
                model.reviewSync()
            }) { Text(stringResource(R.string.sync_notice_review)) }
        },
        dismissButton = {
            TextButton(onClick = { sync.notice = null }) { Text(stringResource(R.string.sync_notice_later)) }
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
