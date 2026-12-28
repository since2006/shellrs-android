package com.shellrs.android.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.DetailPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SettingsRoute
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.assistant
import com.shellrs.android.design.ActionRow
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.ChoiceRow
import com.shellrs.android.design.FloatingMenu
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.LinkRow
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.MenuChoice
import com.shellrs.android.design.MenuHeading
import com.shellrs.android.design.SwitchRow
import com.shellrs.android.design.Theme
import com.shellrs.core.AiProvider
import com.shellrs.core.Approval

/**
 * 设置 › AI 助手, as the desktop's: 启用 AI 助手 first, then the model services (which sync), the
 * model new conversations use and 批准方式 (this device's own), and deleting every conversation.
 */
@Composable
fun AssistantSettingsScreen(model: AppModel, pages: SaveableStateHolder, onBack: (() -> Unit)?) {
    val form = model.settingsForms.form as? ProviderForm
    if (form == null) {
        // Where it was read is kept under a form.
        pages.SaveableStateProvider(SettingsRoute.ASSISTANT) { AssistantPage(model, onBack) }
    } else {
        key(form) { ProviderEditor(model.settingsForms, form, if (model.isWide) FormPlace.PANE else FormPlace.PAGE) }
    }
}

@Composable
private fun AssistantPage(model: AppModel, onBack: (() -> Unit)?) {
    val assistant = model.assistant
    var deleting by remember { mutableStateOf<AiProvider?>(null) }
    var askingFullAccess by remember { mutableStateOf(false) }
    var askingDeleteAll by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val edit = { provider: AiProvider? -> model.settingsForms.open(ProviderForm(provider, assistant, model.scope)) }

    DetailPage(stringResource(R.string.assistant_title), wide = model.isWide, onBack = onBack) {
        FormSection(note = stringResource(R.string.assistant_enabled_note)) {
            CardColumn { SwitchRow(stringResource(R.string.assistant_enabled), assistant.enabled) { assistant.enabled = it } }
        }
        FormSection(
            stringResource(R.string.assistant_providers),
            stringResource(if (assistant.providers.isEmpty()) R.string.assistant_providers_empty else R.string.assistant_providers_note),
        ) {
            CardColumn {
                for (provider in assistant.providers) {
                    key(provider.publicId) {
                        SwipeRow(onDelete = { deleting = provider }, onStart = { edit(provider) }) {
                            Box(Modifier.background(Theme.colors.chrome)) {
                                LinkRow(provider.name, { edit(provider) }, note = provider.summary, mono = true)
                            }
                        }
                    }
                    CardLine()
                }
                ActionRow(stringResource(R.string.assistant_new_provider), icon = Lucide.PLUS) { edit(null) }
            }
        }
        assistant.defaultModel?.let { chosen ->
            FormSection(stringResource(R.string.assistant_default_model), stringResource(R.string.assistant_default_model_note)) {
                CardColumn { DefaultModel(assistant, chosen) }
            }
        }
        FormSection(stringResource(R.string.assistant_approval)) {
            CardColumn(Modifier.selectableGroup()) {
                Approval.entries.forEachIndexed { index, approval ->
                    if (index > 0) {
                        CardLine()
                    }
                    ChoiceRow(stringResource(approval.labelRes), stringResource(approval.noteRes), assistant.approval == approval) {
                        if (approval == Approval.FULL_ACCESS && assistant.approval != Approval.FULL_ACCESS) {
                            askingFullAccess = true
                        } else {
                            assistant.approval = approval
                        }
                    }
                }
            }
        }
        FormSection(stringResource(R.string.assistant_conversations), stringResource(R.string.assistant_conversations_note)) {
            CardColumn { ActionRow(stringResource(R.string.assistant_delete_all), danger = true) { askingDeleteAll = true } }
        }
    }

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

/** The model new conversations use, picked from each service's. */
@Composable
private fun DefaultModel(assistant: AssistantModel, chosen: ModelChoice) {
    var choosing by remember { mutableStateOf(false) }
    Box {
        LinkRow(chosen.model, { choosing = true }, value = chosen.provider.name, end = Lucide.CHEVRONS_UP_DOWN)
        FloatingMenu(choosing, { choosing = false }) {
            for ((provider, models) in assistant.choices) {
                MenuHeading(provider.name)
                for (choice in models) {
                    MenuChoice(choice.model, sameModel(choice, chosen), mono = true) {
                        choosing = false
                        assistant.setDefaultModel(choice)
                    }
                }
            }
        }
    }
}
