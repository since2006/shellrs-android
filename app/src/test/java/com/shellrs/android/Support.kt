package com.shellrs.android

import com.shellrs.android.app.Appearance
import com.shellrs.android.app.LocalSettings
import com.shellrs.android.app.WordSource
import com.shellrs.android.app.Words
import com.shellrs.android.files.FileFolders
import com.shellrs.core.Core
import com.shellrs.core.CoreConfig
import com.shellrs.core.HostAuth
import com.shellrs.core.HostDraft
import com.shellrs.core.HostProtocol
import com.shellrs.core.HostRoute
import com.shellrs.core.Keychain
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.Executors
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.fail
import org.w3c.dom.Element

/** A keychain in memory: the tests never touch the device's. */
class MemoryKeychain : Keychain {
    private val items = mutableMapOf<String, String>()

    val all: Map<String, String>
        get() = synchronized(items) { items.toMap() }

    override fun available() = true

    override fun get(account: String): String? = synchronized(items) { items[account] }

    override fun set(account: String, value: String) {
        synchronized(items) { items[account] = value }
    }

    override fun delete(account: String) {
        synchronized(items) { items.remove(account) }
    }
}

/** Settings in memory, as this device's would be kept. */
class MemorySettings : LocalSettings {
    override var fontSize = 0f
    override var appearance = Appearance.SYSTEM
    override var askedForNotifications = false
    override var showHidden = false
    override var statusHosts = emptySet<String>()
    override var statusTurned = false
    override var assistantEnabled = false
    override var assistantProvider: String? = null
    override var assistantModel: String? = null
    override var assistantApproval: String? = null
    override var sideToolOrder = emptyList<String>()
    override var hiddenSideTools: Set<String>? = null
}

/**
 * The app's main thread, for the tests: the models change their state on it, and the tests look
 * at that state from it.
 */
object TestMain {
    val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "test-main").apply { isDaemon = true } }
        .asCoroutineDispatcher()

    /** Runs [test] on the main thread. */
    fun <T> run(test: suspend CoroutineScope.() -> T): T = runBlocking(dispatcher, test)
}

/** A core on a data folder of its own, deleted when [close]d, and a scope on the main thread. */
class TestCore(name: String = "Test") : AutoCloseable {
    val folder: File = Files.createTempDirectory("shellrs-tests-").toFile()
    val keychain = MemoryKeychain()
    val core = Core(CoreConfig(folder.path, name, "android", "0"), keychain)
    val scope = CoroutineScope(SupervisorJob() + TestMain.dispatcher)

    /** Where downloads and the copies to upload go, in the data folder's company. */
    val files = FileFolders(File(folder, "Downloads"), File(folder, "Uploads"))

    init {
        Words.source = TestWords.chinese
    }

    /** Every byte the core wrote into its data folder. */
    fun storedBytes(): ByteArray =
        folder.walkTopDown().filter { it.isFile }.fold(ByteArray(0)) { bytes, file -> bytes + file.readBytes() }

    override fun close() {
        scope.cancel()
        folder.deleteRecursively()
    }
}

fun draft(
    name: String = "",
    address: String = "127.0.0.1",
    port: Int = 22,
    user: String = "root",
    auth: HostAuth = HostAuth.Password,
    route: HostRoute = HostRoute.Direct,
    group: ULong? = null,
    protocol: HostProtocol = HostProtocol.Ssh,
) = HostDraft(name, protocol, address, port.toUShort(), user, auth, route, group, "")

/**
 * An Ed25519 key made for the tests only, the same as iOS's: the test servers in docs/DEVELOPMENT.md trust it.
 */
const val TEST_KEY = """-----BEGIN OPENSSH PRIVATE KEY-----
b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAAMwAAAAtzc2gtZW
QyNTUxOQAAACBbdUTH3lRjzsMSojgUOVzyvrNtHIbu2dktXOz49wfBdQAAAJA/QxkjP0MZ
IwAAAAtzc2gtZWQyNTUxOQAAACBbdUTH3lRjzsMSojgUOVzyvrNtHIbu2dktXOz49wfBdQ
AAAEATh0jt90VMd6hiDRFt/3vRa6hhVD9De53qQMFAUisgiVt1RMfeVGPOwxKiOBQ5XPK+
s20chu7Z2S1c7Pj3B8F1AAAADHNoZWxscnMtdGVzdAE=
-----END OPENSSH PRIVATE KEY-----
"""

