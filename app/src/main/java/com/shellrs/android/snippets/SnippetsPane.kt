package com.shellrs.android.snippets

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ChoiceField
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.EmptyState
import com.shellrs.android.design.FieldKind
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.LabeledField
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.copyText
import com.shellrs.android.describe.Describe
import com.shellrs.android.history.HistoryModel
import com.shellrs.android.terminal.TerminalSession
import com.shellrs.android.tools.ToolBar
import com.shellrs.core.Snippet
import com.shellrs.core.SnippetCategory
import com.shellrs.core.SnippetCategoryDraft
import com.shellrs.core.SnippetDraft

/**
 * 命令片段 beside a terminal, under it or over it, as the desktop's right sidebar has them: the
 * categories and the snippets in them, a tap typing one into [session] (and running it, for one
 * that runs on a tap), a long press for the rest. They are every host's, so editing one here
 * edits it everywhere sync goes.
 */
@Composable
fun SnippetsPane(model: AppModel, session: TerminalSession, onTyped: () -> Unit) {
    val snippets = model.snippets
    val context = LocalContext.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<SnippetSubject?>(null) }
    var editingCategory by remember { mutableStateOf<CategorySubject?>(null) }
    var deleting by remember { mutableStateOf<Snippet?>(null) }
    var deletingCategory by remember { mutableStateOf<SnippetCategory?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun enter(snippet: Snippet, run: Boolean) {
        val problem = session.enterCommand(snippet.command, run)
        if (problem != null) {
            Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
        } else if (!run) {
            onTyped()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.tool_snippets)) {
            IconButton(onClick = {
                searching = !searching
                if (!searching) query = ""
            }) {
                Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = stringResource(R.string.tools_search))
            }
            AddMenu(
                onSnippet = { editing = SnippetSubject.New(null) },
                onCategory = { editingCategory = CategorySubject.New(null) },
            )
        }
        if (searching) {
            SearchField(query, stringResource(R.string.snippets_search)) { query = it }
        }
        val rows = snippets.rows(query)
        when {
            snippets.snippets.isEmpty() && snippets.categories.isEmpty() -> EmptyState(
                Icons.Outlined.Code,
                stringResource(R.string.snippets_empty),
                body = stringResource(R.string.snippets_empty_description),
                action = {
                    Button(onClick = { editing = SnippetSubject.New(null) }) {
                        Text(stringResource(R.string.snippets_new_snippet))
                    }
                },
            )
            rows.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                Text(stringResource(R.string.snippets_no_match), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { row ->
                    when (row) {
                        is SnippetsModel.Row.Category -> "c${row.category.id}"
                        is SnippetsModel.Row.Item -> "s${row.snippet.id}"
                    }
                }) { row ->
                    when (row) {
                        is SnippetsModel.Row.Category -> CategoryRow(
                            row,
                            onTap = { snippets.toggleFolded(row.category.id) },
                            onNewSnippet = { editing = SnippetSubject.New(row.category.id) },
                            onNewSubcategory = { editingCategory = CategorySubject.New(row.category.id) },
                            onRename = { editingCategory = CategorySubject.Edit(row.category) },
                            onDelete = { deletingCategory = row.category },
                        )
                        is SnippetsModel.Row.Item -> SnippetRow(
                            row,
                            onTap = { enter(row.snippet, run = row.snippet.runOnClick) },
                            onInsert = { enter(row.snippet, run = false) },
                            onRun = { enter(row.snippet, run = true) },
                            onCopy = {
                                copyText(context, row.snippet.command)
                            },
                            onEdit = { editing = SnippetSubject.Edit(row.snippet) },
                            onDelete = { deleting = row.snippet },
                        )
                    }
                }
            }
        }
    }

    editing?.let { subject -> SnippetEditor(model, subject) { editing = null } }
    editingCategory?.let { subject -> CategoryEditor(model, subject) { editingCategory = null } }
    deleting?.let { snippet ->
        ConfirmDialog(
            title = stringResource(R.string.delete_named, snippet.name),
            message = stringResource(R.string.snippets_delete_snippet_message),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                try {
                    snippets.delete(snippet)
                } catch (e: Exception) {
                    problem = Describe.store(e)
                }
            },
            onDismiss = { deleting = null },
        )
    }
    deletingCategory?.let { category ->
        val count = remember(category) { snippets.snippetsIn(category) }
        ConfirmDialog(
            title = stringResource(R.string.delete_named, category.name),
            message = if (count > 0) {
                pluralStringResource(R.plurals.snippets_delete_category_message, count, count)
            } else {
                stringResource(R.string.snippets_delete_empty_category_message)
            },
            confirm = stringResource(R.string.delete),
            onConfirm = {
                try {
                    snippets.deleteCategory(category)
                } catch (e: Exception) {
                    problem = Describe.store(e)
                }
            },
            onDismiss = { deletingCategory = null },
        )
    }
    ProblemDialog(problem) { problem = null }
}

