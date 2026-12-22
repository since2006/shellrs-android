package com.shellrs.android.status

import com.shellrs.core.DiskUsage
import com.shellrs.core.Host
import com.shellrs.core.HostSnapshot
import com.shellrs.core.HostStatus
import com.shellrs.core.HostSystem
import com.shellrs.core.InterfaceRate

// What the pages of 状态 take from the core's readings besides what they carry.

/** Time since boot, in seconds. */
val HostSnapshot.uptime: Double?
    get() = uptimeSeconds?.toDouble()

/** The interfaces worth a row: not loopback, and not one that never carried a byte. */
val HostSnapshot.busyInterfaces: List<InterfaceRate>
    get() = interfaces.filter { !it.idle }

/** The cores, as a count the pages put into words. */
val HostSnapshot.cores: Int
    get() = coreCount.toInt()

/** The last few minutes, as the charts draw them. */
val HostStatus.points: List<HostMonitor.Point>
    get() = history.map { HostMonitor.Point(it.atMs.toLong(), it.cpu, it.memory, it.received, it.transmitted) }

/** What a host's details show of it: 状态's own connection reads them, or a terminal's. */
interface HostReadings {
    val host: Host
    val system: HostSystem?
    val snapshot: HostSnapshot?
    val disks: List<DiskUsage>?

    /** `null` where there is no systemd, or until read. */
    val failedUnits: List<String>?

    /** The last few minutes, oldest first. */
    val history: List<HostMonitor.Point>
}
