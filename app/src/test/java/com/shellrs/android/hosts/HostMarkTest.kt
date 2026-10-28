package com.shellrs.android.hosts

import com.shellrs.android.R
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class HostMarkTest {
    /** Every system's logo in the drawables is known by its key, and every key has one. */
    @Test
    fun eachLogoGoesByTheKeyTheCoreGivesItsSystem() {
        val drawables = File("src/main/res/drawable").list()!!
            .filter { it.startsWith("os_") }
            .map { it.removeSuffix(".xml") }
            .toSet()
        assertEquals(drawables, OsLogos.byKey.keys.map { "os_$it" }.toSet())
        for ((key, id) in OsLogos.byKey) {
            assertEquals(key, R.drawable::class.java.getField("os_$key").getInt(null), id)
        }
    }
}
