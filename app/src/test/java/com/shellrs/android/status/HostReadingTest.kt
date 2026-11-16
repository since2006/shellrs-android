package com.shellrs.android.status

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** 状态's reading: the desktop's 系统监控 command and parser, with what the detail page reads besides. */
class HostReadingTest {
    private fun reading(output: String = DEBIAN): RawReading {
        val parsed = HostReading.parse(output)
        assertTrue("read as Linux: $parsed", parsed is HostReading.Parsed.Reading)
        return (parsed as HostReading.Parsed.Reading).reading
    }

    @Test
    fun aDebianHostReadsWhole() {
        val reading = reading()
        assertEquals(
            SystemInfo("VM236A61A0D4D4D22", "x86_64", "Debian GNU/Linux 12 (bookworm)", "6.1.0-18-amd64", "AMD EPYC-Milan Processor", 4096uL),
            reading.system,
        )
        assertEquals(5359162.33, reading.uptime!!, 0.0)
        assertEquals(LoadAverage(0.2, 0.18, 0.12, running = 1, tasks = 80), reading.load)
        assertEquals((4705 + 356 + 584 + 158 + 77).toULong(), reading.cpu.busy)
        assertEquals((3699176 + 2311).toULong(), reading.cpu.waiting)
        assertEquals(1, reading.cores.size)
        assertEquals(996608uL * 1024uL, reading.memory.total)
        assertEquals((996608uL - 565480uL) * 1024uL, reading.memory.used)
        assertEquals((1048572uL - 996144uL) * 1024uL, reading.memory.swapUsed)
        assertEquals(listOf("lo", "eth0", "docker0"), reading.interfaces.map { it.name })
        assertEquals(987654321uL, reading.interfaces[1].received)
        assertEquals(123456789uL, reading.interfaces[1].transmitted)
        // wg0's route covers half the addresses only.
        assertEquals("eth0", reading.defaultRoute)
        assertEquals(listOf("/", "/boot/efi", "/mnt/My Data"), reading.disks?.map { it.mount })
        assertEquals(3240180uL * 1024uL, reading.disks?.first()?.used)
        // Whole disks only.
        assertEquals(listOf("vda", "nvme0n1"), reading.diskIO?.map { it.name })
        assertEquals(800000uL * 512uL, reading.diskIO?.first()?.read)
        assertEquals(400000uL * 512uL, reading.diskIO?.first()?.written)
        // Milliseconds busy, `iostat`'s base for %util.
        assertEquals(8000uL, reading.diskIO?.first()?.busy)
        assertEquals(TcpCounts(established = 12, timeWait = 25, inUse = 9), reading.tcp)
        assertEquals("www-data", reading.users?.get(33u))
        // Not the kernel thread; a name may hold spaces and parentheses.
        assertEquals(listOf("systemd", "php-fpm: pool (www)"), reading.processes?.map { it.name })
        assertEquals(ProcessSample(4242, 33u, "php-fpm: pool (www)", 'R', 400uL, 4, 5000uL), reading.processes?.last())
        assertEquals(listOf("nginx.service", "cron.service"), reading.failedUnits)
    }

    @Test
    fun partsNotAskedForAreNotThere() {
        val light = """
            @@uptime
            100.5 90
            @@stat
            cpu  1 0 1 10 0 0 0 0 0 0
            @@memory
            MemTotal: 1000 kB
            MemFree: 100 kB
            Buffers: 50 kB
            Cached: 250 kB
        """.trimIndent()
        val reading = reading(light)
        assertNull(reading.system)
        assertNull(reading.disks)
        assertNull(reading.diskIO)
        assertNull(reading.processes)
        // Where there is no systemd, none: not 「no failed units」.
        assertNull(reading.failedUnits)
        // Kernels before 3.14 have no MemAvailable.
        assertEquals(600uL * 1024uL, reading.memory.used)
        assertEquals(0uL, reading.memory.swapTotal)
    }

    @Test
    fun aHostWithoutProcSaysWhatItIs() {
        assertEquals(HostReading.Parsed.Unsupported("Darwin"), HostReading.parse("@@unsupported\nDarwin\n"))
        // cmd.exe has nothing to say to `sh -c`.
        assertEquals(HostReading.Parsed.Unsupported(null), HostReading.parse(""))
    }

    /** Every way a reading can be asked for. */
    private val commands: List<String>
        get() = listOf(false, true).flatMap { system ->
            listOf(false, true).flatMap { disks ->
                listOf(false, true).map { details ->
                    HostReading.command(ReadingParts(system = system, disks = disks, details = details, services = details))
                }
            }
        }

