package com.shellrs.android.snippets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ChoiceField
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.LabeledField
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.app.Words
import com.shellrs.android.app.copyText
import com.shellrs.android.describe.Describe
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.FieldKind
import com.shellrs.android.design.FoldLine
import com.shellrs.android.design.IconMenu
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.MenuActions
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Radius
import com.shellrs.android.design.RowAction
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Toasts
import com.shellrs.android.design.Weight
import com.shellrs.android.design.folds
import com.shellrs.android.design.inTree
import com.shellrs.android.design.pressable
import com.shellrs.android.history.HistoryModel
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.Asked
import com.shellrs.android.tools.NothingFound
import com.shellrs.android.tools.SearchAction
import com.shellrs.android.tools.ToolBar
import com.shellrs.android.tools.ToolList
import com.shellrs.android.tools.ToolPrompts
import com.shellrs.android.tools.ToolRow
import com.shellrs.android.tools.ToolSearch
import com.shellrs.core.Snippet
import com.shellrs.core.SnippetCategory
import com.shellrs.core.SnippetCategoryDraft
import com.shellrs.core.SnippetDraft

/**
 * 命令片段 beside a terminal, under it or over it, as the desktop's right sidebar has them: the
 * categories and the snippets in them, a tap typing one into [session] (and running it, for one
 * that runs on a tap), a hold for the rest. They are every host's, so editing one here edits it
 * everywhere sync goes.
 */
@Composable
fun SnippetsPane(model: AppModel, session: TerminalSession, onTyped: () -> Unit) {
    val snippets = model.snippets
    val context = LocalContext.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<SnippetSubject?>(null) }
    var editingCategory by remember { mutableStateOf<CategorySubject?>(null) }
    var asked by remember { mutableStateOf<Asked?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    // Why the terminal would not take a command.
    var refused by remember { mutableStateOf<String?>(null) }

    fun enter(snippet: Snippet, run: Boolean) {
        refused = session.enterCommand(snippet.command, run)
        if (refused == null && !run) {
            onTyped()
        }
    }

    fun attempt(change: () -> Unit) {
        try {
            change()
        } catch (e: Exception) {
            problem = Describe.store(e)
        }
    }

    fun delete(snippet: Snippet) {
        asked = Asked(
            Words.get(R.string.delete_named, snippet.name),
            Words.get(R.string.snippets_delete_snippet_message),
            Words.get(R.string.delete),
            danger = true,
        ) { attempt { snippets.delete(snippet) } }
    }

    fun delete(category: SnippetCategory) {
        val count = snippets.snippetsIn(category)
        asked = Asked(
            Words.get(R.string.delete_named, category.name),
            if (count > 0) Words.count(R.plurals.snippets_delete_category_message, count) else Words.get(R.string.snippets_delete_empty_category_message),
            Words.get(R.string.delete),
            danger = true,
        ) { attempt { snippets.deleteCategory(category) } }
    }

    Toasts(refused, { refused = null }, NoticeKind.WARN) {
        Column(Modifier.fillMaxSize()) {
            ToolBar(stringResource(R.string.tool_snippets)) {
                SearchAction(searching, { searching = it }) { query = it }
                IconMenu(Lucide.PLUS, stringResource(R.string.snippets_new)) { dismiss ->
                    MenuAction(stringResource(R.string.snippets_new_snippet), Lucide.CODE_XML) {
                        dismiss()
                        editing = SnippetSubject.New(null)
                    }
                    MenuAction(stringResource(R.string.snippets_new_category), Lucide.FOLDER_PLUS) {
                        dismiss()
                        editingCategory = CategorySubject.New(null)
                    }
                }
            }
            if (searching) {
                ToolSearch(query, stringResource(R.string.snippets_search)) { query = it }
            }
            val rows = snippets.rows(query)
            when {
                snippets.snippets.isEmpty() && snippets.categories.isEmpty() -> EmptyPage(
                    stringResource(R.string.snippets_empty),
                    icon = Lucide.CODE_XML,
                    text = stringResource(R.string.snippets_empty_description),
                ) { ActionButton(stringResource(R.string.snippets_new_snippet), { editing = SnippetSubject.New(null) }) }
                rows.isEmpty() -> NothingFound(query) { query = "" }
                else -> ToolList(sides = 0.dp) {
                    items(rows, key = { row ->
                        when (row) {
                            is SnippetsModel.Row.Category -> "c${row.category.id}"
                            is SnippetsModel.Row.Item -> "s${row.snippet.id}"
                        }
                    }) { row ->
                        when (row) {
                            is SnippetsModel.Row.Category -> CategoryRow(
                                row,
                                onFold = { snippets.toggleFolded(row.category.id) },
                                onNewSnippet = { editing = SnippetSubject.New(row.category.id) },
                                onNewSubcategory = { editingCategory = CategorySubject.New(row.category.id) },
                                onRename = { editingCategory = CategorySubject.Edit(row.category) },
                                onDelete = { delete(row.category) },
                            )
                            is SnippetsModel.Row.Item -> SnippetRow(
                                row,
                                onEnter = { enter(row.snippet, it) },
                                onCopy = { copyText(context, row.snippet.command) },
                                onEdit = { editing = SnippetSubject.Edit(row.snippet) },
                                onDelete = { delete(row.snippet) },
                            )
                        }
                    }
                }
            }
        }
    }

    editing?.let { subject -> SnippetEditor(model, subject) { editing = null } }
    editingCategory?.let { subject -> CategoryEditor(model, subject) { editingCategory = null } }
    ToolPrompts(asked, { asked = it }, problem) { problem = null }
}

