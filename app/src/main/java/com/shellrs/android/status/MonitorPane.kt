package com.shellrs.android.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.Space
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.tools.ToolSummary
import com.shellrs.android.tools.WhileConnected

/**
 * 系统监控 beside a terminal or over it, as the desktop's right sidebar has it: the sections of
 * 状态's detail page, read on the terminal's own connection.
 */
@Composable
fun MonitorPane(session: TerminalSession) {
    val monitor = session.openMonitor()
    WhileConnected(session, monitor::notConnected, monitor::watch)
    Column(Modifier.fillMaxSize()) {
        val about = listOfNotNull(
            monitor.system?.os,
            monitor.snapshot?.uptime?.let { stringResource(R.string.status_uptime_short, StatusFormat.uptime(it)) },
        )
        ToolBar(
            stringResource(R.string.tool_monitor),
            subtitle = about.takeIf { it.isNotEmpty() }?.let { { ToolSummary(it.joinToString(" · ")) } },
        )
        ToolContent(monitor.snapshot, monitor.unread, Icons.Outlined.MonitorHeart, words = { problemText(it) }) { snapshot ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = Space.x16, end = Space.x16, top = Space.x4),
                verticalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                CardColumn {
                    Box(Modifier.padding(vertical = Space.x16)) { Rings(monitor, snapshot, gap = null) }
                }
                Readings(monitor, snapshot, columns = false)
                PageFoot(Space.x12)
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