    @Test
    fun theCommandsSurviveAnyLoginShell() {
        for (command in commands) {
            assertTrue(command.startsWith("sh -c '") && command.endsWith("'"))
            // Inside the single quotes there is nothing for the login shell.
            val script = command.removePrefix("sh -c '").removeSuffix("'")
            assertFalse(command, script.contains('\''))
            assertFalse(command, script.contains('!'))
            assertFalse(command, script.contains('\n'))
        }
        val light = HostReading.command(ReadingParts())
        assertTrue(light.contains("@@stat") && light.contains("@@loadavg"))
        for (part in listOf("@@host", "@@df", "@@processes", "@@failed")) {
            assertFalse(part, light.contains(part))
        }
        // The load starts no process of its own.
        for (program in listOf("cat ", "grep ", "head ", "uname -n", "df ", "systemctl")) {
            assertFalse(program, light.contains(program))
        }
    }

    @Test
    fun ratesComeFromTheReadingBefore() {
        val tracker = ReadingTracker()
        val start = 1_700_000_000_000L
        val first = reading()
        val firstSnapshot = tracker.update(first, start, users = first.users.orEmpty())
        assertNull(firstSnapshot.cpu)
        assertEquals("eth0", firstSnapshot.mainInterface?.name)
        assertNull(firstSnapshot.mainInterface?.received)
        assertNull(firstSnapshot.processes?.first()?.cpu)

        // 25 busy ticks of 100 in 2 seconds, of which 5 waiting on disks; 4 KB in; php-fpm took
        // 50 of the core's 100 ticks.
        val cpu = first.cpu.copy(
            user = first.cpu.user + 20uL,
            idle = first.cpu.idle + 70uL,
            iowait = first.cpu.iowait + 5uL,
            steal = first.cpu.steal + 5uL,
        )
        val disk = first.diskIO!![0]
        val second = first.copy(
            cpu = cpu,
            cores = listOf(cpu),
            interfaces = first.interfaces.mapIndexed { index, it -> if (index == 1) it.copy(received = it.received + 4096uL) else it },
            // 700 ms of the 2 seconds.
            diskIO = listOf(disk.copy(written = disk.written + 2uL * 1024uL * 1024uL, busy = disk.busy!! + 700uL)) + first.diskIO!!.drop(1),
            processes = first.processes!!.mapIndexed { index, it -> if (index == 1) it.copy(ticks = it.ticks + 50uL) else it },
        )
        val snapshot = tracker.update(second, start + 2000, users = first.users.orEmpty())
        assertNotNull(snapshot.cpu)
        val load = snapshot.cpu!!
        assertEquals(25.0, load.total, 1e-9)
        assertEquals(listOf(25.0), load.cores)
        assertEquals(5.0, load.iowait, 1e-9)
        assertEquals(5.0, load.steal, 1e-9)
        assertEquals(2048.0, snapshot.mainInterface?.received)
        assertEquals(0.0, snapshot.mainInterface?.transmitted)
        assertEquals(DiskRate("vda", read = 0.0, written = 1024.0 * 1024.0, busy = 35.0), snapshot.diskIO?.first())
        assertEquals(35.0, snapshot.diskBusy)
        val busiest = snapshot.processes!!.first()
        assertEquals("php-fpm: pool (www)", busiest.name)
        assertEquals("www-data", busiest.user)
        assertEquals(50.0, busiest.cpu!!, 1e-9)
        assertEquals(5000uL * 4096uL, busiest.memory)

        // Long after, or across a reboot: no rates.
        val rebooted = first.copy(cpu = first.cpu.copy(user = 1uL))
        assertNull(tracker.update(rebooted, start + 3000).cpu)
        assertNull(tracker.update(second, start + 60_000).cpu)
    }

