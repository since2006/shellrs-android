package com.shellrs.android.snippets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.core.HostStore
import com.shellrs.core.Snippet
import com.shellrs.core.SnippetCategory
import com.shellrs.core.SnippetCategoryDraft
import com.shellrs.core.SnippetDraft

/**
 * 命令片段: the commands kept for every host, in categories that nest as host groups do, as the
 * desktop's right sidebar has them. They are the desktop's own, in the same database and synced
 * with it: a copy of the store's here, read again whenever the store says it changed.
 *
 * Its state changes on the main thread; the store's calls are quick.
 */
class SnippetsModel(private val store: HostStore) {
    var snippets by mutableStateOf(emptyList<Snippet>())
        private set
    var categories by mutableStateOf(emptyList<SnippetCategory>())
        private set

    /** The categories folded away, while the app runs: all are open at first, as on the desktop. */
    var folded by mutableStateOf(emptySet<ULong>())
        private set

    init {
        reload()
    }

    fun reload() {
        snippets = store.snippets()
        categories = store.snippetCategories()
        val ids = categories.map { it.id }.toSet()
        folded = folded.filterTo(HashSet()) { it in ids }
    }

    fun snippet(id: ULong): Snippet? = snippets.firstOrNull { it.id == id }

    fun category(id: ULong): SnippetCategory? = categories.firstOrNull { it.id == id }

    fun toggleFolded(category: ULong) {
        folded = if (category in folded) folded - category else folded + category
    }

    /** A line of the list. [depth] is how many categories it is in. */
    sealed interface Row {
        val depth: Int

        /** A category's heading, what is in it after it unless [folded]; [count] the snippets in it and in those inside it, the matching ones while searching. */
        data class Category(val category: SnippetCategory, override val depth: Int, val count: Int, val folded: Boolean) : Row

        data class Item(val snippet: Snippet, override val depth: Int) : Row
    }

    /**
     * The list, as the desktop's: at each level its categories, then its snippets, each in the
     * desktop's order; the snippets of no category last, at the top. A search lists what matches,
     * folded or not, with the categories it is in, and leaves out the categories with nothing that
     * does.
     */
    fun rows(query: String): List<Row> {
        val searching = query.isNotBlank()
        val rows = mutableListOf<Row>()
        fun list(parent: ULong?, depth: Int, into: MutableList<Row>): Int {
            // Deeper than there are categories only through a cycle: stop rather than go on for ever.
            if (depth > categories.size) {
                return 0
            }
            var count = 0
            for (category in categories.filter { it.parent == parent }) {
                val inside = mutableListOf<Row>()
                val held = list(category.id, depth + 1, inside)
                // A new category shows, empty, until something goes in it.
                if (searching && held == 0) {
                    continue
                }
                val isFolded = !searching && category.id in folded
                into += Row.Category(category, depth, held, isFolded)
                if (!isFolded) {
                    into += inside
                }
                count += held
            }
            val own = snippets.filter { it.category == parent && matches(it, query) }
            into += own.map { Row.Item(it, depth) }
            return count + own.size
        }
        list(null, 0, rows)
        return rows
    }

    /**
     * Every category with its whole path (「Docker / compose」), depth first in the list's order,
     * for the forms' pickers. [excluded] is left out with everything in it: a category cannot move
     * into itself.
     */
    fun categoryOptions(excluded: ULong? = null): List<Pair<ULong, String>> {
        val options = mutableListOf<Pair<ULong, String>>()
        fun collect(parent: ULong?, prefix: String, depth: Int) {
            if (depth > categories.size) {
                return
            }
            for (category in categories.filter { it.parent == parent && it.id != excluded }) {
                val path = if (prefix.isEmpty()) category.name else "$prefix / ${category.name}"
                options += category.id to path
                collect(category.id, path, depth + 1)
            }
        }
        collect(null, "", 0)
        return options
    }

    /** Saves a new snippet, or the changes to [id]; its id. Throws the store's error, nothing changed. */
    fun save(id: ULong?, draft: SnippetDraft): ULong {
        val saved = if (id != null) {
            store.updateSnippet(id, draft)
            id
        } else {
            store.addSnippet(draft)
        }
        reload()
        return saved
    }

    fun delete(snippet: Snippet) {
        store.deleteSnippet(snippet.id)
        reload()
    }

    /** Saves a new category, or the changes to [id]; its id. A new one shows open. */
    fun saveCategory(id: ULong?, draft: SnippetCategoryDraft): ULong {
        val saved = if (id != null) {
            store.updateSnippetCategory(id, draft)
            id
        } else {
            store.addSnippetCategory(draft)
        }
        // Where it went, open, so it can be seen.
        draft.parent?.let { folded = folded - it }
        reload()
        return saved
    }

    /** How many snippets deleting [category] takes with it. */
    fun snippetsIn(category: SnippetCategory): Int = store.snippetsInCategory(category.id).toInt()

    fun deleteCategory(category: SnippetCategory) {
        store.deleteSnippetCategory(category.id)
        reload()
    }

    companion object {
        /** Whether every word of [query], in any case, is in the snippet's name or its command, as the desktop searches. */
        fun matches(snippet: Snippet, query: String): Boolean {
            val words = query.split(Regex("\\s+")).filter { it.isNotEmpty() }
            return words.all { snippet.name.contains(it, ignoreCase = true) || snippet.command.contains(it, ignoreCase = true) }
        }
    }
}