/** A category's heading: a tap folds it, a hold for what to do with it. */
@Composable
private fun CategoryRow(
    row: SnippetsModel.Row.Category,
    onFold: () -> Unit,
    onNewSnippet: () -> Unit,
    onNewSubcategory: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.inTree(row.depth)) {
        SwipeRow(onDelete, onStart = onRename, modifier = Modifier.clip(RoundedCornerShape(Radius.md))) {
            HoldBox {
                FoldLine(
                    row.category.name,
                    row.count,
                    open = !row.folded,
                    Modifier
                        .folds(!row.folded, onFold)
                        .pressable(resting = if (menu) Theme.colors.selected else Color.Unspecified, onHold = { menu = true }, onClick = onFold),
                )
                HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuActions(
                        listOf(
                            RowAction(stringResource(R.string.snippets_new_snippet), Lucide.CODE_XML, run = onNewSnippet),
                            RowAction(stringResource(R.string.snippets_new_subcategory), Lucide.FOLDER_PLUS, run = onNewSubcategory),
                            RowAction(stringResource(R.string.snippets_rename_category), Lucide.PENCIL, run = onRename),
                            RowAction(stringResource(R.string.snippets_delete_category), Lucide.TRASH, danger = true, run = onDelete),
                        ),
                    ) { menu = false }
                }
            }
        }
    }
}

/** A snippet: its name over its command on one line. [onEnter] types it into the terminal, running it when told to. */
@Composable
private fun SnippetRow(row: SnippetsModel.Row.Item, onEnter: (Boolean) -> Unit, onCopy: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val snippet = row.snippet
    Box(Modifier.inTree(row.depth)) {
        SwipeRow(onDelete, onStart = onEdit, modifier = Modifier.clip(RoundedCornerShape(Radius.md))) {
            ToolRow(
                snippet.name,
                onClick = { onEnter(snippet.runOnClick) },
                details = HistoryModel.oneLine(snippet.command),
                mono = true,
                more = false,
                actions = listOf(
                    RowAction(stringResource(R.string.tools_insert), Lucide.SQUARE_TERMINAL) { onEnter(false) },
                    RowAction(stringResource(R.string.tools_run), Lucide.PLAY) { onEnter(true) },
                    RowAction(stringResource(R.string.snippets_copy), Lucide.COPY, run = onCopy),
                    RowAction(stringResource(R.string.edit), Lucide.PENCIL, run = onEdit),
                    RowAction(stringResource(R.string.delete), Lucide.TRASH, danger = true, run = onDelete),
                ),
                tail = if (snippet.runOnClick) {
                    { LucideIcon(Lucide.PLAY, stringResource(R.string.snippets_runs_on_click), size = 16.dp, tint = Theme.colors.accent, weight = Weight.STRONG) }
                } else {
                    null
                },
            )
        }
    }
}

