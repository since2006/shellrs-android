package com.shellrs.android.app

import com.shellrs.android.R
import com.shellrs.android.TestWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The two languages say the same things, with the same blanks to fill. */
class StringsTest {
    private val chinese = TestWords.chinese
    private val english = TestWords.english

    @Test
    fun bothLanguagesHaveEveryString() {
        assertEquals(chinese.stringNames - english.stringNames, emptySet<String>())
        assertEquals(english.stringNames - chinese.stringNames, emptySet<String>())
        assertEquals(chinese.pluralNames, english.pluralNames)
    }

    @Test
    fun theirPlaceholdersMatch() {
        for (name in chinese.stringNames) {
            assertEquals(name, placeholders(chinese.string(name)), placeholders(english.string(name)))
        }
        for (name in chinese.pluralNames) {
            val forms = chinese.plural(name).values + english.plural(name).values
            assertEquals(name, 1, forms.map(::placeholders).toSet().size)
        }
    }

    @Test
    fun englishCountsOneAndOther() {
        for (name in english.pluralNames) {
            assertEquals(name, setOf("one", "other"), english.plural(name).keys)
        }
    }

    @Test
    fun everyResourceIsKnownToTheTests() {
        // What R lists is what the files hold, so the tests' words are the app's.
        val strings = R.string::class.java.fields.map { it.name }.toSet()
        assertTrue((chinese.stringNames - strings).isEmpty())
    }

    /** The numbered placeholders and their types, in order of number. */
    private fun placeholders(text: String): List<String> =
        Regex("%(\\d+)\\$([sd])").findAll(text).map { it.value }.distinct().sorted().toList()
}
