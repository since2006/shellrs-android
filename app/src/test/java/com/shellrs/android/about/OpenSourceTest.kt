package com.shellrs.android.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 开源许可 lists what the app ships, each with its license's text. */
class OpenSourceTest {
    // The two lists the app reads: scripts/licenses.py's, and the plugin's for this variant (see
    // app/build.gradle.kts).
    private val openSource = OpenSource.of(
        File("src/main/assets/licenses.json").readText(),
        File(checkNotNull(System.getProperty("shellrs.aboutlibraries")) { "run by Gradle, which names the list" }).readText(),
    ) { spdx -> File("src/main/assets/license-texts/$spdx.txt").takeIf { it.exists() }?.readText() }
    private val names = openSource.packages.map { it.name }.toSet()

    @Test
    fun theListHasWhatTheAppShips() {
        for (shipped in listOf(
            "Termux", "russh", "tokio", "uniffi", "jni", "rustls-platform-verifier-android", "Simple Icons",
            "JetBrains Mono", "Lucide",
            "net.java.dev.jna:jna", "androidx.core:core", "androidx.work:work-runtime", "sh.calvin.reorderable:reorderable",
            "com.google.zxing:core", "androidx.camera:camera-core",
        )) {
            assertTrue("$shipped is not listed", shipped in names)
        }
        // shell-rs's own crates are the app, not what it uses; a BOM ships nothing; the verifier's
        // AAR is the crate above.
        assertTrue(names.none { it.startsWith("shellrs") || it.endsWith("-bom") })
        assertFalse("org.rustls:rustls-platform-verifier" in names)
        // A crate is there once for each version linked; the page tells them apart by this.
        assertEquals(openSource.packages.size, openSource.packages.map { it.id }.toSet().size)
        for (item in openSource.packages) {
            assertTrue("${item.title} has no license", item.license.isNotBlank())
            assertTrue("${item.title} has no license text", item.texts.isNotEmpty() && item.texts.none { it.isBlank() })
        }
    }

    @Test
    fun ofAChoiceTheOneTaken() {
        val jna = openSource.packages.single { it.name == "net.java.dev.jna:jna" }
        assertEquals("Apache-2.0", jna.license)
        assertTrue(jna.texts.single().trimStart().startsWith("Apache License"))
        // Without a license file of its own, the standard text of the one there is one of.
        assertEquals("Apache-2.0", openSource.packages.single { it.name == "jni" }.license)
        assertEquals("Simple Icons", openSource.packages.single { it.version.isEmpty() }.title)
    }

    @Test
    fun searchedByNameOrLicense() {
        assertEquals(openSource.packages, openSource.search("  "))
        assertTrue(openSource.search("RUSSH").isNotEmpty())
        assertTrue(openSource.search("russh").all { "russh" in it.name })
        val mpl = openSource.search("mpl-2.0")
        assertTrue("uniffi" in mpl.map { it.name })
        assertTrue(mpl.all { "MPL-2.0" in it.license })
        assertTrue(openSource.search("no such package").isEmpty())
    }
}
