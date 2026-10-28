package com.shellrs.android.describe

import com.shellrs.android.R
import com.shellrs.android.app.Words
import java.text.DecimalFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Sizes and times as the file lists show them. */
object Format {
    private val units = listOf("kB", "MB", "GB", "TB", "PB")

    /**
     * A byte count in decimal units (1 kB = 1000 bytes), as iOS's ByteCountFormatter(.file) and
     * Android's formatShortFileSize show it; worked out here so JVM tests see the same.
     */
    fun size(bytes: ULong): String {
        if (bytes < 1000u) {
            return Words.count(R.plurals.format_bytes, bytes.toInt().coerceAtLeast(0), bytes.toLong())
        }
        var value = bytes.toDouble() / 1000
        var unit = 0
        while (value >= 1000 && unit < units.lastIndex) {
            value /= 1000
            unit++
        }
        val pattern = if (value < 10) "0.#" else "0"
        return "${DecimalFormat(pattern).format(value)} ${units[unit]}"
    }

    /** A time (Unix seconds): the date in numbers, the time to the minute. */
    fun date(seconds: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(zone)
            .format(Instant.ofEpochSecond(seconds))

    /** A time (Unix seconds) in full: the date in words, the time to the second, as a file's details show it. */
    fun longDate(seconds: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(zone)
            .format(Instant.ofEpochSecond(seconds))

    /**
     * Mode bits as `ls -l` shows them: `rwxr-xr-x`, with setuid, setgid and sticky as `s`/`S` and
     * `t`/`T`, as the desktop's 权限 column.
     */
    fun rights(mode: UInt): String {
        val special = listOf(Triple(0x800u, 's', 'S'), Triple(0x400u, 's', 'S'), Triple(0x200u, 't', 'T'))
        val rights = StringBuilder()
        for ((index, bit) in special.withIndex()) {
            val bits = (mode shr (6 - index * 3)) and 7u
            rights.append(if (bits and 4u != 0u) 'r' else '-')
            rights.append(if (bits and 2u != 0u) 'w' else '-')
            val execute = bits and 1u != 0u
            if (mode and bit.first != 0u) {
                rights.append(if (execute) bit.second else bit.third)
            } else {
                rights.append(if (execute) 'x' else '-')
            }
        }
        return rights.toString()
    }

    /** [seconds] as 「1 小时 5 分」, 「1 分 5 秒」 or 「5 秒」. */
    fun duration(seconds: ULong): String {
        val total = seconds.toLong()
        val hours = total / 3600
        val minutes = total % 3600 / 60
        val rest = total % 60
        return when {
            hours > 0 -> Words.get(R.string.format_hours_minutes, hours, minutes)
            minutes > 0 -> Words.get(R.string.format_minutes_seconds, minutes, rest)
            else -> Words.get(R.string.format_seconds, rest)
        }
    }
}
