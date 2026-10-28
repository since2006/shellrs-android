package com.shellrs.android.describe

import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

class FormatTest {
    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    @Test
    fun sizesAreInDecimalUnits() {
        assertEquals("0 字节", Format.size(0u))
        assertEquals("999 字节", Format.size(999u))
        assertEquals("1 kB", Format.size(1000u))
        assertEquals("1.5 kB", Format.size(1500u))
        assertEquals("12 MB", Format.size(12_345_678u))
        assertEquals("1 TB", Format.size(1_000_000_000_000u))
    }

    @Test
    fun englishCountsOneByte() {
        Words.source = TestWords.english
        assertEquals("1 byte", Format.size(1u))
        assertEquals("2 bytes", Format.size(2u))
    }

    @Test
    fun rightsReadAsLsShowsThem() {
        assertEquals("rwxr-xr-x", Format.rights(0x1EDu))
        assertEquals("rw-r--r--", Format.rights(0x1A4u))
        // setuid, setgid and sticky, over x or not.
        assertEquals("rwsr-sr-t", Format.rights(0xFEDu))
        assertEquals("rwSr-Sr-T", Format.rights(0xFA4u))
    }

    @Test
    fun durationsSayTheTwoLargestUnits() {
        assertEquals("5 秒", Format.duration(5u))
        assertEquals("1 分 5 秒", Format.duration(65u))
        assertEquals("1 小时 5 分", Format.duration(3_900u))
    }

    @Test
    fun timesAreTheDateAndTheMinute() {
        assertEquals("2026/10/28 09:30", Format.date(1_793_179_800, ZoneOffset.UTC, Locale.SIMPLIFIED_CHINESE))
    }
}
