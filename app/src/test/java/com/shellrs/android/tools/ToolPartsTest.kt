package com.shellrs.android.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The row of tools over the sidebar beside a terminal. */
class ToolPartsTest {
    @Test
    fun everyToolIsInSightOrTheEdgeSaysThereAreMore() {
        val room = 312f
        assertEquals(48f, toolIconWidth(room, 4))
        assertEquals(39f, toolIconWidth(room, 8))
        for (count in 9..12) {
            val width = toolIconWidth(room, count)
            assertTrue("$count: $width", width >= 48f)
            assertEquals("half of one at the edge", 0.5f, room / width % 1f, 0.01f)
        }
    }
}