    /**
     * The command as the host's `sh` runs it, on a `/proc` and `/etc` of our own: every part comes
     * out, and reads back. iOS cannot run a process; here the script itself is tried, not only the
     * parser. `uname`, `getconf` and `df` are this computer's.
     */
    @Test
    fun theCommandRunsInSh() {
        val root = Files.createTempDirectory("proc").toFile()
        try {
            fun write(path: String, text: String) = File(root, path).apply { parentFile.mkdirs() }.writeText(text)
            write("proc/stat", "cpu  4705 356 584 3699176 2311 0 158 77 0 0\ncpu0 2000 100 300 1800000 1000 0 80 40 0 0\ncpu1 2705 256 284 1899176 1311 0 78 37 0 0\nintr 12345\nctxt 999\n")
            write("proc/uptime", "5359162.33 5293480.12\n")
            write("proc/loadavg", "0.20 0.18 0.12 1/80 11206\n")
            write("proc/meminfo", "MemTotal:         996608 kB\nMemFree:          120000 kB\nMemAvailable:     565480 kB\nBuffers:           40000 kB\nCached:           400000 kB\nSwapCached:            0 kB\nSwapTotal:       1048572 kB\nSwapFree:         996144 kB\nDirty:  12 kB\n")
            write("proc/net/dev", "Inter-|   Receive |  Transmit\n face |bytes    packets errs drop fifo frame compressed multicast|bytes\n    lo:   12345      67    0    0    0     0          0         0    12345      67    0    0    0     0       0          0\n  eth0: 987654321  1000    0    0    0     0          0         0 123456789   900    0    0    0     0       0          0\n")
            write("proc/net/route", "Iface\tDestination\tGateway \tFlags\tRefCnt\tUse\tMetric\tMask\t\tMTU\tWindow\tIRTT\neth0\t00000000\t0101A8C0\t0003\t0\t0\t100\t00000000\t0\t0\t0\n")
            write("proc/diskstats", " 254       0 vda 12000 300 800000 9000 5000 2000 400000 7000 0 8000 16000\n")
            write("proc/net/snmp", "Ip: Forwarding DefaultTTL\nIp: 1 64\nTcp: RtoAlgorithm CurrEstab\nTcp: 1 12\n")
            write("proc/net/sockstat", "sockets: used 180\nTCP: inuse 9 orphan 0 tw 25 alloc 12 mem 2\n")
            write("proc/cpuinfo", "processor\t: 0\nmodel name\t: AMD EPYC-Milan Processor\n")
            write("proc/4242/stat", "4242 (php-fpm: pool (www)) R 1 4242 4242 0 -1 4194624 500 0 0 0 300 100 0 0 20 0 4 0 900 300000000 5000 18446744073709551615\n")
            write("proc/4242/status", "Name:\tphp-fpm\nUmask:\t0022\nState:\tR (running)\nUid:\t33\t33\t33\t33\n")
            write("proc/2/stat", "2 (kthreadd) S 0 0 0 0 -1 2129984 0 0 0 0 0 0 0 0 20 0 1 0 2 0 0 18446744073709551615\n")
            write("proc/2/status", "Name:\tkthreadd\nUid:\t0\t0\t0\t0\n")
            write("etc/passwd", "root:x:0:0:root:/root:/bin/bash\nwww-data:x:33:33:www-data:/var/www:/usr/sbin/nologin\n")
            write("etc/os-release", "NAME=\"Debian GNU/Linux\"\nPRETTY_NAME=\"Debian GNU/Linux 12 (bookworm)\"\n")
            val all = ReadingParts(system = true, disks = true, details = true, services = true)
            val command = HostReading.command(all)
                .replace("/proc/", "${root.path}/proc/")
                .replace("/etc/", "${root.path}/etc/")
            val process = ProcessBuilder("/bin/sh", "-c", command).redirectErrorStream(false).start()
            val output = process.inputStream.bufferedReader().readText()
            assertTrue("sh finished", process.waitFor(30, TimeUnit.SECONDS))
            for (section in listOf("@@host", "@@os", "@@cpu", "@@page", "@@uptime", "@@loadavg", "@@stat", "@@memory", "@@net", "@@route", "@@diskstats", "@@df", "@@snmp", "@@sockstat", "@@users", "@@processes")) {
                assertTrue("$section in\n$output", output.lines().contains(section))
            }
            val reading = reading(output)
            val system = reading.system!!
            assertTrue(system.hostName.isNotEmpty())
            assertEquals("Debian GNU/Linux 12 (bookworm)", system.os)
            assertEquals("AMD EPYC-Milan Processor", system.cpuModel)
            assertNotNull(system.pageSize)
            assertEquals(2, reading.cores.size)
            assertEquals(LoadAverage(0.2, 0.18, 0.12, 1, 80), reading.load)
            // Read as far as SwapFree, and no further.
            assertEquals(996144uL * 1024uL, reading.memory.swapFree)
            assertEquals(listOf("lo", "eth0"), reading.interfaces.map { it.name })
            assertEquals("eth0", reading.defaultRoute)
            assertEquals(listOf("vda"), reading.diskIO?.map { it.name })
            assertTrue("this computer's disks", reading.disks.orEmpty().isNotEmpty())
            assertEquals(TcpCounts(established = 12, timeWait = 25, inUse = 9), reading.tcp)
            assertEquals(mapOf(0u to "root", 33u to "www-data"), reading.users)
            assertEquals(listOf(ProcessSample(4242, 33u, "php-fpm: pool (www)", 'R', 400uL, 4, 5000uL)), reading.processes)
        } finally {
            root.deleteRecursively()
        }
    }

