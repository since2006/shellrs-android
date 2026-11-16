package com.shellrs.android.update

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.ContinuationInterceptor

/**
 * The manifest and the packages over HTTPS, with the JDK's own client: nothing else to ship. What
 * the server learns of the device is [userAgent], as the desktop says `ShellRS/0.2.0 (macos;
 * aarch64)`.
 */
class HttpFeed(private val userAgent: String) : UpdateFeed {
    override suspend fun fetch(url: String): ByteArray = withContext(Dispatchers.IO) {
        open(url).run {
            try {
                inputStream.use { it.readBytes() }
            } finally {
                disconnect()
            }
        }
    }

    override suspend fun download(url: String, file: File, progress: suspend (Long) -> Unit) {
        // Progress on the caller's thread, which owns the state it changes.
        val caller = currentCoroutineContext()[ContinuationInterceptor] as? CoroutineDispatcher ?: Dispatchers.Unconfined
        withContext(Dispatchers.IO) {
            val connection = open(url)
            try {
                val total = connection.contentLengthLong
                var done = 0L
                var told = 0L
                connection.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) {
                                break
                            }
                            output.write(buffer, 0, read)
                            done += read
                            // About every percent: the screen does not need every chunk.
                            if (total <= 0 || done - told >= total / 100 || done == total) {
                                told = done
                                withContext(caller) { progress(done) }
                            }
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", userAgent)
        val status = connection.responseCode
        if (status !in 200..299) {
            connection.disconnect()
            throw IOException("HTTP $status")
        }
        return connection
    }
}
