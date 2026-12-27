package com.shellrs.android.design

import androidx.compose.ui.graphics.vector.PathParser
import org.junit.Assert.assertTrue
import org.junit.Test

/** The icons `generate.py` writes, each as Compose reads it. */
class LucideTest {
    @Test
    fun everyIconIsRead() {
        for (icon in Lucide.entries) {
            assertTrue(icon.name, PathParser().parsePathString(icon.data).toNodes().size > 1)
        }
    }
}
