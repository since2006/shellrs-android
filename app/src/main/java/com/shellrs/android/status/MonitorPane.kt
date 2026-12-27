package com.shellrs.android.status

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.Space
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolCards
import com.shellrs.android.tools.ToolContent
import com.shellrs.android.tools.ToolWords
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
        // 「Ubuntu 24.04 · 运行 87 天 5 小时」.
        val about = listOfNotNull(
            monitor.system?.os,
            monitor.snapshot?.uptime?.let { stringResource(R.string.status_uptime_short, StatusFormat.uptime(it)) },
        )
        ToolBar(stringResource(R.string.tool_monitor), about.joinToString(" · "))
        ToolContent(monitor.snapshot, monitor.unread, words(), again = null) { snapshot ->
            ToolCards(Space.x12) {
                CardColumn {
                    Box(Modifier.padding(vertical = Space.x16)) { Rings(monitor, snapshot, gap = null) }
                }
                Readings(monitor, snapshot, columns = false)
            }
        }
    }
}

@Composable
private fun words() = ToolWords(
    away = stringResource(R.string.monitor_not_connected),
    missing = ToolWords.Said(Describe.unsupportedSystem(null)),
) { ToolWords.Said(Describe.unsupportedSystem(it)) }
