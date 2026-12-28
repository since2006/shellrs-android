package com.shellrs.android.app

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.shellrs.android.BuildConfig
import com.shellrs.android.R
import com.shellrs.android.assistant.AssistantSettingsScreen
import com.shellrs.android.credentials.CredentialListScreen
import com.shellrs.android.design.ActionRow
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FactRow
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.Hint
import com.shellrs.android.design.LinkRow
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.PageHeader
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.Segments
import com.shellrs.android.design.Space
import com.shellrs.android.design.StepperRow
import com.shellrs.android.design.Theme
import com.shellrs.android.design.ToggleMark
import com.shellrs.android.design.Type
import com.shellrs.android.design.cardPart
import com.shellrs.android.design.pressable
import com.shellrs.android.sync.SyncModel
import com.shellrs.android.sync.SyncScreen
import com.shellrs.android.tools.icon
import com.shellrs.android.tools.label
import com.shellrs.android.tools.summary
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * 设置: how the app looks, the terminal's text size and tools, the credentials, sync and AI 助手, and
 * what the app is. A wide window lists them, with the page of the one chosen beside the list or in
 * its place; a narrow one has the short ones on the settings themselves and opens the others over
 * them. 开源许可 is not listed, as on iOS since 1.0; its page (about/LicensesScreen.kt) is kept.
 */
@Composable
fun SettingsScreen(model: AppModel) {
    val wide = model.isWide
    val beside = if (wide) model.listBesideDetail else null
    val route = model.settingsRoute ?: if (beside != null) SettingsRoute.APPEARANCE else null
    val pages = rememberSaveableStateHolder()
    // Beside the list there is nothing to go back to.
    val back: (() -> Unit)? = if (beside != null) {
        null
    } else {
        {
            model.settingsForms.leave {
                route?.let { pages.removeState(it) }
                model.settingsRoute = null
            }
        }
    }
    val scroll = rememberScrollState()
    OnTabAgain(model) { scroll.animateScrollTo(0) }
    val form = model.settingsForms.form
    val detail: (@Composable () -> Unit)? = route?.let {
        {
            BackHandler(back != null && form == null) { back?.invoke() }
            // Another one is another page; a form over it leaves it where it was read.
            key(it) {
                when (it) {
                    SettingsRoute.APPEARANCE -> DetailPage(stringResource(R.string.settings_appearance), onBack = back) {
                        FormSection(note = stringResource(R.string.settings_appearance_note)) { AppearanceChoice(model) }
                    }
                    SettingsRoute.TERMINAL -> DetailPage(stringResource(R.string.settings_terminal), onBack = back) {
                        CardColumn { FontSize(model) }
                    }
                    SettingsRoute.SIDE_TOOLS -> SideToolsPage(model, wide, back)
                    SettingsRoute.CREDENTIALS -> CredentialListScreen(model, onBack = back)
                    SettingsRoute.SYNC -> SyncScreen(model, pages, back)
                    SettingsRoute.ASSISTANT -> AssistantSettingsScreen(model, pages, back)
                    SettingsRoute.ABOUT -> DetailPage(stringResource(R.string.settings_about), onBack = back) { About(model) }
                }
            }
        }
    }
    ListAndDetail(beside, detail) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(stringResource(R.string.tab_settings), pane = true)
            ScrollEdge(scroll.canScrollBackward)
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                if (wide) Places(model, route) else Everything(model)
                PageFoot(Space.x16)
            }
        }
    }
}

// A narrow window's

@Composable
private fun Everything(model: AppModel) {
    Column(Modifier.padding(horizontal = Space.x16, vertical = Space.x4), verticalArrangement = Arrangement.spacedBy(Space.x20)) {
        FormSection(stringResource(R.string.settings_appearance)) { AppearanceChoice(model) }
        FormSection(stringResource(R.string.settings_terminal)) {
            CardColumn {
                FontSize(model, Lucide.TERMINAL)
                CardLine()
                Place(model, SettingsRoute.SIDE_TOOLS)
            }
        }
        FormSection(stringResource(R.string.settings_data)) {
            CardColumn {
                Place(model, SettingsRoute.CREDENTIALS)
                CardLine()
                Place(model, SettingsRoute.SYNC)
                CardLine()
                Place(model, SettingsRoute.ASSISTANT)
            }
        }
        FormSection(stringResource(R.string.settings_about)) { About(model) }
    }
}

/** The way to a page of the settings, with how it stands. */
@Composable
private fun Place(model: AppModel, route: SettingsRoute) {
    LinkRow(
        stringResource(route.title),
        { model.openSettings(route) },
        icon = route.icon,
        tail = { Standing(model, route) },
    )
}

// A wide window's

