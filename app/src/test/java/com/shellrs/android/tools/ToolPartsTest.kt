package com.shellrs.android.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The row of tools at the top of a terminal's. */
class ToolPartsTest {
    @Test
    fun everyToolIsInSightOrTheEdgeSaysThereAreMore() {
        // A phone's panel has all eleven in sight.
        assertEquals(34f, toolIconWidth(374f, 11))
        // The sidebar beside a terminal, 320 wide.
        val room = 304f
        assertEquals(56f, toolIconWidth(room, 4))
        assertEquals(38f, toolIconWidth(room, 8))
        for (count in 10..12) {
            val width = toolIconWidth(room, count)
            assertTrue("$count: $width", width >= 44f)
            assertEquals("half of one at the edge", 0.5f, room / width % 1f, 0.01f)
        }
    }
}
