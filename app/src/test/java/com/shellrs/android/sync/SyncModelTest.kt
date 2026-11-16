package com.shellrs.android.sync

import com.shellrs.android.TestCore
import com.shellrs.android.TestMain
import com.shellrs.android.TestWords
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.attention
import com.shellrs.android.describe.sync
import com.shellrs.android.draft
import com.shellrs.android.hosts.HostsModel
import com.shellrs.android.waitUntil
import com.shellrs.core.Attention
import com.shellrs.core.SecretChange
import com.shellrs.core.SyncFailure
import com.shellrs.core.SyncLocation
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** A device in the tests: a core of its own, its hosts and its sync, told about the store's changes as the app tells it. */
class TestDevice(name: String) : AutoCloseable {
    val test = TestCore(name)
    val hosts = TestMain.run { HostsModel(test.core.store(), test.scope) }
    var holds = 0
    val sync = TestMain.run { SyncModel(test.core.sync(), name, test.scope) { holds++ } }

    init {
        sync.editPause = 200.milliseconds
        sync.foregroundGap = Duration.ZERO
        hosts.onChange = { sync.storeChanged() }
    }

    /** Waits for the round running, and any it asked for, to end. */
    suspend fun settled() {
        waitUntil("${sync.deviceName} synced") {
            !sync.busy && sync.attention == null && sync.phase is SyncModel.Phase.Synced && !sync.service.status().hasChanges
        }
    }

    suspend fun addHost(name: String) {
        hosts.save(null, draft(name = name, address = "$name.example.com"), SecretChange.Set("$name-password"))
    }

    override fun close() = test.close()
}

/**
 * Two devices syncing through a folder, as two phones would through a server: the core's folder
 * storage keeps the network out of the tests.
 */
class SyncModelTest {
    private val one = TestDevice("one")
    private val two = TestDevice("two")
    private val location = SyncLocation.Folder(File(one.test.folder, "Sync").apply { mkdirs() }.path)
    private val password = "correct horse battery"

    @After
    fun tearDown() {
        one.close()
        two.close()
    }

    /** [one] sets sync up with a host, [two] joins it. */
    private suspend fun setUpBoth() {
        one.addHost("web")
        one.sync.create(location, null, password)
        one.settled()
        assertTrue(two.sync.inspect(location, null))
        two.sync.join(location, null, password, fresh = true)
        two.settled()
    }

    @Test
    fun whatOneDeviceSavesTheOtherGetsByItself() = TestMain.run {
        assertEquals(SyncModel.Phase.Off, one.sync.phase)
        assertFalse(one.sync.inspect(location, null))
        one.addHost("web")
        one.sync.create(location, null, password)
        assertEquals(location, one.sync.location)
        one.settled()
        assertTrue(one.sync.devices.isEmpty())
        assertNotNull(one.sync.deviceId)

        try {
            two.sync.join(location, null, "wrong horse battery", fresh = true)
            fail("joined with the wrong password")
        } catch (e: SyncFailure.WrongPassword) {
            assertEquals("同步密码不对。", Describe.sync(e))
        }
        two.sync.join(location, null, password, fresh = true)
        two.settled()
        assertEquals(listOf("web"), two.hosts.hosts.map { it.name })
        assertTrue("web-password" in two.test.keychain.all.values)
        assertEquals(listOf("one"), two.sync.devices.map { it.name })

        // An edit goes out a moment after it is made; the other device gets it when it comes to
        // the foreground.
        two.addHost("db")
        two.settled()
        one.sync.cameForward()
        waitUntil("one has db") { one.hosts.hosts.size == 2 }
        one.settled()
        assertEquals(listOf("two"), one.sync.devices.map { it.name })
    }

    @Test
    fun whatOnlyTheUserCanSettleHoldsTheAutomaticRounds() = TestMain.run {
        setUpBoth()
        val newPassword = "battery staple horse"
        one.sync.changePassword(newPassword)
        one.settled()

        two.sync.syncNow()
        waitUntil("two asks") { two.sync.attention == Attention.NeedsPassword }
        assertEquals(Attention.NeedsPassword, two.sync.notice)
        assertTrue(Describe.attention(Attention.NeedsPassword).isNotEmpty())

        // Neither an edit nor the foreground runs a round meanwhile, nor going to the background.
        two.addHost("db")
        two.sync.cameForward()
        two.sync.goingToBackground()
        delay(600)
        assertFalse(two.sync.syncing)
        assertTrue(two.sync.service.status().hasChanges)
        assertEquals(Attention.NeedsPassword, two.sync.attention)
        assertFalse(two.sync.holding)

        // Settled, the edit goes out.
        two.sync.join(location, null, newPassword, fresh = false)
        assertNull(two.sync.attention)
        two.settled()
        one.sync.cameForward()
        waitUntil("one has db") { one.hosts.hosts.size == 2 }
    }

