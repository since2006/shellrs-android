package com.shellrs.android.tools

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.SideTool
import com.shellrs.android.assistant.AssistantPane
import com.shellrs.android.connections.ConnectionsPane
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.Lucide
import com.shellrs.android.docker.DockerPane
import com.shellrs.android.files.FilesPane
import com.shellrs.android.gpu.GpuPane
import com.shellrs.android.history.HistoryPane
import com.shellrs.android.processes.ProcessesPane
import com.shellrs.android.services.ServicesPane
import com.shellrs.android.snippets.SnippetsPane
import com.shellrs.android.status.MonitorPane
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tmux.TmuxPane

/**
 * Whether [tool] opens with [session]: those that read the host need it connected, or to have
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
 * [tool] of [session], beside its terminal or in the panel under it. [onTyped] once a tap in it left
 * a command on the shell's line, to go on with there.
 */
@Composable
fun ToolPage(model: AppModel, session: TerminalSession, tool: SideTool, onTyped: () -> Unit, onClose: () -> Unit) {
    when (tool) {
        SideTool.SNIPPETS -> SnippetsPane(model, session, onTyped)
        SideTool.HISTORY -> HistoryPane(model, session, onTyped)
        SideTool.FILES ->
            // Not opened for nothing on a terminal that closed without them.
            if (session.files == null && session.isClosed) {
                EmptyPage(
                    stringResource(R.string.files_disconnected),
                    icon = Lucide.FOLDER_X,
                    text = stringResource(R.string.files_not_connected),
                )
            } else {
                FilesPane(model, session.openFiles(model.folders), onClose)
            }
        SideTool.ASSISTANT -> AssistantPane(model, session, onClose)
        SideTool.TMUX -> TmuxPane(session, onTyped)
        SideTool.DOCKER -> DockerPane(session)
        SideTool.SERVICES -> ServicesPane(session)
        SideTool.PROCESSES -> ProcessesPane(session)
        SideTool.CONNECTIONS -> ConnectionsPane(session)
        SideTool.MONITOR -> MonitorPane(session)
        SideTool.GPU -> GpuPane(session)
    }
}
