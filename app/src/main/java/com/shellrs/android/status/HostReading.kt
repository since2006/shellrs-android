package com.shellrs.android.status

/** Which parts a reading asks for besides the load, which every one does. */
data class ReadingParts(
    /**
     * Host name, architecture, system, kernel, CPU model and page size: once per connection, as
     * they do not change while connected.
     */
    val system: Boolean = false,
    /** Every half minute or so: disks fill slowly, and `df` is the slowest part of a reading. */
    val disks: Boolean = false,
    /** The detail page's: TCP, the users and the processes. */
    val details: Boolean = false,
    /** The detail page's, every half minute: systemd's failed units. */
    val services: Boolean = false,
)

/**
 * Reading a Linux host for 状态: one command, and the parser for what it prints. The load is the
 * desktop's 系统监控 command (its `src/monitor/linux.rs`), with the load average and disk I/O; the
 * detail page adds TCP, the processes (as the desktop's 进程管理 reads them) and systemd's failed
 * units. As iOS's `HostReading`, word for word: the command especially.
 */
object HostReading {
    /** The parts asked once per connection. */
    private const val SYSTEM =
        "echo @@host; uname -n; echo @@arch; uname -m; " +
            "echo @@os; (. /etc/os-release && echo \"\$PRETTY_NAME\") 2>/dev/null || uname -sr; " +
            "echo @@kernel; uname -r; " +
            "echo @@cpu; grep -E \"^(model name|Hardware|Processor|cpu model)\" /proc/cpuinfo | head -n 1; " +
            "echo @@page; getconf PAGESIZE 2>/dev/null; "

    /**
     * The load, every reading. Shell built-ins only (`read`, `case`, `echo`), so the one process a
     * reading starts on the host is the `sh` running it; `/proc/stat` and `/proc/meminfo` are read
     * only as far as the lines it needs, which come first.
     */
    private const val LOAD =
        "echo @@uptime; read -r line < /proc/uptime; echo \"\$line\"; " +
            "echo @@loadavg; read -r line < /proc/loadavg; echo \"\$line\"; " +
            "echo @@stat; while read -r line; do case \"\$line\" in cpu*) echo \"\$line\";; *) break;; esac; " +
            "done < /proc/stat; " +
            "echo @@memory; while read -r line; do case \"\$line\" in " +
            "MemTotal:*|MemFree:*|MemAvailable:*|Buffers:*|Cached:*|SwapTotal:*) echo \"\$line\";; " +
            "SwapFree:*) echo \"\$line\"; break;; esac; done < /proc/meminfo; " +
            "echo @@net; while read -r line; do echo \"\$line\"; done < /proc/net/dev; " +
            "echo @@route; while read -r line; do echo \"\$line\"; done < /proc/net/route; " +
            "echo @@diskstats; while read -r line; do echo \"\$line\"; done < /proc/diskstats; "

    /** `df -l` keeps to local file systems, so a dead network mount cannot hold it up; a `df` without `-l` (BusyBox) runs plain. */
    private const val DISKS = "echo @@df; df -kPl 2>/dev/null || df -kP 2>/dev/null; "

    /** The most processes a reading lists: some 300 bytes of `/proc` each, and a command's output keeps 1 MiB. */
    const val PROCESS_LIMIT = 2500

    /** Built-ins again, as the desktop's 进程管理: each process's `stat` line, with its owner's uid from `status`. */
    private const val DETAILS =
        "echo @@snmp; while read -r line; do case \"\$line\" in Tcp:*) echo \"\$line\";; esac; " +
            "done < /proc/net/snmp; " +
            "echo @@sockstat; while read -r line; do echo \"\$line\"; done < /proc/net/sockstat; " +
            "echo @@users; while IFS=: read -r name x uid rest; do echo \"\$uid \$name\"; done < /etc/passwd; " +
            "echo @@processes; n=0; for d in /proc/[0-9]*; do " +
            "n=\$((n+1)); if test \$n -gt $PROCESS_LIMIT; then break; fi; " +
            "read -r stat < \$d/stat || continue; uid=; " +
            "while read -r key value rest; do case \$key in Uid:) uid=\$value; break;; esac; done < \$d/status; " +
            "echo \"\$uid \$stat\"; done 2>/dev/null; "

