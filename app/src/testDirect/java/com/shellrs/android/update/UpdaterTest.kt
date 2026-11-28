package com.shellrs.android.update

import com.shellrs.android.TestMain
import com.shellrs.android.TestWords
import com.shellrs.android.app.Words
import com.shellrs.android.waitUntil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * The copy from shellrs.com updating itself: only a manifest the core trusts is believed, only a
 * package of the right size and SHA-256 that is this app's, newer and signed by its key is handed
 * to the installer. The manifests are signed with a key of the tests' own (resources/update).
 */
class UpdaterTest {
    private val scope = CoroutineScope(SupervisorJob() + TestMain.dispatcher)
    private val folder = Files.createTempDirectory("updates").toFile()
    private val feed = FakeFeed()
    private val installer = FakeInstaller()
    private val settings = MemorySettings()
    private var clock = 1_000_000_000_000L

    init {
        Words.source = TestWords.chinese
        feed.files[MANIFEST] = resource("stable-0.2.0.json")
        feed.files[MIRROR_APK] = resource("ShellRS-0.2.0.apk")
    }

    @After
    fun tearDown() {
        scope.cancel()
        folder.deleteRecursively()
    }

    private fun updater(keys: List<String> = listOf(TEST_KEY)) =
        Updater(feed, installer, settings, scope, folder, "0.1.0", MANIFEST, extraKeys = keys, now = { clock })

