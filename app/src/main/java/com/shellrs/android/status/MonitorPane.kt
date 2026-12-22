package com.shellrs.android.status

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.describe.Describe
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolPlace
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.ToolSummary
import com.shellrs.android.tools.WhileConnected

/**
 * 系统监控 beside a terminal or over it, as the desktop's right sidebar has it: the sections of
 * 状态's detail page, read on the terminal's own connection.
 */
@Composable
fun MonitorPane(session: TerminalSession, place: ToolPlace, onClose: () -> Unit) {
    val monitor = session.openMonitor()
    WhileConnected(session, monitor::notConnected, monitor::watch)
    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.tool_monitor), place, onClose, subtitle = monitor.system?.let { { ToolSummary(it.os) } })
        ToolContent(monitor.snapshot, monitor.unread, Icons.Outlined.MonitorHeart, words = { problemText(it) }) { snapshot ->
            val sections = DetailSections(monitor)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                with(sections) { all(snapshot) }
            }
        }
    }
}

@Composable
private fun problemText(problem: ToolProblem): String = when (problem) {
    ToolProblem.NotConnected -> stringResource(R.string.monitor_not_connected)
    ToolProblem.Missing -> Describe.unsupportedSystem(null)
    is ToolProblem.Unsupported -> Describe.unsupportedSystem(problem.system)
    is ToolProblem.Failed -> problem.reason
}
