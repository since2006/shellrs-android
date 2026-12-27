package com.shellrs.android.terminal

import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shellrs.android.app.AppLayout
import com.shellrs.android.app.AppModel
import com.shellrs.android.design.ChromeTheme
import com.shellrs.android.design.Theme
import com.shellrs.android.tools.ToolPage
import com.shellrs.android.tools.ToolStrip
import com.shellrs.android.tools.toolEnabled

/**
 * A wide window's terminals' page, as a narrow window's tab: the terminals open, a tap on one
 * showing it in their place until 收起; the hosts connected lately, the page it opens on. The tool
 * of the terminal shown goes beside it, in the app's own appearance, where there is room, under the
 * row of tools as the desktop's right sidebar has them; where there is not, under it as on a phone.
 * As iOS's `TerminalWorkspace`.
 */
@Composable
fun TerminalWorkspace(model: AppModel) {
    val session = model.shownSession
    if (session == null || !model.terminalShown) {
        SessionsScreen(model)
        return
    }
    Row(Modifier.fillMaxSize()) {
        TerminalScreen(model, session, Modifier.weight(1f), under = true)
        val tool = model.sideTool
        if (tool != null && model.sideToolBeside) {
            val close = { model.sideTool = null }
            Box(Modifier.width(AppLayout.DIVIDER.dp).fillMaxHeight().background(Theme.colors.line))
            ChromeTheme {
                Column(
                    Modifier
                        .width(tool.width.dp)
                        .fillMaxHeight()
                        .background(Theme.colors.chrome)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)),
                ) {
                    ToolStrip(model.sideToolsShown, tool, onSelect = { model.sideTool = it }) { toolEnabled(session, it) }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        // Another terminal's are other files and another conversation: opened afresh, not these updated.
                        key(session.id) { ToolPage(model, session, tool, onTyped = {}, close) }
                    }
                }
            }
        }
    }
}