/** [TEST_KEY]'s public key, without its comment. */
const val TEST_PUBLIC_KEY = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIFt1RMfeVGPOwxKiOBQ5XPK+s20chu7Z2S1c7Pj3B8F1"

/** A port on this computer nothing listens on. */
fun closedPort(): Int = ServerSocket(0).use { it.localPort }

/** Waits for [condition], checking it on the main thread between turns of the models. */
suspend fun waitUntil(what: String, timeoutMillis: Long = 15_000, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (!condition()) {
        if (System.currentTimeMillis() > deadline) {
            fail("Timed out waiting: $what")
        }
        delay(20)
    }
}

/** Bytes as text, for finding one in the other. */
fun ByteArray.contains(part: ByteArray): Boolean =
    part.isEmpty() || (0..size - part.size).any { start -> part.indices.all { this[start + it] == part[it] } }

/**
 * The app's words read straight from res/values, as the app's resources would give them: the JVM
 * tests have no Android resources.
 */
class TestWords(folder: String, private val locale: Locale) : WordSource {
    private val strings = mutableMapOf<String, String>()
    private val plurals = mutableMapOf<String, Map<String, String>>()

    init {
        val files = File(RES, folder).listFiles { file -> file.name.startsWith("strings") }.orEmpty()
        for (file in files) {
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val root = document.documentElement
            for (index in 0 until root.childNodes.length) {
                val element = root.childNodes.item(index) as? Element ?: continue
                val name = element.getAttribute("name")
                when (element.tagName) {
                    "string" -> strings[name] = unescape(element.textContent)
                    "plurals" -> {
                        val items = element.getElementsByTagName("item")
                        plurals[name] = (0 until items.length).associate {
                            val item = items.item(it) as Element
                            item.getAttribute("quantity") to unescape(item.textContent)
                        }
                    }
                }
            }
        }
    }

    val stringNames: Set<String> get() = strings.keys
    val pluralNames: Set<String> get() = plurals.keys

    fun string(name: String): String = strings[name] ?: error("no string $name")

    fun plural(name: String): Map<String, String> = plurals[name] ?: error("no plurals $name")

    override fun get(id: Int, vararg args: Any): String {
        val name = names(R.string::class.java)[id] ?: error("no string resource $id")
        return format(string(name), args)
    }

    override fun count(id: Int, count: Int, vararg args: Any): String {
        val name = names(R.plurals::class.java)[id] ?: error("no plurals resource $id")
        val forms = plural(name)
        val form = if (count == 1 && "one" in forms) forms.getValue("one") else forms.getValue("other")
        return format(form, args)
    }

    private fun format(text: String, args: Array<out Any>): String =
        if (args.isEmpty()) text else String.format(locale, text, *args)

    companion object {
        val RES = File("src/main/res")
        val chinese by lazy { TestWords("values", Locale.SIMPLIFIED_CHINESE) }
        val english by lazy { TestWords("values-en", Locale.ENGLISH) }

        private val nameCache = mutableMapOf<Class<*>, Map<Int, String>>()

        private fun names(type: Class<*>): Map<Int, String> = synchronized(nameCache) {
            nameCache.getOrPut(type) { type.fields.associate { it.getInt(null) to it.name } }
        }

        /** As Android reads a string: spaces at either end dropped unless the whole is in double quotes, then the escapes. */
        private fun unescape(text: String): String {
            val kept = if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) text.substring(1, text.length - 1) else text.trim()
            return kept.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n").replace("\\@", "@")
        }
    }
}

/** A host's side of a terminal's connection, for the tools' models: what it [answer]s each command with. */
class FakeHost(var answer: (String) -> String) {
    val commands = mutableListOf<String>()

    suspend fun exec(command: String): ByteArray {
        commands += command
        // A channel takes a turn, as a real one does.
        yield()
        return answer(command).toByteArray()
    }
}
