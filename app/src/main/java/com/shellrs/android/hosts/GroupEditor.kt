package com.shellrs.android.hosts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ChoiceField
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.LabeledField
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.describe.Describe
import com.shellrs.core.Group
import com.shellrs.core.GroupDraft

/** What the group form is for. */
sealed interface GroupSubject {
    /** In the group given, or at the top. */
    data class New(val parent: ULong?) : GroupSubject

    data class Edit(val group: Group) : GroupSubject
}

/** The group form: a new group, or a group's name and place. */
@Composable
fun GroupEditor(model: AppModel, subject: GroupSubject, onDone: () -> Unit) {
    val group = (subject as? GroupSubject.Edit)?.group
    var name by remember { mutableStateOf(group?.name ?: "") }
    var parent by remember { mutableStateOf(group?.parent ?: (subject as? GroupSubject.New)?.parent) }
    var problem by remember { mutableStateOf<String?>(null) }

    FormDialog(
        title = stringResource(if (group == null) R.string.group_new else R.string.group_rename),
        confirm = stringResource(if (group == null) R.string.create else R.string.save),
        onCancel = onDone,
        onConfirm = {
            try {
                model.hosts.saveGroup(group?.id, GroupDraft(name, parent))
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
            placeholder = stringResource(R.string.group_name_placeholder),
        )
        val options = listOf<Pair<ULong?, String>>(null to stringResource(R.string.group_top)) +
            HostTree.groupOptions(model.hosts.groups, excluded = group?.id).map { it.id to it.path }
        ChoiceField(stringResource(R.string.group_parent), options, parent, { parent = it })
    }
    ProblemDialog(problem, title = stringResource(R.string.cannot_save)) { problem = null }
}
