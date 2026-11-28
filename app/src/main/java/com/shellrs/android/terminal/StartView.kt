package com.shellrs.android.terminal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.ads.AdCard
import com.shellrs.android.ads.AdPlacement
import com.shellrs.android.ads.LoadsAd
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SidebarButton
import com.shellrs.android.hosts.HostRow

/** How many of the latest connected it shows. */
private const val RECENT_SHOWN = 6

/** A wide window's terminals' page with none open, the page it opens on: the hosts connected lately, as the desktop's start page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartView(model: AppModel) {
    val recent = model.hosts.recent.take(RECENT_SHOWN)
    var failure by remember { mutableStateOf<String?>(null) }
    LoadsAd(model.ads, AdPlacement.START)
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.tab_terminals)) }, navigationIcon = { SidebarButton(model) })
        },
    ) { padding ->
        if (recent.isEmpty()) {
            // The ad under what the page says, as on iOS.
            Column(Modifier.padding(padding).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(
                    Icons.Outlined.Terminal,
                    stringResource(R.string.sessions_empty_title),
                    Modifier.weight(1f),
                    body = stringResource(R.string.sessions_empty_body),
                )
                AdCard(model.ads, AdPlacement.START, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(24.dp))
            }
        } else {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyVerticalGrid(
                    GridCells.Adaptive(220.dp),
                    Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                    contentPadding = PaddingValues(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(stringResource(R.string.hosts_recent), style = MaterialTheme.typography.titleLarge)
                    }
                    items(recent, key = { it.id.toLong() }) { host ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                            HostRow(host, Modifier.clickable { model.openTerminal(host) { failure = it } })
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(R.string.sessions_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item(key = "ad", span = { GridItemSpan(maxLineSpan) }, contentType = "ad") {
                        AdCard(model.ads, AdPlacement.START, Modifier.fillMaxWidth().padding(top = 12.dp))
                    }
                }
            }
        }
    }
    ProblemDialog(failure) { failure = null }
}