    /** Only where there is a systemd to ask: no section at all otherwise. */
    private const val SERVICES =
        "if command -v systemctl >/dev/null 2>&1; then echo @@failed; " +
            "systemctl list-units --state=failed --no-legend --plain --no-pager 2>/dev/null; fi; "

    /**
     * What 状态 runs on the host for a reading: `/proc` and `df`, each part under an `@@` line of its
     * own.
     *
     * One line, in single quotes for `sh -c`, so that whatever the login shell is (bash, zsh, fish,
     * csh) it hands the script to `sh` untouched: the script has no single quote, and no `!` for csh
     * to expand.
     */
    fun command(parts: ReadingParts): String =
        "sh -c 'export LC_ALL=C; if test -r /proc/stat; then " +
            (if (parts.system) SYSTEM else "") +
            LOAD +
            (if (parts.disks) DISKS else "") +
            (if (parts.details) DETAILS else "") +
            (if (parts.services) SERVICES else "") +
            "else echo @@unsupported; uname -s; fi'"

    /** What the command's output said. */
    sealed interface Parsed {
        data class Reading(val reading: RawReading) : Parsed

        /** Not a Linux host. Holds `uname -s` when the host has one: 「Darwin」. */
        data class Unsupported(val system: String?) : Parsed
    }

    fun parse(output: String): Parsed {
        val sections = HashMap<String, MutableList<String>>()
        var current: MutableList<String>? = null
        for (raw in output.split('\n')) {
            val line = raw.removeSuffix("\r")
            if (line.startsWith("@@")) {
                current = sections.getOrPut(line.substring(2).trim(), ::mutableListOf)
            } else {
                current?.add(line)
            }
        }
        fun section(name: String): List<String> = sections[name].orEmpty()
        fun first(name: String): String? = section(name).map { it.trim() }.firstOrNull { it.isNotEmpty() }

        val (cpu, cores) = parseStat(section("stat"))
        // A shell other than sh's (cmd.exe) prints nothing we know.
        cpu ?: return Parsed.Unsupported(first("unsupported"))
        val system = if ("host" in sections) {
            SystemInfo(
                hostName = first("host") ?: "",
                arch = first("arch") ?: "",
                os = first("os") ?: "Linux",
                kernel = first("kernel") ?: "",
                cpuModel = first("cpu")?.let { line -> line.indexOf(':').takeIf { it >= 0 }?.let { line.substring(it + 1).trim() } } ?: "",
                pageSize = first("page")?.toULongOrNull(),
            )
        } else {
            null
        }
        return Parsed.Reading(
            RawReading(
                system = system,
                uptime = first("uptime")?.let(::fields)?.firstOrNull()?.toDoubleOrNull(),
                load = first("loadavg")?.let(::parseLoad),
                cpu = cpu,
                cores = cores,
                memory = parseMemory(section("memory")),
                interfaces = parseInterfaces(section("net")),
                defaultRoute = parseDefaultRoute(section("route")),
                disks = if ("df" in sections) parseDisks(section("df")) else null,
                diskIO = if ("diskstats" in sections) parseDiskStats(section("diskstats")) else null,
                tcp = if ("snmp" in sections || "sockstat" in sections) parseTcp(section("snmp"), section("sockstat")) else null,
                users = if ("users" in sections) parseUsers(section("users")) else null,
                processes = if ("processes" in sections) section("processes").mapNotNull(::parseProcess) else null,
                failedUnits = if ("failed" in sections) parseFailedUnits(section("failed")) else null,
            ),
        )
    }

    /** `/proc/stat`'s `cpu` lines: the machine, then each core. */
    fun parseStat(lines: List<String>): Pair<CpuTimes?, List<CpuTimes>> {
        var total: CpuTimes? = null
        val cores = mutableListOf<CpuTimes>()
        for (line in lines) {
            val fields = fields(line)
            val name = fields.firstOrNull() ?: continue
            // user nice system idle iowait irq softirq steal; guest time is already counted in user.
            val ticks = fields.drop(1).mapNotNull { it.toULongOrNull() }.take(8)
            if (ticks.size < 4) {
                continue
            }
            fun tick(index: Int): ULong = ticks.getOrElse(index) { 0uL }
            val times = CpuTimes(tick(0), tick(1), tick(2), tick(3), tick(4), tick(5), tick(6), tick(7))
            if (name == "cpu") {
                total = times
            } else if (name.startsWith("cpu")) {
                cores += times
            }
        }
        return total to cores
    }

