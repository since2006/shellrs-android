package com.shellrs.android.tools

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.SideTool
import com.shellrs.android.history.HistoryPane
import com.shellrs.android.snippets.SnippetsPane
import com.shellrs.android.terminal.TerminalSession

/**
 * Whether [tool] opens beside [session]: those that read the host need it connected, or to have
 * been opened while it was; 命令片段 are kept on this device and open whatever the terminal's state.
 */
fun toolEnabled(session: TerminalSession, tool: SideTool): Boolean = when (tool) {
    SideTool.SNIPPETS -> true
    SideTool.HISTORY -> session.history != null || !session.isClosed
    SideTool.FILES -> session.files != null || !session.isClosed
    SideTool.ASSISTANT -> session.assistant != null || !session.isClosed
}

/**
 * The page of one of the tools that dock, 命令片段 or 历史命令, in [place], on the app's own
 * surface whatever the terminal's. Over the terminal it keeps clear of the system's bars; beside
 * or under it, what it is in does.
 */
@Composable
fun ToolPage(model: AppModel, session: TerminalSession, tool: SideTool, place: ToolPlace, onClose: () -> Unit) {
    val modifier = if (place == ToolPlace.OVER) {
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
    } else {
        Modifier.fillMaxSize()
    }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Box(modifier) {
            when (tool) {
                SideTool.SNIPPETS -> SnippetsPane(model, session, place, onClose)
                SideTool.HISTORY -> HistoryPane(model, session, place, onClose)
                // Their own pages, as before: they do not dock.
                SideTool.FILES, SideTool.ASSISTANT -> {}
            }
        }
    }
}
