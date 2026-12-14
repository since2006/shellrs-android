package com.shellrs.android.status

import com.shellrs.core.HostSnapshot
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