@Composable
private fun Places(model: AppModel, here: SettingsRoute?) {
    val colors = Theme.colors
    Column(
        Modifier.padding(horizontal = Space.x12, vertical = Space.x4).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        for (route in SettingsRoute.entries) {
            if (route == SettingsRoute.CREDENTIALS) {
                continue
            }
            val chosen = route == here
            Row(
                Modifier
                    .fillMaxWidth()
                    .semantics { selected = chosen }
                    .pressable(resting = if (chosen) colors.selected else Color.Unspecified) { model.openSettings(route) }
                    .heightIn(min = Dimens.rowSetting)
                    .padding(horizontal = Space.x12, vertical = Space.x6),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                LucideIcon(route.icon, null, tint = if (chosen) colors.text else colors.textSoft)
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
                    Text(
                        stringResource(route.title),
                        Modifier.weight(1f, fill = false),
                        style = if (chosen) Type.button else Type.body,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (chosen) {
                        Cursor()
                    }
                }
                Standing(model, route)
            }
        }
    }
}

@get:StringRes
private val SettingsRoute.title: Int
    get() = when (this) {
        SettingsRoute.APPEARANCE -> R.string.settings_appearance
        SettingsRoute.TERMINAL -> R.string.settings_terminal
        SettingsRoute.SIDE_TOOLS -> R.string.side_tools_title
        SettingsRoute.CREDENTIALS -> R.string.tab_credentials
        SettingsRoute.SYNC -> R.string.sync_title
        SettingsRoute.ASSISTANT -> R.string.assistant_title
        SettingsRoute.ABOUT -> R.string.settings_about
    }

private val SettingsRoute.icon: Lucide
    get() = when (this) {
        SettingsRoute.APPEARANCE -> Lucide.SUN_MOON
        SettingsRoute.TERMINAL -> Lucide.TERMINAL
        SettingsRoute.SIDE_TOOLS -> Lucide.WRENCH
        SettingsRoute.CREDENTIALS -> Lucide.KEY_ROUND
        SettingsRoute.SYNC -> Lucide.CLOUD_SYNC
        SettingsRoute.ASSISTANT -> Lucide.BOT_MESSAGE_SQUARE
        SettingsRoute.ABOUT -> Lucide.INFO
    }

/** How what a page sets stands, in a word at the end of its row. */
@Composable
private fun Standing(model: AppModel, route: SettingsRoute) {
    val said = when (route) {
        SettingsRoute.APPEARANCE -> model.appearance.label()
        SettingsRoute.TERMINAL -> stringResource(R.string.settings_font_size_value, model.fontSize.toInt())
        SettingsRoute.SIDE_TOOLS -> model.sideToolsShown.size.let { pluralStringResource(R.plurals.side_tools_count, it, it) }
        SettingsRoute.CREDENTIALS -> model.hosts.credentials.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.credentials_count, it, it) }
        SettingsRoute.SYNC -> return SyncStanding(model.sync)
        SettingsRoute.ASSISTANT -> stringResource(if (model.assistant.enabled) R.string.assistant_settings_on else R.string.assistant_settings_off)
        SettingsRoute.ABOUT -> {
            if (model.updates?.attention == true) {
                return Waiting(stringResource(R.string.settings_new_version), Theme.colors.accent)
            }
            BuildConfig.VERSION_NAME
        }
    }
    if (said != null) {
        Text(said, style = Type.body, color = Theme.colors.textMuted, maxLines = 1)
    }
}

/** Sync in a word. */
@Composable
private fun SyncStanding(sync: SyncModel) {
    when {
        sync.attention != null -> Waiting(stringResource(R.string.sync_summary_attention), Theme.colors.warn)
        sync.location != null && !sync.syncing && sync.phase is SyncModel.Phase.Failed ->
            Text(stringResource(R.string.sync_failed), style = Type.body, color = Theme.colors.danger, maxLines = 1)
        else -> Text(
            stringResource(
                when {
                    sync.location == null -> R.string.sync_summary_off
                    sync.syncing -> R.string.sync_syncing
                    else -> R.string.sync_summary_on
                },
            ),
            style = Type.body,
            color = Theme.colors.textMuted,
            maxLines = 1,
        )
    }
}

/** Something on the page waits for the user. */
@Composable
private fun Waiting(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, style = Type.body, color = Theme.colors.text, maxLines = 1)
    }
}

// What they set

@Composable
private fun Appearance.label(): String = stringResource(
    when (this) {
        Appearance.SYSTEM -> R.string.settings_appearance_system
        Appearance.LIGHT -> R.string.settings_appearance_light
        Appearance.DARK -> R.string.settings_appearance_dark
    },
)

@Composable
private fun AppearanceChoice(model: AppModel) {
    Segments(Appearance.entries, model.appearance, { model.appearance = it }) { it.label() }
}