    /** `/proc/loadavg`: 「0.20 0.18 0.12 1/80 11206」. */
    fun parseLoad(line: String): LoadAverage? {
        val fields = fields(line)
        if (fields.size < 3) {
            return null
        }
        val one = fields[0].toDoubleOrNull() ?: return null
        val five = fields[1].toDoubleOrNull() ?: return null
        val fifteen = fields[2].toDoubleOrNull() ?: return null
        val tasks = fields.getOrNull(3)?.split('/')?.takeIf { it.size == 2 }
        return LoadAverage(one, five, fifteen, running = tasks?.get(0)?.toIntOrNull(), tasks = tasks?.get(1)?.toIntOrNull())
    }

    /** `/proc/meminfo`, whose sizes are in KiB. */
    fun parseMemory(lines: List<String>): Memory {
        val values = HashMap<String, ULong>()
        for (line in lines) {
            val colon = line.indexOf(':').takeIf { it >= 0 } ?: continue
            val kib = fields(line.substring(colon + 1)).firstOrNull()?.toULongOrNull() ?: continue
            values[line.substring(0, colon).trim()] = kib * 1024uL
        }
        fun value(name: String): ULong = values[name] ?: 0uL
        val total = value("MemTotal")
        // Kernels before 3.14 have no MemAvailable; free, buffers and cache come closest.
        val available = values["MemAvailable"] ?: (value("MemFree") + value("Buffers") + value("Cached"))
        return Memory(
            total = total,
            available = minOf(available, total),
            free = value("MemFree"),
            buffers = value("Buffers"),
            cached = value("Cached"),
            swapTotal = value("SwapTotal"),
            swapFree = minOf(value("SwapFree"), value("SwapTotal")),
        )
    }

    /** `/proc/net/dev`: received bytes first, transmitted bytes ninth. */
    fun parseInterfaces(lines: List<String>): List<InterfaceCounters> = lines.mapNotNull { line ->
        val colon = line.indexOf(':').takeIf { it >= 0 } ?: return@mapNotNull null
        val counters = fields(line.substring(colon + 1)).map { it.toULongOrNull() }
        if (counters.size < 9 || counters.any { it == null }) {
            return@mapNotNull null
        }
        InterfaceCounters(line.substring(0, colon).trim(), counters[0]!!, counters[8]!!)
    }

    /**
     * `/proc/net/route`: the interface of the route to everywhere (destination and mask all zeros),
     * the lowest metric when there are several.
     */
    fun parseDefaultRoute(lines: List<String>): String? = lines.mapNotNull { line ->
        val fields = line.split(' ', '\t').filter { it.isNotEmpty() }
        if (fields.size < 8 || fields[1] != "00000000" || fields[7] != "00000000") {
            null
        } else {
            (fields[6].toUIntOrNull() ?: UInt.MAX_VALUE) to fields[0]
        }
    }.minWithOrNull(compareBy<Pair<UInt, String>> { it.first }.thenBy { it.second })?.second

    /** `df -kP`, without what is not a disk: memory file systems, the kernel's own, snaps and container layers. */
    fun parseDisks(lines: List<String>): List<DiskUsage> {
        val disks = mutableListOf<DiskUsage>()
        for (line in lines) {
            val fields = fields(line)
            if (fields.size < 6) {
                continue
            }
            // The heading has no numbers.
            val total = fields[1].toULongOrNull()?.times(1024uL) ?: continue
            val used = fields[2].toULongOrNull()?.times(1024uL) ?: continue
            val available = fields[3].toULongOrNull()?.times(1024uL) ?: continue
            // A mount point can hold spaces.
            val mount = fields.drop(5).joinToString(" ")
            if (total == 0uL || !isDisk(fields[0], mount) || disks.any { it.mount == mount }) {
                continue
            }
            disks += DiskUsage(mount, total, used, available)
        }
        return disks
    }

    private val notDisks = setOf("tmpfs", "devtmpfs", "udev", "overlay", "shm", "none", "run", "efivarfs")
    private val systemMounts = listOf("/dev", "/run", "/sys", "/proc", "/snap/", "/var/lib/docker/", "/etc/")

    /**
     * The desktop's, and the files a container has mounted from its host (Docker's `/etc/hosts`,
     * `/etc/hostname`, `/etc/resolv.conf`), which `df` lists with the host's disk.
     */
    fun isDisk(source: String, mount: String): Boolean =
        source !in notDisks && !source.startsWith("/dev/loop") && systemMounts.none { mount.startsWith(it) }

