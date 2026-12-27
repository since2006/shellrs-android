package com.shellrs.android.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ChoiceField
import com.shellrs.android.design.FieldKind
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.FormSection
import com.shellrs.android.app.LabeledField
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.goodColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.assistant
import com.shellrs.core.AiProtocol
import com.shellrs.core.AiProvider
import com.shellrs.core.AssistantException
import com.shellrs.core.ProviderErrorKind
import com.shellrs.core.aiEndpoint
import com.shellrs.core.aiPresets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Which model service the form is for. */
sealed interface ProviderSubject {
    data object New : ProviderSubject

    data class Edit(val provider: AiProvider) : ProviderSubject
}

/** What 刷新模型 or 测试连接 came to, in words; [ok] says it worked, [error] that it failed. */
private data class Outcome(val text: String, val ok: Boolean = false, val error: Boolean = false)

/**
 * 新建模型服务 and its edit, as the desktop's dialog: its name, a preset that fills in the API type
 * and address, the key and the models; 刷新模型 reads the models the service lists, 测试连接 asks
 * it one short question with the first. Neither saves anything.
 */
@Composable
fun ProviderEditor(model: AppModel, subject: ProviderSubject, onDone: () -> Unit) {
    val assistant = model.assistant
    val provider = (subject as? ProviderSubject.Edit)?.provider
    val form = remember { ProviderForm(provider) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var fetching by remember { mutableStateOf<Job?>(null) }
    var fetched by remember { mutableStateOf<Outcome?>(null) }
    var checking by remember { mutableStateOf<Job?>(null) }
    var checked by remember { mutableStateOf<Outcome?>(null) }
    var focusRow by remember { mutableStateOf<Int?>(null) }
    val noModel = stringResource(R.string.assistant_problem_model)
    val noList = stringResource(R.string.assistant_no_model_list)

    // What was tried is not what the form holds any more.
    LaunchedEffect(form) {
        snapshotFlow { form.tried() }.drop(1).collect {
            checking?.cancel()
            checked = null
        }
    }

    fun fetch() {
        fetched = null
        fetching = scope.launch {
            try {
                val listed = assistant.listModels(form.protocol, form.baseUrl, form.apiKey, provider?.publicId)
                fetched = Outcome(form.addListed(listed))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A service without a list is no failure: its models are typed.
                fetched = if (e is AssistantException.Provider && e.kind == ProviderErrorKind.NOT_FOUND) {
                    Outcome(noList)
                } else {
                    Outcome(Describe.assistant(e), error = true)
                }
            } finally {
                fetching = null
            }
        }
    }

    fun check() {
        val first = form.draft().models.firstOrNull()
        if (first == null) {
            checked = Outcome(noModel, error = true)
            return
        }
        checked = null
        checking = scope.launch {
            try {
                assistant.check(form.protocol, form.baseUrl, first, form.apiKey, provider?.publicId)
                checked = Outcome(first, ok = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                checked = Outcome(Describe.assistant(e), error = true)
            } finally {
                checking = null
            }
        }
    }

    fun save() {
        saving = true
        scope.launch {
            try {
                assistant.save(provider?.publicId, form.draft(), form.apiKey)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = Describe.store(e)
            } finally {
                saving = false
            }
        }
    }

    FormDialog(
        title = stringResource(if (provider == null) R.string.assistant_provider_new else R.string.assistant_provider_edit),
        confirm = stringResource(if (provider == null) R.string.create else R.string.save),
        onCancel = onDone,
        onConfirm = ::save,
        confirmEnabled = !saving,
    ) {
        LabeledField(
            stringResource(R.string.field_name),
            form.name,
            { form.name = it },
            placeholder = stringResource(R.string.assistant_name_placeholder),
        )
        ChoiceField(
            stringResource(R.string.assistant_preset),
            aiPresets().map { it to it.label },
            form.preset,
            form::choosePreset,
        )
        ChoiceField(
            stringResource(R.string.assistant_protocol),
            AiProtocol.entries.map { it to it.label },
            form.protocol,
            { form.protocol = it },
        )
        LabeledField(
            stringResource(R.string.assistant_base_url),
            form.baseUrl,
            form::typeAddress,
            placeholder = "https://",
            kind = FieldKind.ADDRESS,
        )
        FormNote(
            if (form.baseUrl.isBlank()) {
                stringResource(R.string.assistant_endpoint_path, form.protocol.path)
            } else {
                stringResource(R.string.assistant_endpoint, aiEndpoint(form.protocol, form.baseUrl.trim()))
            },
        )
        LabeledField(
            stringResource(R.string.assistant_key),
            form.apiKey,
            { form.apiKey = it },
            placeholder = stringResource(if (provider != null) R.string.assistant_key_keep else R.string.assistant_key_optional),
            kind = FieldKind.SECRET,
        )

        FormSection(stringResource(R.string.assistant_models))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (fetching != null) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    stringResource(R.string.assistant_fetching),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { fetching?.cancel() }) { Text(stringResource(R.string.host_test_stop)) }
            } else {
                OutlinedButton(onClick = ::fetch) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.assistant_fetch))
                }
                OutlinedButton(onClick = { focusRow = form.addModel() }) {
                    Icon(Icons.Default.Add, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.assistant_add_model))
                }
            }
        }
        form.models.forEachIndexed { index, name ->
            val focus = remember { FocusRequester() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                LabeledField(
                    stringResource(R.string.assistant_model_placeholder),
                    name,
                    { form.models[index] = it },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    kind = FieldKind.PLAIN,
                )
                IconButton(onClick = { form.models.removeAt(index) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.assistant_remove_model))
                }
            }
            LaunchedEffect(focusRow) {
                if (focusRow == index) {
                    focus.requestFocus()
                    focusRow = null
                }
            }
        }
        if (form.models.isEmpty()) {
            FormNote(stringResource(R.string.assistant_no_models))
        }
        fetched?.let { FormNote(it.text, error = it.error) }

        FormSection(stringResource(R.string.assistant_check))
        if (checking != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    stringResource(R.string.assistant_checking),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { checking?.cancel() }) { Text(stringResource(R.string.host_test_stop)) }
            }
        } else {
            OutlinedButton(onClick = ::check) {
                Icon(Icons.Outlined.NetworkCheck, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.assistant_check))
            }
        }
        checked?.let { outcome ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (outcome.ok) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = goodColor())
                    Text(stringResource(R.string.assistant_check_passed, outcome.text), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    // A long press selects it, to copy what the service said.
                    SelectionContainer {
                        Text(outcome.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        FormNote(stringResource(R.string.assistant_check_note))
    }
    ProblemDialog(problem, title = stringResource(R.string.cannot_save)) { problem = null }
}