/** What the snippet form is for. */
sealed interface SnippetSubject {
    /** In the category given, or at the top. */
    data class New(val category: ULong?) : SnippetSubject

    data class Edit(val snippet: Snippet) : SnippetSubject
}

/** The snippet form, the desktop's fields: a name, the command, its category, and whether a tap runs it. */
@Composable
fun SnippetEditor(model: AppModel, subject: SnippetSubject, onDone: () -> Unit) {
    val snippet = (subject as? SnippetSubject.Edit)?.snippet
    var name by remember { mutableStateOf(snippet?.name ?: "") }
    var command by remember { mutableStateOf(snippet?.command ?: "") }
    var category by remember { mutableStateOf(snippet?.category ?: (subject as? SnippetSubject.New)?.category) }
    var runOnClick by remember { mutableStateOf(snippet?.runOnClick ?: false) }
    var problem by remember { mutableStateOf<String?>(null) }

    FormDialog(
        title = stringResource(if (snippet == null) R.string.snippets_new_title else R.string.snippets_edit_title),
        confirm = stringResource(if (snippet == null) R.string.create else R.string.save),
        onCancel = onDone,
        onConfirm = {
            try {
                model.snippets.save(snippet?.id, SnippetDraft(name, command, category, runOnClick))
                onDone()
            } catch (e: Exception) {
                problem = Describe.store(e)
            }
        },
    ) {
        LabeledField(
            stringResource(R.string.field_name),
            name,
            { name = it },
            placeholder = stringResource(R.string.snippets_name_placeholder),
        )
        LabeledField(
            stringResource(R.string.snippets_command),
            command,
            { command = it },
            placeholder = stringResource(R.string.snippets_command_placeholder),
            kind = FieldKind.PLAIN,
            singleLine = false,
            minLines = 3,
        )
        FormNote(stringResource(R.string.snippets_command_description))
        val options = listOf<Pair<ULong?, String>>(null to stringResource(R.string.snippets_no_category)) +
            model.snippets.categoryOptions()
        ChoiceField(stringResource(R.string.snippets_category), options, category, { category = it })
        // The whole row toggles it, as a settings row does.
        Row(
            Modifier.toggleable(value = runOnClick, role = Role.Switch, onValueChange = { runOnClick = it }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text(stringResource(R.string.snippets_run_on_click), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.snippets_run_on_click_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = runOnClick, onCheckedChange = null)
        }
    }
    ProblemDialog(problem, title = stringResource(R.string.cannot_save)) { problem = null }
}

/** What the category form is for. */
sealed interface CategorySubject {
    /** In the category given, or at the top. */
    data class New(val parent: ULong?) : CategorySubject

    data class Edit(val category: SnippetCategory) : CategorySubject
}

/** The category form: a new category, or a category's name and place. */
@Composable
fun CategoryEditor(model: AppModel, subject: CategorySubject, onDone: () -> Unit) {
    val category = (subject as? CategorySubject.Edit)?.category
    var name by remember { mutableStateOf(category?.name ?: "") }
    var parent by remember { mutableStateOf(category?.parent ?: (subject as? CategorySubject.New)?.parent) }
    var problem by remember { mutableStateOf<String?>(null) }

    FormDialog(
        title = stringResource(if (category == null) R.string.snippets_category_new_title else R.string.snippets_category_rename_title),
        confirm = stringResource(if (category == null) R.string.create else R.string.save),
        onCancel = onDone,
        onConfirm = {
            try {
                model.snippets.saveCategory(category?.id, SnippetCategoryDraft(name, parent))
                onDone()
            } catch (e: Exception) {
                problem = Describe.store(e)
            }
        },
    ) {
        LabeledField(
            stringResource(R.string.field_name),
            name,
            { name = it },
            placeholder = stringResource(R.string.snippets_category_name_placeholder),
        )
        val options = listOf<Pair<ULong?, String>>(null to stringResource(R.string.snippets_category_top_level)) +
            model.snippets.categoryOptions(excluded = category?.id)
        ChoiceField(stringResource(R.string.snippets_category_parent), options, parent, { parent = it })
    }
    ProblemDialog(problem, title = stringResource(R.string.cannot_save)) { problem = null }
}