    /** `/proc/diskstats`, whole disks only: a partition's I/O is its disk's too, and loop and RAM devices are no disks. */
    fun parseDiskStats(lines: List<String>): List<DiskCounters> = lines.mapNotNull { line ->
        val fields = fields(line)
        if (fields.size < 10 || !isWholeDisk(fields[2])) {
            return@mapNotNull null
        }
        val read = fields[5].toULongOrNull() ?: return@mapNotNull null
        val written = fields[9].toULongOrNull() ?: return@mapNotNull null
        // Sectors of 512 bytes, whatever the disk's own.
        DiskCounters(fields[2], read * 512uL, written * 512uL, busy = if (fields.size > 12) fields[12].toULongOrNull() else null)
    }

    /** `sda`, `vdb`, `xvda`, `nvme0n1`, `mmcblk0`, `md0`: not `sda1`, `nvme0n1p1`, `loop0` or `dm-0` (on top of a disk already counted). */
    fun isWholeDisk(name: String): Boolean {
        fun letters(text: String) = text.isNotEmpty() && text.all { it in 'a'..'z' }
        fun digits(text: String) = text.isNotEmpty() && text.all { it in '0'..'9' }
        for (prefix in listOf("xvd", "sd", "vd", "hd")) {
            if (name.startsWith(prefix)) {
                return letters(name.removePrefix(prefix))
            }
        }
        if (name.startsWith("nvme")) {
            val parts = name.removePrefix("nvme").split('n')
            return parts.size == 2 && digits(parts[0]) && digits(parts[1])
        }
        if (name.startsWith("mmcblk")) {
            return digits(name.removePrefix("mmcblk"))
        }
        if (name.startsWith("md")) {
            return digits(name.removePrefix("md"))
        }
        return false
    }

    /** `/proc/net/snmp`'s two `Tcp:` lines, names then values, and `/proc/net/sockstat`'s `TCP:` line. */
    fun parseTcp(snmp: List<String>, sockstat: List<String>): TcpCounts {
        var established: Int? = null
        var timeWait: Int? = null
        var inUse: Int? = null
        val tcp = snmp.filter { it.startsWith("Tcp:") }.map { fields(it).drop(1) }
        if (tcp.size >= 2) {
            for ((name, value) in tcp[0].zip(tcp[1])) {
                if (name == "CurrEstab") {
                    established = value.toIntOrNull()
                }
            }
        }
        sockstat.firstOrNull { it.startsWith("TCP:") }?.let { line ->
            val fields = fields(line).drop(1)
            for (index in 0 until fields.size - 1 step 2) {
                when (fields[index]) {
                    "inuse" -> inUse = fields[index + 1].toIntOrNull()
                    "tw" -> timeWait = fields[index + 1].toIntOrNull()
                }
            }
        }
        return TcpCounts(established, timeWait, inUse)
    }

    /** `/etc/passwd` as the command prints it: 「0 root」. */
    fun parseUsers(lines: List<String>): Map<UInt, String> {
        val users = HashMap<UInt, String>()
        for (line in lines) {
            val trimmed = line.trimStart(' ')
            val space = trimmed.indexOf(' ').takeIf { it >= 0 } ?: continue
            val uid = trimmed.substring(0, space).toUIntOrNull() ?: continue
            val name = trimmed.substring(space + 1).trimStart(' ')
            if (name.isNotEmpty() && uid !in users) {
                users[uid] = name
            }
        }
        return users
    }

    /** `PF_KTHREAD` in a `stat` line's flags: a kernel thread, which has no program to look at. */
    private const val KERNEL_THREAD = 0x0020_0000uL

