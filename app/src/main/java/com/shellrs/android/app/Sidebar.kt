package com.shellrs.android.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.attention
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Tooltip
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import com.shellrs.core.Attention

/**
 * The sidebar of a wide window: its pages, as an admin console's menu, each the narrow window's tab
 * of the same name (and the credentials, which a narrow one keeps in its settings); what sync waits
 * for below them. With their names, or as a [Rail]. As iOS's `Sidebar`.
 */
@Composable
fun Sidebar(model: AppModel) {
    when (model.sidebar) {
        SidebarSize.FULL -> Column(
            Modifier.pane(AppLayout.SIDEBAR.dp).padding(horizontal = Space.x12).padding(bottom = Space.x16),
            verticalArrangement = Arrangement.spacedBy(Space.x4),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = Dimens.header).padding(start = Space.x8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                Logo(28.dp)
                Text("ShellRS", style = Type.panelTitle, color = Theme.colors.text, maxLines = 1, modifier = Modifier.weight(1f))
                IconAction(
                    Lucide.PANEL_LEFT_CLOSE,
                    stringResource(R.string.sidebar_collapse),
                    { model.expandSidebar(false) },
                    size = Dimens.icon,
                )
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(Space.x4),
            ) {
                AppTab.entries.forEach { Page(model, it) }
            }
            // Where a narrow window would ask: a wide one usually has a terminal open, typed into.
            model.sync.attention?.let { SyncBanner(model, it) }
        }
        SidebarSize.RAIL -> Rail(model)
        SidebarSize.HIDDEN -> {}
    }
}

/** The pages' icons alone, to leave a terminal the room: the logo opens the sidebar in full. */
@Composable
private fun Rail(model: AppModel) {
    Column(
        Modifier.pane(AppLayout.RAIL.dp).verticalScroll(rememberScrollState()).padding(bottom = Space.x16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.x6),
    ) {
        val expand = stringResource(R.string.sidebar_expand)
        Tooltip(expand) {
            Box(
                Modifier
                    .semantics { contentDescription = expand }
                    .pressable { model.expandSidebar(true) }
                    .size(48.dp, Dimens.header),
                contentAlignment = Alignment.Center,
            ) { Logo(30.dp) }
        }
        Column(
            Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Space.x6),
        ) {
            for (tab in AppTab.entries) {
                val here = model.tab == tab
                val name = stringResource(tab.label)
                Tooltip(name) {
                    Box(
                        Modifier
                            .then(if (here) Modifier.background(Theme.colors.selected, RoundedCornerShape(Radius.md)) else Modifier)
                            .semantics { contentDescription = name }
                            .tab(model, tab)
                            .size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        TabGlyph(tab, here, model.news(tab))
                        if (here) {
                            Cursor(Modifier.align(Alignment.CenterEnd).offset(x = (-6).dp), height = 14)
                        }
                    }
                }
            }
        }
    }
}

/** What both are on: the window's edge to edge, what is in them clear of the system's bars. */
@Composable
private fun Modifier.pane(width: Dp): Modifier = background(Theme.colors.chrome)
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
    .width(width)
    .fillMaxHeight()

@Composable
private fun Page(model: AppModel, tab: AppTab) {
    val colors = Theme.colors
    val here = model.tab == tab
    val news = model.news(tab)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (here) Modifier.background(colors.selected, RoundedCornerShape(Radius.md)) else Modifier)
            .tab(model, tab)
            .heightIn(min = Dimens.rowCompact)
            .padding(horizontal = Space.x12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        LucideIcon(tab.icon, null, tint = if (here) colors.text else colors.textSoft, weight = if (here) Weight.STRONG else Weight.NORMAL)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
            Text(
                stringResource(tab.label),
                style = if (here) Type.button else Type.body,
                color = if (here) colors.text else colors.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (here) {
                Cursor()
            }
        }
        if (news.count > 0) {
            Text("${news.count}", style = Type.data, color = colors.textMuted)
        } else if (news.waits) {
            LucideIcon(Lucide.CIRCLE_ALERT, null, size = Dimens.iconSm, tint = colors.warn, weight = Weight.STRONG)
        }
    }
}

/** The app's icon, [size] square. */
@Composable
private fun Logo(size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(colorResource(R.color.ic_launcher_background)),
        contentAlignment = Alignment.Center,
    ) {
        // The launcher's layer has a third more around it than shows.
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(size * 1.5f))
    }
}

/** What sync waits for the user to settle, at the sidebar's foot: 处理… opens the sync page on it. */
@Composable
private fun SyncBanner(model: AppModel, attention: Attention) {
    val colors = Theme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.bg, RoundedCornerShape(Radius.lg))
            .border(1.dp, colors.line, RoundedCornerShape(Radius.lg))
            .padding(Space.x12),
        verticalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.x8)) {
            LucideIcon(Lucide.TRIANGLE_ALERT, null, Modifier.padding(top = 1.dp), size = 18.dp, tint = colors.warn, weight = Weight.STRONG)
            Text(Describe.attention(attention), style = Type.note, color = colors.text)
        }
        ActionButton(stringResource(R.string.sync_notice_review), model::reviewSync, Modifier.fillMaxWidth(), ButtonKind.SECONDARY)
    }
}
