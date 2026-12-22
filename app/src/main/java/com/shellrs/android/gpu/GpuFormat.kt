package com.shellrs.android.gpu

import java.util.Locale

/** Figures of GPUs and NPUs as the desktop writes them (its `src/gpu/model.rs`): amounts as cards are sold. */
object GpuFormat {
    private const val GIB = 1024.0 * 1024 * 1024
    private const val MIB = 1024.0 * 1024

    private fun number(value: Double, places: Int): String = String.format(Locale.ROOT, "%.${places}f", value)

    /**
     * 「61.2 / 80 GB」, 「512 MB / 24 GB」: memory in use and in all. A total of tens of GB reads
     * whole; what is in use in GB goes without its unit, which the total gives.
     */
    fun memory(used: ULong?, total: ULong?): String {
        val whole = total?.toDouble()?.let {
            when {
                it >= 10 * GIB -> "${number(it / GIB, 0)} GB"
                it >= GIB -> "${number(it / GIB, 1)} GB"
                else -> "${number(it / MIB, 0)} MB"
            }
        } ?: return amount(used)
        val part = used?.toDouble()?.let { if (it >= GIB) number(it / GIB, 1) else "${number(it / MIB, 0)} MB" }
        return "${part ?: "—"} / $whole"
    }

    /** 「12.4 GB」: a process's share of a device's memory. */
    fun amount(bytes: ULong?): String = bytes?.toDouble()?.let {
        if (it >= GIB) "${number(it / GIB, 1)} GB" else "${number(it / MIB, 0)} MB"
    } ?: "—"

    /** 「65 °C」. */
    fun temperature(celsius: Float?): String = celsius?.let { "${number(it.toDouble(), 0)} °C" } ?: "—"

    /** 「512 W」, or 「512 / 700 W」 with the most it may draw. */
    fun power(watts: Float?, limit: Float? = null): String = when {
        watts == null -> "—"
        limit == null -> "${number(watts.toDouble(), 0)} W"
        else -> "${number(watts.toDouble(), 0)} / ${number(limit.toDouble(), 0)} W"
    }

    /** 「92%」. */
    fun share(percent: Float?): String = percent?.let { "${number(it.toDouble(), 0)}%" } ?: "—"
}
