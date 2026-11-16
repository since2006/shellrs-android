package com.shellrs.android.terminal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppLayout
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.EmptyState
import com.shellrs.android.files.FilesPane
import com.shellrs.android.files.FilesScreen

/**
 * A wide window's terminals' page, as a narrow window's tab: the terminals open, a tap on one
 * showing it in their place until 收起; the hosts connected lately while none is open, the page it
 * opens on. The files of the terminal shown go beside it where there is room, over the window where
 * there is not. As iOS's `TerminalWorkspace`.
 */
@Composable
fun TerminalWorkspace(model: AppModel) {
    val session = model.shownSession
    when {
        session != null && model.terminalShown -> {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    TerminalPane(model, session, filesShown = model.showsFiles, onFiles = model::toggleFiles)
                }
                if (model.showsFiles && model.layout.fitsFilesBesideTerminal) {
                    VerticalDivider()
                    Box(Modifier.width(AppLayout.FILES.dp).fillMaxHeight()) {
                        // Another terminal's are other files: opened afresh, not these updated.
                        key(session.id) { Files(model, session, beside = true) }
                    }
                }
            }
            if (model.filesCoverTerminal) {
                key(session.id) { Files(model, session, beside = false) }
            }
        }
        model.sessions.isEmpty() -> StartView(model)
        else -> SessionsScreen(model)
    }
}

/** The files of [session], on its connection; as they say it, once opened on a closed terminal, but not opened for nothing. */
@Composable
private fun Files(model: AppModel, session: TerminalSession, beside: Boolean) {
    val close = { model.showsFiles = false }
    if (session.files == null && session.isClosed) {
        if (beside) {
            EmptyState(Icons.Outlined.FolderOff, stringResource(R.string.files_disconnected), body = stringResource(R.string.files_not_connected))
        }
        return
    }
    if (beside) {
        FilesPane(model, session.openFiles(model.folders), close)
    } else {
        FilesScreen(model, session.openFiles(model.folders), close)
    }
}
