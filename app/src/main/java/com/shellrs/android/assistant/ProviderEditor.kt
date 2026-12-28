package com.shellrs.android.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.FormPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.checked
import com.shellrs.android.app.wanted
import com.shellrs.android.assistant.ProviderForm.Field
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ActionRow
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FieldKind
import com.shellrs.android.design.FormField
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.Hint
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.SelectField
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.TryRow
import com.shellrs.android.design.Type
import com.shellrs.android.design.Wheel
import com.shellrs.core.AiProtocol
import com.shellrs.core.aiEndpoint
import com.shellrs.core.aiPresets
import kotlinx.coroutines.flow.drop

/** The page of the model service form, as the desktop's dialog: in the settings, or beside a terminal in the assistant. */
@Composable
fun ProviderEditor(slot: FormSlot, form: ProviderForm, place: FormPlace) {
    // What was tried is not what the form holds any more.
    LaunchedEffect(form) {
        snapshotFlow { form.tried() }.drop(1).collect { form.forget() }
    }
    FormPage(
        slot,
        form,
        place,
        stringResource(if (form.provider == null) R.string.assistant_provider_new else R.string.assistant_provider_edit),
        save = { form.save { slot.close(form) } },
    ) {
        FormSection {
            FormField(
                stringResource(R.string.field_name),
                form.name,
                { form.name = it },
                Modifier.checked(form.checks, Field.NAME),
                placeholder = stringResource(R.string.assistant_name_placeholder),
                error = form.checks.of(Field.NAME),
            )
            SelectField(stringResource(R.string.assistant_preset), aiPresets(), form.preset, form::choosePreset) { it.label }
            SelectField(stringResource(R.string.assistant_protocol), AiProtocol.entries, form.protocol, { form.protocol = it }) { it.label }
            FormField(
                stringResource(R.string.assistant_base_url),
                form.baseUrl,
                form::typeAddress,
                Modifier.checked(form.checks, Field.ADDRESS),
                placeholder = "https://",
                kind = FieldKind.ADDRESS,
                error = form.checks.of(Field.ADDRESS),
                note = if (form.baseUrl.isBlank()) {
                    stringResource(R.string.assistant_endpoint_path, form.protocol.path)
                } else {
                    stringResource(R.string.assistant_endpoint, aiEndpoint(form.protocol, form.baseUrl.trim()))
                },
            )
            FormField(
                stringResource(R.string.assistant_key),
                form.apiKey,
                { form.apiKey = it },
                placeholder = stringResource(if (form.provider != null) R.string.assistant_key_keep else R.string.assistant_key_optional),
                kind = FieldKind.SECRET,
            )
        }
        FormSection(stringResource(R.string.assistant_models)) { Models(form) }
        FormSection(note = stringResource(R.string.assistant_check_note)) {
            TryRow(
                stringResource(R.string.assistant_check),
                Lucide.BOT_MESSAGE_SQUARE,
                doing = if (form.checking != null) stringResource(R.string.assistant_checking) else null,
                stop = stringResource(R.string.host_test_stop),
                onStop = form::forget,
                onRun = form::check,
            ) {
                // Held, it is selected, to copy what the service said.
                form.checked?.let { Notice(it.text, it.kind, copies = it.kind == NoticeKind.BAD) }
            }
        }
    }
}

/** The service's models, typed or read from it, in the user's order. */
@Composable
private fun Models(form: ProviderForm) {
    Column(Modifier.wanted(form.checks, Field.MODELS), verticalArrangement = Arrangement.spacedBy(Space.x8)) {
        CardColumn {
            form.models.forEachIndexed { index, name ->
                ModelRow(form, index, name)
                CardLine()
            }
            ActionRow(stringResource(R.string.assistant_add_model), icon = Lucide.PLUS) { form.addModel() }
            CardLine()
            if (form.fetching != null) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = Dimens.rowSetting).padding(start = Space.x16, end = Space.x4),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.x12),
                ) {
                    Wheel(18.dp)
                    Text(stringResource(R.string.assistant_fetching), Modifier.weight(1f), style = Type.body, color = Theme.colors.textSoft)
                    ActionButton(stringResource(R.string.host_test_stop), form::stopFetching, kind = ButtonKind.PLAIN)
                }
            } else {
                ActionRow(stringResource(R.string.assistant_fetch), icon = Lucide.REFRESH_CW, onClick = form::fetch)
            }
        }
        val fetched = form.fetched
        val wrong = form.checks.of(Field.MODELS)
        when {
            wrong != null -> Notice(wrong, NoticeKind.BAD)
            fetched != null -> Notice(fetched.text, fetched.kind, copies = fetched.kind == NoticeKind.BAD)
            form.models.isEmpty() -> Hint(stringResource(R.string.assistant_no_models))
        }
    }
}

/** A model's name, typed in its row of the card. */
@Composable
private fun ModelRow(form: ProviderForm, index: Int, name: String) {
    val colors = Theme.colors
    val focus = remember { FocusRequester() }
    val label = stringResource(R.string.assistant_model_placeholder)
    LaunchedEffect(form.newRow) {
        if (form.newRow == index) {
            focus.requestFocus()
            form.newRow = null
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = Dimens.rowSetting).padding(start = Space.x16, end = Space.x4), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            name,
            { form.models[index] = it },
            Modifier.weight(1f).padding(vertical = Space.x12).focusRequester(focus).semantics { contentDescription = label },
            textStyle = Type.code.copy(color = colors.text),
            singleLine = true,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (name.isEmpty()) {
                        Text(label, style = Type.code, color = colors.textMuted, maxLines = 1)
                    }
                    field()
                }
            },
        )
        IconAction(Lucide.X, stringResource(R.string.assistant_remove_model), { form.models.removeAt(index) }, size = Dimens.icon)
    }
}
