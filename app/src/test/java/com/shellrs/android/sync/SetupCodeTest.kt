package com.shellrs.android.sync

import com.google.zxing.RGBLuminanceSource
import com.shellrs.android.TestMain
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.sync
import com.shellrs.core.SyncFailure
import com.shellrs.core.SyncLocation
import com.shellrs.core.checkSyncSetupCode
import com.shellrs.core.isSyncSetupCode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Setup codes, before a password is asked for and once it is: what is not one, what opens one, and
 * what a sync with no login to give says. The code is the sync core's own (shell-rs's
 * `crates/shellrs-sync/testdata/v1/setup-code.txt`, as iOS's tests have it): a WebDAV server
 * nothing answers at, so joining with it stays off the network.
 */
class SetupCodeTest {
    private val device = TestDevice("one")

    @After
    fun tearDown() = device.close()

    @Test
    fun whatIsNotASetupCodeIsToldBeforeAPasswordIsAskedFor() {
        assertTrue(isSyncSetupCode(CODE))
        checkSyncSetupCode(CODE)
        // Wrapped, as a chat app may leave it.
        checkSyncSetupCode(" ${CODE.take(40)}\n${CODE.drop(40)}\n")

        assertFalse(isSyncSetupCode("https://example.com/"))
        assertEquals("这不是有效的配置码，可能没有复制完整。", refusal { checkSyncSetupCode("https://example.com/") })
        // Cut short while copying: a code still, but not a whole one.
        val cut = CODE.dropLast(12)
        assertTrue(isSyncSetupCode(cut))
        assertEquals("这不是有效的配置码，可能没有复制完整。", refusal { checkSyncSetupCode(cut) })
        // A code of a version to come: "SRSC", then 2.
        assertTrue(isSyncSetupCode("shellrs-sync:U1JTQwI"))
        assertEquals("这个配置码来自更新版本的 ShellRS，升级后才能使用。", refusal { checkSyncSetupCode("shellrs-sync:U1JTQwI") })
    }

    @Test
    fun onlyTheSyncPasswordOpensACode() = TestMain.run {
        val sync = device.sync
        assertEquals(
            "同步密码不对，或者这个配置码是更换同步密码之前生成的。",
            refusal { sync.join(CODE, "wrong horse battery") },
        )
        assertEquals("这不是有效的配置码，可能没有复制完整。", refusal { sync.join("not a code", PASSWORD) })
        // The right one opens it, and the place it holds is gone to: nothing answers there.
        try {
            sync.join(CODE, PASSWORD)
            fail("joined a sync nothing answers at")
        } catch (e: SyncFailure.Storage) {
        }
        // Nothing is kept of a join that did not go through.
        assertNull(sync.location)
        assertEquals(SyncModel.Phase.Off, sync.phase)
        assertTrue(device.test.keychain.all.isEmpty())
    }

    @Test
    fun aFolderHasNoSetupCode() = TestMain.run {
        val sync = device.sync
        assertEquals("同步已关闭。", refusal { sync.setupCode() })
        val folder = File(device.test.folder, "Sync").apply { mkdirs() }
        sync.create(SyncLocation.Folder(folder.path), null, "correct horse battery")
        device.settled()
        assertEquals("钥匙串里没有同步位置的密码或密钥。", refusal { sync.setupCode() })
    }

    /** What the page draws is what a camera reads back. */
    @Test
    fun theQRCodeReadsBackAsTheCode() {
        val matrix = QrCode.encode(CODE)
        // A pixel to a module is too small to read: as large as the page shows it, without smoothing.
        val scale = 6
        val width = matrix.width * scale
        val height = matrix.height * scale
        val pixels = IntArray(width * height) { index ->
            if (matrix.get(index % width / scale, index / width / scale)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        assertEquals(CODE, QrCode.decode(RGBLuminanceSource(width, height, pixels)))
        // Nothing to read in a blank.
        assertNull(QrCode.decode(RGBLuminanceSource(width, height, IntArray(width * height) { 0xFFFFFFFF.toInt() })))
    }

    /** What [work] failed with, in words. */
    private inline fun refusal(work: () -> Unit): String {
        try {
            work()
        } catch (e: SyncFailure) {
            return Describe.sync(e)
        }
        fail("no failure")
        error("unreachable")
    }

    companion object {
        const val CODE =
            "shellrs-sync:U1JTQwEAAAAIAAAAAQAAAAGOuOLNdR7XqvIEodWKk4BijKfg4TgRdvtqH1IcRL8WbaIDDtyfv8bk" +
                "YVef5Gb7RSYWmDCoHYWGdRRytITkUeIbGY9UNDsyoq9altRmq6hN_D-mHTVFu1F82Gwcm9IN9ToFFC7ZqoVLAF59" +
                "aNIeTcWl0QN1hXjqLMZqq2azH-vGKTyKalApllWo2nc39_t_bd-Jir8LQBbaShhzig2iRLJpJH4"
        const val PASSWORD = "correct horse battery staple"
    }
}
