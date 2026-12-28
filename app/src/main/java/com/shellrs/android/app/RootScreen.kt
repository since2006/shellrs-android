package com.shellrs.android.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.shellrs.android.R
import com.shellrs.android.credentials.CredentialListScreen
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.attention
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.Theme
import com.shellrs.android.hosts.HostListScreen
import com.shellrs.android.status.StatusScreen
import com.shellrs.android.terminal.OpenTerminalDialog
import com.shellrs.android.terminal.SessionsScreen
import com.shellrs.android.terminal.TerminalScreen
import com.shellrs.android.terminal.TerminalWorkspace
import kotlinx.coroutines.launch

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
        // By the density read here: a new one alone, the system's display size, leaves the constraints as they were.
        val measured = with(LocalDensity.current) { AppLayout(constraints.maxWidth.toDp().value, constraints.maxHeight.toDp().value) }
        SideEffect {
            if (model.layout != measured) {
                model.updateLayout(measured)
            }
        }
        val wide = model.isWide
        // A wide window shows its terminal on the terminals' page; a narrow one's covers the pages, which
        // then take no keyboard and are not read out.
        val session = model.shownSession
        val terminal = !wide && model.terminalShown && session != null
        Scaffold(
            modifier = if (terminal) Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {} else Modifier,
            bottomBar = {
                if (model.tabsShown) {
                    TabBar(model)
                }
            },
            containerColor = Theme.colors.bg,
            // Each page keeps clear of the system's bars by itself, its background under them.
            contentWindowInsets = WindowInsets(0),
        ) { padding ->
            Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
                if (wide && model.sidebar != SidebarSize.HIDDEN) {
                    Sidebar(model)
                    Box(Modifier.width(AppLayout.DIVIDER.dp).fillMaxHeight().background(Theme.colors.line))
                }
                val sides = if (wide && model.sidebar != SidebarSize.HIDDEN) WindowInsetsSides.End else WindowInsetsSides.Horizontal
                Box(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(sides))) {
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
        if (terminal) {
            BackHandler { model.hideTerminal() }
            TerminalScreen(model, session)
        }
        BarIcons(dark = Theme.colors.isDark || terminal)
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
 * The status and navigation bars' icons, light over what is dark under them: the pages in
 * their dark appearance, or the terminal's black. Said again whenever it changes, since the window is not made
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
    val later = { sync.notice = null }
    QuestionDialog(
        stringResource(R.string.sync_notice_title),
        Describe.attention(notice),
        listOf(
            DialogAnswer(stringResource(R.string.sync_notice_later), ButtonKind.SECONDARY, later),
            DialogAnswer(stringResource(R.string.sync_notice_review), ButtonKind.PRIMARY) {
                later()
                model.reviewSync()
            },
        ),
        later,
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
