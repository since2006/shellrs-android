package com.shellrs.android.files

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.Space
import com.shellrs.android.tools.ToolBar

/** The transfer queue: each batch as it stands, and what to do with it. */
@Composable
fun TransfersPage(files: FilesModel, onBack: () -> Unit) {
    val list = rememberLazyListState()
    var opened by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    val scrolled by remember { derivedStateOf { list.canScrollBackward } }
    Column(Modifier.fillMaxSize()) {
        ToolBar(stringResource(R.string.transfers_title), lead = { BackAction(onBack) }) {
            IconAction(
                Lucide.LIST_X,
                stringResource(R.string.transfers_clear),
                files::clearFinished,
                enabled = files.queue.hasFinished,
                size = Dimens.icon,
            )
        }
        if (files.queue.entries.isEmpty()) {
            EmptyPage(stringResource(R.string.transfers_empty), icon = Lucide.ARROW_UP_DOWN)
            return@Column
        }
        ScrollEdge(scrolled)
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(horizontal = Space.x8)) {
            for (entry in files.queue.entries) {
                val open = entry.id in opened
                item(key = entry.id) {
                    TransferRow(entry, files, open.takeIf { entry.items.isNotEmpty() }) {
                        opened = if (open) opened - entry.id else opened + entry.id
                    }
                }
                if (open) {
                    items(entry.items) { TransferItem(it) }
                }
            }
            item { PageFoot(Space.x16) }
        }
    }
}
