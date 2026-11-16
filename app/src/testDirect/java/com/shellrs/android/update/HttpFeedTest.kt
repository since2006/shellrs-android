package com.shellrs.android.update

import com.shellrs.android.TestMain
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files

/** The manifest and the packages over HTTP, against a server on this computer. */
class HttpFeedTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val agents = mutableListOf<String?>()
    private val packageBytes = ByteArray(3 * 1024 * 1024) { (it % 251).toByte() }

    init {
        server.createContext("/manifest.json") { exchange ->
            agents += exchange.requestHeaders.getFirst("User-Agent")
            val body = """{"manifest": "", "signature": ""}""".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/ShellRS.apk") { exchange ->
            exchange.sendResponseHeaders(200, packageBytes.size.toLong())
            exchange.responseBody.use { it.write(packageBytes) }
        }
        server.createContext("/gone.apk") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.start()
    }

    @After
    fun tearDown() = server.stop(0)

    private fun url(path: String) = "http://127.0.0.1:${server.address.port}$path"

    @Test
    fun theManifestComesWithWhatTheServerLearnsOfTheDevice() = TestMain.run {
        val feed = HttpFeed("ShellRS/0.1.0 (android; arm64-v8a)")
        assertEquals("""{"manifest": "", "signature": ""}""", String(feed.fetch(url("/manifest.json"))))
        assertEquals(listOf("ShellRS/0.1.0 (android; arm64-v8a)"), agents)
    }

    @Test
    fun aPackageComesDownWithItsProgress() = TestMain.run {
        val file = Files.createTempFile("ShellRS", ".apk").toFile()
        try {
            val told = mutableListOf<Long>()
            val main = Thread.currentThread()
            HttpFeed("ShellRS/0.1.0").download(url("/ShellRS.apk"), file) { done ->
                assertEquals("on the caller's thread", main, Thread.currentThread())
                told += done
            }
            assertArrayEquals(packageBytes, file.readBytes())
            assertEquals(packageBytes.size.toLong(), told.last())
            assertTrue("about every percent, not every chunk: ${told.size}", told.size in 2..120)
            assertEquals(told, told.sorted())
        } finally {
            file.delete()
        }
    }

    @Test
    fun aServerThatSaysNoIsAFailure() = TestMain.run {
        val file = Files.createTempFile("ShellRS", ".apk").toFile()
        try {
            HttpFeed("ShellRS/0.1.0").download(url("/gone.apk"), file) {}
            fail("a 404 came down")
        } catch (e: IOException) {
            assertEquals("HTTP 404", e.message)
        } finally {
            file.delete()
        }
    }
}