    private fun resource(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/update/$name")) { name }.use { it.readBytes() }

    @Test
    fun aNewerVersionIsOfferedDownloadedFromAMirrorAndInstalled() = TestMain.run {
        val updater = updater()
        updater.check()
        waitUntil("the manifest is read") { updater.state !is Updater.State.Checking }
        val available = updater.state as Updater.State.Available
        assertEquals("0.2.0", available.release.version)
        assertTrue(updater.attention)
        assertEquals(Updater.Notice.Update(available.release), updater.notice)

        // The main address fails; the mirror answers.
        updater.update()
        assertNull("the notice is answered", updater.notice)
        waitUntil("it is handed to the installer") { updater.state is Updater.State.Installing }
        assertEquals(listOf(DL_APK, MIRROR_APK), feed.asked.filter { it.endsWith(".apk") })
        val installed = installer.installs.single()
        assertEquals("ShellRS-0.2.0.apk", installed.name)
        assertTrue(installed.readBytes().contentEquals(resource("ShellRS-0.2.0.apk")))
        updater.installEnded(null)
        assertEquals(Updater.State.Idle, updater.state)
    }

    @Test
    fun onlyAManifestATrustedKeySignedIsBelieved() = TestMain.run {
        // The built-in keys alone, which never signed the tests' manifests.
        val untrusting = updater(keys = emptyList())
        untrusting.check()
        waitUntil("the manifest is read") { untrusting.state !is Updater.State.Checking }
        assertEquals(Updater.State.Failed("更新信息的签名不对，没有使用它。"), untrusting.state)
        assertNull(untrusting.notice)

        // Changed after signing: another address for the package.
        feed.files[MANIFEST] = String(resource("stable-0.2.0.json")).replace("mirror.test", "evil.example").toByteArray()
        val updater = updater()
        updater.check()
        waitUntil("the manifest is read") { updater.state !is Updater.State.Checking }
        assertEquals(Updater.State.Failed("更新信息的签名不对，没有使用它。"), updater.state)

        // The server down.
        feed.files.remove(MANIFEST)
        updater.check()
        waitUntil("the manifest is asked for") { updater.state !is Updater.State.Checking }
        assertTrue("${updater.state}", (updater.state as Updater.State.Failed).reason.startsWith("连不上更新服务器"))
    }

    @Test
    fun aPackageThatIsNotTheOneSignedForIsNotInstalled() = TestMain.run {
        feed.files[MIRROR_APK] = "something else".toByteArray()
        val updater = updater()
        updater.check()
        waitUntil("the manifest is read") { updater.state is Updater.State.Available }
        updater.update()
        waitUntil("the download ends") { updater.state is Updater.State.Failed }
        val failed = updater.state as Updater.State.Failed
        assertEquals("下载的安装包不完整或已损坏。", failed.reason)
        assertEquals("0.2.0", failed.release?.version)
        assertTrue(installer.installs.isEmpty())
        assertTrue("nothing half done kept", folder.listFiles().orEmpty().isEmpty())

        // Tried again, once the mirror has it right.
        feed.files[MIRROR_APK] = resource("ShellRS-0.2.0.apk")
        updater.update()
        waitUntil("it is handed to the installer") { updater.state is Updater.State.Installing }
    }

    @Test
    fun onlyThisAppNewerAndSignedByItsKeyIsHandedToTheInstaller() = TestMain.run {
        val updater = updater()
        for (identity in listOf(
            ApkIdentity("com.example.other", 2, setOf("our-key")),
            ApkIdentity(PACKAGE, 2, setOf("another-key")),
            ApkIdentity(PACKAGE, 1, setOf("our-key")),
            null,
        )) {
            installer.identity = identity
            updater.check()
            waitUntil("the manifest is read") { updater.state !is Updater.State.Checking }
            updater.update()
            waitUntil("the package is looked at") { updater.state is Updater.State.Failed }
            assertEquals("$identity", "下载的安装包不是这个 ShellRS 的新版本：名称、签名或版本不对。", (updater.state as Updater.State.Failed).reason)
            assertTrue(installer.installs.isEmpty())
        }
        // A rotated key's lineage still holds the one installed.
        installer.identity = ApkIdentity(PACKAGE, 2, setOf("our-key", "new-key"))
        updater.update()
        waitUntil("it is handed to the installer") { updater.state is Updater.State.Installing }
    }

    @Test
    fun installingWaitsForTheUsersPermission() = TestMain.run {
        installer.allowed = false
        val updater = updater()
        updater.check()
        waitUntil("the manifest is read") { updater.state is Updater.State.Available }
        updater.update()
        waitUntil("downloaded") { updater.state is Updater.State.Ready }
        assertTrue((updater.state as Updater.State.Ready).needsPermission)
        assertTrue(installer.installs.isEmpty())
        installer.allowed = true
        updater.install()
        assertTrue(updater.state is Updater.State.Installing)
        // Cancelled at the system's confirmation: tried again without downloading again.
        updater.installEnded("安装已取消。")
        assertEquals("安装已取消。", (updater.state as Updater.State.Failed).reason)
        val downloads = feed.asked.count { it.endsWith(".apk") }
        updater.update()
        waitUntil("handed to the installer again") { updater.state is Updater.State.Installing }
        assertEquals(downloads, feed.asked.count { it.endsWith(".apk") })
        assertEquals(2, installer.installs.size)
    }

    /** As on Xiaomi's phones: the package opened in the system's installer, which says nothing back. */
    @Test
    fun anInstallerThatTellsNothingLeavesTheUpdateToTapAgain() = TestMain.run {
        installer.reports = false
        installer.allowed = false
        val updater = updater()
        updater.check()
        waitUntil("the manifest is read") { updater.state is Updater.State.Available }
        updater.update()
        waitUntil("downloaded") { updater.state is Updater.State.Ready }
        // Back from the settings, installing allowed: opened in the installer, and still 已下载.
        installer.allowed = true
        updater.install()
        val ready = updater.state as Updater.State.Ready
        assertFalse(ready.needsPermission)
        assertEquals(1, installer.installs.size)
        // Cancelled there: a tap opens it again, without downloading it again.
        val downloads = feed.asked.count { it.endsWith(".apk") }
        updater.update()
        assertEquals(2, installer.installs.size)
        assertTrue(updater.state is Updater.State.Ready)
        assertEquals(downloads, feed.asked.count { it.endsWith(".apk") })
    }

    @Test
    fun aVersionPutOffIsNotAskedAboutAgain() = TestMain.run {
        val updater = updater()
        updater.check()
        waitUntil("the manifest is read") { updater.state is Updater.State.Available }
        updater.dismiss()
        assertEquals("0.2.0", settings.dismissed)
        updater.check()
        waitUntil("the manifest is read again") { updater.state is Updater.State.Available }
        assertNull("not asked again", updater.notice)
        assertTrue("the settings still show it", updater.attention)
    }

    @Test
    fun itLooksWhenComingForwardEveryFewHours() = TestMain.run {
        val updater = updater()
        updater.cameForward()
        waitUntil("the manifest is read") { updater.state is Updater.State.Available }
        assertEquals(1, feed.asked.count { it == MANIFEST })
        clock += 60 * 60 * 1000
        updater.cameForward()
        assertEquals("an hour later, not again", 1, feed.asked.count { it == MANIFEST })
        clock += 6 * 60 * 60 * 1000
        updater.cameForward()
        waitUntil("read again") { feed.asked.count { it == MANIFEST } == 2 }
        // The device's rollout number, drawn once and kept.
        assertTrue(settings.draw in 0.0..1.0)
    }

    @Test
    fun aVersionThisCopyCannotInstallSendsToTheWebsite() = TestMain.run {
        feed.files[MANIFEST] = resource("stable-0.2.0-minimum.json")
        val updater = updater()
        updater.check()
        waitUntil("the manifest is read") { updater.state !is Updater.State.Checking }
        assertEquals(Updater.State.Manual("0.2.0"), updater.state)
        assertEquals(Updater.Notice.Manual("0.2.0"), updater.notice)
        updater.update()
        assertTrue("nothing to download", feed.asked.none { it.endsWith(".apk") })
    }

    @Test
    fun aPackageDownloadedEarlierIsKeptAndOldOnesCleared() = TestMain.run {
        val first = updater()
        first.check()
        waitUntil("the manifest is read") { first.state is Updater.State.Available }
        installer.allowed = false
        first.update()
        waitUntil("downloaded") { first.state is Updater.State.Ready }
        File(folder, "ShellRS-0.1.0.apk").writeText("this version's own")
        File(folder, "ShellRS-0.3.0.apk.part").writeText("half of something")

        // The next launch: what is newer stays, ready without downloading again.
        val downloads = feed.asked.count { it.endsWith(".apk") }
        val next = updater()
        assertEquals(listOf("ShellRS-0.2.0.apk"), folder.listFiles().orEmpty().map { it.name })
        next.check()
        waitUntil("the manifest is read") { next.state !is Updater.State.Checking }
        assertTrue("${next.state}", next.state is Updater.State.Ready)
        assertEquals(downloads, feed.asked.count { it.endsWith(".apk") })
        assertFalse(installer.installs.isNotEmpty())
    }

    /** Files by address; an address it does not have fails as a server down would. */
    private class FakeFeed : UpdateFeed {
        val files = mutableMapOf<String, ByteArray>()
        val asked = mutableListOf<String>()

        override suspend fun fetch(url: String): ByteArray {
            asked += url
            return files[url] ?: throw IOException("no such server")
        }

        override suspend fun download(url: String, file: File, progress: suspend (Long) -> Unit) {
            asked += url
            val bytes = files[url] ?: throw IOException("no such server")
            file.writeBytes(bytes)
            progress(bytes.size.toLong())
        }
    }

    private class FakeInstaller : ApkInstaller {
        override val installed = ApkIdentity(PACKAGE, 1, setOf("our-key"))
        var identity: ApkIdentity? = ApkIdentity(PACKAGE, 2, setOf("our-key"))
        var allowed = true
        var reports = true
        val installs = mutableListOf<File>()

        override val reportsOutcome: Boolean
            get() = reports

        override fun identify(file: File): ApkIdentity? = identity

        override fun canInstall(): Boolean = allowed

        override fun install(file: File) {
            installs += file
        }
    }

    private class MemorySettings : UpdateSettings {
        override var draw = Double.NaN
        override var lastCheck = 0L
        override var dismissed: String? = null
    }

    companion object {
        const val PACKAGE = "com.shellrs.android"
        const val MANIFEST = "https://dl.test/update/android/v1/stable.json"
        const val DL_APK = "https://dl.test/ShellRS-0.2.0.apk"
        const val MIRROR_APK = "https://mirror.test/ShellRS-0.2.0.apk"

        /** The tests' minisign public key, which signed resources/update's manifests. */
        const val TEST_KEY = "RWTzuwC54kf6DuBxTVB/VP1LSmPNuh00OrDxQiKx3iEnbMy2k/jAaiHP"
    }
}
