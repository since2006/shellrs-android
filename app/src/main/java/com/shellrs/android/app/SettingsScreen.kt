package com.shellrs.android.app

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.shellrs.android.BuildConfig
import com.shellrs.android.R
import com.shellrs.android.assistant.AssistantSettingsScreen
import com.shellrs.android.credentials.CredentialListScreen
import com.shellrs.android.sync.SyncModel
import com.shellrs.android.sync.SyncScreen
import com.shellrs.android.tools.icon
import com.shellrs.android.tools.label
import com.shellrs.android.tools.summary
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The settings: the credentials, sync, AI 助手, the terminal's text size, and what the app is. The
 * credentials, sync and AI 助手 pages open over them. 开源许可 is no longer listed, as on iOS since
 * 1.0; its page (about/LicensesScreen.kt) and list are kept.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(model: AppModel) {
    if (model.showingSync) {
        BackHandler { model.showingSync = false }
        SyncScreen(model) { model.showingSync = false }
        return
    }
    if (model.showingAssistant) {
        BackHandler { model.showingAssistant = false }
        AssistantSettingsScreen(model) { model.showingAssistant = false }
        return
    }
    if (model.showingSideTools) {
        BackHandler { model.showingSideTools = false }
        SideToolsScreen(model) { model.showingSideTools = false }
        return
    }
    if (model.showingCredentials) {
        BackHandler { model.showingCredentials = false }
        CredentialListScreen(model, onBack = { model.showingCredentials = false })
        return
    }
    val context = LocalContext.current
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_settings)) }, navigationIcon = { SidebarButton(model) }) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            // Shared by several hosts: a group of their own, first. A wide window has them in its sidebar.
            if (!model.isWide) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.tab_credentials)) },
                    leadingContent = { Icon(Icons.Outlined.Key, contentDescription = null) },
                    trailingContent = {
                        val count = model.hosts.credentials.size
                        if (count > 0) {
                            Text("$count")
                        }
                    },
                    modifier = Modifier.clickable { model.showingCredentials = true },
                )
                Footer(stringResource(R.string.settings_credentials_note))
                HorizontalDivider(Modifier.padding(top = 8.dp))
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.sync_title)) },
                leadingContent = { Icon(Icons.Outlined.CloudSync, contentDescription = null) },
                trailingContent = { SyncSummary(model.sync) },
                modifier = Modifier.clickable { model.showingSync = true },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.assistant_title)) },
                leadingContent = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                trailingContent = {
                    Text(stringResource(if (model.assistant.enabled) R.string.assistant_settings_on else R.string.assistant_settings_off))
                },
                modifier = Modifier.clickable { model.showingAssistant = true },
            )
            HorizontalDivider()
            SettingsHeader(stringResource(R.string.settings_terminal))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_font_size)) },
                supportingContent = { Text(stringResource(R.string.settings_font_size_value, model.fontSize.toInt())) },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = model::smallerText,
                            enabled = model.fontSize > AppModel.FONT_SIZES.start,
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.settings_smaller))
                        }
                        IconButton(
                            onClick = model::biggerText,
                            enabled = model.fontSize < AppModel.FONT_SIZES.endInclusive,
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.settings_bigger))
                        }
                    }
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.side_tools_title)) },
                supportingContent = {
                    Text(model.sideToolsShown.map { stringResource(it.label) }.joinToString(stringResource(R.string.list_separator)))
                },
                modifier = Modifier.clickable { model.showingSideTools = true },
            )
            HorizontalDivider()
            SettingsHeader(stringResource(R.string.settings_about))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_version)) },
                trailingContent = { Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") },
            )
            // The copy from shellrs.com: checking for a newer one.
            model.updates?.SettingsItem()
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_website)) },
                trailingContent = { Text("shellrs.com") },
                modifier = Modifier.clickable {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, WEBSITE.toUri())) }
                },
            )
        }
    }
}

/**
 * 设置 › 侧栏功能: which tools a terminal offers and in what order, as the desktop's setting of
 * the same name; this device's own, not synced.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SideToolsScreen(model: AppModel, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.side_tools_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (!model.sideToolsAreDefault) {
                        TextButton(onClick = model::resetSideTools) { Text(stringResource(R.string.side_tools_reset)) }
                    }
                },
            )
        },
    ) { padding ->
        val tools = model.orderedSideTools
        val listState = rememberLazyListState()
        val reorder = rememberReorderableLazyListState(listState) { from, to ->
            // By key: the description above them counts in the list's indices.
            val order = model.orderedSideTools
            val moving = order.firstOrNull { it.key == from.key } ?: return@rememberReorderableLazyListState
            val index = order.indexOfFirst { it.key == to.key }
            if (index >= 0) {
                model.moveSideTool(moving, index)
            }
        }
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding),
            state = listState,
        ) {
            item { Footer(stringResource(R.string.side_tools_description)) }
            itemsIndexed(tools, key = { _, tool -> tool.key }) { index, tool ->
                ReorderableItem(reorder, key = tool.key) { isDragging ->
                    SideToolRow(model, tool, index, tools.lastIndex, isDragging)
                }
            }
        }
    }
}

/**
 * A tool in 侧栏功能: held anywhere, or taken by its handle, it is dragged to its place. TalkBack
 * can't drag: it has 上移 and 下移 among the row's actions.
 */
@Composable
private fun ReorderableCollectionItemScope.SideToolRow(model: AppModel, tool: SideTool, index: Int, last: Int, isDragging: Boolean) {
    val haptics = LocalHapticFeedback.current
    val pickedUp: (Offset) -> Unit = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    Surface(tonalElevation = if (isDragging) 4.dp else 0.dp, shadowElevation = if (isDragging) 4.dp else 0.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ListItem(
                headlineContent = { Text(stringResource(tool.label)) },
                supportingContent = { Text(stringResource(tool.summary)) },
                leadingContent = { Icon(tool.icon(false), contentDescription = null) },
                // The surface under it shows it lifted.
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier
                    .weight(1f)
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
                    },
            )
            Switch(checked = model.isSideToolShown(tool), onCheckedChange = { model.setSideToolShown(tool, it) })
            Icon(
                Icons.Default.DragHandle,
                contentDescription = stringResource(R.string.hosts_drag),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .draggableHandle(onDragStarted = pickedUp)
                    .padding(12.dp),
            )
        }
    }
}

/** Sync in a word, beside its row. */
@Composable
private fun SyncSummary(sync: SyncModel) {
    when {
        sync.attention != null -> Icon(
            Icons.Filled.Error,
            contentDescription = stringResource(R.string.sync_summary_attention),
            tint = warningColor(),
        )
        sync.location == null -> Text(stringResource(R.string.sync_summary_off))
        sync.syncing -> Text(stringResource(R.string.sync_syncing))
        sync.phase is SyncModel.Phase.Failed -> Text(stringResource(R.string.sync_failed), color = MaterialTheme.colorScheme.error)
        else -> Text(stringResource(R.string.sync_summary_on))
    }
}

@Composable
fun SettingsHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

private const val WEBSITE = "https://shellrs.com"