    /** 「1000 4242 (my prog) S 1 …」: the owner's uid, then the process's `/proc/<pid>/stat`, whose name may hold spaces and parentheses. */
    fun parseProcess(line: String): ProcessSample? {
        val open = line.indexOf('(')
        val close = line.lastIndexOf(')')
        if (open < 0 || close < 0 || open >= close) {
            return null
        }
        val head = fields(line.substring(0, open))
        if (head.size != 2) {
            return null
        }
        val uid = head[0].toUIntOrNull() ?: return null
        val pid = head[1].toIntOrNull() ?: return null
        val name = line.substring(open + 1, close)
        // From the state on: field 3 of `proc(5)` at index 0.
        val fields = fields(line.substring(close + 1))
        fun number(field: Int): ULong? = fields.getOrNull(field - 3)?.toULongOrNull()
        if (fields.size <= 21) {
            return null
        }
        val utime = number(14) ?: return null
        val stime = number(15) ?: return null
        val flags = number(9) ?: return null
        val threads = number(20) ?: return null
        val rss = number(24) ?: return null
        if (flags and KERNEL_THREAD != 0uL) {
            return null
        }
        return ProcessSample(pid, uid, name, fields[0].firstOrNull() ?: '?', utime + stime, threads.toInt(), rss)
    }

    /** `systemctl list-units --state=failed --plain`: the unit first, after the 「●」 older ones put before it. */
    fun parseFailedUnits(lines: List<String>): List<String> =
        lines.mapNotNull { line -> fields(line).firstOrNull { it != "●" && it != "*" } }

    /** A line's words between spaces, as Swift's `split(separator: " ")` gives them: none empty. */
    private fun fields(line: String): List<String> = line.split(' ').filter { it.isNotEmpty() }
}

/** One look at a host: its counters at that moment, and the parts read less often when this reading asked for them. */
data class RawReading(
    /** Read once per connection. */
    val system: SystemInfo? = null,
    /** Seconds since boot. */
    val uptime: Double? = null,
    val load: LoadAverage? = null,
    /** CPU time since boot: the whole machine, then each core. */
    val cpu: CpuTimes,
    val cores: List<CpuTimes>,
    val memory: Memory = Memory(),
    val interfaces: List<InterfaceCounters> = emptyList(),
    /** The interface the default route goes out of: the host's main one. */
    val defaultRoute: String? = null,
    /** Read every half minute or so. */
    val disks: List<DiskUsage>? = null,
    /** Every reading's: a card shows how busy the disks are. */
    val diskIO: List<DiskCounters>? = null,
    val tcp: TcpCounts? = null,
    val users: Map<UInt, String>? = null,
    val processes: List<ProcessSample>? = null,
    /** `null` where there is no systemd. */
    val failedUnits: List<String>? = null,
)

/** What does not change while connected. */
data class SystemInfo(
    val hostName: String,
    val arch: String,
    /** The distribution's own name, 「Debian GNU/Linux 12 (bookworm)」. */
    val os: String,
    val kernel: String,
    val cpuModel: String,
    /** What `rss` counts in; 4 KiB on most hosts. */
    val pageSize: ULong?,
)

/** CPU time since boot, in the kernel's ticks. */
data class CpuTimes(
    val user: ULong = 0uL,
    val nice: ULong = 0uL,
    val system: ULong = 0uL,
    val idle: ULong = 0uL,
    val iowait: ULong = 0uL,
    val irq: ULong = 0uL,
    val softirq: ULong = 0uL,
    val steal: ULong = 0uL,
) {
    val busy: ULong get() = user + nice + system + irq + softirq + steal
    val waiting: ULong get() = idle + iowait
    val total: ULong get() = busy + waiting
}

data class LoadAverage(
    val one: Double,
    val five: Double,
    val fifteen: Double,
    /** Running now, of all the tasks there are. */
    val running: Int? = null,
    val tasks: Int? = null,
)

/** In bytes. */
data class Memory(
    val total: ULong = 0uL,
    val available: ULong = 0uL,
    val free: ULong = 0uL,
    val buffers: ULong = 0uL,
    val cached: ULong = 0uL,
    val swapTotal: ULong = 0uL,
    val swapFree: ULong = 0uL,
) {
    val used: ULong get() = total - available
    val swapUsed: ULong get() = swapTotal - swapFree
    val percent: Double get() = share(used, total)
    val swapPercent: Double get() = share(swapUsed, swapTotal)
}

/** Bytes through a network interface since it came up. */
data class InterfaceCounters(val name: String, val received: ULong, val transmitted: ULong)

/** A mounted file system, in bytes. */
data class DiskUsage(val mount: String, val total: ULong, val used: ULong, val available: ULong) {
    /** As `df` counts it: the share taken of the space ordinary users can have, which leaves out what is reserved for root. */
    val percent: Double get() = share(used, used + available)
}

