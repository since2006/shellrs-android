package com.shellrs.android.snippets

import com.shellrs.android.TestCore
import com.shellrs.android.describe.Describe
import com.shellrs.android.snippets.SnippetsModel.Row
import com.shellrs.core.SnippetCategoryDraft
import com.shellrs.core.SnippetDraft
import com.shellrs.core.StoreException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 命令片段 kept in the core's store, listed and searched as the desktop's sidebar lists them. As iOS's `SnippetsModelTests`. */
class SnippetsModelTest {
    private val test = TestCore()
    private val model = SnippetsModel(test.core.store())

    @After
    fun tearDown() = test.close()

    private fun snippet(name: String, command: String = name, category: ULong? = null, run: Boolean = false): ULong =
        model.save(null, SnippetDraft(name, command, category, run))

    private fun category(name: String, parent: ULong? = null): ULong = model.saveCategory(null, SnippetCategoryDraft(name, parent))

    /** The list as text: a category as 「▸ name (count)」 or 「▾ name (count)」, a snippet by name, indented by depth. */
    private fun shown(query: String = ""): List<String> = model.rows(query).map { row ->
        "  ".repeat(row.depth) + when (row) {
            is Row.Category -> "${if (row.folded) "▸" else "▾"} ${row.category.name} (${row.count})"
            is Row.Item -> row.snippet.name
        }
    }

    @Test
    fun theListIsTheDesktopsCategoriesFirstAtEachLevel() {
        assertEquals(emptyList<String>(), shown())
        val ops = category("运维")
        val docker = category("Docker", ops)
        category("Web")
        snippet("磁盘", "df -h")
        snippet("容器", "docker ps", docker)
        snippet("重启 nginx", "systemctl restart nginx", ops, run = true)

        assertEquals(
            listOf("▾ 运维 (2)", "  ▾ Docker (1)", "    容器", "  重启 nginx", "▾ Web (0)", "磁盘"),
            shown(),
        )
        model.toggleFolded(ops)
        assertEquals(listOf("▸ 运维 (2)", "▾ Web (0)", "磁盘"), shown())
        // A search looks in folded ones and leaves out the categories with nothing that matches.
        assertEquals(listOf("▾ 运维 (1)", "  ▾ Docker (1)", "    容器"), shown("DOCKER"))
        assertEquals(listOf("▾ 运维 (1)", "  重启 nginx"), shown("restart  ngi"))
        assertEquals(emptyList<String>(), shown("nothing"))
        // A snippet saved into a folded category does not open it; a category saved into one does.
        model.saveCategory(null, SnippetCategoryDraft("日志", ops))
        assertEquals("▾ 运维 (2)", shown().first())

        assertEquals(
            listOf("运维", "运维 / Docker", "运维 / 日志", "Web"),
            model.categoryOptions().map { it.second },
        )
        // A category cannot go into itself, nor into what is in it.
        assertEquals(listOf("Web"), model.categoryOptions(excluded = ops).map { it.second })
    }

    @Test
    fun editingKeepsWhatTheStoreAllows() {
        val ops = category("运维")
        val id = snippet("磁盘", "df -h", ops)
        model.save(id, SnippetDraft("磁盘用量", "df -h\ndu -sh *", null, true))
        val saved = model.snippet(id)!!
        assertEquals("磁盘用量", saved.name)
        assertEquals("df -h\ndu -sh *", saved.command)
        assertNull(saved.category)
        assertTrue(saved.runOnClick)

        for ((draft, problem) in listOf(
            SnippetDraft(" ", "ls", null, false) to StoreException.SnippetName(),
            SnippetDraft("ls", "  ", null, false) to StoreException.SnippetCommand(),
        )) {
            try {
                model.save(null, draft)
                fail("saved $draft")
            } catch (e: StoreException) {
                assertEquals(Describe.store(problem), Describe.store(e))
            }
        }
        try {
            category("运维")
            fail("two categories of one name at one level")
        } catch (e: StoreException) {
            assertEquals(Describe.store(StoreException.SnippetCategoryNameTaken()), Describe.store(e))
        }
        val inside = category("Docker", ops)
        try {
            model.saveCategory(ops, SnippetCategoryDraft("运维", inside))
            fail("moved into what is in it")
        } catch (e: StoreException) {
            assertEquals(Describe.store(StoreException.SnippetCategoryIntoItself()), Describe.store(e))
        }
        assertEquals(1, model.snippets.size)
    }

    @Test
    fun deletingACategoryTakesWhatIsInIt() {
        val ops = category("运维")
        val docker = category("Docker", ops)
        snippet("容器", "docker ps", docker)
        snippet("磁盘", "df -h", ops)
        snippet("时间", "date")
        val opsCategory = model.category(ops)!!
        assertEquals(2, model.snippetsIn(opsCategory))
        model.toggleFolded(ops)
        model.deleteCategory(opsCategory)
        assertEquals(listOf("时间"), shown())
        assertTrue(model.categories.isEmpty())
        // What it remembered of the folded one goes with it.
        assertFalse(ops in model.folded)
        model.delete(model.snippets.single())
        assertTrue(model.snippets.isEmpty())
    }

    @Test
    fun theStoreChangingElsewhereIsReadAgain() {
        // As sync or another page saves.
        val store = test.core.store()
        store.addSnippet(SnippetDraft("磁盘", "df -h", null, false))
        assertTrue(model.snippets.isEmpty())
        model.reload()
        assertEquals(listOf("磁盘"), shown())
    }
}
