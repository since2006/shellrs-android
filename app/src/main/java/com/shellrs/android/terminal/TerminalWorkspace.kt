package com.shellrs.android.terminal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.SideTool
import com.shellrs.android.assistant.AssistantPane
import com.shellrs.android.assistant.AssistantScreen
import com.shellrs.android.app.EmptyState
import com.shellrs.android.files.FilesPane
import com.shellrs.android.files.FilesScreen
import com.shellrs.android.tools.ToolPage
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.ToolStrip
import com.shellrs.android.tools.toolEnabled

/**
 * A wide window's terminals' page, as a narrow window's tab: the terminals open, a tap on one
 * showing it in their place until 收起; the hosts connected lately while none is open, the page it
 * opens on. The tool of the terminal shown goes beside it where there is room, under the row of
 * tools as the desktop's right sidebar has them; where there is not, 命令片段 and 历史命令 go under
 * it as on a phone, and the others over the window. As iOS's `TerminalWorkspace`.
 */
@Composable
fun TerminalWorkspace(model: AppModel) {
    val session = model.shownSession
    when {
        session != null && model.terminalShown -> {
            val tool = model.sideTool
            val close = { model.sideTool = null }
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    TerminalPane(
                        model,
                        session,
                        shown = tool,
                        onTool = model::toggle,
                        onSideTools = if (model.sideToolsFitBeside) model::toggleSideTools else null,
                        docked = tool?.takeIf { model.sideToolDocked }?.let { docked ->
                            { key(session.id) { ToolPage(model, session, docked, ToolPlace.DOCKED, close) } }
                        },
                    )
                }
                if (tool != null && model.sideToolBeside) {
                    VerticalDivider()
                    Column(
                        Modifier
                            .width(tool.width.dp)
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)),
                    ) {
                        ToolStrip(model.sideToolsShown, tool, onSelect = { model.sideTool = it }) { toolEnabled(session, it) }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            // Another terminal's are other files and another conversation: opened afresh, not these updated.
                            key(session.id) { Tool(model, session, tool, beside = true) }
                        }
                    }
                }
            }
            if (tool != null && model.sideToolCoversTerminal) {
                key(session.id) { Tool(model, session, tool, beside = false) }
            }
        }
        model.sessions.isEmpty() -> StartView(model)
        else -> SessionsScreen(model)
    }
}

/** What shows beside [session], or over the window: one of its tools. */
@Composable
private fun Tool(model: AppModel, session: TerminalSession, tool: SideTool, beside: Boolean) {
    val close = { model.sideTool = null }
    when (tool) {
        SideTool.FILES -> Files(model, session, beside)
        SideTool.ASSISTANT -> {
            if (beside) AssistantPane(model, session, close) else AssistantScreen(model, session, close)
        }
        SideTool.SNIPPETS, SideTool.HISTORY ->
            ToolPage(model, session, tool, if (beside) ToolPlace.BESIDE else ToolPlace.OVER, close)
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
