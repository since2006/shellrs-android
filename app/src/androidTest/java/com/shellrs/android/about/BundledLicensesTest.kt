package com.shellrs.android.about

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The lists 开源许可 reads are in the app as built: the assets, the plugin's raw resource, the standard texts. */
@RunWith(AndroidJUnit4::class)
class BundledLicensesTest {
    @Test
    fun theAppHasBothListsWithTheirTexts() {
        val openSource = OpenSource.bundled(InstrumentationRegistry.getInstrumentation().targetContext)
        val names = openSource.packages.map { it.name }.toSet()
        for (shipped in listOf("Termux", "russh", "Simple Icons", "net.java.dev.jna:jna", "androidx.core:core")) {
            assertTrue("$shipped is not listed", shipped in names)
        }
        assertTrue(openSource.packages.all { it.texts.isNotEmpty() })
    }
}
