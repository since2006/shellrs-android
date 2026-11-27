package com.shellrs.android.assistant

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.core.Approval

/** Whether [a] and [b] are the same model of the same service, whatever else of the service changed. */
fun sameModel(a: ModelChoice?, b: ModelChoice?): Boolean =
    a?.provider?.publicId == b?.provider?.publicId && a?.model == b?.model

/** Each model service's models under its name, [chosen] checked, as the desktop's menu. */
@Composable
fun ModelMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    choices: List<Pair<com.shellrs.core.AiProvider, List<ModelChoice>>>,
    chosen: ModelChoice?,
    onChoose: (ModelChoice) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        choices.forEachIndexed { index, (provider, models) ->
            if (index > 0) {
                HorizontalDivider()
            }
            Text(
                provider.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            for (choice in models) {
                DropdownMenuItem(
                    text = { Text(choice.model) },
                    trailingIcon = if (sameModel(choice, chosen)) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        onDismiss()
                        onChoose(choice)
                    },
                )
            }
        }
    }
}

@get:StringRes
val Approval.labelRes: Int
    get() = when (this) {
        Approval.ASK -> R.string.assistant_approval_ask
        Approval.APPROVE_FOR_ME -> R.string.assistant_approval_approve_for_me
        Approval.FULL_ACCESS -> R.string.assistant_approval_full_access
    }

@get:StringRes
val Approval.noteRes: Int
    get() = when (this) {
        Approval.ASK -> R.string.assistant_approval_ask_note
        Approval.APPROVE_FOR_ME -> R.string.assistant_approval_approve_for_me_note
        Approval.FULL_ACCESS -> R.string.assistant_approval_full_access_note
    }
