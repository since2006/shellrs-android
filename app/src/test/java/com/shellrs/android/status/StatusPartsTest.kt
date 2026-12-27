package com.shellrs.android.status

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How 状态 lays out each core's column, and how its figures read: as iOS's `StatusPartsTests`. */
class StatusPartsTest {
    @Test
    fun manyCoresTakeAFewEvenRows() {
        val geometry = CoreBarLayout.geometry(WIDTH, 128)
        assertEquals(4, geometry.rows)
        assertEquals(32, geometry.perRow)
        assertTrue(geometry.bar >= 6)
        // The widest row fits.
        val row = geometry.perRow * geometry.bar + (geometry.perRow - 1) * 3
        assertTrue(row <= WIDTH + 0.001f)
        assertEquals((4 * 32 + 3 * 6).toFloat(), geometry.height)
    }

    @Test
    fun theRowsAreFilledEvenly() {
        // 41 fit to a row: three rows of 34, not 41, 41 and 18.
        val geometry = CoreBarLayout.geometry(WIDTH, 100)
        assertEquals(3, geometry.rows)
        assertEquals(34, geometry.perRow)
    }

    @Test
    fun fewCoresAreOneRowOfWiderColumns() {
        val geometry = CoreBarLayout.geometry(WIDTH, 4)
        assertEquals(1, geometry.rows)
        assertEquals(4, geometry.perRow)
        assertEquals(24f, geometry.bar)
        assertEquals(6f, geometry.gap)
        assertEquals(1, CoreBarLayout.index(24f + 6 + 1, 1f, geometry, 4))
        // Twelve have that room, thirteen do not.
        assertEquals(24f, CoreBarLayout.geometry(WIDTH, 12).bar)
        val more = CoreBarLayout.geometry(WIDTH, 14)
        assertEquals(1, more.rows)
        assertEquals(3f, more.gap)
        assertTrue(more.bar <= 24f)
    }

    @Test
    fun beforeItIsMeasuredItIsOneRow() {
        val geometry = CoreBarLayout.geometry(0f, 16)
        assertEquals(1, geometry.rows)
        assertEquals(32f, geometry.height)
    }

    @Test
    fun aRateIsAtMostFourCharactersAndItsUnit() {
        val cases = listOf(
            0.0 to ("0" to "B/s"),
            900.0 to ("900" to "B/s"),
            999.4 to ("999" to "B/s"),
            // Not 「1000 B/s」, five characters.
            999.5 to ("1" to "K/s"),
            2048.0 to ("2" to "K/s"),
            1.6 * 1024 * 1024 to ("1.6" to "M/s"),
            10.74 * 1024 * 1024 to ("10.7" to "M/s"),
            99.96 * 1024 to ("100" to "K/s"),
            898.0 * 1024 to ("898" to "K/s"),
            999.7 * 1024 to ("1" to "M/s"),
            3.0 * 1024 * 1024 * 1024 to ("3" to "G/s"),
            -5.0 to ("0" to "B/s"),
            null to ("—" to "B/s"),
        )
        for ((bytes, expected) in cases) {
            val rate = StatusFormat.compactRate(bytes)
            assertEquals("$bytes", expected.first, rate.number)
            assertEquals("$bytes", expected.second, rate.unit)
            assertTrue(rate.number.length <= 4)
        }
    }

    @Test
    fun aRateOnACardIsOneWidth() {
        for (bytes in listOf(null, 0.0, 999.0, 1.6 * 1024 * 1024, 10.74 * 1024 * 1024)) {
            assertEquals("$bytes", 8, StatusFormat.evenRate(bytes).length)
        }
        assertEquals(" 1.6 M/s", StatusFormat.evenRate(1.6 * 1024 * 1024))
    }

    @Test
    fun aChartOfRatesEndsAtARoundFigureOverTheHighest() {
        val kilo = 1024.0
        val cases = listOf(
            0.0 to 2 * kilo,
            1.5 * kilo to 2 * kilo,
            2 * kilo to 2 * kilo,
            9 * kilo to 10 * kilo,
            130 * kilo to 200 * kilo,
            700 * kilo to 800 * kilo,
            900 * kilo to 2 * kilo * kilo,
            2.4 * kilo * kilo to 4 * kilo * kilo,
        )
        for ((highest, top) in cases) {
            assertEquals("$highest", top, StatusFormat.rateTop(highest), 0.0)
        }
    }

    @Test
    fun someOfAllSaysTheUnitOnce() {
        assertEquals("0.4 / 4 GB", StatusFormat.outOf("0.4 GB", "4 GB"))
        assertEquals("512 MB / 4 GB", StatusFormat.outOf("512 MB", "4 GB"))
    }

    @Test
    fun anUptimeOnACardIsShortAndWhole() {
        val minute = 60.0
        val hour = 60 * minute
        val day = 24 * hour
        assertEquals("0m", StatusFormat.shortUptime(0.0))
        assertEquals("0m", StatusFormat.shortUptime(59.0))
        assertEquals("8m", StatusFormat.shortUptime(8 * minute))
        assertEquals("15h 8m", StatusFormat.shortUptime(15 * hour + 8 * minute))
        assertEquals("15h", StatusFormat.shortUptime(15 * hour + 30))
        assertEquals("12d 6h", StatusFormat.shortUptime(12 * day + 6 * hour + 59 * minute))
        assertEquals("12d", StatusFormat.shortUptime(12 * day + 30 * minute))
        assertEquals("400d", StatusFormat.shortUptime(400 * day))
    }

    @Test
    fun aTapFindsTheCoreUnderIt() {
        val geometry = CoreBarLayout.geometry(WIDTH, 100)
        val column = geometry.bar + 3
        // Row 1, column 2.
        assertEquals(34 + 2, CoreBarLayout.index(2 * column + 1, 38f + 1, geometry, 100))
        // The last row has 32: nothing at its 34th place.
        assertNull(CoreBarLayout.index(33 * column + 1, 2 * 38f + 1, geometry, 100))
        // Below the last row, and right of the widest.
        assertNull(CoreBarLayout.index(1f, 3 * 38f + 1, geometry, 100))
        assertNull(CoreBarLayout.index(34 * column + 1, 1f, geometry, 100))
    }

    @Test
    fun figuresReadAsTheDesktopsDo() {
        assertEquals("43.3%", StatusFormat.percent(43.27))
        assertEquals("0.0%", StatusFormat.percent(0.0))
        assertEquals("43", StatusFormat.ring(43.4))
        assertEquals("—", StatusFormat.ring(null))
        assertEquals("5.82", StatusFormat.load(5.8199))
        assertEquals("0.20", StatusFormat.load(0.2))
        assertEquals("512 B", StatusFormat.bytes(512uL))
        assertEquals("480 KB", StatusFormat.bytes(480uL * 1024uL))
        assertEquals("22.9 MB", StatusFormat.bytes((22.9 * 1024 * 1024).toULong()))
        assertEquals("28.01 GB", StatusFormat.bytes((28.01 * 1024 * 1024 * 1024).toULong()))
        assertEquals("6.2 MB/s", StatusFormat.rate(6.2 * 1024 * 1024))
        assertEquals("—", StatusFormat.rate(null))
    }

    companion object {
        /** An iPhone's list row, as iOS's test has it. */
        const val WIDTH = 370f
    }
}