    companion object {
        /** What a small Debian VPS answers: the desktop's sample, with the load average and the detail page's parts. */
        val DEBIAN = """
            @@host
            VM236A61A0D4D4D22
            @@arch
            x86_64
            @@os
            Debian GNU/Linux 12 (bookworm)
            @@kernel
            6.1.0-18-amd64
            @@cpu
            model name→: AMD EPYC-Milan Processor
            @@page
            4096
            @@uptime
            5359162.33 5293480.12
            @@loadavg
            0.20 0.18 0.12 1/80 11206
            @@stat
            cpu  4705 356 584 3699176 2311 0 158 77 0 0
            cpu0 4705 356 584 3699176 2311 0 158 77 0 0
            @@memory
            MemTotal:         996608 kB
            MemFree:          120000 kB
            MemAvailable:     565480 kB
            Buffers:           40000 kB
            Cached:           400000 kB
            SwapTotal:       1048572 kB
            SwapFree:         996144 kB
            @@net
            Inter-|   Receive                                                |  Transmit
             face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed
                lo:   12345      67    0    0    0     0          0         0    12345      67    0    0    0     0       0          0
              eth0: 987654321  1000    0    0    0     0          0         0 123456789   900    0    0    0     0       0          0
            docker0:       0       0    0    0    0     0          0         0        0     0    0    0    0     0       0          0
            @@route
            Iface→Destination→Gateway →Flags→RefCnt→Use→Metric→Mask→→MTU→Window→IRTT
            eth0→00000000→0101A8C0→0003→0→0→100→00000000→0→0→0
            wg0→00000000→00000000→0001→0→0→50→80000000→0→0→0
            eth0→0001A8C0→00000000→0001→0→0→100→00FFFFFF→0→0→0
            @@df
            Filesystem     1024-blocks    Used Available Capacity Mounted on
            udev                483152       0    483152       0% /dev
            tmpfs                99664     560     99104       1% /run
            /dev/vda1          9656904 3240180   5994708      36% /
            tmpfs               498304       0    498304       0% /dev/shm
            /dev/vda15          126678   12068    114610      10% /boot/efi
            /dev/loop0           65536   65536         0     100% /snap/core20/2105
            /dev/sdb1         20511312  102400  19343952       1% /mnt/My Data
            /dev/vda1          9656904 3240180   5994708      36% /etc/hosts
            @@diskstats
             254       0 vda 12000 300 800000 9000 5000 2000 400000 7000 0 8000 16000
             254       1 vda1 11000 300 790000 8900 5000 2000 400000 7000 0 7900 15900
               7       0 loop0 50 0 1000 10 0 0 0 0 0 10 10
             259       0 nvme0n1 100 0 2000 10 100 0 4000 10 0 20 20
             259       1 nvme0n1p1 100 0 2000 10 100 0 4000 10 0 20 20
            @@snmp
            Tcp: RtoAlgorithm RtoMin RtoMax MaxConn ActiveOpens PassiveOpens AttemptFails EstabResets CurrEstab InSegs
            Tcp: 1 200 120000 -1 1000 2000 30 40 12 99999
            @@sockstat
            sockets: used 180
            TCP: inuse 9 orphan 0 tw 25 alloc 12 mem 2
            UDP: inuse 3 mem 1
            @@users
            0 root
            33 www-data
            @@processes
            0 1 (systemd) S 0 1 1 0 -1 4194560 9000 0 80 0 120 80 0 0 20 0 1 0 5 170000000 3000 18446744073709551615
            0 2 (kthreadd) S 0 0 0 0 -1 2129984 0 0 0 0 0 0 0 0 20 0 1 0 2 0 0 18446744073709551615
            33 4242 (php-fpm: pool (www)) R 1 4242 4242 0 -1 4194624 500 0 0 0 300 100 0 0 20 0 4 0 900 300000000 5000 18446744073709551615
            @@failed
            nginx.service loaded failed failed A high performance web server
            ● cron.service loaded failed failed Regular background program processing daemon
        """.trimIndent().replace('→', '\t')
    }
}
