package com.shellrs.android.status

import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Figures as 状态 shows them, as iOS's `StatusFormat` does; the ones in words (an uptime on the
 * detail page, a disk's size) are in `StatusParts.kt`.
 */
object StatusFormat {
    /** 「43.3%」. */
    fun percent(percent: Double): String = decimals(1, 1).format(percent) + "%"

    /** A ring's figure, whole: 「43」, or 「—」 before there is one. */
    fun ring(percent: Double?): String = percent?.let { decimals(0, 0).format(it.coerceAtLeast(0.0)) } ?: "—"

    private val byteUnits = listOf("KB", "MB", "GB", "TB", "PB")

    /**
     * Memory and network in powers of 1024, as the desktop shows them: 「28.01 GB」「22.9 MB」
     * 「480 KB」, its decimals as iOS's memory count style has them.
     */
    fun bytes(bytes: ULong): String {
        if (bytes < 1024uL) {
            return "$bytes B"
        }
        var value = bytes.toDouble() / 1024
        var unit = 0
        while (value >= 1024 && unit < byteUnits.lastIndex) {
            value /= 1024
            unit++
        }
        val places = when (unit) {
            0 -> 0
            1 -> 1
            else -> 2
        }
        return "${decimals(0, places, RoundingMode.HALF_UP).format(value)} ${byteUnits[unit]}"
    }

    /** 「0.4 / 4 GB」, 「512 MB / 4 GB」: some of all there is, the unit once where it is the same. */
    fun outOf(some: String, all: String): String {
        val unit = " " + all.substringAfterLast(' ')
        return "${some.removeSuffix(unit)} / $all"
    }

    /** 「5.4 KB/s」, or 「—」 before there is one. */
    fun rate(bytesPerSecond: Double?): String =
        bytesPerSecond?.let { bytes(max(it, 0.0).roundToLong().toULong()) + "/s" } ?: "—"

    /** The units of [compactRate]. */
    val RATE_UNITS = listOf("B/s", "K/s", "M/s", "G/s", "T/s")

    /** A rate in at most four characters, and its unit apart to be shown smaller. */
    data class CompactRate(val number: String, val unit: String)

    /**
     * 「900」「B/s」, 「2」「K/s」, 「10.7」「M/s」: a rate in powers of 1024 as [rate], in at most four
     * characters, its unit apart to be shown smaller. Whole bytes; one decimal under 100, none from it.
     */
    fun compactRate(bytesPerSecond: Double?): CompactRate {
        bytesPerSecond ?: return CompactRate("—", RATE_UNITS[0])
        var value = max(bytesPerSecond, 0.0)
        var unit = 0
        // 999.5 rounds to 1000, a fifth character.
        while (value >= 999.5 && unit < RATE_UNITS.lastIndex) {
            value /= 1024
            unit++
        }
        val places = if (unit > 0 && value < 99.95) 1 else 0
        return CompactRate(decimals(0, places).format(value), RATE_UNITS[unit])
    }

    /** [compactRate] in one piece and of one width whatever it is, in a face whose letters are all as wide: 「 2.4 M/s」. */
    fun evenRate(bytesPerSecond: Double?): String = compactRate(bytesPerSecond).let { "${it.number.padStart(4)} ${it.unit}" }

    private val rateSteps = listOf(2, 4, 8, 10, 20, 40, 80, 100, 200, 400, 800)

    /** Where a chart of rates ends: a round figure whose half is round too, no lower than [highest]. */
    fun rateTop(highest: Double): Double {
        var unit = 1024.0
        while (highest > rateSteps.last() * unit) {
            unit *= 1024
        }
        return rateSteps.first { it * unit >= highest } * unit
    }

    /**
     * 「12d 6h」「15h 8m」「8m」: an uptime short enough for a card's line, whole, in its two
     * biggest units, the second left out when 0.
     */
    fun shortUptime(seconds: Double): String {
        val minutes = max(seconds, 0.0).toLong() / 60
        val days = minutes / (24 * 60)
        val hours = minutes / 60 % 24
        val rest = minutes % 60
        fun pair(big: Long, bigUnit: String, small: Long, smallUnit: String) =
            if (small > 0) "$big$bigUnit $small$smallUnit" else "$big$bigUnit"
        return when {
            days > 0 -> pair(days, "d", hours, "h")
            hours > 0 -> pair(hours, "h", rest, "m")
            else -> "${rest}m"
        }
    }

    /** 「0.20」: a load average, as `uptime` gives it. */
    fun load(value: Double): String = decimals(2, 2).format(value)

    /** Digits as both languages write them: 「.」 for the decimal point, no grouping. */
    private fun decimals(least: Int, most: Int, rounding: RoundingMode = RoundingMode.HALF_EVEN) =
        DecimalFormat("0", DecimalFormatSymbols.getInstance(Locale.ROOT)).apply {
            minimumFractionDigits = least
            maximumFractionDigits = most
            isGroupingUsed = false
            roundingMode = rounding
        }
}

/** How each core's column lies in a width: as many to a row as fit, the rows evenly filled. */
data class CoreBarGeometry(val bar: Float, val perRow: Int, val rows: Int, val gap: Float = CoreBarLayout.GAP) {
    val height: Float
        get() = rows * CoreBarLayout.HEIGHT + max(rows - 1, 0) * CoreBarLayout.ROW_GAP
}

/**
 * Each core's load as a thin column filled from the bottom, as the desktop draws them: as many to
 * a row as fit, the rows evenly filled, so a hundred cores take a few rows. In dp.
 */
object CoreBarLayout {
    const val GAP = 3f

    /** Between the columns of a few cores, which all have their full width. */
    const val WIDE_GAP = 6f
    const val ROW_GAP = 6f
    const val HEIGHT = 32f
    const val NARROWEST = 6f
    const val WIDEST = 24f

    fun geometry(width: Float, count: Int): CoreBarGeometry {
        if (count <= 0 || width <= 0) {
            return CoreBarGeometry(NARROWEST, max(count, 1), 1)
        }
        if (count * (WIDEST + WIDE_GAP) - WIDE_GAP <= width) {
            return CoreBarGeometry(WIDEST, count, 1, WIDE_GAP)
        }
        val fitting = max(1, ((width + GAP) / (NARROWEST + GAP)).toInt())
        // 100 cores at 41 a row are rows of 34, not 41, 41 and 18.
        val rows = (count + fitting - 1) / fitting
        val perRow = (count + rows - 1) / rows
        val bar = min(WIDEST, (width + GAP) / perRow - GAP)
        return CoreBarGeometry(max(bar, 1f), perRow, rows)
    }

    /** The core at ([x], [y]), or `null` between and past them. */
    fun index(x: Float, y: Float, geometry: CoreBarGeometry, count: Int): Int? {
        if (x < 0 || y < 0) {
            return null
        }
        val column = (x / (geometry.bar + geometry.gap)).toInt()
        val row = (y / (HEIGHT + ROW_GAP)).toInt()
        val index = row * geometry.perRow + column
        return index.takeIf { column < geometry.perRow && it < count }
    }
}