/** Bytes read from and written to a disk since boot, and how long it has been busy. */
data class DiskCounters(
    val name: String,
    val read: ULong,
    val written: ULong,
    /** Milliseconds with I/O under way, `iostat`'s base for %util; `null` where the kernel's lines are too short to have it. */
    val busy: ULong? = null,
)

data class TcpCounts(
    val established: Int? = null,
    val timeWait: Int? = null,
    /** Every TCP socket open, listening ones included. */
    val inUse: Int? = null,
)

/** A process as `/proc` has it at one moment. */
data class ProcessSample(
    val pid: Int,
    val uid: UInt,
    val name: String,
    /** `R` running, `S` sleeping, `D` waiting on a disk, `Z` a zombie… */
    val state: Char,
    /** The CPU time it used, in the kernel's ticks. */
    val ticks: ULong,
    val threads: Int,
    val rssPages: ULong,
)

fun share(part: ULong, whole: ULong): Double = if (whole == 0uL) 0.0 else part.toDouble() * 100 / whole.toDouble()

// Snapshots

/** The load the pages show: a reading, and how it moved since the one before. */
data class HostSnapshot(
    val uptime: Double?,
    val load: LoadAverage?,
    val coreCount: Int,
    /** Percent busy since the reading before; `null` for the first. */
    val cpu: CpuLoad?,
    val memory: Memory,
    val interfaces: List<InterfaceRate>,
    val defaultRoute: String?,
    /** `null` when the reading had none. */
    val diskIO: List<DiskRate>?,
    val tcp: TcpCounts?,
    /** Busiest first; `null` when the reading had none. */
    val processes: List<ProcessLoad>?,
) {
    /** The interfaces worth a row: not loopback, and not one that never carried a byte. */
    val busyInterfaces: List<InterfaceRate> get() = interfaces.filter { !it.idle }

    /** How busy the busiest disk was, `iostat`'s %util: a disk near 100% is the bottleneck, however little it moves. */
    val diskBusy: Double? get() = diskIO?.mapNotNull { it.busy }?.maxOrNull()

    /** The host's main interface: where the default route goes out, or else the one that carried the most. */
    val mainInterface: InterfaceRate?
        get() {
            val busy = busyInterfaces
            return busy.firstOrNull { it.name == defaultRoute } ?: busy.maxByOrNull { it.bytes }
        }
}

data class CpuLoad(
    val total: Double,
    val user: Double,
    val system: Double,
    /** Waiting on disks: high when they are the bottleneck. */
    val iowait: Double,
    /** Taken by the hypervisor for other guests: high on an oversold VPS. */
    val steal: Double,
    val cores: List<Double>,
)

/** Bytes per second through a network interface since the reading before; `null` for the first. */
data class InterfaceRate(
    val name: String,
    val received: Double?,
    val transmitted: Double?,
    /** Bytes both ways since the interface came up. */
    val bytes: ULong,
    /** Loopback, or never carried a byte: not worth a row. */
    val idle: Boolean,
)

data class DiskRate(
    val name: String,
    /** Bytes per second. */
    val read: Double,
    val written: Double,
    /** Percent of the time with I/O under way. */
    val busy: Double? = null,
)

data class ProcessLoad(
    val pid: Int,
    val name: String,
    val user: String,
    val state: Char,
    /** Percent of one core, as `top` counts it: 200 is two cores' worth. */
    val cpu: Double?,
    /** Resident memory, in bytes. */
    val memory: ULong,
    val threads: Int,
)

/** Turns readings into snapshots. Rates need the reading before, which is what this keeps. */
class ReadingTracker {
    private var last: Pair<RawReading, Long>? = null

    fun reset() {
        last = null
    }

    /** At [atMillis]; [pageSize] and [users] are what the reading's processes are counted with, from this or an earlier reading. */
    fun update(reading: RawReading, atMillis: Long, pageSize: ULong = 4096uL, users: Map<UInt, String> = emptyMap()): HostSnapshot {
        val before = last?.let { (then, at) ->
            val elapsed = (atMillis - at) / 1000.0
            if (elapsed > 0 && elapsed <= STALE_SECONDS) then to elapsed else null
        }
        last = reading to atMillis
        return snapshot(reading, before, pageSize, users)
    }

