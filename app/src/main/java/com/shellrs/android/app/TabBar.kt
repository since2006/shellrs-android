package com.shellrs.android.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable

/** What a page is called and its icon, in a narrow window's tabs and a wide one's sidebar. */
internal val AppTab.label: Int
    get() = when (this) {
        AppTab.STATUS -> R.string.tab_status
        AppTab.HOSTS -> R.string.tab_hosts
        AppTab.TERMINALS -> R.string.tab_terminals
        AppTab.CREDENTIALS -> R.string.tab_credentials
        AppTab.SETTINGS -> R.string.tab_settings
    }

internal val AppTab.icon: Lucide
    get() = when (this) {
        AppTab.STATUS -> Lucide.GAUGE
        AppTab.HOSTS -> Lucide.SERVER
        AppTab.TERMINALS -> Lucide.TERMINAL
        AppTab.CREDENTIALS -> Lucide.KEY_ROUND
        AppTab.SETTINGS -> Lucide.SETTINGS
    }

/** What a page has to say from its tab: how many terminals are open, or that something in the settings waits. */
internal class TabNews(val count: Int, val waits: Boolean)

internal fun AppModel.news(tab: AppTab): TabNews = TabNews(
    count = if (tab == AppTab.TERMINALS) sessions.size else 0,
    waits = tab == AppTab.SETTINGS && settingsAttention,
)

/**
 * The phone's four pages, at the window's foot: only under the pages themselves, not one under
 * another, nor in a wide window, which has a [Sidebar]. On a phone on its side the names stand
 * beside the icons.
 */
@Composable
fun TabBar(model: AppModel) {
    val colors = Theme.colors
    val low = model.layout.height < AppLayout.LOWEST_WIDE
    Column(Modifier.fillMaxWidth().background(colors.chrome)) {
        Box(Modifier.fillMaxWidth().background(colors.line).heightIn(min = 1.dp))
        Row(
            Modifier
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = Space.x8)
                .selectableGroup(),
        ) {
            for (tab in listOf(AppTab.STATUS, AppTab.HOSTS, AppTab.TERMINALS, AppTab.SETTINGS)) {
                val glyph = @Composable { TabGlyph(tab, model.tab == tab, model.news(tab)) }
                val name = @Composable { TabName(tab, model.tab == tab) }
                val modifier = Modifier.weight(1f).tab(model, tab)
                if (low) {
                    Row(
                        modifier.heightIn(min = Dimens.touch),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.x8, Alignment.CenterHorizontally),
                    ) {
                        glyph()
                        name()
                    }
                } else {
                    Column(
                        modifier.heightIn(min = Dimens.tabBar).padding(vertical = Space.x4),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Space.x4, Alignment.CenterVertically),
                    ) {
                        glyph()
                        name()
                    }
                }
            }
        }
    }
}

/** A page's button: shows it; the one shown already goes back to its top. TalkBack says which it is and what its badge does. */
@Composable
internal fun Modifier.tab(model: AppModel, tab: AppTab): Modifier {
    val news = model.news(tab)
    val said = when {
        news.count > 0 -> pluralStringResource(R.plurals.tab_terminals_open, news.count, news.count)
        news.waits -> stringResource(R.string.sync_summary_attention)
        else -> null
    }
    return semantics(mergeDescendants = true) {
        selected = model.tab == tab
        said?.let { stateDescription = it }
    }.pressable(role = Role.Tab) { model.choose(tab) }
}

/** A page's icon, thicker for the one shown, with its badge over the corner. */
@Composable
internal fun TabGlyph(tab: AppTab, here: Boolean, news: TabNews) {
    val colors = Theme.colors
    Box {
        LucideIcon(
            tab.icon,
            null,
            size = Dimens.iconLg,
            tint = if (here) colors.text else colors.textMuted,
            weight = if (here) Weight.STRONG else Weight.NORMAL,
        )
        val corner = Modifier.align(Alignment.TopStart)
        if (news.count > 0) {
            CountBadge(news.count, corner.offset(x = 14.dp, y = (-6).dp))
        } else if (news.waits) {
            Box(corner.offset(x = 17.dp, y = (-3).dp).size(8.dp).background(colors.warnMark, CircleShape))
        }
    }
}

@Composable
private fun TabName(tab: AppTab, here: Boolean) {
    Box {
        Text(
            stringResource(tab.label),
            style = Type.tab,
            color = if (here) Theme.colors.text else Theme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (here) {
            // Past the name, which stays in the middle.
            Cursor(Modifier.align(Alignment.CenterEnd).offset(x = 6.dp), height = 12)
        }
    }
}

/** How many, over an icon's corner; the button under it says it to TalkBack. */
@Composable
internal fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    val colors = Theme.colors
    Text(
        "$count",
        style = Type.badge,
        color = colors.onAccent,
        maxLines = 1,
        modifier = modifier
            .clearAndSetSemantics {}
            .background(colors.accent, CircleShape)
            .widthIn(min = 18.dp)
            .padding(horizontal = 5.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/** Scrolls a page's list to its top when its tab is tapped again. */
@Composable
internal fun OnTabAgain(model: AppModel, toTop: suspend () -> Unit) {
    val tapped = model.tabAgain
    val before = remember { tapped }
    LaunchedEffect(tapped) {
        if (tapped != before) {
            toTop()
        }
    }
}
