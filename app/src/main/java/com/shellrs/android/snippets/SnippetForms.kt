package com.shellrs.android.snippets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.FormChecks
import com.shellrs.android.app.FormPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.OpenForm
import com.shellrs.android.app.Words
import com.shellrs.android.app.checked
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.FieldKind
import com.shellrs.android.design.FormField
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.SelectField
import com.shellrs.android.design.SwitchRow
import com.shellrs.core.Snippet
import com.shellrs.core.SnippetCategory
import com.shellrs.core.SnippetCategoryDraft
import com.shellrs.core.SnippetDraft
import com.shellrs.core.StoreException

/** What the snippet form is for. */
sealed interface SnippetSubject {
    /** In the category given, or at the top. */
    data class New(val category: ULong?) : SnippetSubject

    data class Edit(val snippet: Snippet) : SnippetSubject
}

/** The snippet form, the desktop's fields: a name, the command, its category, and whether a tap runs it. */
class SnippetForm(private val snippets: SnippetsModel, subject: SnippetSubject) : OpenForm() {
    enum class Field { NAME, COMMAND }

    val snippet = (subject as? SnippetSubject.Edit)?.snippet
    var name by mutableStateOf(snippet?.name ?: "")
    var command by mutableStateOf(snippet?.command ?: "")
    var category by mutableStateOf(if (snippet != null) snippet.category else (subject as? SnippetSubject.New)?.category)
    var runOnClick by mutableStateOf(snippet?.runOnClick ?: false)

    val checks = FormChecks(Field.entries, { (if (it == Field.NAME) name else command).isBlank() }) { field ->
        val wrong = when (field) {
            Field.NAME -> StoreException.SnippetName().takeIf { name.isBlank() }
            Field.COMMAND -> StoreException.SnippetCommand().takeIf { command.isBlank() }
        }
        wrong?.let(Describe::store)
    }

    private fun draft() = SnippetDraft(name, command, category, runOnClick)

    private val opened = draft()
    override val changed: Boolean
        get() = draft() != opened

    fun save(done: () -> Unit) {
        if (!checks.pass()) {
            return
        }
        try {
            snippets.save(snippet?.id, draft())
            done()
        } catch (e: Exception) {
            trouble = Trouble(Words.get(R.string.cannot_save), Describe.store(e))
        }
    }
}

/** What the category form is for. */
sealed interface CategorySubject {
    /** In the category given, or at the top. */
    data class New(val parent: ULong?) : CategorySubject

    data class Edit(val category: SnippetCategory) : CategorySubject
}

/** The category form: a new category, or a category's name and place. */
class CategoryForm(private val snippets: SnippetsModel, subject: CategorySubject) : OpenForm() {
    enum class Field { NAME }

    val category = (subject as? CategorySubject.Edit)?.category
    var name by mutableStateOf(category?.name ?: "")
    var parent by mutableStateOf(if (category != null) category.parent else (subject as? CategorySubject.New)?.parent)

    val checks = FormChecks(Field.entries, { name.isBlank() }) {
        if (name.isBlank()) Describe.store(StoreException.SnippetCategoryName()) else null
    }

    private fun draft() = SnippetCategoryDraft(name, parent)

    private val opened = draft()
    override val changed: Boolean
        get() = draft() != opened

    fun save(done: () -> Unit) {
        if (!checks.pass()) {
            return
        }
        try {
            snippets.saveCategory(category?.id, draft())
            done()
        } catch (e: Exception) {
            trouble = Trouble(Words.get(R.string.cannot_save), Describe.store(e))
        }
    }
}

/** The page of either, in 命令片段. */
@Composable
fun SnippetPage(snippets: SnippetsModel, slot: FormSlot, form: OpenForm) {
    when (form) {
        is SnippetForm -> SnippetEditor(snippets, slot, form)
        is CategoryForm -> CategoryEditor(snippets, slot, form)
    }
}

@Composable
private fun SnippetEditor(snippets: SnippetsModel, slot: FormSlot, form: SnippetForm) {
    val title = stringResource(if (form.snippet == null) R.string.snippets_new_title else R.string.snippets_edit_title)
    FormPage(slot, form, FormPlace.TOOL, title, save = { form.save { slot.close(form) } }) {
        FormSection {
            FormField(
                stringResource(R.string.field_name),
                form.name,
                { form.name = it },
                Modifier.checked(form.checks, SnippetForm.Field.NAME),
                placeholder = stringResource(R.string.snippets_name_placeholder),
                error = form.checks.of(SnippetForm.Field.NAME),
            )
            SelectField(
                stringResource(R.string.snippets_category),
                snippets.categoryOptions(),
                form.category,
                { form.category = it },
                stringResource(R.string.snippets_no_category),
            )
            FormField(
                stringResource(R.string.snippets_command),
                form.command,
                { form.command = it },
                Modifier.checked(form.checks, SnippetForm.Field.COMMAND),
                placeholder = stringResource(R.string.snippets_command_placeholder),
                kind = FieldKind.PLAIN,
                mono = true,
                lines = 4,
                error = form.checks.of(SnippetForm.Field.COMMAND),
                note = stringResource(R.string.snippets_command_description),
            )
        }
        FormSection(note = stringResource(R.string.snippets_run_on_click_description)) {
            CardColumn { SwitchRow(stringResource(R.string.snippets_run_on_click), form.runOnClick) { form.runOnClick = it } }
        }
    }
}

@Composable
private fun CategoryEditor(snippets: SnippetsModel, slot: FormSlot, form: CategoryForm) {
    val title = stringResource(if (form.category == null) R.string.snippets_category_new_title else R.string.snippets_category_rename_title)
    val save = { form.save { slot.close(form) } }
    FormPage(slot, form, FormPlace.TOOL, title, save) {
        FormSection {
            FormField(
                stringResource(R.string.field_name),
                form.name,
                { form.name = it },
                Modifier.checked(form.checks, CategoryForm.Field.NAME),
                placeholder = stringResource(R.string.snippets_category_name_placeholder),
                error = form.checks.of(CategoryForm.Field.NAME),
                onDone = save,
            )
            SelectField(
                stringResource(R.string.snippets_category_parent),
                snippets.categoryOptions(excluded = form.category?.id),
                form.parent,
                { form.parent = it },
                stringResource(R.string.snippets_category_top_level),
            )
        }
    }
}

/** The category something goes in, [none] of them the first choice. */
@Composable
private fun SelectField(label: String, options: List<Pair<ULong, String>>, chosen: ULong?, onChoose: (ULong?) -> Unit, none: String) {
    SelectField(label, listOf(null) + options.map { it.first }, chosen, onChoose) { id -> options.firstOrNull { it.first == id }?.second ?: none }
}