    companion object {
        /** Readings further apart than this are no base for rates: what they would show is an average over minutes, not what the host is doing. */
        const val STALE_SECONDS = 15.0

        private fun snapshot(
            reading: RawReading,
            before: Pair<RawReading, Double>?,
            pageSize: ULong,
            users: Map<UInt, String>,
        ): HostSnapshot {
            val cpu = before?.let { (then, _) ->
                cpuLoad(reading.cpu, then.cpu)?.let { load ->
                    // Per core only when the cores are the same ones as before.
                    if (reading.cores.size == then.cores.size) {
                        load.copy(cores = reading.cores.zip(then.cores) { now, was -> cpuLoad(now, was)?.total ?: 0.0 })
                    } else {
                        load
                    }
                }
            }
            val interfaces = reading.interfaces.map { counters ->
                val then = before?.let { (was, seconds) -> was.interfaces.firstOrNull { it.name == counters.name }?.let { it to seconds } }
                InterfaceRate(
                    name = counters.name,
                    received = then?.let { (was, seconds) -> rate(counters.received, was.received, seconds) },
                    transmitted = then?.let { (was, seconds) -> rate(counters.transmitted, was.transmitted, seconds) },
                    bytes = counters.received + counters.transmitted,
                    idle = counters.name == "lo" || (counters.received == 0uL && counters.transmitted == 0uL),
                )
            }
            val diskIO = reading.diskIO?.mapNotNull { disk ->
                val (was, seconds) = before ?: return@mapNotNull null
                val then = was.diskIO?.firstOrNull { it.name == disk.name } ?: return@mapNotNull null
                val read = rate(disk.read, then.read, seconds) ?: return@mapNotNull null
                val written = rate(disk.written, then.written, seconds) ?: return@mapNotNull null
                // Milliseconds a second: a tenth of it is the percent.
                val busy = disk.busy?.let { now -> then.busy?.let { rate(now, it, seconds) } }
                DiskRate(disk.name, read, written, busy?.let { minOf(it / 10, 100.0) })
            }
            val processes = reading.processes?.let { samples ->
                val coreCount = maxOf(reading.cores.size, 1).toDouble()
                val elapsed = before?.let { (was, _) ->
                    val then = was.processes
                    if (then == null || reading.cpu.total <= was.cpu.total) {
                        null
                    } else {
                        (reading.cpu.total - was.cpu.total) to then.groupBy { it.pid }.mapValues { it.value.first().ticks }
                    }
                }
                samples.map { process ->
                    // A tick of every core's goes by for each of one core's.
                    val load = elapsed?.let { (ticks, then) ->
                        val was = then[process.pid]
                        if (was == null || process.ticks < was) null else (process.ticks - was).toDouble() * 100 * coreCount / ticks.toDouble()
                    }
                    ProcessLoad(
                        pid = process.pid,
                        name = process.name,
                        user = users[process.uid] ?: process.uid.toString(),
                        state = process.state,
                        cpu = load,
                        memory = process.rssPages * pageSize,
                        threads = process.threads,
                    )
                }.sortedWith(compareByDescending<ProcessLoad> { it.cpu ?: 0.0 }.thenByDescending { it.memory })
            }
            return HostSnapshot(
                uptime = reading.uptime,
                load = reading.load,
                coreCount = reading.cores.size,
                cpu = cpu,
                memory = reading.memory,
                interfaces = interfaces,
                defaultRoute = reading.defaultRoute,
                diskIO = diskIO,
                tcp = reading.tcp,
                processes = processes,
            )
        }

        /** A counter that went down was reset: the interface came up again, or the host rebooted. */
        private fun rate(now: ULong, then: ULong, seconds: Double): Double? =
            if (now >= then) (now - then).toDouble() / seconds else null

        /** `null` when the counters went down, which they only do across a reboot. */
        private fun cpuLoad(now: CpuTimes, then: CpuTimes): CpuLoad? {
            if (now.busy < then.busy || now.waiting < then.waiting || now.user < then.user || now.nice < then.nice ||
                now.system < then.system || now.iowait < then.iowait || now.steal < then.steal
            ) {
                return null
            }
            val total = (now.total - then.total).toDouble()
            if (total <= 0) {
                return null
            }
            fun part(value: (CpuTimes) -> ULong): Double = (value(now) - value(then)).toDouble() * 100 / total
            return CpuLoad(
                total = part { it.busy },
                user = part { it.user } + part { it.nice },
                system = part { it.system },
                iowait = part { it.iowait },
                steal = part { it.steal },
                cores = emptyList(),
            )
        }
    }
}
