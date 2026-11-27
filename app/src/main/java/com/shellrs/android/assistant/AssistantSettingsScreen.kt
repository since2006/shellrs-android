package com.shellrs.android.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.Footer
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SettingsHeader
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.assistant
import com.shellrs.core.AiProvider
import com.shellrs.core.Approval

/**
 * 设置 › AI 助手, as the desktop's: 启用 AI 助手 first, then the model services (which sync), the
 * model new conversations use and 批准方式 (this device's own), and deleting every conversation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSettingsScreen(model: AppModel, onBack: () -> Unit) {
    val assistant = model.assistant
    var editing by remember { mutableStateOf<ProviderSubject?>(null) }
    var deleting by remember { mutableStateOf<AiProvider?>(null) }
    var askingFullAccess by remember { mutableStateOf(false) }
    var askingDeleteAll by remember { mutableStateOf(false) }
    var choosingModel by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.assistant_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.assistant_enabled)) },
                trailingContent = { Switch(checked = assistant.enabled, onCheckedChange = { assistant.enabled = it }) },
                modifier = Modifier.clickable { assistant.enabled = !assistant.enabled },
            )
            Footer(stringResource(R.string.assistant_enabled_note))
            HorizontalDivider(Modifier.padding(top = 8.dp))

            SettingsHeader(stringResource(R.string.assistant_providers))
            for (provider in assistant.providers) {
                key(provider.publicId) {
                    SwipeRow(onDelete = { deleting = provider }, onStart = { editing = ProviderSubject.Edit(provider) }) {
                        ListItem(
                            headlineContent = { Text(provider.name) },
                            supportingContent = { Text(provider.summary, maxLines = 2) },
                            leadingContent = { Icon(Icons.Outlined.Hub, contentDescription = null) },
                            modifier = Modifier.clickable { editing = ProviderSubject.Edit(provider) },
                        )
                    }
                }
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.assistant_new_provider), color = MaterialTheme.colorScheme.primary) },
                leadingContent = { Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                modifier = Modifier.clickable { editing = ProviderSubject.New },
            )
            Footer(
                stringResource(
                    if (assistant.providers.isEmpty()) R.string.assistant_providers_empty else R.string.assistant_providers_note,
                ),
            )

            assistant.defaultModel?.let { chosen ->
                HorizontalDivider(Modifier.padding(top = 8.dp))
                SettingsHeader(stringResource(R.string.assistant_default_model))
                Box {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.assistant_model_of, chosen.provider.name, chosen.model)) },
                        trailingContent = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                        modifier = Modifier.clickable { choosingModel = true },
                    )
                    ModelMenu(choosingModel, { choosingModel = false }, assistant.choices, chosen, assistant::setDefaultModel)
                }
                Footer(stringResource(R.string.assistant_default_model_note))
            }

            HorizontalDivider(Modifier.padding(top = 8.dp))
            SettingsHeader(stringResource(R.string.assistant_approval))
            for (approval in Approval.entries) {
                val choose = {
                    if (approval == Approval.FULL_ACCESS && assistant.approval != Approval.FULL_ACCESS) {
                        askingFullAccess = true
                    } else {
                        assistant.approval = approval
                    }
                }
                ListItem(
                    headlineContent = { Text(stringResource(approval.labelRes)) },
                    supportingContent = { Text(stringResource(approval.noteRes)) },
                    leadingContent = { RadioButton(selected = assistant.approval == approval, onClick = choose) },
                    modifier = Modifier.clickable(onClick = choose),
                )
            }

            HorizontalDivider(Modifier.padding(top = 8.dp))
            SettingsHeader(stringResource(R.string.assistant_conversations))
            ListItem(
                headlineContent = { Text(stringResource(R.string.assistant_delete_all), color = MaterialTheme.colorScheme.error) },
                modifier = Modifier.clickable { askingDeleteAll = true },
            )
            Footer(stringResource(R.string.assistant_conversations_note))
        }
    }

    editing?.let { ProviderEditor(model, it) { editing = null } }
    deleting?.let { provider ->
        ConfirmDialog(
            title = stringResource(R.string.assistant_delete_provider_title, provider.name),
            message = stringResource(R.string.assistant_delete_provider_message),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                try {
                    assistant.delete(provider)
                } catch (e: Exception) {
                    failure = Describe.store(e)
                }
            },
            onDismiss = { deleting = null },
        )
    }
    if (askingFullAccess) {
        ConfirmDialog(
            title = stringResource(R.string.assistant_full_access_title),
            message = stringResource(R.string.assistant_full_access_message),
            confirm = stringResource(R.string.assistant_full_access_confirm),
            onConfirm = { assistant.approval = Approval.FULL_ACCESS },
            onDismiss = { askingFullAccess = false },
        )
    }
    if (askingDeleteAll) {
        ConfirmDialog(
            title = stringResource(R.string.assistant_delete_all_title),
            message = stringResource(R.string.assistant_delete_all_message),
            confirm = stringResource(R.string.assistant_delete_all_confirm),
            onConfirm = {
                try {
                    assistant.deleteAllConversations()
                } catch (e: Exception) {
                    failure = Describe.assistant(e)
                }
            },
            onDismiss = { askingDeleteAll = false },
        )
    }
    ProblemDialog(failure ?: model.hosts.problem) {
        failure = null
        model.hosts.problem = null
    }
}