    @Test
    fun aDeviceRemovedElsewhereAsksBeforeComingBack() = TestMain.run {
        setUpBoth()
        one.sync.syncNow()
        one.settled()
        val twoId = checkNotNull(two.sync.deviceId)
        val removed = one.sync.devices.first { it.id == twoId }
        one.sync.removeDevice(removed)
        assertTrue(one.sync.devices.isEmpty())

        two.sync.syncNow()
        waitUntil("two asks") { two.sync.attention == Attention.Removed }
        two.sync.rejoin()
        two.settled()
        one.sync.syncNow()
        one.settled()
        assertEquals(listOf(twoId), one.sync.devices.map { it.id })
    }

    @Test
    fun turnedOffItKeepsTheDataAndSyncsNoMore() = TestMain.run {
        setUpBoth()
        two.sync.turnOff(deleteFile = true)
        assertNull(two.sync.location)
        assertEquals(SyncModel.Phase.Off, two.sync.phase)
        assertEquals(listOf("web"), two.hosts.hosts.map { it.name })
        assertFalse("sync:keyring" in two.test.keychain.all.keys)

        one.sync.syncNow()
        one.settled()
        assertTrue(one.sync.devices.isEmpty())

        two.addHost("db")
        two.sync.cameForward()
        two.sync.goingToBackground()
        delay(400)
        assertFalse(two.sync.syncing)
        assertEquals(SyncModel.Phase.Off, two.sync.phase)
        assertEquals(0, two.holds)
    }

    @Test
    fun goingToTheBackgroundHoldsTheAppUntilWhatChangedIsOut() = TestMain.run {
        setUpBoth()
        // Nothing changed: nothing to hold the app for.
        one.sync.goingToBackground()
        assertEquals(0, one.holds)
        assertFalse(one.sync.syncing)

        // Gone to the background before the pause after the edit is over.
        one.sync.editPause = Duration.INFINITE
        one.addHost("db")
        assertTrue(one.sync.service.status().hasChanges)
        one.sync.goingToBackground()
        assertEquals(1, one.holds)
        assertTrue(one.sync.holding)
        assertTrue(one.sync.syncing)
        // Again while the round runs: still the one hold.
        one.sync.goingToBackground()
        assertEquals(1, one.holds)
        waitUntil("one let go") { !one.sync.holding }
        one.settled()

        two.sync.cameForward()
        waitUntil("two has db") { two.hosts.hosts.size == 2 }
    }

    @Test
    fun theJobKeepingTheAppRunningAsksForNoOtherAndRunsTheRoundOnce() = TestMain.run {
        setUpBoth()
        // The server out of reach: every round fails at once, what changed still to go out.
        val folder = File(location.path)
        val aside = File(folder.path + ".aside")
        check(folder.renameTo(aside))
        folder.writeText("not a folder")
        one.sync.editPause = Duration.INFINITE
        one.addHost("db")
        one.sync.goingToBackground()
        assertEquals(1, one.holds)
        waitUntil("the round failed") { !one.sync.holding }
        assertTrue("${one.sync.phase}", one.sync.phase is SyncModel.Phase.Failed)
        assertTrue(one.sync.service.status().hasChanges)

        // The job that hold asked for starts after the round: it asks for no other (each would
        // ask for the next, rounds back to back while the server is out of reach), nor runs the
        // round again.
        one.sync.holdStarted()
        assertEquals(1, one.holds)
        assertFalse(one.sync.syncing)
        assertFalse(one.sync.holding)

        // The system stopped the app before the round: the job, in a process started again for
        // it, runs that round, holding for it, and still asks for no other.
        check(folder.delete() && aside.renameTo(folder))
        val restarted = SyncModel(one.test.core.sync(), "one", one.test.scope) { fail("the job asked for another") }
        restarted.holdStarted()
        assertTrue(restarted.holding)
        assertTrue(restarted.syncing)
        waitUntil("restarted let go") { !restarted.holding }
        assertTrue("${restarted.phase}", restarted.phase is SyncModel.Phase.Synced)
        assertFalse(restarted.service.status().hasChanges)
        restarted.holdStarted()
        assertFalse("once", restarted.syncing)

        two.sync.cameForward()
        waitUntil("two has db") { two.hosts.hosts.size == 2 }
    }
}