/** The search box under a tool's bar, focused when it opens. */
@Composable
fun SearchField(query: String, placeholder: String, onQuery: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(placeholder) },
        singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .focusRequester(focus),
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** The bar's 新建: a snippet or a category. */
@Composable
private fun AddMenu(onSnippet: () -> Unit, onCategory: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.snippets_new_snippet))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem(R.string.snippets_new_snippet, Icons.Default.Add) {
                open = false
                onSnippet()
            }
            MenuItem(R.string.snippets_new_category, Icons.Default.CreateNewFolder) {
                open = false
                onCategory()
            }
        }
    }
}

/** A category's heading: a tap folds it, a long press for what to do with it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryRow(
    row: SnippetsModel.Row.Category,
    onTap: () -> Unit,
    onNewSnippet: () -> Unit,
    onNewSubcategory: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    HoldBox {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onTap, onLongClick = { menu = true })
                .padding(start = (8 + 16 * row.depth).dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                if (row.folded) Icons.Default.ChevronRight else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                row.category.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("${row.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            MenuItem(R.string.snippets_new_snippet, Icons.Default.Add) {
                menu = false
                onNewSnippet()
            }
            MenuItem(R.string.snippets_new_subcategory, Icons.Default.CreateNewFolder) {
                menu = false
                onNewSubcategory()
            }
            MenuItem(R.string.snippets_rename_category, Icons.Default.DriveFileRenameOutline) {
                menu = false
                onRename()
            }
            MenuItem(R.string.snippets_delete_category, Icons.Default.Delete, destructive = true) {
                menu = false
                onDelete()
            }
        }
    }
}

/**
 * A snippet: its name over its command on one line, as a phone has no pointer to hover it. A tap
 * types it in (or runs it), a long press for the rest.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SnippetRow(
    row: SnippetsModel.Row.Item,
    onTap: () -> Unit,
    onInsert: () -> Unit,
    onRun: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val snippet = row.snippet
    HoldBox {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onTap, onLongClick = { menu = true })
                .padding(start = (16 + 16 * row.depth).dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(snippet.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    HistoryModel.oneLine(snippet.command),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (snippet.runOnClick) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.snippets_runs_on_click),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) {
            MenuItem(R.string.tools_insert, Icons.AutoMirrored.Filled.KeyboardReturn) {
                menu = false
                onInsert()
            }
            MenuItem(R.string.tools_run, Icons.Default.PlayArrow) {
                menu = false
                onRun()
            }
            MenuItem(R.string.snippets_copy, Icons.Default.ContentCopy) {
                menu = false
                onCopy()
            }
            MenuItem(R.string.edit, Icons.Default.Edit) {
                menu = false
                onEdit()
            }
            MenuItem(R.string.delete, Icons.Default.Delete, destructive = true) {
                menu = false
                onDelete()
            }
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
