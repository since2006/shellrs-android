package com.shellrs.android.about

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.EmptyState
import com.shellrs.android.app.SearchBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The lists in the app: licenses.py's and the standard texts in its assets, the plugin's in its raw
 * resources. Empty if they cannot be read, which the build and OpenSourceTest guard against.
 */
fun OpenSource.Companion.bundled(context: Context): OpenSource = runCatching {
    fun asset(path: String) = context.assets.open(path).bufferedReader().use { it.readText() }
    OpenSource.of(
        asset("licenses.json"),
        context.resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() },
    ) { spdx -> runCatching { asset("license-texts/$spdx.txt") }.getOrNull() }
}.getOrElse { OpenSource(emptyList()) }

/** 开源许可: each package, searchable, with its license's text a tap away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val openSource by produceState<OpenSource?>(null) {
        value = withContext(Dispatchers.IO) { OpenSource.bundled(context) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var searchShown by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    // Kept while a license is open, so the list is where it was on coming back.
    val list = rememberLazyListState()

    val package_ = opened?.let { id -> openSource?.packages?.firstOrNull { it.id == id } }
    if (package_ != null) {
        BackHandler { opened = null }
        LicensePage(package_) { opened = null }
        return
    }
    val closeSearch = {
        query = ""
        searchShown = false
    }
    BackHandler(enabled = searchShown, onBack = closeSearch)
    Scaffold(
        topBar = {
            if (searchShown) {
                SearchBar(query, stringResource(R.string.licenses_search), onQuery = { query = it }, onClose = closeSearch)
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    title = { Text(stringResource(R.string.settings_licenses)) },
                    actions = {
                        IconButton(onClick = { searchShown = true }) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.licenses_search))
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            val loaded = openSource
            val shown = remember(loaded, query) { loaded?.search(query).orEmpty() }
            when {
                loaded == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                shown.isEmpty() -> EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.hosts_no_results, query.trim()))
                else -> LazyColumn(Modifier.fillMaxSize(), state = list) {
                    if (query.isBlank()) {
                        item(key = "note") {
                            Text(
                                stringResource(R.string.licenses_note),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                    items(shown, key = { it.id }) { item ->
                        ListItem(
                            headlineContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        item.name,
                                        modifier = Modifier
                                            .alignByBaseline()
                                            .weight(1f, fill = false),
                                    )
                                    Text(
                                        item.version,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.alignByBaseline(),
                                    )
                                }
                            },
                            supportingContent = { Text(item.license, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.clickable { opened = item.id },
                        )
                    }
                }
            }
        }
    }
}

/** A package's license, in full. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LicensePage(item: OpenSource.Package, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.license, style = MaterialTheme.typography.titleMedium)
                if (item.url.isNotEmpty()) {
                    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
                    Text(
                        buildAnnotatedString { withLink(LinkAnnotation.Url(item.url, link)) { append(item.url) } },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (text in item.texts) {
                        Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}
