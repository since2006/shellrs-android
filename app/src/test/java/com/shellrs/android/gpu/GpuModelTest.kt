package com.shellrs.android.gpu

import com.shellrs.android.FakeHost
import com.shellrs.android.TestMain
import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.android.tools.ToolProblem
import com.shellrs.android.waitUntil
import com.shellrs.core.SshException
import com.shellrs.core.gpuCommand
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

/** GPU/NPU beside a terminal: it reads while it is watched, and stops where a tool got stuck. */
class GpuModelTest {
    private var printed = listed(1)
    private var told = "@@status 0\n"
    private val host = FakeHost { if (it == gpuCommand()) printed else told }

    private fun listed(count: Int) = "@@uptime\n3600.5\n@@nvidia\n" +
        (0 until count).joinToString("") { "$it, GPU-$it, NVIDIA H100, 00000000:1$it:00.0, 550.54, P0, 97, 62668, 81559, 65, 512.3, 700.00, [N/A], 0\n" } +
        "@@status 0\n@@nvidia-apps\nGPU-0, 4242, 60000, /usr/bin/python3\n@@status 0\n"

    @Before
    fun words() {
        Words.source = TestWords.chinese
    }

    @Test
    fun itReadsOnWhileWatched() = TestMain.run {
        val model = GpuModel(host::exec, this, interval = 10.milliseconds)
        val watching = launch { model.watch() }
        waitUntil("three readings") { host.commands.size >= 3 }
        assertEquals("NVIDIA H100", model.read!!.model)
        assertFalse(model.reading)
        watching.cancel()
        delay(50)
        val read = host.commands.size
        delay(100)
        assertEquals("nothing is read out of sight", read, host.commands.size)
    }

    @Test
    fun aStuckToolOrAFailureStopsTheReadingsUntilAskedFor() = TestMain.run {
        val model = GpuModel(host::exec, this, interval = 10.milliseconds)
        printed = "@@nvidia\n\n@@status 124\n"
        val watching = launch { model.watch() }
        waitUntil("stuck") { model.paused }
        delay(100)
        assertEquals("not one more stuck", 1, host.commands.size)

        printed = listed(1)
        model.refresh()
        waitUntil("reads on") { host.commands.size >= 3 }
        assertFalse(model.paused)

        host.answer = { throw SshException.NotConnected() }
        waitUntil("the connection went") { model.unread == ToolProblem.NotConnected }
        val read = host.commands.size
        delay(100)
        assertEquals(read, host.commands.size)
        // Neither tool there: said so, and not asked again and again.
        host.answer = { "@@uptime\n3600.5\n" }
        model.refresh()
        waitUntil("no tools") { model.unread == ToolProblem.Missing }
        delay(100)
        assertEquals(read + 1, host.commands.size)
        assertNull(model.read)
        watching.cancel()
    }

    @Test
    fun oneDeviceShowsUnfoldedAndSeveralFolded() = TestMain.run {
        val model = GpuModel(host::exec, this)
        var watching = launch { model.watch() }
        waitUntil("read") { model.read != null }
        val only = model.read!!.devices.single()
        assertTrue(model.isUnfolded(only))
        model.toggle(only)
        assertFalse(model.isUnfolded(only))
        model.toggle(only)
        watching.cancel()

        printed = listed(2)
        model.terminalConnected()
        assertNull(model.read)
        watching = launch { model.watch() }
        waitUntil("two") { model.read != null }
        val (first, second) = model.read!!.devices
        assertFalse(model.isUnfolded(first))
        model.toggle(first)
        assertTrue(model.isUnfolded(first))
        assertFalse(model.everyUnfolded)
        model.toggleAll()
        assertTrue(model.isUnfolded(first) && model.isUnfolded(second))
        model.toggleAll()
        assertFalse(model.isUnfolded(first) || model.isUnfolded(second))
        watching.cancel()
    }

    @Test
    fun aProcessIsEndedOrSaysWhyNot() = TestMain.run {
        val model = GpuModel(host::exec, this)
        val watching = launch { model.watch() }
        waitUntil("read") { model.read != null }
        val process = model.read!!.processes.single()
        var done = 0
        model.end(process, force = false) { done++ }
        waitUntil("ended") { model.notice != null }
        assertEquals(1, done)
        assertTrue(model.notice!!, "python3" in model.notice!!)
        told = "kill: Operation not permitted\n@@status 1\n"
        model.end(process, force = true) { done++ }
        waitUntil("refused") { model.problem != null }
        assertEquals("its details stay open", 1, done)
        watching.cancel()
    }

    @Test
    fun figuresReadAsCardsAreSold() {
        val gib = 1uL shl 30
        assertEquals("61.2 / 80 GB", GpuFormat.memory(62668uL shl 20, 81559uL shl 20))
        assertEquals("512 MB / 24 GB", GpuFormat.memory(512uL shl 20, 24uL * gib))
        assertEquals("— / 8.0 GB", GpuFormat.memory(null, 8uL * gib))
        assertEquals("—", GpuFormat.memory(null, null))
        assertEquals("12.0 GB", GpuFormat.amount(12uL * gib))
        assertEquals("65 °C", GpuFormat.temperature(65f))
        assertEquals("512 / 700 W", GpuFormat.power(512.3f, 700f))
        assertEquals("512 W", GpuFormat.power(512.3f))
        assertEquals("97%", GpuFormat.share(97f))
        assertEquals("—", GpuFormat.share(null))
    }
}
