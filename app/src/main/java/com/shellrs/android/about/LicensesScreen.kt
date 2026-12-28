package com.shellrs.android.about

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.withLink
import com.shellrs.android.R
import com.shellrs.android.app.DetailFrame
import com.shellrs.android.app.DetailPage
import com.shellrs.android.design.Hint
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.SearchField
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Wheel
import com.shellrs.android.tools.NothingFound
import com.shellrs.android.tools.ToolRow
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
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val openSource by produceState<OpenSource?>(null) {
        value = withContext(Dispatchers.IO) { OpenSource.bundled(context) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    // Kept while a license is open, so the list is where it was on coming back.
    val list = rememberLazyListState()

    val package_ = opened?.let { id -> openSource?.packages?.firstOrNull { it.id == id } }
    if (package_ != null) {
        BackHandler { opened = null }
        LicensePage(package_) { opened = null }
        return
    }
    BackHandler(onBack = onBack)
    DetailFrame(stringResource(R.string.settings_licenses), wide = false, onBack, list.canScrollBackward) { sides ->
        val loaded = openSource
        val shown = remember(loaded, query) { loaded?.search(query).orEmpty() }
        Column(Modifier.fillMaxSize()) {
            SearchField(
                query,
                stringResource(R.string.licenses_search),
                stringResource(R.string.hosts_clear_search),
                { query = it },
                Modifier.padding(horizontal = sides, vertical = Space.x4),
            )
            when {
                loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Wheel() }
                shown.isEmpty() -> NothingFound(query) { query = "" }
                else -> LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(horizontal = Space.x4)) {
                    if (query.isBlank()) {
                        item(key = "note") { Hint(stringResource(R.string.licenses_note), Modifier.padding(Space.x12)) }
                    }
                    items(shown, key = { it.id }) { item -> ToolRow("${item.name} ${item.version}", { opened = item.id }, details = item.license) }
                    item(key = "foot") { PageFoot() }
                }
            }
        }
    }
}

/** A package's license, in full. */
@Composable
private fun LicensePage(item: OpenSource.Package, onBack: () -> Unit) {
    DetailPage(item.title, wide = false, onBack = onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.x4)) {
            Text(item.license, style = Type.item, color = Theme.colors.text)
            if (item.url.isNotEmpty()) {
                val link = TextLinkStyles(SpanStyle(color = Theme.colors.accent))
                Text(buildAnnotatedString { withLink(LinkAnnotation.Url(item.url, link)) { append(item.url) } }, style = Type.data)
            }
        }
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(Space.x16)) {
                for (text in item.texts) {
                    Text(text, style = Type.code, color = Theme.colors.textSoft)
                }
            }
        }
    }
}