@Composable
private fun FontSize(model: AppModel, icon: Lucide? = null) {
    StepperRow(
        stringResource(R.string.settings_font_size),
        stringResource(R.string.settings_font_size_value, model.fontSize.toInt()),
        stringResource(R.string.settings_smaller),
        model::smallerText.takeIf { model.fontSize > AppModel.FONT_SIZES.start },
        stringResource(R.string.settings_bigger),
        model::biggerText.takeIf { model.fontSize < AppModel.FONT_SIZES.endInclusive },
        icon,
    )
}

@Composable
private fun About(model: AppModel) {
    val context = LocalContext.current
    val open = { url: String ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
        Unit
    }
    CardColumn {
        FactRow(stringResource(R.string.settings_version), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", mono = true)
        // The copy from shellrs.com: checking for a newer one.
        model.updates?.let {
            CardLine()
            it.SettingsItem()
        }
        CardLine()
        LinkRow(stringResource(R.string.settings_website), { open(WEBSITE) }, value = "shellrs.com", out = true)
        CardLine()
        LinkRow(stringResource(R.string.settings_source), { open(SOURCE) }, value = "GitHub", out = true)
    }
}

private const val WEBSITE = "https://shellrs.com"
private const val SOURCE = "https://github.com/since2006/shellrs-android"

// 侧栏功能

/**
 * 设置 › 侧栏功能: which tools a terminal offers and in what order, as the desktop's setting of
 * the same name; this device's own, not synced.
 */
@Composable
private fun SideToolsPage(model: AppModel, wide: Boolean, onBack: (() -> Unit)?) {
    val tools = model.orderedSideTools
    val list = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        // By key: what is above them counts in the list's indices.
        val order = model.orderedSideTools
        val moving = order.firstOrNull { it.key == from.key } ?: return@rememberReorderableLazyListState
        val index = order.indexOfFirst { it.key == to.key }
        if (index >= 0) {
            model.moveSideTool(moving, index)
        }
    }
    DetailFrame(stringResource(R.string.side_tools_title), wide, onBack, list.canScrollBackward) { sides ->
        LazyColumn(
            Modifier.widthIn(max = PANE_CONTENT).fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(start = sides, end = sides, bottom = Space.x4),
        ) {
            item(key = "title") {
                Column(Modifier.padding(top = Space.x4, bottom = Space.x16), verticalArrangement = Arrangement.spacedBy(Space.x4)) {
                    if (wide) {
                        DetailTitle(stringResource(R.string.side_tools_title))
                    }
                    Hint(stringResource(R.string.side_tools_description))
                }
            }
            itemsIndexed(tools, key = { _, tool -> tool.key }) { index, tool ->
                ReorderableItem(reorder, key = tool.key) { dragging ->
                    SideToolRow(model, tool, index, tools.lastIndex, dragging)
                }
            }
            item(key = "foot") {
                Column(Modifier.padding(top = Space.x20)) {
                    CardColumn { ActionRow(stringResource(R.string.side_tools_reset), enabled = !model.sideToolsAreDefault, onClick = model::resetSideTools) }
                    PageFoot(Space.x4)
                }
            }
        }
    }
}

/**
 * A tool in 侧栏功能, offered or not at a tap. Held anywhere, or taken by its handle, it is dragged to
 * its place; TalkBack, which cannot drag, has 上移 and 下移 among the row's actions.
 */
@Composable
private fun ReorderableCollectionItemScope.SideToolRow(model: AppModel, tool: SideTool, index: Int, last: Int, dragging: Boolean) {
    val colors = Theme.colors
    val haptics = LocalHapticFeedback.current
    val pickedUp: (Offset) -> Unit = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val shown = model.isSideToolShown(tool)
    Row(
        Modifier
            .cardPart(first = index == 0 || dragging, last = index == last || dragging, fill = if (dragging) colors.selected else colors.chrome)
            .toggleable(shown, role = Role.Switch) { model.setSideToolShown(tool, it) }
            .longPressDraggableHandle(onDragStarted = pickedUp)
            .semantics {
                customActions = buildList {
                    if (index > 0) {
                        add(CustomAccessibilityAction(moveUp) { model.moveSideTool(tool, index - 1); true })
                    }
                    if (index < last) {
                        add(CustomAccessibilityAction(moveDown) { model.moveSideTool(tool, index + 1); true })
                    }
                }
            }
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = Space.x16, end = Space.x4, top = Space.x8, bottom = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        LucideIcon(tool.icon, null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(stringResource(tool.label), style = Type.body, color = colors.text)
            Text(stringResource(tool.summary), style = Type.note, color = colors.textMuted)
        }
        ToggleMark(shown)
        Box(Modifier.draggableHandle(onDragStarted = pickedUp).size(Dimens.touch), contentAlignment = Alignment.Center) {
            LucideIcon(Lucide.GRIP_VERTICAL, null, tint = colors.textMuted)
        }
    }
}
