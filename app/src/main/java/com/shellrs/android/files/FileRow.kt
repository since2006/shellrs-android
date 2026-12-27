package com.shellrs.android.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.describe.Format
import com.shellrs.android.design.CheckMark
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FolderIcon
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Weight
import com.shellrs.android.design.pressable
import com.shellrs.core.DirectoryEntry
import com.shellrs.core.EntryKind

/**
 * A file or a [folder], on the server or here: its [details] under its name. While several are chosen
 * it says whether it is [picked]; [held], its menu shows.
 */
@Composable
fun FileRow(
    name: String,
    folder: Boolean,
    details: String,
    onClick: () -> Unit,
    picked: Boolean? = null,
    held: Boolean = false,
    onHold: (() -> Unit)? = null,
) {
    val colors = Theme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (picked != null) Modifier.semantics { toggleableState = ToggleableState(picked) } else Modifier)
            .pressable(
                resting = if (held) colors.selected else Color.Unspecified,
                role = if (picked != null) Role.Checkbox else Role.Button,
                onHold = onHold,
                onClick = onClick,
            )
            .heightIn(min = Dimens.row)
            .padding(horizontal = Space.x12, vertical = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        if (folder) {
            FolderIcon()
        } else {
            LucideIcon(Opening.icon(name), null, size = 24.dp, tint = colors.textMuted, weight = Weight.THIN)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(name, style = Type.item, color = colors.text, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (details.isNotEmpty()) {
                Text(details, style = Type.data, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (picked != null) {
            CheckMark(picked)
        } else if (folder) {
            LucideIcon(Lucide.CHEVRON_RIGHT, null, size = 18.dp, tint = colors.textMuted, weight = Weight.STRONG)
        }
    }
}

/** 「链接 · 289 字节 · 2026/12/1 15:50」. */
@Composable
fun DirectoryEntry.details(): String = listOfNotNull(
    if (kind == EntryKind.SYMLINK) stringResource(R.string.file_link) else null,
    if (isFile) Format.size(size) else null,
    modified?.let { Format.date(it.toLong()) },
).joinToString(" · ")

fun LocalItem.details(): String = listOfNotNull(
    if (isFolder) null else Format.size(size.coerceAtLeast(0).toULong()),
    if (modified > 0) Format.date(modified / 1000) else null,
).joinToString(" · ")
