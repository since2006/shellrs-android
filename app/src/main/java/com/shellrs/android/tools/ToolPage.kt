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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.DialogBars
import com.shellrs.android.app.SideTool
import com.shellrs.android.connections.ConnectionsPane
import com.shellrs.android.docker.DockerPane
import com.shellrs.android.gpu.GpuPane
import com.shellrs.android.history.HistoryPane
import com.shellrs.android.processes.ProcessesPane
import com.shellrs.android.services.ServicesPane
import com.shellrs.android.snippets.SnippetsPane
import com.shellrs.android.status.MonitorPane
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tmux.TmuxPane

/**
 * Whether [tool] opens beside [session]: those that read the host need it connected, or to have
 * been opened while it was; 命令片段 are kept on this device and open whatever the terminal's state.
 */
fun toolEnabled(session: TerminalSession, tool: SideTool): Boolean = when (tool) {
    SideTool.SNIPPETS -> true
    SideTool.HISTORY -> session.history != null || !session.isClosed
    SideTool.FILES -> session.files != null || !session.isClosed
    SideTool.ASSISTANT -> session.assistant != null || !session.isClosed
    SideTool.TMUX -> session.tmux != null || !session.isClosed
    SideTool.DOCKER -> session.docker != null || !session.isClosed
    SideTool.SERVICES -> session.services != null || !session.isClosed
    SideTool.PROCESSES -> session.processes != null || !session.isClosed
    SideTool.CONNECTIONS -> session.connections != null || !session.isClosed
    SideTool.MONITOR -> session.monitor != null || !session.isClosed
    SideTool.GPU -> session.gpu != null || !session.isClosed
}

/**
 * The page of a tool other than the files and AI 助手, which have their own, in [place], on the
 * app's own surface whatever the terminal's. Over the terminal it is a window of its own, as AI
 * 助手 is, which the system's back closes; beside or under it, in what it is in.
 */
@Composable
fun ToolPage(model: AppModel, session: TerminalSession, tool: SideTool, place: ToolPlace, onClose: () -> Unit) {
    if (place != ToolPlace.OVER) {
        Surface(color = MaterialTheme.colorScheme.surface) { Tool(model, session, tool, place, onClose) }
        return
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) { Tool(model, session, tool, place, onClose) }
        }
    }
}

@Composable
private fun Tool(model: AppModel, session: TerminalSession, tool: SideTool, place: ToolPlace, onClose: () -> Unit) {
    when (tool) {
        SideTool.SNIPPETS -> SnippetsPane(model, session, place, onClose)
        SideTool.HISTORY -> HistoryPane(model, session, place, onClose)
        SideTool.TMUX -> TmuxPane(session, place, onClose)
        SideTool.DOCKER -> DockerPane(session, place, onClose)
        SideTool.SERVICES -> ServicesPane(session, place, onClose)
        SideTool.PROCESSES -> ProcessesPane(session, place, onClose)
        SideTool.CONNECTIONS -> ConnectionsPane(session, place, onClose)
        SideTool.MONITOR -> MonitorPane(session, place, onClose)
        SideTool.GPU -> GpuPane(session, place, onClose)
        // Their own pages.
        SideTool.FILES, SideTool.ASSISTANT -> {}
    }
}
